package com.yuzaas.iptvplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.C
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.G_RECENT
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.player.PlayerController

/**
 * Bottom quick bar (OK while watching): recently watched channels on top,
 * player actions below. Long OK opens it with the actions row focused.
 */
@Composable
fun QuickBar(vm: AppViewModel, startWithActions: Boolean, onClose: () -> Unit, onOpen: (Panel) -> Unit, onReport: () -> Unit) {
    val recents = remember(vm.recent, vm.channels) { vm.channelsIn(G_RECENT).take(12) }
    val recentFr = remember { FocusRequester() }
    val actionFr = remember { FocusRequester() }
    var trackDialog by remember { mutableStateOf(0) } // 0 none, else C.TRACK_TYPE_*
    val cur = vm.current
    val startIdx = if (recents.size > 1) 1 else 0

    BackHandler(enabled = trackDialog == 0) { onClose() }
    LaunchedEffect(Unit) {
        if (startWithActions || recents.isEmpty()) actionFr.focusSoon() else recentFr.focusSoon()
    }

    val scaleNames = listOf(R.string.scale_fit, R.string.scale_zoom, R.string.scale_fill)

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Column(
            Modifier
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xE6000000), Color(0xF5000000))))
                .padding(start = 32.dp, end = 32.dp, top = 48.dp, bottom = 24.dp),
        ) {
            if (recents.isNotEmpty()) {
                Text(stringResource(R.string.group_recent), color = Palette.sub, fontSize = 14.sp, modifier = Modifier.padding(bottom = 8.dp))
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(end = 32.dp),
                ) {
                    itemsIndexed(recents, key = { _, c -> c.id }) { i, ch ->
                        TvRow(
                            modifier = Modifier.width(150.dp).height(104.dp),
                            selected = ch.id == cur?.id,
                            idleColor = Color(0x26FFFFFF),
                            focusRequester = if (i == startIdx) recentFr else null,
                            shape = RoundedCornerShape(8.dp),
                            onClick = {
                                vm.play(ch)
                                onClose()
                            },
                        ) { f ->
                            Column(
                                Modifier.fillMaxSize().padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Logo(ch.logo, ch.name, Modifier.size(width = 88.dp, height = 54.dp))
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    "${ch.number}  ${ch.name}",
                                    color = if (f) Color.White else Palette.text,
                                    fontSize = 13.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            val actions = ArrayList<Pair<String, () -> Unit>>()
            actions += stringResource(R.string.menu_channels) to { onOpen(Panel.CHANNELS) }
            actions += stringResource(R.string.menu_guide) to { onOpen(Panel.GUIDE) }
            if (cur != null) {
                val favLabel = stringResource(if (vm.isFavorite(cur)) R.string.fav_remove else R.string.fav_add)
                actions += favLabel to { vm.toggleFavorite(cur) }
                if (vm.archive != null) {
                    actions += stringResource(R.string.back_to_live) to {
                        vm.backToLive()
                        onClose()
                    }
                } else if (cur.hasArchive) {
                    actions += stringResource(R.string.from_start) to {
                        vm.watchFromStart(cur)
                        onClose()
                    }
                }
            }
            if (vm.vodPlaying == null && vm.archive == null) {
                actions += stringResource(if (vm.pausedAt != null) R.string.resume else R.string.pause) to {
                    vm.togglePause()
                    onClose()
                }
                actions += stringResource(if (vm.recorder.active != null) R.string.rec_stop else R.string.ra_record) to {
                    vm.toggleRecording()
                    onClose()
                }
            }
            actions += stringResource(R.string.audio_track) to { trackDialog = C.TRACK_TYPE_AUDIO }
            actions += stringResource(R.string.subtitles) to { trackDialog = C.TRACK_TYPE_TEXT }
            actions += stringResource(scaleNames[vm.resize.coerceIn(0, 2)]) to { vm.changeResize((vm.resize + 1) % 3) }
            actions += stringResource(R.string.menu_multiscreen) to { onOpen(Panel.MULTI) }
            actions += stringResource(R.string.fb_bug) to onReport
            actions += stringResource(R.string.menu_title) to { onOpen(Panel.MENU) }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(actions) { i, (label, action) ->
                    TvRow(
                        modifier = Modifier.height(44.dp),
                        idleColor = Color(0x26FFFFFF),
                        focusRequester = if (i == 0) actionFr else null,
                        onClick = action,
                    ) { f ->
                        Text(
                            label,
                            color = if (f) Color.White else Palette.text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
    }

    if (trackDialog != 0) {
        TrackDialog(vm.ctl, trackDialog, onDismiss = { trackDialog = 0 })
    }
}

@Composable
fun TrackDialog(ctl: PlayerController, type: Int, onDismiss: () -> Unit) {
    val tracks = remember(type) { ctl.tracks(type) }
    val isText = type == C.TRACK_TYPE_TEXT
    val textOff = remember(type) { ctl.textDisabled() }
    val actions = ArrayList<MenuAction>()
    if (isText) {
        val mark = if (textOff || tracks.none { it.selected }) "✓  " else "     "
        actions += MenuAction(mark + stringResource(R.string.off)) { ctl.selectTrack(type, null) }
    }
    for (t in tracks) {
        val mark = if (t.selected && !(isText && textOff)) "✓  " else "     "
        actions += MenuAction(mark + t.label) { ctl.selectTrack(type, t) }
    }
    if (actions.isEmpty()) actions += MenuAction(stringResource(R.string.no_tracks)) {}
    ContextMenu(
        title = stringResource(if (isText) R.string.subtitles else R.string.audio_track),
        actions = actions,
        onDismiss = onDismiss,
    )
}
