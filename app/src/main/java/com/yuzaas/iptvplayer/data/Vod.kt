package com.yuzaas.iptvplayer.data

import com.yuzaas.iptvplayer.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

enum class VodKind { MOVIE, SERIES }

data class VodCategory(val id: String, val name: String)

data class VodItem(
    val kind: VodKind,
    val id: String,
    val name: String,
    val poster: String,
    val rating: String,
    val ext: String,
    val year: String,
    val added: Long,
)

data class VodDetails(
    val plot: String,
    val genre: String,
    val cast: String,
    val director: String,
    val year: String,
    val duration: String,
    val rating: String,
    val backdrop: String,
    val ext: String,
)

data class Episode(
    val id: String,
    val season: Int,
    val number: Int,
    val title: String,
    val ext: String,
    val plot: String,
    val duration: String,
    val image: String,
)

data class SeriesInfo(val details: VodDetails, val seasons: Map<Int, List<Episode>>)

/** Xtream Codes movies & series. Results are cached in memory for the session. */
class VodRepository(private val pl: Playlist, private val ua: String) {

    private val catCache = HashMap<VodKind, List<VodCategory>>()
    private val itemCache = HashMap<String, List<VodItem>>()

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private val base = Xtream.base(pl)
    private fun api(action: String, extra: String = "") =
        "$base/player_api.php?username=${enc(pl.username)}&password=${enc(pl.password)}&action=$action$extra"

    private fun JSONObject.str(k: String): String = if (!has(k) || isNull(k)) "" else optString(k, "").trim()

    private fun get(url: String): String {
        val t0 = System.currentTimeMillis()
        val body = Http.getString(url, ua).trim()
        AppLog.i("VOD", "${url.substringAfter("action=").substringBefore('&')} ${body.length / 1024} KB in ${System.currentTimeMillis() - t0} ms")
        return body
    }

    private fun array(url: String): JSONArray {
        val b = get(url)
        if (b.startsWith("[")) return JSONArray(b)
        if (b.startsWith("{")) return JSONArray() // some panels answer {} for empty categories
        throw IOException("Unexpected server response")
    }

    suspend fun categories(kind: VodKind): List<VodCategory> = withContext(Dispatchers.IO) {
        catCache[kind]?.let { return@withContext it }
        val action = if (kind == VodKind.MOVIE) "get_vod_categories" else "get_series_categories"
        val a = array(api(action))
        val out = ArrayList<VodCategory>()
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out += VodCategory(o.str("category_id"), o.str("category_name"))
        }
        catCache[kind] = out
        out
    }

    suspend fun items(kind: VodKind, categoryId: String): List<VodItem> = withContext(Dispatchers.IO) {
        val key = "$kind/$categoryId"
        itemCache[key]?.let { return@withContext it }
        val action = if (kind == VodKind.MOVIE) "get_vod_streams" else "get_series"
        val a = array(api(action, "&category_id=${enc(categoryId)}"))
        val out = ArrayList<VodItem>(a.length())
        for (i in 0 until a.length()) {
            val o = a.optJSONObject(i) ?: continue
            out += if (kind == VodKind.MOVIE) {
                VodItem(
                    kind, o.str("stream_id"), o.str("name"), o.str("stream_icon"),
                    o.str("rating"), o.str("container_extension").ifEmpty { "mp4" },
                    o.str("year"), o.optLong("added", 0L),
                )
            } else {
                VodItem(
                    kind, o.str("series_id"), o.str("name"), o.str("cover"),
                    o.str("rating"), "", o.str("releaseDate").take(4).ifEmpty { o.str("year") },
                    o.optLong("last_modified", 0L),
                )
            }
        }
        itemCache[key] = out
        out
    }

    private fun details(info: JSONObject?, ext: String): VodDetails {
        val o = info ?: JSONObject()
        val backdrop = o.optJSONArray("backdrop_path")?.optString(0) ?: o.str("backdrop_path")
        return VodDetails(
            plot = o.str("plot").ifEmpty { o.str("description") },
            genre = o.str("genre"),
            cast = o.str("cast").ifEmpty { o.str("actors") },
            director = o.str("director"),
            year = o.str("releasedate").ifEmpty { o.str("releaseDate") }.take(4),
            duration = o.str("duration"),
            rating = o.str("rating"),
            backdrop = backdrop.trim().takeIf { it.startsWith("http") } ?: "",
            ext = ext,
        )
    }

    suspend fun movieDetails(item: VodItem): VodDetails = withContext(Dispatchers.IO) {
        val o = JSONObject(get(api("get_vod_info", "&vod_id=${enc(item.id)}")))
        val md = o.optJSONObject("movie_data")
        details(o.optJSONObject("info"), md?.str("container_extension")?.ifEmpty { null } ?: item.ext)
    }

    suspend fun seriesInfo(item: VodItem): SeriesInfo = withContext(Dispatchers.IO) {
        val o = JSONObject(get(api("get_series_info", "&series_id=${enc(item.id)}")))
        val seasons = sortedMapOf<Int, List<Episode>>()
        fun parse(arr: JSONArray, seasonHint: Int) {
            for (i in 0 until arr.length()) {
                val e = arr.optJSONObject(i) ?: continue
                val inf = e.optJSONObject("info")
                val season = e.optInt("season", seasonHint).let { if (it <= 0) seasonHint else it }
                val ep = Episode(
                    id = e.str("id"),
                    season = season,
                    number = e.optInt("episode_num", i + 1),
                    title = e.str("title"),
                    ext = e.str("container_extension").ifEmpty { "mp4" },
                    plot = inf?.str("plot") ?: "",
                    duration = inf?.str("duration") ?: "",
                    image = inf?.str("movie_image") ?: "",
                )
                seasons[season] = (seasons[season] ?: emptyList()) + ep
            }
        }
        val eps = o.opt("episodes")
        if (eps is JSONObject) {
            val keys = eps.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                eps.optJSONArray(k)?.let { parse(it, k.toIntOrNull() ?: 1) }
            }
        } else if (eps is JSONArray) {
            for (i in 0 until eps.length()) eps.optJSONArray(i)?.let { parse(it, i + 1) }
        }
        SeriesInfo(details(o.optJSONObject("info"), ""), seasons.mapValues { (_, v) -> v.sortedBy { it.number } })
    }

    fun movieUrl(item: VodItem, ext: String) = "$base/movie/${pl.username}/${pl.password}/${item.id}.$ext"
    fun episodeUrl(ep: Episode) = "$base/series/${pl.username}/${pl.password}/${ep.id}.${ep.ext}"
}
