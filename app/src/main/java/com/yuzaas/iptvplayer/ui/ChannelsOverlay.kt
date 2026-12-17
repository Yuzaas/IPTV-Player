package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.G_ALL
import com.yuzaas.iptvplayer.G_FAV
import com.yuzaas.iptvplayer.G_RECENT
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.Channel
import com.yuzaas.iptvplayer.data.Programme

@Composable
fun ChannelsOverlay(vm: AppViewModel, startWithGroups: Boolean, onClose: () -> Unit) {
    var group by remember { mutableStateOf(vm.currentGroup) }
    var showGroups by remember { mutableStateOf(startWithGroups) }
    val baseList = remember(group, vm.channels, vm.favorites, vm.recent, vm.overrides) { vm.channelsIn(group) }
    var focused by remember { mutableStateOf<Channel?>(null) }
    val listState = rememberLazyListState()
    val itemFr = remember { FocusRequester() }
    var targetIdx by remember { mutableIntStateOf(-1) }
    var focusToken by remember { mutableIntStateOf(0) }
    val now by rememberNow(30_000)
    var menuFor by remember { mutableStateOf<Channel?>(null) }
    var renaming by remember { mutableStateOf<Channel?>(null) }
    var moving by remember { mutableStateOf<Channel?>(null) }
    val moveList = remember { mutableStateListOf<Channel>() }
    val scope = rememberCoroutineScope()

    val list: List<Channel> = if (moving != null) moveList else baseList

    fun finishMove() {
        if (moving != null) {
            vm.saveOrder(group, moveList.map { it.id })
            moving = null
        }
    }

    BackHandler {
        if (moving != null) {
            finishMove()
        } else if (showGroups && list.isNotEmpty()) {
            showGroups = false
            focusToken++
        } else {
            onClose()
        }
    }

    LaunchedEffect(group, focusToken, showGroups) {
        if (showGroups) return@LaunchedEffect
        if (list.isEmpty()) {
            showGroups = true
            return@LaunchedEffect
        }
        val idx = list.indexOfFirst { it.id == vm.current?.id }.let { if (it < 0) 0 else it }
        targetIdx = idx
        listState.scrollToItem((idx - 4).coerceAtLeast(0))
        itemFr.focusSoon()
    }

    Box(Modifier.fillMaxSize()) {
    Row(Modifier.fillMaxSize()) {
        if (showGroups) {
            GroupsColumn(
                vm = vm,
                selected = group,
                modifier = Modifier.width(250.dp),
                onPick = { g ->
                    vm.openGroup(g) {
                        group = g
                        showGroups = false
                        focusToken++
                    }
                },
            )
        }
        Column(
            Modifier
                .width(470.dp)
                .fillMaxHeight()
                .background(Palette.panel)
                .onPreviewKeyEvent { e ->
                    val mv = moving
                    if (mv != null) {
                        val idx = moveList.indexOfFirst { it.id == mv.id }
                        val code = e.code()
                        if (e.isOk()) {
                            if (!e.isDown()) finishMove()
                            true
                        } else if (code == AKey.KEYCODE_DPAD_UP || code == AKey.KEYCODE_DPAD_DOWN) {
                            if (e.isDown() && idx >= 0) {
                                val to = if (code == AKey.KEYCODE_DPAD_UP) idx - 1 else idx + 1
                                if (to in moveList.indices) {
                                    val item = moveList.removeAt(idx)
                                    moveList.add(to, item)
                                    targetIdx = to
                                    val vis = listState.layoutInfo.visibleItemsInfo
                                    if (vis.isNotEmpty() && (to <= vis.first().index || to >= vis.last().index)) {
                                        scope.launch { listState.scrollToItem((to - 4).coerceAtLeast(0)) }
                                    }
                                }
                            }
                            true
                        } else {
                            // left/right are blocked while moving
                            code == AKey.KEYCODE_DPAD_LEFT || code == AKey.KEYCODE_DPAD_RIGHT
                        }
                    } else if (e.isDown() && e.code() == AKey.KEYCODE_DPAD_LEFT && !showGroups) {
                        showGroups = true
                        true
                    } else {
                        false
                    }
                },
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    groupLabel(group),
                    color = Palette.text,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (moving != null) {
                    Text(stringResource(R.string.move_hint), color = LocalAccent.current, fontSize = 13.sp)
                    Spacer(Modifier.width(12.dp))
                }
                Text("${list.size}", color = Palette.dim, fontSize = 14.sp)
                Spacer(Modifier.width(16.dp))
                Text(Fmt.hm(now), color = Palette.sub, fontSize = 18.sp)
            }
            if (list.isEmpty()) {
                Text(
                    stringResource(R.string.list_empty),
                    color = Palette.sub,
                    fontSize = 15.sp,
                    modifier = Modifier.padding(20.dp),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                itemsIndexed(list, key = { _, c -> c.id }) { i, ch ->
                    ChannelItem(
                        vm = vm,
                        ch = ch,
                        now = now,
                        isCurrent = ch.id == vm.current?.id || ch.id == moving?.id,
                        focusRequester = if (i == targetIdx) itemFr else null,
                        onFocus = { focused = ch },
                        onLong = { menuFor = ch },
                        onClick = {
                            if (ch.id == vm.current?.id && vm.archive == null) {
                                onClose()
                            } else {
                                vm.play(ch, group)
                                onClose()
                            }
                        },
                    )
                }
            }
        }
        DetailPane(vm, focused, now, Modifier.weight(1f))
    }
    val m = menuFor
    if (m != null) {
        ChannelContextMenu(
            vm = vm,
            ch = m,
            onPlay = {
                vm.play(m, group)
                onClose()
            },
            onRename = { renaming = m },
            onMove = if (vm.canReorder(group)) {
                {
                    moveList.clear()
                    moveList.addAll(baseList)
                    moving = m
                }
            } else {
                null
            },
            onDismiss = {
                menuFor = null
                val idx = list.indexOfFirst { it.id == m.id }
                if (idx >= 0) {
                    targetIdx = idx
                    scope.launch { itemFr.focusSoon() }
                }
            },
            onArchive = onClose,
        )
    }
    val r = renaming
    if (r != null) {
        RenameDialog(
            current = r.name,
            original = vm.originalName(r.id),
            onSave = { vm.renameChannel(r, it) },
            onDismiss = {
                renaming = null
                val idx = list.indexOfFirst { it.id == r.id }
                if (idx >= 0) {
                    targetIdx = idx
                    scope.launch { itemFr.focusSoon() }
                }
            },
        )
    }
    }
}

