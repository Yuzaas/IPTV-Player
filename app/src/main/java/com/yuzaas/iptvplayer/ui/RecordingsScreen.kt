package com.yuzaas.iptvplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import java.io.File

@Composable
fun RecordingsScreen(vm: AppViewModel, onClose: () -> Unit) {
    var version by remember { mutableIntStateOf(0) }
    val files = remember(version, vm.recorder.active) { vm.recorder.list() }
    var menuFor by remember { mutableStateOf<File?>(null) }
    val fr = remember { FocusRequester() }
    BackHandler(enabled = menuFor == null) { onClose() }
    LaunchedEffect(version, menuFor) { if (menuFor == null) fr.focusSoon() }

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(Modifier.align(Alignment.TopCenter).width(760.dp).padding(top = 32.dp)) {
            PanelTitle(stringResource(R.string.menu_recordings))
            val act = vm.recorder.active
            if (act != null) {
                TvButton(
                    stringResource(R.string.rec_stop_now, act.title, vm.recorder.bytes / (1024 * 1024)),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    focusRequester = if (files.isEmpty()) fr else null,
                ) {
                    vm.recorder.stop()
                    version++
                }
            }
            Text(stringResource(R.string.rec_hint), color = Palette.sub, fontSize = 13.sp, modifier = Modifier.padding(bottom = 12.dp))
            if (files.isEmpty() && act == null) {
                Text(stringResource(R.string.list_empty), color = Palette.sub, fontSize = 15.sp)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                itemsIndexed(files, key = { _, f -> f.name }) { i, f ->
                    val recordingNow = act?.file == f
                    TvRow(
                        modifier = Modifier.fillMaxWidth().height(56.dp).padding(bottom = 4.dp),
                        idleColor = Palette.panel2,
                        focusRequester = if (i == 0) fr else null,
                        onLongClick = { menuFor = f },
                        onClick = {
                            if (!recordingNow) {
                                vm.playRecording(f)
                                onClose()
                            }
                        },
                    ) { focused ->
                        Text(
                            (if (recordingNow) "● " else "") + f.nameWithoutExtension.replace('_', ' '),
                            color = if (recordingNow && !focused) Color(0xFFFF4D4D) else Color.White,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(start = 14.dp),
                        )
                        Text(
                            "${Fmt.day(f.lastModified())} ${Fmt.hm(f.lastModified())} · ${f.length() / (1024 * 1024)} MB",
                            color = if (focused) Color.White else Palette.dim,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(end = 14.dp),
                        )
                    }
                }
            }
        }
    }

    val m = menuFor
    if (m != null) {
        ContextMenu(
            title = m.nameWithoutExtension.replace('_', ' '),
            actions = listOf(
                MenuAction(stringResource(R.string.action_play)) {
                    vm.playRecording(m)
                    onClose()
                },
                MenuAction(stringResource(R.string.playlist_delete)) {
                    if (vm.recorder.active?.file != m) {
                        AppLog.i("REC", "deleted ${m.name}")
                        m.delete()
                        version++
                    }
                },
            ),
            onDismiss = { menuFor = null },
        )
    }
}
