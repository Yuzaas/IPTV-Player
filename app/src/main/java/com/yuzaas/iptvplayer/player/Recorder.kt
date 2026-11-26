package com.yuzaas.iptvplayer.player

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.data.Http
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Records a live stream to a .ts file while the app is running.
 * - progressive streams (MPEG-TS etc.): raw byte copy
 * - HLS: polls the media playlist and appends new TS segments
 * Note: this opens a second connection to the provider.
 */
class Recorder(private val ctx: Context, private val scope: CoroutineScope) {

    data class Active(val title: String, val file: File, val startedAt: Long, val stopAt: Long)

    var active by mutableStateOf<Active?>(null)
        private set
    var bytes by mutableStateOf(0L)
        private set

    private var job: Job? = null

    val dir: File
        get() = (ctx.getExternalFilesDir("recordings") ?: File(ctx.filesDir, "recordings")).also { it.mkdirs() }

    fun list(): List<File> =
        (dir.listFiles() ?: emptyArray()).filter { it.isFile && it.length() > 0 }.sortedByDescending { it.lastModified() }

    fun start(title: String, url: String, userAgent: String, stopAt: Long, onFinished: (Active, Throwable?) -> Unit) {
        if (active != null) return
        val safe = title.replace(Regex("[^\\p{L}\\p{N} ._-]+"), "_").trim().take(60).ifEmpty { "recording" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val file = File(dir, "${safe}_$stamp.ts")
        val a = Active(title, file, System.currentTimeMillis(), stopAt)
        active = a
        bytes = 0
        AppLog.i("REC", "start '${title}' until ${Date(stopAt)} -> ${file.name}")
        job = scope.launch(Dispatchers.IO) {
            var err: Throwable? = null
            try {
                FileOutputStream(file).use { out ->
                    if (url.contains(".m3u8", true)) recordHls(url, userAgent, out, stopAt) else recordRaw(url, userAgent, out, stopAt)
                }
            } catch (e: Throwable) {
                if (e !is kotlinx.coroutines.CancellationException) err = e
            }
            AppLog.i("REC", "finished ${file.name}: ${file.length() / 1024} KB" + (err?.let { " (error: ${it.message})" } ?: ""))
            if (err != null) AppLog.e("REC", "recording failed", err)
            active = null
            onFinished(a, err)
        }
    }

    fun stop() {
        job?.cancel()
    }

    private suspend fun recordRaw(url: String, ua: String, out: FileOutputStream, stopAt: Long) {
        Http.open(url, ua).use { resp ->
            val input = resp.body?.byteStream() ?: return
            val buf = ByteArray(64 * 1024)
            while (kotlinx.coroutines.currentCoroutineContext().isActive && System.currentTimeMillis() < stopAt) {
                val n = input.read(buf)
                if (n < 0) break
                out.write(buf, 0, n)
                bytes += n
            }
        }
    }

    private suspend fun recordHls(url: String, ua: String, out: FileOutputStream, stopAt: Long) {
        var playlistUrl = url
        // Master playlist -> pick the highest bandwidth variant
        val first = Http.getString(playlistUrl, ua)
        if (first.contains("#EXT-X-STREAM-INF")) {
            var best = -1L
            var bestUri: String? = null
            val lines = first.lines()
            for (i in lines.indices) {
                val l = lines[i]
                if (l.startsWith("#EXT-X-STREAM-INF")) {
                    val bw = Regex("BANDWIDTH=(\\d+)").find(l)?.groupValues?.get(1)?.toLongOrNull() ?: 0
                    val next = lines.drop(i + 1).firstOrNull { it.isNotBlank() && !it.startsWith("#") } ?: continue
                    if (bw > best) {
                        best = bw
                        bestUri = next.trim()
                    }
                }
            }
            if (bestUri != null) playlistUrl = URI(playlistUrl).resolve(bestUri).toString()
        }
        val seen = LinkedHashSet<String>()
        val buf = ByteArray(64 * 1024)
        while (kotlinx.coroutines.currentCoroutineContext().isActive && System.currentTimeMillis() < stopAt) {
            val text = Http.getString(playlistUrl, ua)
            var target = 6
            Regex("#EXT-X-TARGETDURATION:(\\d+)").find(text)?.groupValues?.get(1)?.toIntOrNull()?.let { target = it }
            val segs = text.lines().filter { it.isNotBlank() && !it.startsWith("#") }.map { URI(playlistUrl).resolve(it.trim()).toString() }
            for (seg in segs) {
                if (!seen.add(seg)) continue
                Http.open(seg, ua).use { resp ->
                    val input = resp.body?.byteStream() ?: return@use
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        bytes += n
                    }
                }
            }
            while (seen.size > 500) seen.remove(seen.first())
            if (text.contains("#EXT-X-ENDLIST")) break
            delay((target * 1000L / 2).coerceAtLeast(1000))
        }
    }
}
