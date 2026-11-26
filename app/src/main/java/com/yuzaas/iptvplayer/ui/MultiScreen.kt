package com.yuzaas.iptvplayer.ui

import android.content.Context
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.Channel
import com.yuzaas.iptvplayer.data.Http

/**
 * 2×2 multi-screen. Each tile has its own player; only the focused tile has sound.
 * The main player is stopped meanwhile (decoders and provider connections are limited).
 */
@Composable
fun MultiScreen(vm: AppViewModel, onClose: () -> Unit) {
    val tiles = remember { mutableStateListOf<Channel?>(vm.current, null, null, null) }
    var focused by remember { mutableIntStateOf(0) }
    var picking by remember { mutableIntStateOf(-1) }
    var menuFor by remember { mutableIntStateOf(-1) }
    val frs = remember { List(4) { FocusRequester() } }

    DisposableEffect(Unit) {
        vm.ctl.stop()
        AppLog.i("Multi", "multi-screen opened")
        onDispose { AppLog.i("Multi", "multi-screen closed") }
    }
    fun exit(playIndex: Int?) {
        val ch = playIndex?.let { tiles[it] } ?: vm.current
        onClose()
        if (ch != null) vm.play(ch) else vm.ctl.resume()
    }
    BackHandler(enabled = picking < 0 && menuFor < 0) { exit(null) }
    LaunchedEffect(picking, menuFor) { if (picking < 0 && menuFor < 0) frs[focused].focusSoon() }

    Column(Modifier.fillMaxSize().background(Color.Black)) {
        for (r in 0 until 2) {
            Row(Modifier.weight(1f).fillMaxWidth()) {
                for (c in 0 until 2) {
                    val i = r * 2 + c
                    Box(Modifier.weight(1f).fillMaxHeight().padding(2.dp)) {
                        TvRow(
                            modifier = Modifier
                                .fillMaxSize()
                                .border(3.dp, if (focused == i) LocalAccent.current else Color.Transparent, RoundedCornerShape(4.dp)),
                            focusRequester = frs[i],
                            shape = RoundedCornerShape(4.dp),
                            idleColor = Color(0xFF0E1117),
                            onFocus = { focused = i },
                            onClick = { if (tiles[i] == null) picking = i else menuFor = i },
                            onLongClick = { picking = i },
                        ) { _ ->
                            val ch = tiles[i]
                            if (ch == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text("+  " + stringResource(R.string.multi_add), color = Palette.sub, fontSize = 18.sp)
                                }
                            } else {
                                Box(Modifier.fillMaxSize()) {
                                    TilePlayer(vm, ch, muted = focused != i)
                                    Text(
                                        "${ch.number}  ${ch.name}",
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier
                                            .padding(8.dp)
                                            .background(Color(0xB3000000), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (picking >= 0) {
        ChannelPicker(vm, onPick = { ch ->
            tiles[picking] = ch
            focused = picking
            picking = -1
        }, onDismiss = { picking = -1 })
    }
    if (menuFor >= 0) {
        val idx = menuFor
        ContextMenu(
            title = tiles[idx]?.name ?: "",
            actions = listOf(
                MenuAction(stringResource(R.string.multi_fullscreen)) { exit(idx) },
                MenuAction(stringResource(R.string.multi_change)) { picking = idx },
                MenuAction(stringResource(R.string.multi_remove)) { tiles[idx] = null },
            ),
            onDismiss = { menuFor = -1 },
        )
    }
}

@OptIn(UnstableApi::class)
private fun tilePlayer(ctx: Context, ch: Channel, ua: String): ExoPlayer {
    val ds = DefaultHttpDataSource.Factory().setUserAgent(ch.userAgent.ifBlank { ua }).setAllowCrossProtocolRedirects(true)
    if (ch.referrer.isNotBlank()) ds.setDefaultRequestProperties(mapOf("Referer" to ch.referrer))
    val item = MediaItem.Builder().setUri(ch.url).apply {
        if (ch.url.contains(".m3u8", true)) setMimeType(MimeTypes.APPLICATION_M3U8)
    }.build()
    val p = ExoPlayer.Builder(ctx)
        .setRenderersFactory(DefaultRenderersFactory(ctx).setEnableDecoderFallback(true))
        .build()
    p.setMediaSource(DefaultMediaSourceFactory(ds).createMediaSource(item))
    p.addListener(object : Player.Listener {
        override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
            AppLog.e("Multi", "tile '${ch.name}' error ${error.errorCodeName}", error)
        }
    })
    p.prepare()
    p.playWhenReady = true
    return p
}

@OptIn(UnstableApi::class)
@Composable
private fun TilePlayer(vm: AppViewModel, ch: Channel, muted: Boolean) {
    val ctx = LocalContext.current
    val ua = vm.active?.userAgent?.ifBlank { null } ?: Http.DEFAULT_UA
    val player = remember(ch.id) { tilePlayer(ctx, ch, ua) }
    DisposableEffect(player) { onDispose { player.release() } }
    LaunchedEffect(muted, player) { player.volume = if (muted) 0f else 1f }
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { c ->
            PlayerView(c).apply {
                useController = false
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShutterBackgroundColor(android.graphics.Color.BLACK)
            }
        },
        update = { it.player = player },
        onRelease = { it.player = null },
    )
}

@Composable
private fun ChannelPicker(vm: AppViewModel, onPick: (Channel) -> Unit, onDismiss: () -> Unit) {
    val list = remember(vm.channels) { vm.channelsIn(vm.currentGroup).ifEmpty { vm.channels } }
    val fr = remember { FocusRequester() }
    val st = rememberLazyListState()
    val start = list.indexOfFirst { it.id == vm.current?.id }.coerceAtLeast(0)
    BackHandler { onDismiss() }
    LaunchedEffect(Unit) {
        st.scrollToItem((start - 4).coerceAtLeast(0))
        fr.focusSoon()
    }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
        Column(Modifier.width(460.dp).fillMaxHeight().padding(vertical = 30.dp).background(Palette.panel2, RoundedCornerShape(12.dp)).padding(12.dp)) {
            Text(stringResource(R.string.multi_add), color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(8.dp))
            LazyColumn(state = st, contentPadding = PaddingValues(bottom = 12.dp)) {
                itemsIndexed(list, key = { _, c -> c.id }) { i, ch ->
                    TvRow(
                        modifier = Modifier.fillMaxWidth().height(50.dp).padding(vertical = 2.dp),
                        focusRequester = if (i == start) fr else null,
                        onClick = { onPick(ch) },
                    ) { f ->
                        Text("${ch.number}", color = if (f) Color.White else Palette.sub, fontSize = 14.sp, modifier = Modifier.width(48.dp).padding(start = 10.dp))
                        Logo(ch.logo, ch.name, Modifier.size(width = 50.dp, height = 34.dp))
                        Text(ch.name, color = Color.White, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp))
                    }
                }
            }
        }
    }
}
