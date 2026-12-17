package com.yuzaas.iptvplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.BuildConfig
import com.yuzaas.iptvplayer.R

/** "New version available" dialog with changelog, download progress and install. */
@Composable
fun UpdateDialog(vm: AppViewModel) {
    val r = vm.update ?: return
    val fr = remember { FocusRequester() }
    var noPermissionScreen by remember { mutableStateOf(false) }
    val progress = vm.updateProgress
    val ready = vm.updateReady
    BackHandler { vm.dismissUpdate(skip = false) }
    LaunchedEffect(progress == null, ready) { fr.focusSoon() }

    Box(Modifier.fillMaxSize().background(Color(0xCC000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(620.dp)
                .background(Palette.panel2, RoundedCornerShape(14.dp))
                .padding(26.dp),
        ) {
            Text(stringResource(R.string.update_title, r.version), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text(
                stringResource(R.string.update_installed, BuildConfig.VERSION_NAME),
                color = Palette.dim,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp),
            )
            if (r.notes.isNotBlank()) {
                Text(stringResource(R.string.update_whats_new), color = Palette.sub, fontSize = 14.sp, modifier = Modifier.padding(bottom = 4.dp))
                Text(
                    r.notes,
                    color = Palette.text,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp)
                        .background(Color(0x22000000), RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp),
                )
            }
            Spacer(Modifier.height(16.dp))
            val err = vm.updateError
            when {
                progress != null -> {
                    Text(stringResource(R.string.update_downloading, (progress * 100).toInt()), color = Palette.text, fontSize = 15.sp)
                    Spacer(Modifier.height(8.dp))
                    ProgressLine(progress)
                    Spacer(Modifier.height(14.dp))
                    TvButton(stringResource(R.string.form_cancel), modifier = Modifier.width(180.dp), focusRequester = fr) {
                        vm.dismissUpdate(skip = false)
                    }
                }
                ready != null -> {
                    Text(
                        stringResource(if (noPermissionScreen) R.string.update_permission_manual else R.string.update_permission_hint),
                        color = Palette.sub,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(stringResource(R.string.update_install), modifier = Modifier.width(220.dp), focusRequester = fr) {
                            if (!vm.installUpdate()) noPermissionScreen = true
                        }
                        TvButton(stringResource(R.string.update_later), modifier = Modifier.width(160.dp)) { vm.dismissUpdate(skip = false) }
                    }
                }
                else -> {
                    if (err != null) {
                        Text(err, color = Color(0xFFF87171), fontSize = 14.sp, modifier = Modifier.padding(bottom = 10.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvButton(
                            stringResource(if (err != null) R.string.update_retry else R.string.update_download),
                            modifier = Modifier.width(250.dp),
                            focusRequester = fr,
                        ) { vm.downloadUpdate() }
                        TvButton(stringResource(R.string.update_later), modifier = Modifier.width(150.dp)) { vm.dismissUpdate(skip = false) }
                        TvButton(stringResource(R.string.update_skip), modifier = Modifier.width(150.dp)) { vm.dismissUpdate(skip = true) }
                    }
                }
            }
        }
    }
}
