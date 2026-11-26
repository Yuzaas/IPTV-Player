package com.yuzaas.iptvplayer.data

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Builds archive (catch-up) URLs. Supported types:
 *  - default : catchup-source template (absolute or appended), incl. Xtream timeshift
 *  - append  : url + template
 *  - shift   : url ?utc=START&lutc=NOW
 *  - flussonic / fs : Flussonic-style paths
 * Placeholders: {utc} {start} {utcend} {end} {lutc} {now} {timestamp} {duration} {duration:60}
 * {duration_min} {offset} {Y} {m} {d} {H} {M} {S} {utc:Y-m-d:H-M} — with or without a leading $.
 */
object Catchup {
    private val ph = Regex("""\$?\{([A-Za-z_]+)(?::([^}]*))?\}""")

    fun url(ch: Channel, startMs: Long, stopMs: Long, nowMs: Long): String? {
        if (!ch.hasArchive) return null
        val s = startMs / 1000
        val e = stopMs / 1000
        val n = nowMs / 1000
        val src = ch.catchupSource
        return when (ch.catchupType) {
            "append" -> ch.url + fill(src, s, e, n)
            "shift", "timeshift" -> shift(ch.url, s, n)
            "flussonic", "flussonic-hls", "flussonic-ts", "fs" -> flussonic(ch.url, s, e - s)
            else -> {
                if (src.isBlank()) {
                    shift(ch.url, s, n)
                } else {
                    val f = fill(src, s, e, n)
                    if (f.startsWith("http", true) || f.startsWith("rtmp", true)) f else ch.url + f
                }
            }
        }
    }

    private fun shift(url: String, s: Long, n: Long): String =
        url + (if (url.contains('?')) "&" else "?") + "utc=$s&lutc=$n"

    private fun flussonic(url: String, start: Long, dur: Long): String {
        val query = url.substringAfter('?', "")
        val base = url.substringBefore('?')
        val r = when {
            base.endsWith("/mpegts") -> base.removeSuffix("mpegts") + "timeshift_abs-$start.ts"
            base.endsWith(".m3u8") -> {
                val slash = base.lastIndexOf('/')
                val file = base.substring(slash + 1).removeSuffix(".m3u8")
                base.substring(0, slash + 1) + "$file-$start-$dur.m3u8"
            }
            else -> base.trimEnd('/') + "/timeshift_abs-$start.ts"
        }
        return if (query.isNotEmpty()) "$r?$query" else r
    }

    fun fill(t: String, s: Long, e: Long, n: Long): String = ph.replace(t) { m ->
        val key = m.groupValues[1]
        val fmt = m.groupValues[2]
        val dur = e - s
        when (key) {
            "Y" -> format(s, "yyyy", false)
            "m" -> format(s, "MM", false)
            "d" -> format(s, "dd", false)
            "H" -> format(s, "HH", false)
            "M" -> format(s, "mm", false)
            "S" -> format(s, "ss", false)
            else -> when (key.lowercase()) {
                "utc" -> if (fmt.isEmpty()) "$s" else format(s, pattern(fmt), true)
                "start" -> if (fmt.isEmpty()) "$s" else format(s, pattern(fmt), false)
                "utcend" -> if (fmt.isEmpty()) "$e" else format(e, pattern(fmt), true)
                "end" -> if (fmt.isEmpty()) "$e" else format(e, pattern(fmt), false)
                "lutc", "now", "timestamp" -> if (fmt.isEmpty()) "$n" else format(n, pattern(fmt), true)
                "duration" -> (dur / divisor(fmt)).toString()
                "duration_min" -> (dur / 60).toString()
                "offset" -> ((n - s) / divisor(fmt)).toString()
                else -> m.value
            }
        }
    }

    private fun divisor(fmt: String): Long = fmt.toLongOrNull()?.takeIf { it > 0 } ?: 1L

    /** "Y-m-d:H-M" -> "yyyy-MM-dd:HH-mm" (other letters quoted). */
    private fun pattern(fmt: String): String {
        val sb = StringBuilder()
        for (c in fmt) {
            when (c) {
                'Y' -> sb.append("yyyy")
                'm' -> sb.append("MM")
                'd' -> sb.append("dd")
                'H' -> sb.append("HH")
                'M' -> sb.append("mm")
                'S' -> sb.append("ss")
                else -> if (c.isLetter()) sb.append('\'').append(c).append('\'') else sb.append(c)
            }
        }
        return sb.toString()
    }

    private fun format(sec: Long, pattern: String, utc: Boolean): String {
        val f = SimpleDateFormat(pattern, Locale.US)
        f.timeZone = if (utc) TimeZone.getTimeZone("UTC") else TimeZone.getDefault()
        return f.format(Date(sec * 1000))
    }
}
