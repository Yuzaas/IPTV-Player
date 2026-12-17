package com.yuzaas.iptvplayer.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.Format
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException
import com.yuzaas.iptvplayer.AppLog
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale

@OptIn(UnstableApi::class)
class PlayerController(private val ctx: Context, bufferMode: Int) {

    data class Request(
        val url: String,
        val userAgent: String,
        val referrer: String,
        val live: Boolean,
        val forceHls: Boolean,
        val startMs: Long = 0,
    )

    private val handler = Handler(Looper.getMainLooper())
    private var request: Request? = null
    private var retries = 0
    private var startedAt = 0L
    private var readyLogged = false
    private var rebuffers = 0

    var buffering by mutableStateOf(false)
        private set
    /** Why playback failed, so the user gets a real explanation instead of a code. */
    enum class ErrorKind { ACCOUNT, NOT_FOUND, SERVER, NETWORK, UNSUPPORTED, OTHER }

    var errorKind by mutableStateOf<ErrorKind?>(null)
        private set
    var errorHttp by mutableStateOf(0)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set
    /** True after a non-live item played to its end. */
    var ended by mutableStateOf(false)
        private set

    private val retryRunnable = Runnable { retryRequest()?.let { start(it) } }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            buffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                retries = 0
                error = null
                if (!readyLogged) {
                    readyLogged = true
                    AppLog.i(
                        TAG,
                        "ready in ${SystemClock.elapsedRealtime() - startedAt} ms | video ${fmt(player.videoFormat)} | audio ${fmt(player.audioFormat)}",
                    )
                }
            }
            if (playbackState == Player.STATE_BUFFERING && readyLogged) {
                rebuffers++
                AppLog.w(TAG, "rebuffering #$rebuffers")
            }
            if (playbackState == Player.STATE_ENDED && request?.live == false) ended = true
            if (playbackState == Player.STATE_ENDED) {
                AppLog.w(TAG, "stream ended (live=${request?.live})")
                if (request?.live == true) scheduleRetry()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            this@PlayerController.isPlaying = isPlaying
        }

        override fun onPlayerError(e: PlaybackException) {
            handleError(e)
        }
    }

    var player by mutableStateOf(build(bufferMode))
        private set

    private fun build(mode: Int): ExoPlayer {
        val b = when (mode) {
            0 -> intArrayOf(4000, 15000, 1000, 2000)
            2 -> intArrayOf(30000, 60000, 3000, 6000)
            else -> intArrayOf(15000, 40000, 2000, 4000)
        }
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(b[0], b[1], b[2], b[3])
            .build()
        val renderers = DefaultRenderersFactory(ctx).setEnableDecoderFallback(true)
        val attrs = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val p = ExoPlayer.Builder(ctx)
            .setRenderersFactory(renderers)
            .setLoadControl(loadControl)
            .setAudioAttributes(attrs, true)
            .build()
        p.addListener(listener)
        return p
    }

    val hasRequest: Boolean get() = request != null

    fun play(url: String, userAgent: String, referrer: String, live: Boolean = true, startMs: Long = 0) {
        retries = 0
        start(Request(url, userAgent, referrer, live, forceHls = url.contains(".m3u8", true), startMs = startMs))
    }

    private fun start(r: Request) {
        handler.removeCallbacks(retryRunnable)
        request = r
        error = null
        errorKind = null
        errorHttp = 0
        ended = false
        startedAt = SystemClock.elapsedRealtime()
        readyLogged = false
        rebuffers = 0
        AppLog.i(TAG, "play ${if (r.live) "live" else "archive"} hls=${r.forceHls} ua=${r.userAgent.take(40)} ${r.url}")
        val headers = HashMap<String, String>()
        if (r.referrer.isNotBlank()) headers["Referer"] = r.referrer
        val dataSource = DefaultHttpDataSource.Factory()
            .setUserAgent(r.userAgent)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15000)
            .setReadTimeoutMs(20000)
            .setDefaultRequestProperties(headers)
        val builder = MediaItem.Builder().setUri(r.url)
        if (r.forceHls) builder.setMimeType(MimeTypes.APPLICATION_M3U8)
        // DefaultDataSource adds file:// (recordings), content:// etc. on top of HTTP
        val source = DefaultMediaSourceFactory(androidx.media3.datasource.DefaultDataSource.Factory(ctx, dataSource))
            .createMediaSource(builder.build())
        val p = player
        if (r.startMs > 0) p.setMediaSource(source, r.startMs) else p.setMediaSource(source)
        p.prepare()
        p.playWhenReady = true
    }

    private fun handleError(e: PlaybackException) {
        val r = request ?: return
        AppLog.e(TAG, "error ${e.errorCodeName} (retry ${retries}/$MAX_RETRIES) ${r.url}", e)
        if (e.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW) {
            player.seekToDefaultPosition()
            player.prepare()
            return
        }
        var t: Throwable? = e
        var unrecognized = false
        while (t != null) {
            if (t is UnrecognizedInputFormatException) unrecognized = true
            t = t.cause
        }
        if (unrecognized && !r.forceHls) {
            // Stream without .m3u8 extension that is actually HLS
            AppLog.w(TAG, "unrecognized container, retrying as HLS")
            start(r.copy(forceHls = true))
            return
        }
        val (kind, http) = classify(e)
        // Retrying cannot fix a refused account, a removed channel or an unsupported codec
        val permanent = kind == ErrorKind.ACCOUNT || kind == ErrorKind.NOT_FOUND || kind == ErrorKind.UNSUPPORTED
        if (!permanent && retries < MAX_RETRIES) {
            scheduleRetry()
        } else {
            buffering = false
            errorKind = kind
            errorHttp = http
            error = e.errorCodeName
            AppLog.e(TAG, "giving up: $kind" + (if (http > 0) " (HTTP $http)" else "") + if (permanent) "" else " after $MAX_RETRIES retries")
        }
    }

    private fun classify(e: PlaybackException): Pair<ErrorKind, Int> {
        var http = 0
        var t: Throwable? = e
        while (t != null) {
            if (t is androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException) http = t.responseCode
            if (t is java.net.UnknownHostException) return ErrorKind.NETWORK to 0
            t = t.cause
        }
        val unsupported = setOf(
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
        )
        val kind = when {
            http == 401 || http == 403 || http == 429 || http == 458 -> ErrorKind.ACCOUNT
            http == 404 || http == 410 -> ErrorKind.NOT_FOUND
            http >= 500 -> ErrorKind.SERVER
            e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                e.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> ErrorKind.SERVER
            e.errorCode in unsupported -> ErrorKind.UNSUPPORTED
            else -> ErrorKind.OTHER
        }
        return kind to http
    }

    private fun scheduleRetry() {
        retries++
        buffering = true
        handler.removeCallbacks(retryRunnable)
        handler.postDelayed(retryRunnable, 1500L * retries)
    }

    /** Suspends until the stream plays (or fails / times out). */
    suspend fun awaitStarted(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs) {
            while (!isPlaying && error == null) delay(250)
        }
    }

    private fun fmt(f: Format?): String {
        if (f == null) return "-"
        val sb = StringBuilder(f.sampleMimeType ?: "?")
        if (f.codecs != null) sb.append(" (").append(f.codecs).append(')')
        if (f.width > 0) sb.append(' ').append(f.width).append('x').append(f.height)
        if (f.frameRate > 0) sb.append(" @").append(f.frameRate.toInt()).append("fps")
        if (f.channelCount > 0) sb.append(' ').append(f.channelCount).append("ch")
        return sb.toString()
    }

    class TrackOption(val label: String, val group: TrackGroup?, val index: Int, val selected: Boolean)

    /** Audio (C.TRACK_TYPE_AUDIO) or subtitle (C.TRACK_TYPE_TEXT) tracks of the current stream. */
    fun tracks(type: Int): List<TrackOption> {
        val out = ArrayList<TrackOption>()
        for (g in player.currentTracks.groups) {
            if (g.type != type) continue
            for (i in 0 until g.length) {
                if (!g.isTrackSupported(i)) continue
                out += TrackOption(trackLabel(g.getTrackFormat(i), out.size + 1), g.mediaTrackGroup, i, g.isTrackSelected(i))
            }
        }
        return out
    }

    fun textDisabled(): Boolean = player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

    fun selectTrack(type: Int, opt: TrackOption?) {
        val b = player.trackSelectionParameters.buildUpon()
        if (opt?.group == null) {
            b.setTrackTypeDisabled(type, true)
            AppLog.i(TAG, "track type $type disabled")
        } else {
            b.setTrackTypeDisabled(type, false)
            b.setOverrideForType(TrackSelectionOverride(opt.group, opt.index))
            AppLog.i(TAG, "track selected: ${opt.label}")
        }
        player.trackSelectionParameters = b.build()
    }

    private fun trackLabel(f: Format, n: Int): String {
        val parts = ArrayList<String>()
        val lang = f.language
        if (!f.label.isNullOrBlank()) parts += f.label!!
        if (!lang.isNullOrBlank() && lang != "und") {
            val name = Locale(lang).getDisplayLanguage(Locale.getDefault())
            if (name.isNotBlank() && parts.none { it.equals(name, true) }) parts += name
        }
        if (f.channelCount > 0) parts += when (f.channelCount) {
            1 -> "mono"
            2 -> "stereo"
            6 -> "5.1"
            8 -> "7.1"
            else -> "${f.channelCount}ch"
        }
        f.sampleMimeType?.substringAfter('/')?.let { if (it.isNotBlank()) parts += it }
        return if (parts.isEmpty()) "#$n" else "#$n  " + parts.joinToString(" · ")
    }

    fun setPaused(paused: Boolean) {
        player.playWhenReady = !paused
    }

    fun togglePause() {
        player.playWhenReady = !player.playWhenReady
    }

    fun seekBy(ms: Long) {
        val p = player
        if (p.isCurrentMediaItemSeekable) p.seekTo((p.currentPosition + ms).coerceAtLeast(0))
    }

    fun position(): Long = player.currentPosition

    /** Duration in ms, 0 when unknown (live streams). */
    fun duration(): Long = player.duration.let { if (it == C.TIME_UNSET || it < 0) 0L else it }

    val paused: Boolean get() = !player.playWhenReady

    /** On retry, continue VOD from where it broke instead of the original start. */
    private fun retryRequest(): Request? {
        val r = request ?: return null
        if (r.live) return r
        val pos = player.currentPosition
        return if (pos > 0) r.copy(startMs = pos) else r
    }

    fun stop() {
        handler.removeCallbacks(retryRunnable)
        player.stop()
    }

    fun resume() {
        request?.let {
            retries = 0
            start(it)
        }
    }

    fun rebuild(mode: Int) {
        val old = player
        old.removeListener(listener)
        old.release()
        player = build(mode)
        resume()
    }

    fun release() {
        handler.removeCallbacks(retryRunnable)
        player.removeListener(listener)
        player.release()
    }

    companion object {
        private const val MAX_RETRIES = 6
        private const val TAG = "Player"
    }
}
