package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.text.font.FontFamily
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.BuildConfig
import com.yuzaas.iptvplayer.R

@Composable
fun SettingsScreen(vm: AppViewModel, onClose: () -> Unit, onLanguageChanged: () -> Unit) {
    var sub by remember { mutableIntStateOf(0) }
    var newPin by remember { mutableStateOf(false) }

    if (sub == 1) {
        LockedGroupsScreen(vm, onClose = { sub = 0 })
    } else if (sub == 2) {
        LogScreen(onClose = { sub = 0 })
    } else if (sub == 3) {
        AboutScreen(vm, onClose = { sub = 0 })
    } else if (sub == 4) {
        HiddenScreen(vm, onClose = { sub = 0 })
    } else if (sub == 5) {
        RemoteScreen(vm, onClose = { sub = 0 })
    } else if (sub == 6) {
        PhoneScreen(vm, onClose = { sub = 0 })
    } else {
        SettingsList(
            vm = vm,
            onClose = onClose,
            onLanguageChanged = onLanguageChanged,
            onNewPin = { newPin = true },
            onLockedGroups = { sub = 1 },
            onLog = { sub = 2 },
            onAbout = { sub = 3 },
            onHidden = { sub = 4 },
            onRemote = { sub = 5 },
            onPhone = { sub = 6 },
        )
    }
    if (newPin) {
        PinDialog(stringResource(R.string.pin_new)) { p ->
            newPin = false
            if (p != null) vm.changePin(p)
        }
    }
}

@Composable
private fun SettingRow(
    label: String,
    value: String,
    focusRequester: FocusRequester? = null,
    cycle: Boolean = false,
    onPrev: () -> Unit = {},
    onNext: () -> Unit,
) {
    TvRow(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .padding(bottom = 6.dp)
            .onPreviewKeyEvent { e ->
                if (!cycle || !e.isDown()) {
                    false
                } else if (e.code() == AKey.KEYCODE_DPAD_RIGHT) {
                    onNext()
                    true
                } else if (e.code() == AKey.KEYCODE_DPAD_LEFT) {
                    onPrev()
                    true
                } else {
                    false
                }
            },
        idleColor = Palette.panel2,
        focusRequester = focusRequester,
        onClick = onNext,
    ) { f ->
        Text(
            label,
            color = Color.White,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 16.dp),
        )
        Text(
            if (cycle) "‹  $value  ›" else value,
            color = if (f) Color.White else LocalAccent.current,
            fontSize = 15.sp,
            maxLines = 1,
            modifier = Modifier.padding(end = 16.dp),
        )
    }
}

@Composable
private fun SettingsList(
    vm: AppViewModel,
    onClose: () -> Unit,
    onLanguageChanged: () -> Unit,
    onNewPin: () -> Unit,
    onLockedGroups: () -> Unit,
    onLog: () -> Unit,
    onAbout: () -> Unit,
    onHidden: () -> Unit,
    onRemote: () -> Unit,
    onPhone: () -> Unit,
) {
    val fr = remember { FocusRequester() }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { fr.focusSoon() }

    val on = stringResource(R.string.on)
    val off = stringResource(R.string.off)
    val langs = listOf("", "en", "bg")
    val langNames = listOf(stringResource(R.string.lang_system), "English", "Български")
    val scales = listOf(R.string.scale_fit, R.string.scale_zoom, R.string.scale_fill)
    val buffers = listOf(R.string.buffer_small, R.string.buffer_normal, R.string.buffer_large)

    fun cyc(i: Int, size: Int, d: Int) = (i + d).mod(size)

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .width(720.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 32.dp, bottom = 40.dp),
        ) {
            PanelTitle(stringResource(R.string.settings_title))

            val li = langs.indexOf(vm.language).coerceAtLeast(0)
            SettingRow(
                stringResource(R.string.set_language), langNames[li], focusRequester = fr, cycle = true,
                onPrev = {
                    vm.changeLanguage(langs[cyc(li, 3, -1)])
                    onLanguageChanged()
                },
                onNext = {
                    vm.changeLanguage(langs[cyc(li, 3, 1)])
                    onLanguageChanged()
                },
            )
            SettingRow(
                stringResource(R.string.set_theme), stringResource(AccentNames[vm.accent.coerceIn(0, AccentNames.lastIndex)]), cycle = true,
                onPrev = { vm.changeAccent(cyc(vm.accent, Accents.size, -1)) },
                onNext = { vm.changeAccent(cyc(vm.accent, Accents.size, 1)) },
            )
            SettingRow(
                stringResource(R.string.set_scale), stringResource(scales[vm.resize.coerceIn(0, 2)]), cycle = true,
                onPrev = { vm.changeResize(cyc(vm.resize, 3, -1)) },
                onNext = { vm.changeResize(cyc(vm.resize, 3, 1)) },
            )
            SettingRow(
                stringResource(R.string.set_buffer), stringResource(buffers[vm.bufferMode.coerceIn(0, 2)]), cycle = true,
                onPrev = { vm.changeBuffer(cyc(vm.bufferMode, 3, -1)) },
                onNext = { vm.changeBuffer(cyc(vm.bufferMode, 3, 1)) },
            )
            SettingRow(
                stringResource(R.string.set_invert), if (vm.invertZap) on else off, cycle = true,
                onPrev = { vm.changeInvertZap(!vm.invertZap) },
                onNext = { vm.changeInvertZap(!vm.invertZap) },
            )
            SettingRow(
                stringResource(R.string.set_autoplay), if (vm.autoplay) on else off, cycle = true,
                onPrev = { vm.changeAutoplay(!vm.autoplay) },
                onNext = { vm.changeAutoplay(!vm.autoplay) },
            )
            SettingRow(
                stringResource(R.string.set_epg_shift), stringResource(R.string.hours_short, vm.epgShift), cycle = true,
                onPrev = { vm.changeEpgShift((vm.epgShift - 1).coerceAtLeast(-12)) },
                onNext = { vm.changeEpgShift((vm.epgShift + 1).coerceAtMost(12)) },
            )
            SettingRow(
                stringResource(R.string.set_epg_update),
                if (vm.epgLoading) "…" else "",
                onNext = { vm.refreshEpg() },
            )
            SettingRow(
                stringResource(R.string.set_pin), if (vm.pinSet) on else off,
                onNext = {
                    if (vm.pinSet) vm.requirePin { vm.changePin("") } else onNewPin()
                },
            )
            SettingRow(
                stringResource(R.string.set_locked), "",
                onNext = {
                    if (!vm.pinSet) vm.showToast(R.string.pin_required_first) else vm.requirePin { onLockedGroups() }
                },
            )
            SettingRow(
                stringResource(R.string.hidden_title),
                "${vm.hiddenChannels().size + vm.hiddenGroups.size}",
                onNext = onHidden,
            )
            SettingRow(stringResource(R.string.remote_title), "${vm.keymap.size}", onNext = onRemote)
            SettingRow(stringResource(R.string.phone_title), "", onNext = onPhone)
            SettingRow(stringResource(R.string.set_log), "", onNext = onLog)
            if (com.yuzaas.iptvplayer.data.Updater.enabled) {
                SettingRow(
                    stringResource(R.string.update_auto), if (vm.autoUpdate) on else off, cycle = true,
                    onPrev = { vm.changeAutoUpdate(!vm.autoUpdate) },
                    onNext = { vm.changeAutoUpdate(!vm.autoUpdate) },
                )
                SettingRow(stringResource(R.string.update_check), "", onNext = { vm.checkForUpdate(manual = true) })
            }
            SettingRow(stringResource(R.string.set_about), BuildConfig.VERSION_NAME, onNext = onAbout)
        }
    }
}

