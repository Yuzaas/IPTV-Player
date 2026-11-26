package com.yuzaas.iptvplayer.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.InputStream

/** Streaming XMLTV parser — keeps memory flat even for 100+ MB guides. */
object Xmltv {

    fun parse(
        input: InputStream,
        onChannel: (id: String, name: String) -> Unit,
        onProgramme: (channel: String, start: Long, stop: Long, title: String, desc: String) -> Unit,
    ) {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(input, null)

        var chId: String? = null
        var pCh: String? = null
        var pStart = 0L
        var pStop = 0L
        var title = ""
        var desc = ""

        var ev = parser.eventType
        while (ev != XmlPullParser.END_DOCUMENT) {
            if (ev == XmlPullParser.START_TAG) {
                val tag = parser.name
                if (tag == "channel") {
                    chId = parser.getAttributeValue(null, "id")
                } else if (tag == "display-name") {
                    val id = chId
                    if (id != null && pCh == null) {
                        val n = text(parser)
                        if (n.isNotBlank()) onChannel(id, n)
                    }
                } else if (tag == "programme") {
                    pCh = parser.getAttributeValue(null, "channel")
                    pStart = parseTime(parser.getAttributeValue(null, "start"))
                    pStop = parseTime(parser.getAttributeValue(null, "stop"))
                    title = ""
                    desc = ""
                } else if (tag == "title") {
                    if (pCh != null && title.isEmpty()) title = text(parser)
                } else if (tag == "desc") {
                    if (pCh != null && desc.isEmpty()) desc = text(parser)
                }
            } else if (ev == XmlPullParser.END_TAG) {
                val tag = parser.name
                if (tag == "channel") {
                    chId = null
                } else if (tag == "programme") {
                    val c = pCh
                    if (c != null && pStart > 0 && pStop > pStart) onProgramme(c, pStart, pStop, title, desc)
                    pCh = null
                }
            }
            ev = parser.next()
        }
    }

    private fun text(p: XmlPullParser): String = try {
        p.nextText().trim()
    } catch (e: Exception) {
        ""
    }

    /** "20241126120000 +0200" -> epoch ms (UTC if no offset). */
    fun parseTime(s: String?): Long {
        if (s == null) return 0
        val t = s.trim()
        var n = 0
        while (n < t.length && t[n].isDigit()) n++
        if (n < 12) return 0
        return try {
            val y = t.substring(0, 4).toInt()
            val mo = t.substring(4, 6).toInt()
            val d = t.substring(6, 8).toInt()
            val h = t.substring(8, 10).toInt()
            val mi = t.substring(10, 12).toInt()
            val sec = if (n >= 14) t.substring(12, 14).toInt() else 0
            var epoch = daysFromCivil(y, mo, d) * 86400L + h * 3600L + mi * 60L + sec
            val rest = t.substring(n).trim()
            if (rest.length >= 5 && (rest[0] == '+' || rest[0] == '-')) {
                val sign = if (rest[0] == '-') -1 else 1
                val oh = rest.substring(1, 3).toInt()
                val om = rest.substring(3, 5).toInt()
                epoch -= sign * (oh * 3600L + om * 60L)
            }
            epoch * 1000L
        } catch (e: Exception) {
            0
        }
    }

    /** Howard Hinnant's days_from_civil. */
    private fun daysFromCivil(y0: Int, m: Int, d: Int): Long {
        val y = if (m <= 2) y0 - 1 else y0
        val era = (if (y >= 0) y else y - 399) / 400
        val yoe = y - era * 400
        val mp = if (m > 2) m - 3 else m + 9
        val doy = (153 * mp + 2) / 5 + d - 1
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
        return era * 146097L + doe - 719468L
    }
}
