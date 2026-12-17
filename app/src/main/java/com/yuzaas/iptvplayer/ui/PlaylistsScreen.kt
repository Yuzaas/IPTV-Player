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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.Playlist
import com.yuzaas.iptvplayer.data.PlaylistType
import java.util.UUID

@Composable
fun PlaylistsScreen(vm: AppViewModel, onClose: () -> Unit) {
    var editing by remember { mutableStateOf<Playlist?>(null) }
    var creating by remember { mutableStateOf(false) }
    var phone by remember { mutableStateOf(false) }

    if (phone) {
        PhoneScreen(vm, onClose = { phone = false })
    } else if (creating || editing != null) {
        PlaylistForm(
            initial = editing,
            onSave = { p ->
                vm.savePlaylist(p)
                creating = false
                editing = null
            },
            onCancel = {
                creating = false
                editing = null
            },
        )
    } else {
        PlaylistList(vm, onClose, onAdd = { creating = true }, onEdit = { editing = it }, onPhone = { phone = true })
    }
}

@Composable
private fun PlaylistList(vm: AppViewModel, onClose: () -> Unit, onAdd: () -> Unit, onEdit: (Playlist) -> Unit, onPhone: () -> Unit) {
    val firstFr = remember { FocusRequester() }
    var confirmId by remember { mutableStateOf<String?>(null) }
    BackHandler { onClose() }
    LaunchedEffect(vm.playlists.size) { firstFr.focusSoon() }

    Box(Modifier.fillMaxSize().background(Palette.bg), contentAlignment = Alignment.Center) {
        if (vm.playlists.isEmpty()) {
            // First start: centered welcome card. "From phone" is first – typing URLs on a remote is painful.
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(640.dp).align(Alignment.TopCenter).padding(top = 64.dp),
            ) {
                AppLogo(height = 110.dp)
                Spacer(Modifier.height(64.dp))
                Text(stringResource(R.string.welcome_title), color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(8.dp))
                Text(
                    stringResource(R.string.playlist_empty_hint),
                    color = Palette.sub,
                    fontSize = 16.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    TvButton(stringResource(R.string.phone_add), modifier = Modifier.width(250.dp), focusRequester = firstFr, onClick = onPhone)
                    TvButton(stringResource(R.string.add_with_remote), modifier = Modifier.width(250.dp), onClick = onAdd)
                }
            }
        } else {
            Column(
                Modifier
                    .width(780.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 28.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 14.dp)) {
                    Text(stringResource(R.string.playlists_title), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    AppLogo(height = 30.dp)
                }
                vm.playlists.forEachIndexed { idx, p ->
                    val isActive = p.id == vm.active?.id
                    Row(
                        Modifier.fillMaxWidth().padding(bottom = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TvRow(
                            modifier = Modifier.weight(1f).height(52.dp),
                            selected = isActive,
                            idleColor = Palette.panel2,
                            focusRequester = if (idx == 0) firstFr else null,
                            onClick = {
                                vm.activate(p.id, force = false)
                                onClose()
                            },
                        ) { f ->
                            Column(Modifier.padding(horizontal = 14.dp)) {
                                Text(
                                    (if (isActive) "● " else "") + p.name,
                                    color = Color.White,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                val type = if (p.type == PlaylistType.XTREAM) stringResource(R.string.form_xtream) else stringResource(R.string.form_m3u)
                                val extra = if (isActive) "  •  " + androidx.compose.ui.res.pluralStringResource(R.plurals.playlist_channels, vm.channels.size, vm.channels.size) else ""
                                Text(type + extra, color = if (f) Color(0xE6FFFFFF) else Palette.sub, fontSize = 13.sp)
                            }
                        }
                        TvButton(stringResource(R.string.playlist_refresh), modifier = Modifier.width(112.dp)) {
                            if (isActive) vm.refreshActive() else vm.activate(p.id, force = true)
                        }
                        TvButton(stringResource(R.string.playlist_edit), modifier = Modifier.width(112.dp)) { onEdit(p) }
                        TvButton(
                            if (confirmId == p.id) stringResource(R.string.confirm) else stringResource(R.string.playlist_delete),
                            modifier = Modifier.width(112.dp),
                        ) {
                            if (confirmId == p.id) {
                                confirmId = null
                                vm.deletePlaylist(p.id)
                            } else {
                                confirmId = p.id
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton(stringResource(R.string.phone_add), modifier = Modifier.width(250.dp), onClick = onPhone)
                    TvButton("+  " + stringResource(R.string.add_with_remote), modifier = Modifier.width(250.dp), onClick = onAdd)
                }
            }
        }
    }
}

@Composable
private fun PlaylistForm(initial: Playlist?, onSave: (Playlist) -> Unit, onCancel: () -> Unit) {
    var type by remember { mutableStateOf(initial?.type ?: PlaylistType.M3U) }
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var user by remember { mutableStateOf(initial?.username ?: "") }
    var pass by remember { mutableStateOf(initial?.password ?: "") }
    var epg by remember { mutableStateOf(initial?.epgUrl ?: "") }
    var ua by remember { mutableStateOf(initial?.userAgent ?: "") }
    var hls by remember { mutableStateOf(initial?.xtreamHls ?: false) }
    var error by remember { mutableStateOf(false) }
    val firstFr = remember { FocusRequester() }

    BackHandler { onCancel() }
    LaunchedEffect(Unit) { firstFr.focusSoon() }

    val gap = Modifier.fillMaxWidth().padding(top = 12.dp)

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        Column(
            Modifier
                .align(Alignment.TopCenter)
                .width(720.dp)
                .verticalScroll(rememberScrollState())
                .padding(top = 32.dp, bottom = 40.dp),
        ) {
            PanelTitle(stringResource(if (initial == null) R.string.playlist_add else R.string.playlist_edit))
            Text(stringResource(R.string.form_type), color = Palette.sub, fontSize = 13.sp, modifier = Modifier.padding(bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(
                    stringResource(R.string.form_m3u),
                    modifier = Modifier.width(220.dp),
                    selected = type == PlaylistType.M3U,
                    focusRequester = firstFr,
                ) { type = PlaylistType.M3U }
                TvButton(
                    stringResource(R.string.form_xtream),
                    modifier = Modifier.width(220.dp),
                    selected = type == PlaylistType.XTREAM,
                ) { type = PlaylistType.XTREAM }
            }
            TvTextField(stringResource(R.string.form_name), name, { name = it }, gap)
            TvTextField(
                stringResource(if (type == PlaylistType.M3U) R.string.form_url else R.string.form_server),
                url,
                { url = it },
                gap,
                keyboardType = KeyboardType.Uri,
            )
            if (type == PlaylistType.XTREAM) {
                TvTextField(stringResource(R.string.form_user), user, { user = it }, gap)
                TvTextField(stringResource(R.string.form_pass), pass, { pass = it }, gap, password = true, keyboardType = KeyboardType.Password)
                Text(
                    stringResource(R.string.form_format),
                    color = Palette.sub,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TvButton("MPEG-TS", modifier = Modifier.width(160.dp), selected = !hls) { hls = false }
                    TvButton("HLS (m3u8)", modifier = Modifier.width(160.dp), selected = hls) { hls = true }
                }
            }
            TvTextField(stringResource(R.string.form_epg), epg, { epg = it }, gap, keyboardType = KeyboardType.Uri)
            TvTextField(stringResource(R.string.form_ua), ua, { ua = it }, gap)
            if (error) {
                Text(
                    stringResource(R.string.form_required),
                    color = Color(0xFFEF4444),
                    fontSize = 14.sp,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TvButton(stringResource(R.string.form_save), modifier = Modifier.width(180.dp)) {
                    val missing = url.isBlank() ||
                        (type == PlaylistType.XTREAM && (user.isBlank() || pass.isBlank()))
                    if (missing) {
                        error = true
                    } else {
                        val cleanUrl = url.trim()
                        val host = runCatching { java.net.URI(cleanUrl).host }.getOrNull()
                        onSave(
                            Playlist(
                                id = initial?.id ?: UUID.randomUUID().toString().replace("-", "").take(12),
                                name = name.trim().ifBlank { host ?: "Playlist" },
                                type = type,
                                url = cleanUrl,
                                username = user.trim(),
                                password = pass.trim(),
                                epgUrl = epg.trim(),
                                userAgent = ua.trim(),
                                xtreamHls = hls,
                            )
                        )
                    }
                }
                TvButton(stringResource(R.string.form_cancel), modifier = Modifier.width(180.dp), onClick = onCancel)
            }
        }
    }
}