/** Long-press menu for a channel (list and TV guide). */
@Composable
fun ChannelContextMenu(
    vm: AppViewModel,
    ch: Channel,
    onPlay: () -> Unit,
    onDismiss: () -> Unit,
    onArchive: () -> Unit,
    extra: List<MenuAction> = emptyList(),
    onRename: (() -> Unit)? = null,
    onMove: (() -> Unit)? = null,
) {
    val actions = ArrayList<MenuAction>()
    actions += MenuAction(stringResource(R.string.action_play), onPlay)
    actions += extra
    if (ch.hasArchive) {
        actions += MenuAction(stringResource(R.string.from_start)) {
            vm.watchFromStart(ch)
            onArchive()
        }
    }
    actions += MenuAction(stringResource(if (vm.isFavorite(ch)) R.string.fav_remove else R.string.fav_add)) {
        vm.toggleFavorite(ch)
    }
    if (onMove != null) actions += MenuAction(stringResource(R.string.move_channel), onMove)
    if (onRename != null) actions += MenuAction(stringResource(R.string.rename_channel), onRename)
    actions += MenuAction(stringResource(R.string.hide_channel)) { vm.setChannelHidden(ch.id, true) }
    actions += MenuAction(stringResource(R.string.hide_group) + ": " + groupLabel(ch.group)) { vm.setGroupHidden(ch.group, true) }
    val lockLabel = stringResource(if (vm.isLockedGroup(ch.group)) R.string.unlock_group else R.string.lock_group)
    val needPin = stringResource(R.string.pin_required_first)
    actions += MenuAction("$lockLabel: ${groupLabel(ch.group)}") {
        if (!vm.pinSet) vm.showToast(needPin) else vm.requirePin { vm.toggleLock(ch.group) }
    }
    ContextMenu(title = "${ch.number}  ${ch.name}", actions = actions, onDismiss = onDismiss)
}

