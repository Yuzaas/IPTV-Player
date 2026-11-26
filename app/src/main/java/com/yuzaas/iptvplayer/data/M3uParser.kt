package com.yuzaas.iptvplayer.data

import java.io.BufferedReader

class M3uResult(val channels: List<Channel>, val epgUrl: String)

object M3uParser {
    private val attrRegex = Regex("""([A-Za-z0-9_-]+)="([^"]*)"""")

    private fun attrs(line: String): Map<String, String> {
        val m = HashMap<String, String>()
        for (r in attrRegex.findAll(line)) m[r.groupValues[1].lowercase()] = r.groupValues[2]
        return m
    }

    /** Channel title is everything after the first comma that follows the last attribute. */
    private fun titleOf(line: String): String {
        val lastQuote = line.lastIndexOf('"')
        val comma = line.indexOf(',', if (lastQuote >= 0) lastQuote else 0)
        return if (comma >= 0) line.substring(comma + 1).trim() else ""
    }

    fun parse(reader: BufferedReader): M3uResult {
        val out = ArrayList<Channel>()
        val usedIds = HashSet<String>()
        var header: Map<String, String> = emptyMap()
        var epg = ""
        var info: String? = null
        var extGroup = ""
        var ua = ""
        var ref = ""
        var seq = 0

        while (true) {
            val raw = reader.readLine() ?: break
            val line = raw.trim().removePrefix("﻿")
            if (line.isEmpty()) continue

            if (line.startsWith("#EXTM3U")) {
                header = attrs(line)
                epg = header["url-tvg"] ?: header["x-tvg-url"] ?: header["tvg-url"] ?: ""
                continue
            }
            if (line.startsWith("#EXTINF")) {
                info = line
                extGroup = ""
                ua = ""
                ref = ""
                continue
            }
            if (line.startsWith("#EXTGRP:")) {
                extGroup = line.substringAfter(':').trim()
                continue
            }
            if (line.startsWith("#EXTVLCOPT:")) {
                val opt = line.substringAfter(':').trim()
                if (opt.startsWith("http-user-agent=", true)) {
                    ua = opt.substringAfter('=').trim()
                } else if (opt.startsWith("http-referrer=", true) || opt.startsWith("http-referer=", true)) {
                    ref = opt.substringAfter('=').trim()
                }
                continue
            }
            if (line.startsWith("#")) continue

            // URL line
            val inf = info
            val a = if (inf != null) attrs(inf) else emptyMap()
            seq++
            var name = if (inf != null) titleOf(inf) else ""
            if (name.isEmpty()) name = a["tvg-name"] ?: "Channel $seq"

            var url = line
            var lineUa = ua
            var lineRef = ref
            val pipe = url.indexOf('|')
            if (pipe > 0) {
                val opts = url.substring(pipe + 1)
                url = url.substring(0, pipe)
                for (kv in opts.split('&')) {
                    val k = kv.substringBefore('=').trim()
                    val v = kv.substringAfter('=', "").trim()
                    if (k.equals("User-Agent", true)) lineUa = v
                    if (k.equals("Referer", true) || k.equals("Referrer", true)) lineRef = v
                }
            }

            val group = a["group-title"]?.takeIf { it.isNotBlank() } ?: extGroup
            var ctype = (a["catchup"] ?: a["catchup-type"] ?: header["catchup"] ?: header["catchup-type"] ?: "")
                .trim().lowercase()
            val csrc = a["catchup-source"] ?: header["catchup-source"] ?: ""
            var days = (a["catchup-days"] ?: a["tvg-rec"] ?: a["timeshift"]
                ?: header["catchup-days"] ?: header["tvg-rec"])?.trim()?.toIntOrNull() ?: 0
            if (ctype == "disabled" || ctype == "none") {
                ctype = ""
                days = 0
            }
            if (ctype.isNotEmpty() && days <= 0) days = 7
            if (ctype.isEmpty() && days > 0) ctype = "shift"

            var id = channelId(url, name)
            while (!usedIds.add(id)) id += "x"

            out += Channel(
                id = id,
                number = seq,
                name = name,
                logo = a["tvg-logo"] ?: a["logo"] ?: "",
                group = group,
                url = url,
                tvgId = a["tvg-id"] ?: "",
                tvgName = a["tvg-name"] ?: "",
                catchupType = ctype,
                catchupSource = csrc,
                catchupDays = days,
                userAgent = a["user-agent"] ?: lineUa,
                referrer = a["referrer"] ?: lineRef,
            )
            info = null
        }
        return M3uResult(out, epg.split(',').firstOrNull()?.trim() ?: "")
    }
}
