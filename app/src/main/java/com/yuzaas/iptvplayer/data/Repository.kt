package com.yuzaas.iptvplayer.data

import android.content.Context
import com.yuzaas.iptvplayer.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream

class Repository(private val ctx: Context, val prefs: Prefs) {

    companion object {
        const val PLAYLIST_TTL = 12 * 3600_000L
        const val EPG_TTL = 12 * 3600_000L
        /** Bump when channel matching/filtering changes, so stored guides are re-imported once. */
        const val EPG_ALGO = 2L
        private const val DAY = 24 * 3600_000L
    }

    private val dbs = HashMap<String, EpgDb>()

    private val libs = HashMap<String, LibraryDb>()

    @Synchronized
    fun db(pid: String): EpgDb = dbs.getOrPut(pid) { EpgDb(ctx, "epg_$pid.db") }

    @Synchronized
    fun lib(pid: String): LibraryDb = libs.getOrPut(pid) { LibraryDb(ctx, "lib_$pid.db") }

    private fun cacheFile(pid: String) = File(ctx.filesDir, "channels_$pid.jsonl")

    fun uaFor(pl: Playlist): String = pl.userAgent.ifBlank { Http.DEFAULT_UA }

    // ---------------------------------------------------------------- channels

    /** Channels from the local cache, regardless of age. null = no cache yet. */
    suspend fun cachedChannels(pl: Playlist): List<Channel>? = withContext(Dispatchers.IO) {
        val lib = lib(pl.id)
        if (lib.hasChannels()) return@withContext lib.loadChannels()
        // one-time migration from the old JSON-lines cache
        val f = cacheFile(pl.id)
        val old = readCache(f) ?: return@withContext null
        lib.replaceChannels(old)
        f.delete()
        AppLog.i("Library", "migrated ${old.size} channels from JSON cache to SQLite")
        old
    }

    fun isPlaylistStale(pl: Playlist): Boolean =
        System.currentTimeMillis() - prefs.stamp("pl_${pl.id}") >= PLAYLIST_TTL

    /** Downloads the playlist and replaces the cache. */
    suspend fun fetchChannels(pl: Playlist): List<Channel> = withContext(Dispatchers.IO) {
        val list = fetch(pl)
        lib(pl.id).replaceChannels(list)
        prefs.saveStamp("pl_${pl.id}", System.currentTimeMillis())
        list
    }

    private fun fetch(pl: Playlist): List<Channel> {
        val list = when (pl.type) {
            PlaylistType.XTREAM -> Xtream.loadChannels(pl, uaFor(pl))
            PlaylistType.M3U -> {
                val result = if (pl.url.startsWith("http", true)) {
                    Http.open(pl.url.trim(), uaFor(pl)).use { resp ->
                        val body = resp.body ?: throw IOException("Empty response")
                        val reader = BufferedReader(InputStreamReader(maybeGzip(body.byteStream()), Charsets.UTF_8))
                        M3uParser.parse(reader)
                    }
                } else {
                    File(pl.url.removePrefix("file://")).bufferedReader().use { M3uParser.parse(it) }
                }
                prefs.saveAutoEpg(pl.id, result.epgUrl)
                result.channels
            }
        }
        if (list.isEmpty()) throw IOException("Playlist is empty")
        return list
    }

    private fun readCache(f: File): List<Channel>? {
        if (!f.exists()) return null
        return try {
            val out = ArrayList<Channel>()
            f.bufferedReader().use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    if (line.isNotBlank()) out += Channel.fromJson(JSONObject(line))
                }
            }
            out.ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    private fun writeCache(f: File, list: List<Channel>) {
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.bufferedWriter().use { w ->
            for (c in list) {
                w.write(c.toJson().toString())
                w.write("\n")
            }
        }
        tmp.renameTo(f)
    }

    fun deletePlaylistData(pid: String) {
        synchronized(this) {
            dbs.remove(pid)?.close()
            libs.remove(pid)?.close()
        }
        ctx.deleteDatabase("epg_$pid.db")
        ctx.deleteDatabase("lib_$pid.db")
        cacheFile(pid).delete()
        prefs.removePlaylistData(pid)
    }

    // ---------------------------------------------------------------- EPG

    fun epgSources(pl: Playlist): List<String> {
        val raw = pl.epgUrl.ifBlank {
            if (pl.type == PlaylistType.XTREAM) Xtream.epgUrl(pl) else prefs.autoEpg(pl.id)
        }
        return raw.split(',', ' ', '\n', ';').map { it.trim() }.filter { it.startsWith("http", true) }
    }

