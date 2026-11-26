package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R

/** Actions a remote button can be bound to. Stored by name in prefs. */
enum class RemoteAction(val label: Int) {
    CHANNEL_NEXT(R.string.ra_next),
    CHANNEL_PREV(R.string.ra_prev),
    LAST_CHANNEL(R.string.ra_last),
    CHANNEL_LIST(R.string.menu_channels),
    GROUPS(R.string.groups),
    GUIDE(R.string.menu_guide),
    QUICK_MENU(R.string.ra_quick),
    MAIN_MENU(R.string.menu_title),
    SEARCH(R.string.menu_search),
    INFO(R.string.ra_info),
    FAVORITE(R.string.ra_favorite),
    AUDIO(R.string.audio_track),
    SUBTITLES(R.string.subtitles),
    FROM_START(R.string.from_start),
    PLAY_PAUSE(R.string.ra_play_pause),
    SCALE(R.string.set_scale),
    MOVIES(R.string.menu_movies),
    SERIES(R.string.menu_series),
    MULTI_SCREEN(R.string.menu_multiscreen),
    RECORD(R.string.ra_record),
}

fun keyName(code: Int): String = AKey.keyCodeToString(code).removePrefix("KEYCODE_")

@Composable
fun RemoteScreen(vm: AppViewModel, onClose: () -> Unit) {
    var capturing by remember { mutableStateOf(false) }
    var capturedKey by remember { mutableIntStateOf(0) }
    val fr = remember { FocusRequester() }
    BackHandler(enabled = !capturing && capturedKey == 0) { onClose() }
    LaunchedEffect(capturing, capturedKey) { if (!capturing && capturedKey == 0) fr.focusSoon() }

    val bindings = vm.keymap.entries.sortedBy { it.key }
    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(Modifier.align(Alignment.TopCenter).width(720.dp).padding(top = 32.dp)) {
            PanelTitle(stringResource(R.string.remote_title))
            Text(stringResource(R.string.remote_hint), color = Palette.sub, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp))
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                item {
                    TvButton("+  " + stringResource(R.string.remote_add), modifier = Modifier.width(320.dp).padding(bottom = 12.dp), focusRequester = fr) {
                        capturing = true
                    }
                }
                itemsIndexed(bindings) { _, b ->
                    val action = runCatching { RemoteAction.valueOf(b.value) }.getOrNull()
                    TvRow(
                        modifier = Modifier.width(720.dp).padding(bottom = 6.dp),
                        idleColor = Palette.panel2,
                        onClick = { vm.unbindKey(b.key) },
                    ) { f ->
                        Text(
                            keyName(b.key),
                            color = if (f) Color.White else LocalAccent.current,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.width(260.dp).padding(start = 16.dp, top = 14.dp, bottom = 14.dp),
                        )
                        Text(
                            if (action != null) stringResource(action.label) else b.value,
                            color = Color.White,
                            fontSize = 15.sp,
                            modifier = Modifier.weight(1f),
                        )
                        Text(stringResource(R.string.remote_remove), color = if (f) Color.White else Palette.dim, fontSize = 13.sp, modifier = Modifier.padding(end = 16.dp))
                    }
                }
            }
        }
    }

    if (capturing) {
        KeyCaptureDialog(
            onKey = {
                capturing = false
                capturedKey = it
            },
            onCancel = { capturing = false },
        )
    }
    if (capturedKey != 0) {
        val key = capturedKey
        ContextMenu(
            title = stringResource(R.string.remote_choose, keyName(key)),
            actions = RemoteAction.values().map { a ->
                MenuAction(stringResource(a.label)) { vm.bindKey(key, a.name) }
            },
            onDismiss = { capturedKey = 0 },
        )
    }
}

@Composable
private fun KeyCaptureDialog(onKey: (Int) -> Unit, onCancel: () -> Unit) {
    val fr = remember { FocusRequester() }
    BackHandler { onCancel() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color(0xCC000000))
            .onPreviewKeyEvent { e ->
                val c = e.code()
                if (c == AKey.KEYCODE_BACK || c == AKey.KEYCODE_HOME) {
                    false
                } else {
                    // capture on key-up so the release doesn't reach the next dialog
                    if (!e.isDown()) onKey(c)
                    true
                }
            }
            .focusRequester(fr)
            .focusable(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            stringResource(R.string.remote_press),
            color = Color.White,
            fontSize = 22.sp,
            modifier = Modifier
                .background(Palette.panel2, RoundedCornerShape(12.dp))
                .padding(horizontal = 40.dp, vertical = 28.dp),
        )
    }
}
