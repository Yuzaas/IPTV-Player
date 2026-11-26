package com.yuzaas.iptvplayer.data

import org.json.JSONObject

enum class PlaylistType { M3U, XTREAM }

data class Playlist(
    val id: String,
    val name: String,
    val type: PlaylistType,
    val url: String,
    val username: String = "",
    val password: String = "",
    val epgUrl: String = "",
    val userAgent: String = "",
    val xtreamHls: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("type", type.name)
        .put("url", url)
        .put("username", username)
        .put("password", password)
        .put("epgUrl", epgUrl)
        .put("userAgent", userAgent)
        .put("xtreamHls", xtreamHls)

    companion object {
        fun fromJson(o: JSONObject): Playlist = Playlist(
            id = o.getString("id"),
            name = o.optString("name"),
            type = runCatching { PlaylistType.valueOf(o.optString("type")) }.getOrDefault(PlaylistType.M3U),
            url = o.optString("url"),
            username = o.optString("username"),
            password = o.optString("password"),
            epgUrl = o.optString("epgUrl"),
            userAgent = o.optString("userAgent"),
            xtreamHls = o.optBoolean("xtreamHls"),
        )
    }
}

data class Channel(
    val id: String,
    val number: Int,
    val name: String,
    val logo: String,
    val group: String,
    val url: String,
    val tvgId: String = "",
    val tvgName: String = "",
    /** default | append | shift | flussonic ; empty = no archive */
    val catchupType: String = "",
    val catchupSource: String = "",
    val catchupDays: Int = 0,
    val userAgent: String = "",
    val referrer: String = "",
) {
    val hasArchive: Boolean get() = catchupDays > 0 && catchupType.isNotEmpty()

    fun toJson(): JSONObject = JSONObject()
        .put("i", id)
        .put("n", number)
        .put("t", name)
        .put("l", logo)
        .put("g", group)
        .put("u", url)
        .put("ti", tvgId)
        .put("tn", tvgName)
        .put("ct", catchupType)
        .put("cs", catchupSource)
        .put("cd", catchupDays)
        .put("ua", userAgent)
        .put("rf", referrer)

    companion object {
        fun fromJson(o: JSONObject): Channel = Channel(
            id = o.getString("i"),
            number = o.optInt("n"),
            name = o.optString("t"),
            logo = o.optString("l"),
            group = o.optString("g"),
            url = o.optString("u"),
            tvgId = o.optString("ti"),
            tvgName = o.optString("tn"),
            catchupType = o.optString("ct"),
            catchupSource = o.optString("cs"),
            catchupDays = o.optInt("cd"),
            userAgent = o.optString("ua"),
            referrer = o.optString("rf"),
        )
    }
}

data class Programme(
    val start: Long,
    val stop: Long,
    val title: String,
    val desc: String,
) {
    fun isLive(now: Long): Boolean = now >= start && now < stop
    fun progress(now: Long): Float =
        if (stop <= start) 0f else ((now - start).toFloat() / (stop - start)).coerceIn(0f, 1f)
}

/** Stable id for a channel inside one playlist (used for favorites / last channel). */
fun channelId(url: String, name: String): String {
    val h1 = url.hashCode().toLong() and 0xffffffffL
    val h2 = name.hashCode().toLong() and 0xffffffffL
    return java.lang.Long.toHexString((h1 shl 32) or h2)
}
