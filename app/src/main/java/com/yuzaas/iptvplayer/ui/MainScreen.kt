package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.Channel
import com.yuzaas.iptvplayer.data.Programme
import kotlinx.coroutines.delay

enum class Panel { NONE, CHANNELS, GROUPS, GUIDE, MENU, PLAYLISTS, SETTINGS, SEARCH }

@Composable
fun MainScreen(vm: AppViewModel, onExit: () -> Unit, onLanguageChanged: () -> Unit) {
    var panel by remember { mutableStateOf(if (vm.playlists.isEmpty()) Panel.PLAYLISTS else Panel.NONE) }
    var infoTrigger by remember { mutableIntStateOf(0) }
    var infoVisible by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    val rootFr = remember { FocusRequester() }
    val current = vm.current
    val archive = vm.archive

    LaunchedEffect(current?.id, archive) {
        if (current != null) infoTrigger++
    }
    LaunchedEffect(infoTrigger) {
        if (infoTrigger > 0) {
            infoVisible = true
            delay(5000)
            infoVisible = false
        }
    }
    LaunchedEffect(digits) {
        if (digits.isNotEmpty()) {
            delay(1500)
            digits.toIntOrNull()?.let { vm.playNumber(it) }
            digits = ""
        }
    }
    LaunchedEffect(panel, vm.pinPrompt) {
        if (panel == Panel.NONE && vm.pinPrompt == null) rootFr.focusSoon()
    }

    BackHandler(enabled = panel == Panel.NONE && vm.pinPrompt == null) {
        if (infoVisible) infoVisible = false else panel = Panel.MENU
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PlayerSurface(vm)

        // Invisible key catcher for the full-screen player
        Box(
            Modifier
                .fillMaxSize()
                .onKeyEvent { e ->
                    if (!e.isDown()) return@onKeyEvent false
                    val archiveMode = vm.archive != null
                    when (e.code()) {
                        AKey.KEYCODE_DPAD_UP -> {
                            vm.zap(if (vm.invertZap) 1 else -1)
                            true
                        }
                        AKey.KEYCODE_DPAD_DOWN -> {
                            vm.zap(if (vm.invertZap) -1 else 1)
                            true
                        }
                        AKey.KEYCODE_CHANNEL_UP -> {
                            vm.zap(1)
                            true
                        }
                        AKey.KEYCODE_CHANNEL_DOWN -> {
                            vm.zap(-1)
                            true
                        }
                        AKey.KEYCODE_DPAD_CENTER, AKey.KEYCODE_ENTER, AKey.KEYCODE_NUMPAD_ENTER -> {
                            panel = Panel.CHANNELS
                            true
                        }
                        AKey.KEYCODE_DPAD_LEFT -> {
                            if (archiveMode) vm.ctl.seekBy(-30_000) else panel = Panel.GROUPS
                            true
                        }
                        AKey.KEYCODE_DPAD_RIGHT -> {
                            if (archiveMode) vm.ctl.seekBy(30_000)
                            infoTrigger++
                            true
                        }
                        AKey.KEYCODE_MENU -> {
                            panel = Panel.MENU
                            true
                        }
                        AKey.KEYCODE_INFO -> {
                            infoTrigger++
                            true
                        }
                        AKey.KEYCODE_GUIDE, AKey.KEYCODE_TV -> {
                            panel = Panel.GUIDE
                            true
                        }
                        AKey.KEYCODE_MEDIA_PLAY_PAUSE, AKey.KEYCODE_MEDIA_PLAY, AKey.KEYCODE_MEDIA_PAUSE -> {
                            vm.ctl.togglePause()
                            true
                        }
                        AKey.KEYCODE_MEDIA_FAST_FORWARD -> {
                            vm.ctl.seekBy(60_000)
                            true
                        }
                        AKey.KEYCODE_MEDIA_REWIND -> {
                            vm.ctl.seekBy(-60_000)
                            true
                        }
                        AKey.KEYCODE_LAST_CHANNEL -> {
                            vm.previousChannel()
                            true
                        }
                        else -> {
                            val d = e.digit()
                            if (d != null) {
                                digits = (digits + d.toString()).takeLast(4)
                                true
                            } else {
                                false
                            }
                        }
                    }
                }
                .focusRequester(rootFr)
                .focusable(),
        )

        StatusOverlay(vm)

        if (panel == Panel.NONE) {
            if (infoVisible && current != null) InfoBar(vm, current)
            if (digits.isNotEmpty()) DigitsBox(digits)
            if (current == null && !vm.loading && vm.channels.isEmpty() && vm.playlists.isNotEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.hint_menu), color = Palette.sub, fontSize = 18.sp)
                }
            }
        }

        when (panel) {
            Panel.CHANNELS, Panel.GROUPS -> ChannelsOverlay(
                vm = vm,
                startWithGroups = panel == Panel.GROUPS,
                onClose = { panel = Panel.NONE },
            )
            Panel.GUIDE -> GuideScreen(vm, onClose = { panel = Panel.NONE })
            Panel.MENU -> MenuPanel(
                onSelect = { panel = it },
                onExit = onExit,
                onClose = { panel = Panel.NONE },
            )
            Panel.PLAYLISTS -> PlaylistsScreen(vm, onClose = {
                panel = if (vm.playlists.isEmpty()) Panel.MENU else Panel.NONE
            })
            Panel.SETTINGS -> SettingsScreen(vm, onClose = { panel = Panel.NONE }, onLanguageChanged = onLanguageChanged)
            Panel.SEARCH -> SearchScreen(vm, onClose = { panel = Panel.NONE })
            Panel.NONE -> Unit
        }

        LoadingBadge(vm)

        if (vm.pinPrompt != null) {
            PinDialog(stringResource(R.string.pin_enter)) { vm.submitPin(it) }
        }

        ToastHost(vm)
    }
}

