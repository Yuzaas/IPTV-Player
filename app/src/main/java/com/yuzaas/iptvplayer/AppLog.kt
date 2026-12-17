package com.yuzaas.iptvplayer

import android.content.Context
import android.os.Build
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Diagnostic log: ring buffer in memory (shown in Settings → Log),
 * mirrored to logcat and to a file that survives restarts and crashes.
 * File: Android/data/com.yuzaas.iptvplayer/files/logs/app.log
 */
object AppLog {
    private const val MAX_LINES = 600
    private const val MAX_FILE = 1_000_000L

    private val lines = ArrayDeque<String>()
    private val io = Executors.newSingleThreadExecutor()
    private val timeFmt = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.US)
    private var file: File? = null

    /** Bumped on every new line so Compose can observe the log. */
    var version by mutableIntStateOf(0)
        private set

    val path: String get() = file?.absolutePath ?: "-"

    fun init(ctx: Context) {
        val dir = ctx.getExternalFilesDir("logs") ?: File(ctx.filesDir, "logs")
        dir.mkdirs()
        val f = File(dir, "app.log")
        if (f.length() > MAX_FILE) {
            val old = File(dir, "app.old.log")
            old.delete()
            f.renameTo(old)
        }
        file = File(dir, "app.log")
        // Bring the tail of the previous session (incl. crashes) into the viewer
        runCatching {
            val prev = file!!.readLines().takeLast(MAX_LINES / 2)
            synchronized(lines) { prev.forEach { lines.addLast(it) } }
        }
        add("I", "App", "===== start v${BuildConfig.VERSION_NAME} | ${Build.MANUFACTURER} ${Build.MODEL} | Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) =====", null)
    }

    fun i(tag: String, msg: String) = add("I", tag, msg, null)
    fun w(tag: String, msg: String, t: Throwable? = null) = add("W", tag, msg, t)
    fun e(tag: String, msg: String, t: Throwable? = null) = add("E", tag, msg, t)

    private val crashMarker: File? get() = file?.let { File(it.parentFile, "crash.pending") }

    /** Synchronous write — used from the uncaught exception handler. */
    fun crash(t: Throwable) {
        val line = format("E", "CRASH", "Uncaught exception", t)
        runCatching { file?.appendText(line + "\n") }
        // remembered until the user decides whether to send a report on the next start
        runCatching { crashMarker?.writeText(line.lines().drop(1).joinToString("\n").trim()) }
        Log.e("IPTV/CRASH", line)
    }

    /** Summary of a crash from the previous run (exception + top frames), or null. */
    fun pendingCrash(): String? = runCatching { crashMarker?.takeIf { it.exists() }?.readText() }.getOrNull()

    fun clearPendingCrash() {
        runCatching { crashMarker?.delete() }
    }

    fun snapshot(): List<String> = synchronized(lines) { lines.toList() }

    fun clear() {
        synchronized(lines) { lines.clear() }
        io.execute { runCatching { file?.writeText("") } }
        version++
    }

    private fun format(level: String, tag: String, msg: String, t: Throwable?): String {
        val ts = synchronized(timeFmt) { timeFmt.format(Date()) }
        val sb = StringBuilder().append(ts).append(' ').append(level).append('/').append(tag).append(": ").append(msg)
        if (t != null) {
            sb.append("\n    ").append(t.javaClass.name).append(": ").append(mask(t.message ?: ""))
            var c = t.cause
            var depth = 0
            while (c != null && depth < 5) {
                sb.append("\n    caused by ").append(c.javaClass.name).append(": ").append(mask(c.message ?: ""))
                c = c.cause
                depth++
            }
            t.stackTrace.take(8).forEach { sb.append("\n      at ").append(it.toString()) }
        }
        return sb.toString()
    }

    private fun add(level: String, tag: String, msg: String, t: Throwable?) {
        val line = format(level, tag, mask(msg), t)
        synchronized(lines) {
            lines.addLast(line)
            while (lines.size > MAX_LINES) lines.removeFirst()
        }
        version++
        when (level) {
            "E" -> Log.e("IPTV/$tag", line)
            "W" -> Log.w("IPTV/$tag", line)
            else -> Log.i("IPTV/$tag", line)
        }
        io.execute { runCatching { file?.appendText(line + "\n") } }
    }

    private val xtreamPath = Regex("""/(live|timeshift|movie|series)/([^/]+)/([^/]+)/""")
    private val credQuery = Regex("""(?i)(username|password|user|pass|token)=([^&\s]+)""")

    /** Hides credentials so the log can be shared safely. */
    fun mask(s: String): String =
        s.replace(xtreamPath, "/$1/***/***/").replace(credQuery, "$1=***")
}
