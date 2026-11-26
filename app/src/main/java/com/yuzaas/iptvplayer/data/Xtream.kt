package com.yuzaas.iptvplayer.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder

object Xtream {

    fun base(p: Playlist): String {
        var u = p.url.trim().trimEnd('/')
        if (!u.startsWith("http://", true) && !u.startsWith("https://", true)) u = "http://$u"
        // Users often paste the full get.php / player_api.php link
        u = u.substringBefore("/player_api.php").substringBefore("/get.php").trimEnd('/')
        return u
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    private fun api(p: Playlist, action: String): String =
        "${base(p)}/player_api.php?username=${enc(p.username)}&password=${enc(p.password)}&action=$action"

    fun epgUrl(p: Playlist): String =
        "${base(p)}/xmltv.php?username=${enc(p.username)}&password=${enc(p.password)}"

    private fun JSONObject.str(k: String): String =
        if (!has(k) || isNull(k)) "" else optString(k, "")

    private fun array(url: String, ua: String): JSONArray {
        val body = Http.getString(url, ua).trim()
        if (!body.startsWith("[")) throw IOException("Xtream: login failed or unexpected server response")
        return JSONArray(body)
    }

    fun loadChannels(p: Playlist, ua: String): List<Channel> {
        val catName = HashMap<String, String>()
        val catOrder = HashMap<String, Int>()
        val cats = array(api(p, "get_live_categories"), ua)
        for (i in 0 until cats.length()) {
            val o = cats.optJSONObject(i) ?: continue
            val id = o.str("category_id")
            catName[id] = o.str("category_name")
            catOrder[id] = i
        }

        val streams = array(api(p, "get_live_streams"), ua)
        val b = base(p)
        val ext = if (p.xtreamHls) "m3u8" else "ts"
        val user = p.username
        val pass = p.password

        class Item(val order: Int, val num: Int, val ch: Channel)
        val items = ArrayList<Item>(streams.length())
        for (i in 0 until streams.length()) {
            val o = streams.optJSONObject(i) ?: continue
            val sid = o.str("stream_id")
            if (sid.isEmpty()) continue
            val name = o.str("name")
            val catId = o.str("category_id")
            val archive = o.optInt("tv_archive", 0) == 1
            var days = o.optInt("tv_archive_duration", 0)
            if (archive && days <= 0) days = 3
            val ch = Channel(
                id = "xc$sid",
                number = 0,
                name = name,
                logo = o.str("stream_icon"),
                group = catName[catId] ?: "",
                url = "$b/live/$user/$pass/$sid.$ext",
                tvgId = o.str("epg_channel_id"),
                tvgName = name,
                catchupType = if (archive) "default" else "",
                catchupSource = if (archive) "$b/timeshift/$user/$pass/{duration_min}/{Y}-{m}-{d}:{H}-{M}/$sid.$ext" else "",
                catchupDays = if (archive) days else 0,
            )
            items += Item(catOrder[catId] ?: Int.MAX_VALUE, o.optInt("num", i), ch)
        }
        items.sortWith(compareBy<Item> { it.order }.thenBy { it.num })
        return items.mapIndexed { idx, item -> item.ch.copy(number = idx + 1) }
    }
}
