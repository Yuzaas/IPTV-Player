package com.yuzaas.iptvplayer.data

import android.content.Context
import org.json.JSONArray

class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("iptv_prefs", Context.MODE_PRIVATE)

    fun playlists(): List<Playlist> = try {
        val a = JSONArray(sp.getString("playlists", "[]") ?: "[]")
        (0 until a.length()).map { Playlist.fromJson(a.getJSONObject(it)) }
    } catch (e: Exception) {
        emptyList()
    }

    fun savePlaylists(list: List<Playlist>) {
        val a = JSONArray()
        list.forEach { a.put(it.toJson()) }
        sp.edit().putString("playlists", a.toString()).apply()
    }

    private fun str(k: String, d: String = ""): String = sp.getString(k, d) ?: d
    private fun putStr(k: String, v: String) = sp.edit().putString(k, v).apply()
    private fun int(k: String, d: Int): Int = sp.getInt(k, d)
    private fun putInt(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    private fun bool(k: String, d: Boolean): Boolean = sp.getBoolean(k, d)
    private fun putBool(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()

    var activeId: String
        get() = str("active")
        set(v) = putStr("active", v)

    /** "" = system, "en", "bg" */
    var language: String
        get() = str("language", "bg")
        set(v) = putStr("language", v)

    var accent: Int
        get() = int("accent", 0)
        set(v) = putInt("accent", v)

    /** 0 fit, 1 zoom, 2 stretch */
    var resize: Int
        get() = int("resize", 0)
        set(v) = putInt("resize", v)

    /** 0 small, 1 normal, 2 large */
    var buffer: Int
        get() = int("buffer", 1)
        set(v) = putInt("buffer", v)

    var invertZap: Boolean
        get() = bool("invertZap", false)
        set(v) = putBool("invertZap", v)

    var autoplay: Boolean
        get() = bool("autoplay", true)
        set(v) = putBool("autoplay", v)

    var epgShift: Int
        get() = int("epgShift", 0)
        set(v) = putInt("epgShift", v)

    var autoUpdate: Boolean
        get() = bool("autoUpdate", true)
        set(v) = putBool("autoUpdate", v)

    /** versionCode the user chose to skip ("Skip this version"). */
    var skippedUpdate: Int
        get() = int("skippedUpdate", 0)
        set(v) = putInt("skippedUpdate", v)

    /** Language picked on the very first start. */
    var languageChosen: Boolean
        get() = bool("languageChosen", false)
        set(v) = putBool("languageChosen", v)

    /** Version of the terms the user accepted (0 = never). */
    var termsVersion: Int
        get() = int("termsVersion", 0)
        set(v) = putInt("termsVersion", v)

    var pin: String
        get() = str("pin")
        set(v) = putStr("pin", v)

    private fun list(k: String): List<String> = str(k).split('\n').filter { it.isNotEmpty() }
    private fun putList(k: String, l: List<String>) = putStr(k, l.joinToString("\n"))

    fun favorites(pid: String) = list("fav_$pid")
    fun saveFavorites(pid: String, l: List<String>) = putList("fav_$pid", l)

    fun recent(pid: String) = list("recent_$pid")
    fun saveRecent(pid: String, l: List<String>) = putList("recent_$pid", l)

    fun locked(pid: String): Set<String> = list("lock_$pid").toSet()
    fun saveLocked(pid: String, s: Set<String>) = putList("lock_$pid", s.toList())

    fun lastChannel(pid: String) = str("last_$pid")
    fun saveLastChannel(pid: String, id: String) = putStr("last_$pid", id)

    /** Full last channel, so it can start before the playlist cache is even read. */
    fun lastChannelFull(pid: String): Channel? = str("lastfull_$pid").takeIf { it.isNotEmpty() }?.let {
        runCatching { Channel.fromJson(org.json.JSONObject(it)) }.getOrNull()
    }
    fun saveLastChannelFull(pid: String, ch: Channel) = putStr("lastfull_$pid", ch.toJson().toString())

    fun lastGroup(pid: String) = str("lastgrp_$pid")
    fun saveLastGroup(pid: String, g: String) = putStr("lastgrp_$pid", g)

    fun autoEpg(pid: String) = str("autoepg_$pid")
    fun saveAutoEpg(pid: String, url: String) = putStr("autoepg_$pid", url)

    fun stamp(k: String): Long = sp.getLong("ts_$k", 0L)
    fun saveStamp(k: String, v: Long) = sp.edit().putLong("ts_$k", v).apply()

    fun keymap(): Map<Int, String> = str("keymap").split(';').mapNotNull {
        val code = it.substringBefore('=').toIntOrNull() ?: return@mapNotNull null
        val action = it.substringAfter('=', "")
        if (action.isEmpty()) null else code to action
    }.toMap()

    fun saveKeymap(m: Map<Int, String>) = putStr("keymap", m.entries.joinToString(";") { "${it.key}=${it.value}" })

    fun removePlaylistData(pid: String) {
        val e = sp.edit()
        for (k in listOf("fav_", "recent_", "lock_", "last_", "lastfull_", "lastgrp_", "autoepg_")) e.remove(k + pid)
        e.remove("ts_pl_$pid").remove("ts_epg_$pid")
        e.apply()
    }
}
