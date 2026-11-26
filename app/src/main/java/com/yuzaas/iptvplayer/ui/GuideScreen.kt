package com.yuzaas.iptvplayer.ui

import android.view.KeyEvent as AKey
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.data.Channel
import com.yuzaas.iptvplayer.data.Programme

private const val SLOT = 30 * 60_000L
private const val SLOTS = 4
private const val WINDOW = SLOTS * SLOT
private const val DAY = 24 * 3600_000L
private val CH_W = 240.dp

// Live picture-in-picture window in the guide header (MainScreen moves the player there)
val GUIDE_PIP_W = 272.dp
val GUIDE_PIP_H = 153.dp
val GUIDE_PIP_TOP = 8.dp
val GUIDE_PIP_END = 12.dp
private val HEADER_H = 170.dp

private fun floorSlot(t: Long): Long = t - (t % SLOT)

private data class Block(val start: Long, val end: Long, val prog: Programme?)

private fun buildBlocks(progs: List<Programme>, ws: Long, we: Long): List<Block> {
    val out = ArrayList<Block>()
    var t = ws
    for (p in progs.sortedBy { it.start }) {
        val s = maxOf(p.start, ws)
        val e = minOf(p.stop, we)
        if (e <= t) continue
        // swallow tiny gaps (< 1 min) between programmes
        val s2 = if (s - t in 1 until 60_000) t else maxOf(s, t)
        if (s2 > t) out += Block(t, s2, null)
        out += Block(s2, e, p)
        t = e
        if (t >= we) break
    }
    if (t < we) out += Block(t, we, null)
    return out
}

@Composable
fun GuideScreen(vm: AppViewModel, onClose: () -> Unit, onMenu: () -> Unit) {
    val group = vm.currentGroup
    val list = remember(group, vm.channels, vm.favorites) { vm.channelsIn(group).ifEmpty { vm.channels } }
    val now by rememberNow(30_000)
    var windowStart by remember { mutableLongStateOf(floorSlot(System.currentTimeMillis())) }
    val windowEnd = windowStart + WINDOW
    var header by remember { mutableStateOf<Pair<Channel, Programme?>?>(null) }
    val startRow = remember { list.indexOfFirst { it.id == vm.current?.id }.coerceAtLeast(0) }
    var pending by remember { mutableStateOf<Pair<Int, Long>?>(Pair(startRow, System.currentTimeMillis())) }
    val listState = rememberLazyListState()
    // long-press menu: channel, programme (nullable), row, block start
    var menu by remember { mutableStateOf<GuideMenu?>(null) }

    BackHandler { onClose() }
    LaunchedEffect(Unit) { listState.scrollToItem((startRow - 3).coerceAtLeast(0)) }

    fun click(ch: Channel, p: Programme?, bs: Long, be: Long) {
        val n = System.currentTimeMillis()
        if (p == null) {
            if (n in bs until be) {
                vm.play(ch, group)
                onClose()
            } else {
                vm.showToast(R.string.no_programme)
            }
        } else if (p.isLive(n)) {
            vm.play(ch, group)
            onClose()
        } else if (p.stop <= n) {
            if (vm.canPlayArchive(ch, p, n)) {
                vm.playArchive(ch, p)
                onClose()
            } else {
                vm.showToast(R.string.no_archive)
            }
        } else {
            vm.showToast(R.string.not_started)
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().height(HEADER_H)) {
            Box(Modifier.weight(1f).fillMaxHeight().background(Palette.bg)) {
                GuideHeader(header, onMenu)
            }
            // transparent hole: the live video is drawn here by MainScreen
            Spacer(Modifier.width(GUIDE_PIP_W + GUIDE_PIP_END + 12.dp))
        }
        Row(Modifier.fillMaxWidth().height(30.dp).background(Palette.bg), verticalAlignment = Alignment.CenterVertically) {
            Text(
                Fmt.day(windowStart),
                color = LocalAccent.current,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.width(CH_W).padding(start = 16.dp),
            )
            for (i in 0 until SLOTS) {
                Text(
                    Fmt.hm(windowStart + i * SLOT),
                    color = Palette.sub,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
            }
        }
        BoxWithConstraints(Modifier.fillMaxSize().background(Palette.bg)) {
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(list, key = { _, c -> c.id }) { i, ch ->
                    GuideRow(
                        vm = vm,
                        ch = ch,
                        row = i,
                        ws = windowStart,
                        we = windowEnd,
                        now = now,
                        pending = pending,
                        onPendingDone = { pending = null },
                        onFocusProg = { p -> header = Pair(ch, p) },
                        onShift = { dir, t ->
                            val ns = windowStart + dir * SLOT
                            if (ns >= floorSlot(now - 7 * DAY) && ns <= now + 7 * DAY) {
                                windowStart = ns
                                pending = Pair(i, t)
                                true
                            } else {
                                false
                            }
                        },
                        onClick = { p, bs, be -> click(ch, p, bs, be) },
                        onLong = { p, bs -> menu = GuideMenu(ch, p, i, bs) },
                    )
                }
            }
            if (now >= windowStart && now < windowEnd) {
                val area = maxWidth - CH_W
                val x = CH_W + area * ((now - windowStart).toFloat() / WINDOW)
                Box(
                    Modifier
                        .offset(x = x)
                        .width(2.dp)
                        .fillMaxHeight()
                        .background(LocalAccent.current.copy(alpha = 0.55f)),
                )
            }
        }
    }
    val m = menu
    if (m != null) {
        val p = m.prog
        val n = System.currentTimeMillis()
        val extra = ArrayList<MenuAction>()
        if (p != null && p.stop <= n && vm.canPlayArchive(m.ch, p, n)) {
            extra += MenuAction(stringResource(R.string.action_watch_archive) + ": " + p.title) {
                vm.playArchive(m.ch, p)
                onClose()
            }
        }
        ChannelContextMenu(
            vm = vm,
            ch = m.ch,
            onPlay = {
                vm.play(m.ch, group)
                onClose()
            },
            onDismiss = {
                menu = null
                pending = Pair(m.row, m.blockStart)
            },
            onArchive = onClose,
            extra = extra,
        )
    }
    }
}