    /** @return number of programmes, -1 = skipped (still fresh), -2 = no source */
    suspend fun updateEpg(pl: Playlist, channels: List<Channel>, force: Boolean): Int = withContext(Dispatchers.IO) {
        val sources = epgSources(pl)
        if (sources.isEmpty()) return@withContext -2
        val db = db(pl.id)
        val fresh = System.currentTimeMillis() - prefs.stamp("epg_${pl.id}") < EPG_TTL
        val algoOk = prefs.stamp("epgalgo_${pl.id}") == EPG_ALGO
        if (!force && fresh && algoOk && db.hasData()) return@withContext -1

        val now = System.currentTimeMillis()
        val minStop = now - 8 * DAY
        val maxStart = now + 10 * DAY
        // Only keep guide data for channels that exist in the playlist (big XMLTV files
        // often carry thousands of foreign channels -> much faster import, smaller DB).
        val wantIds = HashSet<String>()
        val wantNames = HashSet<String>()
        for (c in channels) {
            if (c.tvgId.isNotEmpty()) wantIds += c.tvgId.lowercase()
            if (c.tvgName.isNotEmpty()) wantNames += norm(c.tvgName)
            wantNames += norm(c.name)
            wantNames += normLoose(c.name)
        }
        val filter = channels.isNotEmpty()
        val decided = HashMap<String, Boolean>()
        val namesSeen = HashMap<String, MutableList<String>>()
        fun keep(id: String): Boolean = decided.getOrPut(id) {
            !filter || id.lowercase() in wantIds ||
                namesSeen[id]?.any { norm(it) in wantNames || normLoose(it) in wantNames } == true
        }
        var skipped = 0
        val count = db.replaceAll { w ->
            var loaded = 0
            var lastError: Exception? = null
            for (u in sources) {
                val t0 = System.currentTimeMillis()
                val before = w.count
                try {
                    Http.open(u, uaFor(pl)).use { resp ->
                        val body = resp.body ?: throw IOException("Empty EPG response")
                        Xmltv.parse(
                            maybeGzip(body.byteStream()),
                            onChannel = { id, name ->
                                namesSeen.getOrPut(id) { ArrayList(2) }.add(name)
                                decided.remove(id)
                                if (keep(id)) w.channel(id, name)
                            },
                            onProgramme = { ch, s, e, t, d ->
                                if (e > minStop && s < maxStart) {
                                    if (keep(ch)) w.programme(ch, s, e, t, d.take(1500)) else skipped++
                                }
                            },
                        )
                    }
                    loaded++
                    AppLog.i("EPG", "source ${AppLog.mask(u)}: ${w.count - before} programmes in ${System.currentTimeMillis() - t0} ms")
                } catch (e: Exception) {
                    lastError = e
                    AppLog.e("EPG", "source ${AppLog.mask(u)} failed after ${System.currentTimeMillis() - t0} ms", e)
                }
            }
            if (loaded == 0) throw (lastError ?: IOException("EPG failed"))
        }
        prefs.saveStamp("epg_${pl.id}", System.currentTimeMillis())
        prefs.saveStamp("epgalgo_${pl.id}", EPG_ALGO)
        AppLog.i("EPG", "kept $count programmes, skipped $skipped for channels not in the playlist")
        count
    }

    private fun maybeGzip(input: InputStream): InputStream {
        val b = BufferedInputStream(input, 65536)
        b.mark(4)
        val b1 = b.read()
        val b2 = b.read()
        b.reset()
        return if (b1 == 0x1f && b2 == 0x8b) GZIPInputStream(b, 65536) else b
    }

    private val nonAlnum = Regex("[^\\p{L}\\p{N}]+")
    private val qualityTokens = Regex("\\b(hd|fhd|uhd|sd|4k|hevc|h265|h264|50fps|1080p|720p)\\b")

    // Provider prefixes like "BG| ", "BG: ", "UK - ", "[BG] " break name matching with the guide
    private val countryPrefix = Regex("""^\s*(?:[\[(][A-Za-z]{2,3}[\])]\s*[|:\-]?|[A-Za-z]{2,3}\s*[|:]|[A-Za-z]{2}\s+-)\s*""")

    private fun norm(s: String): String = s.replace(countryPrefix, "").lowercase().replace(nonAlnum, "")
    private fun normLoose(s: String): String = norm(s.lowercase().replace(qualityTokens, " "))

    /** channel.id -> EPG channel id */
    fun epgMap(pid: String, channels: List<Channel>): Map<String, String> {
        val (rows, progIds) = db(pid).channelRows()
        if (rows.isEmpty() && progIds.isEmpty()) return emptyMap()
        val ids = HashSet<String>(progIds)
        rows.forEach { ids += it.first }
        val lowerIds = HashMap<String, String>()
        ids.forEach { lowerIds[it.lowercase()] = it }
        val byName = HashMap<String, String>()
        val byLoose = HashMap<String, String>()
        for ((id, name) in rows) {
            byName.putIfAbsent(norm(name), id)
            byLoose.putIfAbsent(normLoose(name), id)
        }
        val out = HashMap<String, String>()
        val t0 = System.currentTimeMillis()
        for (c in channels) {
            val id = when {
                c.tvgId.isNotEmpty() && c.tvgId in ids -> c.tvgId
                c.tvgId.isNotEmpty() && lowerIds.containsKey(c.tvgId.lowercase()) -> lowerIds[c.tvgId.lowercase()]
                c.tvgName.isNotEmpty() && byName.containsKey(norm(c.tvgName)) -> byName[norm(c.tvgName)]
                byName.containsKey(norm(c.name)) -> byName[norm(c.name)]
                byLoose.containsKey(normLoose(c.name)) -> byLoose[normLoose(c.name)]
                else -> null
            }
            if (id != null) out[c.id] = id
        }
        AppLog.i("EPG", "matched ${out.size}/${channels.size} channels to guide (${ids.size} guide ids) in ${System.currentTimeMillis() - t0} ms")
        return out
    }

    private fun shiftMs(): Long = prefs.epgShift * 3600_000L

    fun programmes(pid: String, epgId: String, from: Long, to: Long): List<Programme> {
        val sh = shiftMs()
        val list = db(pid).programmes(epgId, from - sh, to - sh)
        return if (sh == 0L) list else list.map { it.copy(start = it.start + sh, stop = it.stop + sh) }
    }

    fun unshift(t: Long): Long = t - shiftMs()
}
