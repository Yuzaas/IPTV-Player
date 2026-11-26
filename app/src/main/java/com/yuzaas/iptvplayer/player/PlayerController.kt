package com.yuzaas.iptvplayer.player

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.UnrecognizedInputFormatException

@OptIn(UnstableApi::class)
class PlayerController(private val ctx: Context, bufferMode: Int) {

    data class Request(
        val url: String,
        val userAgent: String,
        val referrer: String,
        val live: Boolean,
        val forceHls: Boolean,
    )

    private val handler = Handler(Looper.getMainLooper())
    private var request: Request? = null
    private var retries = 0

    var buffering by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var isPlaying by mutableStateOf(false)
        private set

    private val retryRunnable = Runnable { request?.let { start(it) } }

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            buffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                retries = 0
                error = null
            }
            if (playbackState == Player.STATE_ENDED && request?.live == true) scheduleRetry()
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

    fun play(url: String, userAgent: String, referrer: String, live: Boolean = true) {
        retries = 0
        start(Request(url, userAgent, referrer, live, forceHls = url.contains(".m3u8", true)))
    }

    private fun start(r: Request) {
        handler.removeCallbacks(retryRunnable)
        request = r
        error = null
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
        val source = DefaultMediaSourceFactory(dataSource).createMediaSource(builder.build())
        val p = player
        p.setMediaSource(source)
        p.prepare()
        p.playWhenReady = true
    }

    private fun handleError(e: PlaybackException) {
        val r = request ?: return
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
            start(r.copy(forceHls = true))
            return
        }
        if (retries < MAX_RETRIES) {
            scheduleRetry()
        } else {
            buffering = false
            error = e.errorCodeName
        }
    }

    private fun scheduleRetry() {
        retries++
        buffering = true
        handler.removeCallbacks(retryRunnable)
        handler.postDelayed(retryRunnable, 1500L * retries)
    }

    fun togglePause() {
        player.playWhenReady = !player.playWhenReady
    }

    fun seekBy(ms: Long) {
        val p = player
        if (p.isCurrentMediaItemSeekable) p.seekTo((p.currentPosition + ms).coerceAtLeast(0))
    }

    fun position(): Long = player.currentPosition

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
    }
}