private class GuideMenu(val ch: Channel, val prog: Programme?, val row: Int, val blockStart: Long)

@Composable
private fun GuideHeader(h: Pair<Channel, Programme?>?, onMenu: () -> Unit) {
    Row(Modifier.fillMaxSize().padding(start = 24.dp, end = 12.dp, top = 12.dp, bottom = 8.dp)) {
        Column(Modifier.weight(1f)) {
            if (h != null) {
                val ch = h.first
                val p = h.second
                Text(ch.name, color = Palette.sub, fontSize = 14.sp, maxLines = 1)
                if (p != null) {
                    Text(
                        p.title,
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        "${Fmt.day(p.start)}   ${Fmt.range(p.start, p.stop)}",
                        color = Palette.sub,
                        fontSize = 14.sp,
                    )
                    if (p.desc.isNotBlank()) {
                        Text(p.desc, color = Palette.sub, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                } else {
                    Text(stringResource(R.string.no_programme), color = Palette.text, fontSize = 20.sp)
                }
            } else {
                Text(stringResource(R.string.menu_guide), color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        TvButton("☰  " + stringResource(R.string.menu_title), modifier = Modifier.width(130.dp), onClick = onMenu)
    }
}

@Composable
private fun GuideRow(
    vm: AppViewModel,
    ch: Channel,
    row: Int,
    ws: Long,
    we: Long,
    now: Long,
    pending: Pair<Int, Long>?,
    onPendingDone: () -> Unit,
    onFocusProg: (Programme?) -> Unit,
    onShift: (Int, Long) -> Boolean,
    onClick: (Programme?, Long, Long) -> Unit,
    onLong: (Programme?, Long) -> Unit,
) {
    var progs by remember(ch.id) { mutableStateOf<List<Programme>>(emptyList()) }
    var loadedWs by remember(ch.id) { mutableLongStateOf(-1L) }
    LaunchedEffect(ch.id, ws, vm.epgVersion) {
        progs = vm.programmes(ch, ws, we)
        loadedWs = ws
    }
    val blocks = remember(progs, ws) { buildBlocks(progs, ws, we) }
    val frs = remember(blocks) { List(blocks.size) { FocusRequester() } }

    LaunchedEffect(pending, loadedWs, blocks) {
        val p = pending ?: return@LaunchedEffect
        if (p.first != row || loadedWs != ws || blocks.isEmpty()) return@LaunchedEffect
        var idx = blocks.indexOfFirst { p.second >= it.start && p.second < it.end }
        if (idx < 0) idx = if (p.second < ws) 0 else blocks.lastIndex
        frs[idx].focusSoon()
        onPendingDone()
    }

    Row(Modifier.fillMaxWidth().height(54.dp).padding(vertical = 1.dp)) {
        Row(
            Modifier.width(CH_W).fillMaxHeight().padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("${ch.number}", color = Palette.sub, fontSize = 12.sp, maxLines = 1, softWrap = false, modifier = Modifier.width(48.dp))
            Logo(ch.logo, ch.name, Modifier.size(width = 46.dp, height = 32.dp))
            Spacer(Modifier.width(8.dp))
            Text(ch.name, color = Palette.text, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        blocks.forEachIndexed { bi, b ->
            val p = b.prog
            val live = now >= b.start && now < b.end
            val past = b.end <= now
            TvRow(
                modifier = Modifier
                    .weight((b.end - b.start).toFloat())
                    .fillMaxHeight()
                    .padding(horizontal = 1.dp)
                    .onPreviewKeyEvent { e ->
                        if (!e.isDown()) {
                            false
                        } else if (e.code() == AKey.KEYCODE_DPAD_RIGHT && bi == blocks.lastIndex) {
                            onShift(1, we)
                        } else if (e.code() == AKey.KEYCODE_DPAD_LEFT && bi == 0) {
                            onShift(-1, ws - 1)
                        } else {
                            false
                        }
                    },
                shape = RoundedCornerShape(3.dp),
                selected = live,
                idleColor = if (past) Palette.past else Palette.live,
                focusRequester = frs[bi],
                onFocus = { onFocusProg(p) },
                onClick = { onClick(p, b.start, b.end) },
                onLongClick = { onLong(p, b.start) },
            ) { f ->
                val archiveMark = if (p != null && past && vm.canPlayArchive(ch, p, now)) "↺ " else ""
                Text(
                    archiveMark + (p?.title ?: stringResource(R.string.no_programme)),
                    color = when {
                        f -> Color.White
                        past -> Palette.dim
                        else -> Palette.text
                    },
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp),
                )
            }
        }
    }
}