@Composable
private fun GroupsColumn(vm: AppViewModel, selected: String, modifier: Modifier, onPick: (String) -> Unit) {
    val all = remember(vm.groups) { listOf(G_FAV, G_RECENT, G_ALL) + vm.groups }
    val counts = remember(vm.channels) { vm.channels.groupingBy { it.group }.eachCount() }
    val fr = remember { FocusRequester() }
    val st = rememberLazyListState()
    val selIdx = all.indexOf(selected).coerceAtLeast(0)
    LaunchedEffect(Unit) {
        st.scrollToItem((selIdx - 4).coerceAtLeast(0))
        fr.focusSoon()
    }
    Column(
        modifier
            .fillMaxHeight()
            .background(Color(0xF7080A0F))
            .padding(top = 18.dp),
    ) {
        Text(
            stringResource(R.string.groups),
            color = Palette.sub,
            fontSize = 14.sp,
            modifier = Modifier.padding(start = 20.dp, bottom = 10.dp),
        )
        LazyColumn(state = st, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 16.dp)) {
            itemsIndexed(all) { i, g ->
                val count = when (g) {
                    G_ALL -> vm.channels.size
                    G_FAV -> vm.favorites.size
                    G_RECENT -> vm.recent.size
                    else -> counts[g] ?: 0
                }
                TvRow(
                    modifier = Modifier.fillMaxWidth().height(46.dp).padding(horizontal = 8.dp, vertical = 2.dp),
                    selected = g == selected,
                    focusRequester = if (i == selIdx) fr else null,
                    onClick = { onPick(g) },
                ) { f ->
                    Text(
                        groupLabel(g),
                        color = if (f) Color.White else Palette.text,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(start = 12.dp),
                    )
                    if (vm.isLockedGroup(g)) Text("🔒", fontSize = 12.sp)
                    Text(
                        "$count",
                        color = if (f) Color.White else Palette.dim,
                        fontSize = 13.sp,
                        modifier = Modifier.padding(start = 6.dp, end = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun ChannelItem(
    vm: AppViewModel,
    ch: Channel,
    now: Long,
    isCurrent: Boolean,
    focusRequester: FocusRequester?,
    onFocus: () -> Unit,
    onLong: () -> Unit,
    onClick: () -> Unit,
) {
    val nn by produceState<Pair<Programme?, Programme?>>(Pair(null, null), ch.id, vm.epgVersion, now / 60_000) {
        value = vm.nowNext(ch)
    }
    val accent = LocalAccent.current
    TvRow(
        modifier = Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 8.dp, vertical = 2.dp),
        selected = isCurrent,
        focusRequester = focusRequester,
        onFocus = onFocus,
        onLongClick = onLong,
        onClick = onClick,
    ) { f ->
        Text(
            "${ch.number}",
            color = if (f) Color.White else Palette.sub,
            fontSize = 14.sp,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.width(54.dp),
        )
        Spacer(Modifier.width(10.dp))
        Logo(ch.logo, ch.name, Modifier.size(width = 58.dp, height = 40.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ch.name,
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (vm.isFavorite(ch)) Text("★", color = if (f) Color.White else accent, fontSize = 14.sp)
                if (ch.hasArchive) Text(" ↺", color = if (f) Color.White else Palette.sub, fontSize = 14.sp)
            }
            val cur = nn.first
            if (cur != null) {
                Text(
                    cur.title,
                    color = if (f) Color(0xE6FFFFFF) else Palette.sub,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(3.dp))
                ProgressLine(cur.progress(now), color = if (f) Color.White else accent)
            }
        }
    }
}

@Composable
private fun DetailPane(vm: AppViewModel, ch: Channel?, now: Long, modifier: Modifier) {
    Box(
        modifier
            .fillMaxHeight()
            .background(Brush.horizontalGradient(listOf(Color(0xD9000000), Color(0x33000000)))),
    ) {
        if (ch != null) {
            val progs by produceState(emptyList<Programme>(), ch.id, vm.epgVersion) {
                value = vm.programmes(ch, now, now + 8 * 3600_000L)
            }
            val cur = progs.firstOrNull { it.isLive(now) }
            val upcoming = progs.filter { it.start >= (cur?.stop ?: now) }.take(5)
            Column(Modifier.fillMaxSize().padding(start = 28.dp, end = 28.dp, top = 24.dp)) {
                Text(ch.name, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                Text(groupLabel(ch.group), color = Palette.sub, fontSize = 14.sp)
                if (ch.hasArchive) {
                    Text(androidx.compose.ui.res.pluralStringResource(R.plurals.archive_days, ch.catchupDays, ch.catchupDays), color = LocalAccent.current, fontSize = 13.sp)
                }
                Spacer(Modifier.height(18.dp))
                if (cur != null) {
                    Text(Fmt.range(cur.start, cur.stop), color = Palette.sub, fontSize = 14.sp)
                    Text(cur.title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Medium, maxLines = 2)
                    Spacer(Modifier.height(6.dp))
                    ProgressLine(cur.progress(now))
                    Spacer(Modifier.height(8.dp))
                    if (cur.desc.isNotBlank()) {
                        Text(cur.desc, color = Palette.sub, fontSize = 14.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(stringResource(R.string.no_programme), color = Palette.sub, fontSize = 15.sp)
                }
                if (upcoming.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    for (p in upcoming) {
                        Row(Modifier.padding(vertical = 3.dp)) {
                            Text(Fmt.hm(p.start), color = Palette.sub, fontSize = 14.sp, modifier = Modifier.width(56.dp))
                            Text(p.title, color = Palette.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RenameDialog(current: String, original: String, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf(current) }
    BackHandler { onDismiss() }
    Box(Modifier.fillMaxSize().background(Color(0x99000000)), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .width(480.dp)
                .background(Palette.panel2, androidx.compose.foundation.shape.RoundedCornerShape(12.dp))
                .padding(22.dp),
        ) {
            Text(stringResource(R.string.rename_channel), color = Palette.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
            Text(original, color = Palette.dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 10.dp))
            TvTextField(stringResource(R.string.form_name), text, { text = it }, Modifier.fillMaxWidth(), startEditing = true)
            Row(Modifier.padding(top = 16.dp), horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                TvButton(stringResource(R.string.form_save), modifier = Modifier.width(140.dp)) {
                    onSave(text)
                    onDismiss()
                }
                TvButton(stringResource(R.string.reset_name), modifier = Modifier.width(150.dp)) {
                    onSave("")
                    onDismiss()
                }
                TvButton(stringResource(R.string.form_cancel), modifier = Modifier.width(140.dp), onClick = onDismiss)
            }
        }
    }
}