@Composable
private fun LockedGroupsScreen(vm: AppViewModel, onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(Modifier.align(Alignment.TopCenter).width(720.dp).padding(top = 32.dp)) {
            PanelTitle(stringResource(R.string.set_locked))
            if (vm.groups.isEmpty()) {
                Text(stringResource(R.string.list_empty), color = Palette.sub, fontSize = 15.sp)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                itemsIndexed(vm.groups) { i, g ->
                    SettingRow(
                        label = groupLabel(g),
                        value = if (vm.isLockedGroup(g)) "🔒" else "",
                        focusRequester = if (i == 0) fr else null,
                        onNext = { vm.toggleLock(g) },
                    )
                }
            }
        }
    }
}

@Composable
private fun LogScreen(onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    val version = AppLog.version
    val lines = remember(version) { AppLog.snapshot().asReversed() }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(Modifier.fillMaxSize().padding(horizontal = 32.dp, vertical = 24.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                PanelTitle(stringResource(R.string.set_log), Modifier.weight(1f))
                TvButton(stringResource(R.string.log_clear), modifier = Modifier.width(160.dp), focusRequester = fr) {
                    AppLog.clear()
                }
            }
            Text(
                stringResource(R.string.log_file, AppLog.path),
                color = Palette.dim,
                fontSize = 12.sp,
                modifier = Modifier.padding(bottom = 8.dp),
            )
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
                itemsIndexed(lines) { _, line ->
                    val color = when {
                        line.contains(" E/") -> Color(0xFFF87171)
                        line.contains(" W/") -> Color(0xFFFBBF24)
                        else -> Palette.text
                    }
                    TvRow(modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp), onClick = {}) { f ->
                        Text(
                            line,
                            color = if (f) Color.White else color,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HiddenScreen(vm: AppViewModel, onClose: () -> Unit) {
    val fr = remember { FocusRequester() }
    BackHandler { onClose() }
    LaunchedEffect(Unit) { fr.focusSoon() }
    val groups = vm.hiddenGroups.toList().sorted()
    val chans = vm.hiddenChannels()
    val groupPrefix = stringResource(R.string.group_prefix)
    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(Modifier.align(Alignment.TopCenter).width(720.dp).padding(top = 32.dp)) {
            PanelTitle(stringResource(R.string.hidden_title))
            Text(stringResource(R.string.hidden_hint), color = Palette.sub, fontSize = 14.sp, modifier = Modifier.padding(bottom = 12.dp))
            if (groups.isEmpty() && chans.isEmpty()) {
                Text(stringResource(R.string.list_empty), color = Palette.sub, fontSize = 15.sp)
            }
            LazyColumn(contentPadding = PaddingValues(bottom = 32.dp)) {
                itemsIndexed(groups) { i, g ->
                    SettingRow(
                        label = "$groupPrefix: ${groupLabel(g)}",
                        value = "",
                        focusRequester = if (i == 0) fr else null,
                        onNext = { vm.setGroupHidden(g, false) },
                    )
                }
                itemsIndexed(chans) { i, c ->
                    SettingRow(
                        label = "${c.number}  ${c.name}",
                        value = groupLabel(c.group),
                        focusRequester = if (groups.isEmpty() && i == 0) fr else null,
                        onNext = { vm.setChannelHidden(c.id, false) },
                    )
                }
            }
        }
    }
}
