package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.Channel
import com.yuzaas.iptvplayer.data.Programme
import kotlinx.coroutines.delay

enum class Panel { NONE, QUICK, QUICK_ACTIONS, CHANNELS, GROUPS, GUIDE, MENU, PLAYLISTS, SETTINGS, SEARCH, MOVIES, SERIES, RECORDINGS, MULTI }

@Composable
fun MainScreen(vm: AppViewModel, onExit: () -> Unit, onLanguageChanged: () -> Unit) {
    if (!vm.languageChosen) {
        LanguageScreen(
            onPick = { lang ->
                vm.chooseLanguage(lang)
                onLanguageChanged() // recreate so everything (incl. the terms) is in the chosen language
            },
            onExit = onExit,
        )
        return
    }
    if (!vm.termsAccepted) {
        var doc by remember { mutableStateOf(LegalDoc.TERMS) }
        LegalScreen(
            doc = doc,
            onClose = onExit,
            onAccept = { vm.acceptTerms() },
            onOtherDoc = { doc = if (doc == LegalDoc.TERMS) LegalDoc.PRIVACY else LegalDoc.TERMS },
        )
        return
    }
    var panel by remember { mutableStateOf(if (vm.playlists.isEmpty()) Panel.PLAYLISTS else Panel.NONE) }
    var infoTrigger by remember { mutableIntStateOf(0) }
    var infoVisible by remember { mutableStateOf(false) }
    var digits by remember { mutableStateOf("") }
    var okLong by remember { mutableStateOf(false) }
    var backLong by remember { mutableStateOf(false) }
    var trackDialog by remember { mutableIntStateOf(0) }
    var crashInfo by remember { mutableStateOf(AppLog.pendingCrash()) }
    var askCrash by remember { mutableStateOf(crashInfo != null) }
    var reportOpen by remember { mutableStateOf(false) }
    var osdTrigger by remember { mutableIntStateOf(0) }
    var osdVisible by remember { mutableStateOf(false) }
    val vod = vm.vodPlaying

    fun originPanel(origin: String): Panel = when (origin) {
        "SERIES" -> Panel.SERIES
        "RECORDINGS" -> Panel.RECORDINGS
        else -> Panel.MOVIES
    }

    fun perform(a: RemoteAction) {
        when (a) {
            RemoteAction.CHANNEL_NEXT -> vm.zap(1)
            RemoteAction.CHANNEL_PREV -> vm.zap(-1)
            RemoteAction.LAST_CHANNEL -> vm.previousChannel()
            RemoteAction.CHANNEL_LIST -> panel = Panel.CHANNELS
            RemoteAction.GROUPS -> panel = Panel.GROUPS
            RemoteAction.GUIDE -> panel = Panel.GUIDE
            RemoteAction.QUICK_MENU -> panel = Panel.QUICK
            RemoteAction.MAIN_MENU -> panel = Panel.MENU
            RemoteAction.SEARCH -> panel = Panel.SEARCH
            RemoteAction.INFO -> infoTrigger++
            RemoteAction.FAVORITE -> vm.current?.let { vm.toggleFavorite(it) }
            RemoteAction.AUDIO -> trackDialog = androidx.media3.common.C.TRACK_TYPE_AUDIO
            RemoteAction.SUBTITLES -> trackDialog = androidx.media3.common.C.TRACK_TYPE_TEXT
            RemoteAction.FROM_START -> vm.current?.let { vm.watchFromStart(it) }
            RemoteAction.PLAY_PAUSE -> vm.togglePause()
            RemoteAction.SCALE -> vm.changeResize((vm.resize + 1) % 3)
            RemoteAction.MOVIES -> panel = Panel.MOVIES
            RemoteAction.SERIES -> panel = Panel.SERIES
            RemoteAction.MULTI_SCREEN -> panel = Panel.MULTI
            RemoteAction.RECORD -> vm.toggleRecording()
        }
    }

    LaunchedEffect(osdTrigger) {
        if (osdTrigger > 0) {
            osdVisible = true
            delay(4000)
            osdVisible = false
        }
    }
    // VOD: remember the position regularly and leave at the end
    LaunchedEffect(vod) {
        while (vod != null) {
            delay(15_000)
            vm.saveVodProgress()
        }
    }
    LaunchedEffect(vm.ctl.ended, vod) {
        if (vm.ctl.ended && vod != null) {
            vm.stopVod()
            panel = originPanel(vod.origin)
        }
    }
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

    // TiviMate: Back while watching opens the TV guide
    BackHandler(enabled = panel == Panel.NONE && vm.pinPrompt == null) {
        val v = vm.vodPlaying
        if (v != null) {
            vm.stopVod()
            panel = originPanel(v.origin)
        } else if (infoVisible) {
            infoVisible = false
        } else {
            panel = Panel.GUIDE
        }
    }

    val pip = panel == Panel.GUIDE && vm.vodPlaying == null
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            // Long Back anywhere: straight back to full-screen TV (or the menu if already there)
            .onPreviewKeyEvent { e ->
                if (e.code() != AKey.KEYCODE_BACK || vm.pinPrompt != null) {
                    false
                } else if (e.isDown() && e.nativeKeyEvent.repeatCount > 0) {
                    if (!backLong) {
                        backLong = true
                        panel = if (panel == Panel.NONE) Panel.MENU else Panel.NONE
                    }
                    true
                } else if (!e.isDown() && backLong) {
                    backLong = false
                    true
                } else {
                    false
                }
            },
    ) {
        PlayerSurface(
            vm,
            if (pip) {
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = GUIDE_PIP_TOP, end = GUIDE_PIP_END)
                    .size(GUIDE_PIP_W, GUIDE_PIP_H)
            } else {
                Modifier.fillMaxSize()
            },
        )

        // Invisible key catcher for the full-screen player
        Box(
            Modifier
                .fillMaxSize()
                .onKeyEvent { e ->
                    // 1) user-defined remote buttons
                    val bound = vm.keymap[e.code()]
                    if (bound != null && !e.isOk()) {
                        if (e.isDown() && e.nativeKeyEvent.repeatCount == 0) {
                            runCatching { RemoteAction.valueOf(bound) }.getOrNull()?.let { perform(it) }
                        }
                        return@onKeyEvent true
                    }
                    // 2) movies / series / recordings playback
                    if (vm.vodPlaying != null) {
                        val c = e.code()
                        if (e.isOk()) {
                            if (e.isDown()) {
                                if (e.nativeKeyEvent.repeatCount > 0) okLong = true
                            } else {
                                if (okLong) panel = Panel.QUICK_ACTIONS else vm.ctl.togglePause()
                                okLong = false
                                osdTrigger++
                            }
                            return@onKeyEvent true
                        }
                        if (e.isDown() && (c == AKey.KEYCODE_DPAD_LEFT || c == AKey.KEYCODE_DPAD_RIGHT ||
                                c == AKey.KEYCODE_MEDIA_REWIND || c == AKey.KEYCODE_MEDIA_FAST_FORWARD)
                        ) {
                            val step = if (e.nativeKeyEvent.repeatCount > 0) 30_000L else 10_000L
                            val back = c == AKey.KEYCODE_DPAD_LEFT || c == AKey.KEYCODE_MEDIA_REWIND
                            vm.ctl.seekBy(if (back) -step else step)
                            osdTrigger++
                            return@onKeyEvent true
                        }
                        if (e.isDown() && (c == AKey.KEYCODE_DPAD_UP || c == AKey.KEYCODE_DPAD_DOWN || c == AKey.KEYCODE_INFO)) {
                            osdTrigger++
                            return@onKeyEvent true
                        }
                    }
                    // OK opens on key-up so the release doesn't click the item that gets focus
                    if (e.isOk()) {
                        if (e.isDown()) {
                            if (e.nativeKeyEvent.repeatCount > 0) okLong = true
                        } else {
                            panel = if (okLong) Panel.QUICK_ACTIONS else Panel.QUICK
                            okLong = false
                        }
                        return@onKeyEvent true
                    }
                    if (!e.isDown()) return@onKeyEvent false
                    val archiveMode = vm.archive != null
                    when (e.code()) {
                        AKey.KEYCODE_DPAD_UP -> {
                            vm.zap(if (vm.invertZap) -1 else 1)
                            true
                        }
                        AKey.KEYCODE_DPAD_DOWN -> {
                            vm.zap(if (vm.invertZap) 1 else -1)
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
                        AKey.KEYCODE_DPAD_LEFT -> {
                            if (archiveMode) vm.ctl.seekBy(-30_000) else panel = Panel.CHANNELS
                            true
                        }
                        AKey.KEYCODE_DPAD_RIGHT -> {
                            if (archiveMode) {
                                vm.ctl.seekBy(30_000)
                                infoTrigger++
                            } else {
                                vm.previousChannel()
                            }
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
                            vm.togglePause()
                            osdTrigger++
                            true
                        }
                        AKey.KEYCODE_MEDIA_RECORD -> {
                            vm.toggleRecording()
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

        StatusBadges(vm)

        if (panel == Panel.NONE) {
            if (vod != null && (osdVisible || vm.ctl.paused)) VodOsd(vm, vod)
            if (vod == null && infoVisible && current != null) InfoBar(vm, current)
            if (digits.isNotEmpty()) DigitsBox(digits)
            if (current == null && !vm.loading && vm.channels.isEmpty() && vm.playlists.isNotEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.hint_menu), color = Palette.sub, fontSize = 18.sp)
                }
            }
        }

        when (panel) {
            Panel.QUICK, Panel.QUICK_ACTIONS -> QuickBar(
                vm = vm,
                startWithActions = panel == Panel.QUICK_ACTIONS,
                onClose = { panel = Panel.NONE },
                onOpen = { panel = it },
                onReport = {
                    panel = Panel.NONE
                    reportOpen = true
                },
            )
            Panel.CHANNELS, Panel.GROUPS -> ChannelsOverlay(
                vm = vm,
                startWithGroups = panel == Panel.GROUPS,
                onClose = { panel = Panel.NONE },
            )
            Panel.GUIDE -> GuideScreen(vm, onClose = { panel = Panel.NONE }, onMenu = { panel = Panel.MENU })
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
            Panel.MOVIES -> VodScreen(vm, com.yuzaas.iptvplayer.data.VodKind.MOVIE, onClose = { panel = Panel.NONE })
            Panel.SERIES -> VodScreen(vm, com.yuzaas.iptvplayer.data.VodKind.SERIES, onClose = { panel = Panel.NONE })
            Panel.RECORDINGS -> RecordingsScreen(vm, onClose = { panel = Panel.NONE })
            Panel.MULTI -> MultiScreen(vm, onClose = { panel = Panel.NONE })
            Panel.NONE -> Unit
        }

        LoadingBadge(vm)

        if (trackDialog != 0) TrackDialog(vm.ctl, trackDialog, onDismiss = { trackDialog = 0 })

        // Crash on the previous run: ask once whether to send a report
        if (askCrash) {
            ContextMenu(
                title = stringResource(R.string.crash_title),
                actions = listOf(
                    MenuAction(stringResource(R.string.crash_send)) { reportOpen = true },
                    MenuAction(stringResource(R.string.crash_later)) {
                        AppLog.clearPendingCrash()
                        crashInfo = null
                    },
                ),
                onDismiss = { askCrash = false },
            )
        }
        if (reportOpen) {
            FeedbackDialog(
                vm,
                FeedbackKind.BUG,
                onDismiss = {
                    reportOpen = false
                    if (crashInfo != null) {
                        AppLog.clearPendingCrash()
                        crashInfo = null
                    }
                },
                crash = crashInfo,
            )
        }

        UpdateDialog(vm)

        if (vm.pinPrompt != null) {
            PinDialog(stringResource(R.string.pin_enter)) { vm.submitPin(it) }
        }

        ToastHost(vm)
    }
}