// ------------------------------------------------------------------ player view

@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(vm: AppViewModel) {
    val player = vm.ctl.player
    val resize = vm.resize
    AndroidView(
        modifier = Modifier.fillMaxSize(),
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                isFocusable = false
                isFocusableInTouchMode = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                keepScreenOn = true
            }
        },
        update = { v ->
            v.player = player
            v.resizeMode = when (resize) {
                1 -> AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                2 -> AspectRatioFrameLayout.RESIZE_MODE_FILL
                else -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            }
        },
        onRelease = { it.player = null },
    )
}

@Composable
private fun StatusOverlay(vm: AppViewModel) {
    val err = vm.ctl.error
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (err != null) {
            Column(
                Modifier
                    .background(Color(0xCC000000), RoundedCornerShape(10.dp))
                    .padding(horizontal = 28.dp, vertical = 18.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(stringResource(R.string.playback_error), color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(err, color = Palette.sub, fontSize = 14.sp)
            }
        } else if (vm.ctl.buffering) {
            CircularProgressIndicator(color = LocalAccent.current, modifier = Modifier.size(52.dp))
        }
    }
}

@Composable
private fun LoadingBadge(vm: AppViewModel) {
    val text = when {
        vm.loading -> stringResource(R.string.loading_playlist)
        vm.epgLoading -> stringResource(R.string.loading_epg)
        else -> null
    } ?: return
    Box(Modifier.fillMaxSize().padding(20.dp), contentAlignment = Alignment.TopEnd) {
        Text(
            text,
            color = Palette.text,
            fontSize = 13.sp,
            modifier = Modifier
                .background(Color(0xB3000000), RoundedCornerShape(6.dp))
                .padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun ToastHost(vm: AppViewModel) {
    val t = vm.toast ?: return
    LaunchedEffect(t.id) {
        delay(2800)
        vm.clearToast(t.id)
    }
    Box(Modifier.fillMaxSize().padding(bottom = 48.dp), contentAlignment = Alignment.BottomCenter) {
        Text(
            t.text,
            color = Palette.text,
            fontSize = 16.sp,
            modifier = Modifier
                .background(Color(0xE6222633), RoundedCornerShape(8.dp))
                .padding(horizontal = 20.dp, vertical = 10.dp),
        )
    }
}

@Composable
private fun DigitsBox(digits: String) {
    Box(Modifier.fillMaxSize().padding(36.dp), contentAlignment = Alignment.TopEnd) {
        Text(
            digits,
            color = Color.White,
            fontSize = 44.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .background(Color(0xB3000000), RoundedCornerShape(8.dp))
                .padding(horizontal = 22.dp, vertical = 6.dp),
        )
    }
}

// ------------------------------------------------------------------ info bar

@Composable
private fun InfoBar(vm: AppViewModel, ch: Channel) {
    val now by rememberNow(1000)
    val nn by produceState<Pair<Programme?, Programme?>>(Pair(null, null), ch.id, vm.epgVersion, now / 60_000) {
        value = vm.nowNext(ch)
    }
    val arch = vm.archive
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF0000000))))
                .padding(start = 40.dp, end = 40.dp, top = 40.dp, bottom = 28.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Logo(ch.logo, ch.name, Modifier.size(width = 110.dp, height = 72.dp))
            Spacer(Modifier.width(20.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${ch.number}  ${ch.name}",
                        color = Color.White,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    if (arch != null) {
                        Text(
                            stringResource(R.string.archive_badge),
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier
                                .background(LocalAccent.current, RoundedCornerShape(4.dp))
                                .padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                    }
                    Text(Fmt.hm(now), color = Palette.sub, fontSize = 20.sp)
                }
                Spacer(Modifier.height(6.dp))
                if (arch != null) {
                    val p = arch.programme
                    val pos = vm.ctl.position()
                    val len = (p.stop - p.start).coerceAtLeast(1)
                    Text(
                        "${Fmt.range(p.start, p.stop)}   ${p.title}",
                        color = Palette.text,
                        fontSize = 17.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(6.dp))
                    ProgressLine(pos.toFloat() / len)
                    Text("${Fmt.duration(pos)} / ${Fmt.duration(len)}", color = Palette.sub, fontSize = 13.sp)
                } else {
                    val cur = nn.first
                    val next = nn.second
                    if (cur != null) {
                        Text(
                            "${Fmt.range(cur.start, cur.stop)}   ${cur.title}",
                            color = Palette.text,
                            fontSize = 17.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(6.dp))
                        ProgressLine(cur.progress(now))
                    } else {
                        Text(stringResource(R.string.no_programme), color = Palette.sub, fontSize = 16.sp)
                    }
                    if (next != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            stringResource(R.string.next_prefix, "${Fmt.hm(next.start)}  ${next.title}"),
                            color = Palette.sub,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ main menu

@Composable
private fun MenuPanel(onSelect: (Panel) -> Unit, onExit: () -> Unit, onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    val now by rememberNow()
    BackHandler { onClose() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    val items = listOf(
        Panel.GUIDE to R.string.menu_guide,
        Panel.CHANNELS to R.string.menu_channels,
        Panel.SEARCH to R.string.menu_search,
        Panel.PLAYLISTS to R.string.menu_playlists,
        Panel.SETTINGS to R.string.menu_settings,
    )
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(300.dp)
                .fillMaxHeight()
                .background(Palette.panel)
                .padding(24.dp),
        ) {
            Text(stringResource(R.string.app_name), color = LocalAccent.current, fontSize = 24.sp, fontWeight = FontWeight.Bold)
            Text(Fmt.hm(now) + "   " + Fmt.day(now), color = Palette.sub, fontSize = 14.sp)
            Spacer(Modifier.height(28.dp))
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                items.forEachIndexed { i, (p, label) ->
                    TvRow(
                        modifier = Modifier.fillMaxWidth().height(50.dp),
                        focusRequester = if (i == 0) fr else null,
                        onClick = { onSelect(p) },
                    ) { focused ->
                        Text(
                            stringResource(label),
                            color = if (focused) Color.White else Palette.text,
                            fontSize = 18.sp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            TvRow(modifier = Modifier.fillMaxWidth().height(50.dp), onClick = onExit) { focused ->
                Text(
                    stringResource(R.string.menu_exit),
                    color = if (focused) Color.White else Palette.sub,
                    fontSize = 18.sp,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            }
        }
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(Brush.horizontalGradient(listOf(Color(0xB3000000), Color.Transparent))),
        )
    }
}