// ------------------------------------------------------------------ player view

@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(vm: AppViewModel, modifier: Modifier = Modifier.fillMaxSize()) {
    val player = vm.ctl.player
    val resize = vm.resize
    AndroidView(
        modifier = modifier,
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
                val kind = vm.ctl.errorKind
                val http = vm.ctl.errorHttp
                val (title, hint) = when (kind) {
                    com.yuzaas.iptvplayer.player.PlayerController.ErrorKind.ACCOUNT -> R.string.err_account to R.string.err_account_hint
                    com.yuzaas.iptvplayer.player.PlayerController.ErrorKind.NOT_FOUND -> R.string.err_not_found to R.string.err_not_found_hint
                    com.yuzaas.iptvplayer.player.PlayerController.ErrorKind.SERVER -> R.string.err_server to R.string.err_server_hint
                    com.yuzaas.iptvplayer.player.PlayerController.ErrorKind.NETWORK -> R.string.err_network to R.string.err_network_hint
                    com.yuzaas.iptvplayer.player.PlayerController.ErrorKind.UNSUPPORTED -> R.string.err_unsupported to R.string.err_unsupported_hint
                    else -> R.string.playback_error to R.string.err_other_hint
                }
                Text(stringResource(title), color = Palette.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
                Text(
                    stringResource(hint),
                    color = Palette.sub,
                    fontSize = 14.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.width(460.dp).padding(top = 4.dp),
                )
                Text(
                    if (http > 0) "HTTP $http · $err" else err,
                    color = Palette.dim,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 6.dp),
                )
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
    // Grouped like TiviMate: live TV, media, setup. Compact rows + scrolling so it fits 540 dp.
    val sections = listOf(
        listOf(Panel.GUIDE to R.string.menu_guide, Panel.CHANNELS to R.string.menu_channels, Panel.SEARCH to R.string.menu_search),
        listOf(Panel.MOVIES to R.string.menu_movies, Panel.SERIES to R.string.menu_series, Panel.RECORDINGS to R.string.menu_recordings, Panel.MULTI to R.string.menu_multiscreen),
        listOf(Panel.PLAYLISTS to R.string.menu_playlists, Panel.SETTINGS to R.string.menu_settings),
    )
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier
                .width(280.dp)
                .fillMaxHeight()
                .background(Palette.panel)
                .padding(start = 18.dp, end = 18.dp, top = 18.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppLogo(height = 34.dp)
                Spacer(Modifier.weight(1f))
                Text(Fmt.hm(now), color = Palette.sub, fontSize = 16.sp)
            }
            Spacer(Modifier.height(10.dp))
            Column(
                Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
            ) {
                sections.forEachIndexed { si, items ->
                    if (si > 0) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Palette.line))
                    }
                    items.forEachIndexed { i, (p, label) ->
                        MenuRow(stringResource(label), if (si == 0 && i == 0) fr else null) { onSelect(p) }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(vertical = 6.dp).height(1.dp).background(Palette.line))
                MenuRow(stringResource(R.string.menu_exit), null, dim = true, onClick = onExit)
                Spacer(Modifier.height(16.dp))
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

@Composable
private fun MenuRow(label: String, fr: FocusRequester?, dim: Boolean = false, onClick: () -> Unit) {
    TvRow(
        modifier = Modifier.fillMaxWidth().height(40.dp).padding(vertical = 1.dp),
        focusRequester = fr,
        onClick = onClick,
    ) { focused ->
        Text(
            label,
            color = if (focused) Color.White else if (dim) Palette.sub else Palette.text,
            fontSize = 16.sp,
            fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 14.dp),
        )
    }
}

// ------------------------------------------------------------------ badges & VOD OSD

@Composable
private fun StatusBadges(vm: AppViewModel) {
    val rec = vm.recorder.active
    val paused = vm.pausedAt
    if (rec == null && paused == null) return
    val now by rememberNow(1000)
    Column(Modifier.fillMaxSize().padding(20.dp), horizontalAlignment = Alignment.Start) {
        if (rec != null) {
            Text(
                "● REC  ${Fmt.duration(now - rec.startedAt)}",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .background(Color(0xE6D32F2F), RoundedCornerShape(6.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            )
            Spacer(Modifier.height(8.dp))
        }
        if (paused != null) {
            Text(
                "❚❚  " + stringResource(R.string.paused_behind, Fmt.duration(now - paused)),
                color = Color.White,
                fontSize = 15.sp,
                modifier = Modifier
                    .background(Color(0xCC000000), RoundedCornerShape(6.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun VodOsd(vm: AppViewModel, v: com.yuzaas.iptvplayer.VodPlay) {
    val now by rememberNow(500)
    val pos = vm.ctl.position()
    val dur = vm.ctl.duration()
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xF0000000))))
                .padding(start = 48.dp, end = 48.dp, top = 48.dp, bottom = 32.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    (if (vm.ctl.paused) "❚❚  " else "▶  ") + v.title,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Text(Fmt.hm(now), color = Palette.sub, fontSize = 18.sp)
            }
            if (v.subtitle.isNotBlank()) Text(v.subtitle, color = Palette.sub, fontSize = 16.sp, maxLines = 1)
            Spacer(Modifier.height(12.dp))
            ProgressLine(if (dur > 0) pos.toFloat() / dur else 0f)
            Spacer(Modifier.height(6.dp))
            Row {
                Text(Fmt.duration(pos), color = Palette.text, fontSize = 14.sp, modifier = Modifier.weight(1f))
                if (dur > 0) Text("-" + Fmt.duration(dur - pos) + "  /  " + Fmt.duration(dur), color = Palette.sub, fontSize = 14.sp)
            }
        }
    }
}
