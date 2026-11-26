package com.yuzaas.iptvplayer.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.yuzaas.iptvplayer.AppLog
import com.yuzaas.iptvplayer.AppViewModel
import com.yuzaas.iptvplayer.R
import com.yuzaas.iptvplayer.VodPlay
import com.yuzaas.iptvplayer.data.Episode
import com.yuzaas.iptvplayer.data.SeriesInfo
import com.yuzaas.iptvplayer.data.VodCategory
import com.yuzaas.iptvplayer.data.VodDetails
import com.yuzaas.iptvplayer.data.VodItem
import com.yuzaas.iptvplayer.data.VodKind

/** Result wrapper for async loads in the VOD screens. */
private sealed class Load<out T> {
    object Loading : Load<Nothing>()
    data class Ok<T>(val value: T) : Load<T>()
    data class Err(val message: String) : Load<Nothing>()
}

/** Open item survives playback so Back returns to the same details page. */
private val openItems = HashMap<VodKind, VodItem?>()

@Composable
fun VodScreen(vm: AppViewModel, kind: VodKind, onClose: () -> Unit) {
    val repo = vm.vod()
    val title = stringResource(if (kind == VodKind.MOVIE) R.string.menu_movies else R.string.menu_series)
    if (repo == null) {
        val fr = remember { FocusRequester() }
        BackHandler { onClose() }
        LaunchedEffect(Unit) { fr.focusSoon() }
        Box(Modifier.fillMaxSize().background(Palette.bg), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(title, color = Palette.text, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                Text(stringResource(R.string.vod_xtream_only), color = Palette.sub, fontSize = 16.sp)
                Spacer(Modifier.height(20.dp))
                TvButton(stringResource(R.string.fb_close), modifier = Modifier.width(200.dp), focusRequester = fr, onClick = onClose)
            }
        }
        return
    }

    var open by remember { mutableStateOf(openItems[kind]) }
    var focusToken by remember { mutableIntStateOf(0) }

    val cats by produceState<Load<List<VodCategory>>>(Load.Loading, repo, kind) {
        value = try {
            Load.Ok(repo.categories(kind))
        } catch (e: Exception) {
            AppLog.e("VOD", "categories failed", e)
            Load.Err(AppLog.mask(e.message ?: e.javaClass.simpleName))
        }
    }

    BackHandler {
        if (open != null) {
            open = null
            openItems[kind] = null
            focusToken++
        } else {
            onClose()
        }
    }

    Box(Modifier.fillMaxSize().background(Palette.bg)) {
        val c = cats
        when (c) {
            is Load.Loading -> Centered { CircularProgressIndicator(color = LocalAccent.current) }
            is Load.Err -> Centered { Text(stringResource(R.string.vod_error, c.message), color = Palette.sub, fontSize = 16.sp) }
            is Load.Ok -> {
                if (c.value.isEmpty()) {
                    Centered { Text(stringResource(R.string.list_empty), color = Palette.sub, fontSize = 16.sp) }
                } else {
                    val o = open
                    if (o != null) {
                        DetailsPane(vm, o, onPlayStarted = onClose)
                    } else {
                        BrowsePane(vm, kind, title, c.value, focusToken, onOpen = {
                            openItems[kind] = it
                            open = it
                        })
                    }
                }
            }
        }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { content() }
}

// ------------------------------------------------------------------ browse

@Composable
private fun BrowsePane(
    vm: AppViewModel,
    kind: VodKind,
    title: String,
    cats: List<VodCategory>,
    focusToken: Int,
    onOpen: (VodItem) -> Unit,
) {
    val repo = vm.vod() ?: return
    val selected = vm.vodCategory[kind] ?: cats.first().id
    val catFr = remember { FocusRequester() }
    val itemFr = remember { FocusRequester() }
    var lastIndex by remember { mutableIntStateOf(0) }
    val gridState = rememberLazyGridState()
    val catState = rememberLazyListState()
    val selIdx = cats.indexOfFirst { it.id == selected }.coerceAtLeast(0)

    val items by produceState<Load<List<VodItem>>>(Load.Loading, selected) {
        value = try {
            Load.Ok(repo.items(kind, selected))
        } catch (e: Exception) {
            AppLog.e("VOD", "items failed", e)
            Load.Err(AppLog.mask(e.message ?: e.javaClass.simpleName))
        }
    }

    LaunchedEffect(focusToken) {
        if (focusToken > 0 && items is Load.Ok) {
            itemFr.focusSoon()
        } else {
            catState.scrollToItem((selIdx - 4).coerceAtLeast(0))
            catFr.focusSoon()
        }
    }

    Row(Modifier.fillMaxSize()) {
        Column(Modifier.width(270.dp).fillMaxHeight().background(Color(0xF7080A0F)).padding(top = 20.dp)) {
            Text(title, color = Palette.text, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 20.dp, bottom = 12.dp))
            LazyColumn(state = catState, contentPadding = PaddingValues(bottom = 16.dp)) {
                itemsIndexed(cats, key = { _, c -> c.id }) { i, cat ->
                    TvRow(
                        modifier = Modifier.fillMaxWidth().height(44.dp).padding(horizontal = 8.dp, vertical = 2.dp),
                        selected = cat.id == selected,
                        focusRequester = if (i == selIdx) catFr else null,
                        onFocus = {
                            if (vm.vodCategory[kind] != cat.id) {
                                vm.vodCategory[kind] = cat.id
                                lastIndex = 0
                            }
                        },
                        onClick = { itemFr.requestFocusSafe() },
                    ) { f ->
                        Text(
                            cat.name,
                            color = if (f) Color.White else Palette.text,
                            fontSize = 15.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 12.dp),
                        )
                    }
                }
            }
        }
        Box(Modifier.weight(1f).fillMaxHeight()) {
            val it = items
            when (it) {
                is Load.Loading -> Centered { CircularProgressIndicator(color = LocalAccent.current) }
                is Load.Err -> Centered { Text(stringResource(R.string.vod_error, it.message), color = Palette.sub, fontSize = 16.sp) }
                is Load.Ok -> {
                    if (it.value.isEmpty()) {
                        Centered { Text(stringResource(R.string.list_empty), color = Palette.sub, fontSize = 16.sp) }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(132.dp),
                            state = gridState,
                            contentPadding = PaddingValues(20.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            itemsIndexed(it.value, key = { _, v -> v.id }) { i, v ->
                                PosterCard(
                                    item = v,
                                    focusRequester = if (i == lastIndex.coerceAtMost(it.value.lastIndex)) itemFr else null,
                                    onFocus = { lastIndex = i },
                                    onClick = { onOpen(v) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun FocusRequester.requestFocusSafe() {
    runCatching { requestFocus() }
}

@Composable
private fun PosterCard(item: VodItem, focusRequester: FocusRequester?, onFocus: () -> Unit, onClick: () -> Unit) {
    TvRow(
        modifier = Modifier.width(132.dp).height(236.dp),
        focusRequester = focusRequester,
        shape = RoundedCornerShape(8.dp),
        idleColor = Color(0x14FFFFFF),
        onFocus = onFocus,
        onClick = onClick,
    ) { f ->
        Column(Modifier.fillMaxSize().padding(4.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(184.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Palette.panel2),
                contentAlignment = Alignment.Center,
            ) {
                if (item.poster.isNotBlank()) {
                    AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text(item.name.take(2).uppercase(), color = Palette.sub, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                }
                if (item.rating.isNotBlank() && item.rating != "0") {
                    Text(
                        "★ ${item.rating.take(3)}",
                        color = Color.White,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .background(Color(0xB3000000), RoundedCornerShape(4.dp))
                            .padding(horizontal = 5.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(5.dp))
            Text(
                item.name,
                color = if (f) Color.White else Palette.text,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 16.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// ------------------------------------------------------------------ details

@Composable
private fun DetailsPane(vm: AppViewModel, item: VodItem, onPlayStarted: () -> Unit) {
    val repo = vm.vod() ?: return
    val playFr = remember { FocusRequester() }
    val movie = item.kind == VodKind.MOVIE

    val movieInfo by produceState<Load<VodDetails>>(Load.Loading, item.id) {
        if (!movie) return@produceState
        value = try {
            Load.Ok(repo.movieDetails(item))
        } catch (e: Exception) {
            AppLog.e("VOD", "details failed", e)
            Load.Err(AppLog.mask(e.message ?: ""))
        }
    }
    val seriesInfo by produceState<Load<SeriesInfo>>(Load.Loading, item.id) {
        if (movie) return@produceState
        value = try {
            Load.Ok(repo.seriesInfo(item))
        } catch (e: Exception) {
            AppLog.e("VOD", "series info failed", e)
            Load.Err(AppLog.mask(e.message ?: ""))
        }
    }
    val details: VodDetails? = if (movie) (movieInfo as? Load.Ok)?.value else (seriesInfo as? Load.Ok<SeriesInfo>)?.value?.details
    val loadError = (if (movie) movieInfo else seriesInfo) as? Load.Err

    Box(Modifier.fillMaxSize()) {
        val backdrop = details?.backdrop.orEmpty().ifBlank { item.poster }
        if (backdrop.isNotBlank()) {
            AsyncImage(model = backdrop, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), alpha = 0.25f)
        }
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(Palette.bg, Color(0xCC0B0D12), Color(0x660B0D12)))))
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 36.dp)) {
            Box(Modifier.width(210.dp).height(315.dp).clip(RoundedCornerShape(10.dp)).background(Palette.panel2)) {
                if (item.poster.isNotBlank()) {
                    AsyncImage(model = item.poster, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
            Spacer(Modifier.width(32.dp))
            Column(Modifier.weight(1f)) {
                Text(item.name, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val meta = listOfNotNull(
                    (details?.year ?: item.year).takeIf { it.isNotBlank() },
                    details?.genre?.takeIf { it.isNotBlank() },
                    details?.duration?.takeIf { it.isNotBlank() },
                    (details?.rating ?: item.rating).takeIf { it.isNotBlank() && it != "0" }?.let { "★ ${it.take(3)}" },
                ).joinToString("  ·  ")
                if (meta.isNotBlank()) Text(meta, color = Palette.sub, fontSize = 15.sp, modifier = Modifier.padding(top = 4.dp))
                if (loadError != null) Text(stringResource(R.string.vod_error, loadError.message), color = Palette.sub, fontSize = 14.sp)
                if (!details?.plot.isNullOrBlank()) {
                    Text(details!!.plot, color = Palette.text, fontSize = 15.sp, maxLines = 5, overflow = TextOverflow.Ellipsis, lineHeight = 22.sp, modifier = Modifier.padding(top = 12.dp))
                }
                if (!details?.cast.isNullOrBlank()) {
                    Text(details!!.cast, color = Palette.dim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 8.dp))
                }
                Spacer(Modifier.height(18.dp))
                if (movie) {
                    MovieButtons(vm, item, details, playFr, onPlayStarted)
                } else {
                    val si = (seriesInfo as? Load.Ok<SeriesInfo>)?.value
                    if (si == null && loadError == null) CircularProgressIndicator(color = LocalAccent.current, modifier = Modifier.size(36.dp))
                    if (si != null) SeriesEpisodes(vm, item, si, playFr, onPlayStarted)
                }
            }
        }
    }
}

private fun mmss(ms: Long): String = Fmt.duration(ms)

@Composable
private fun MovieButtons(vm: AppViewModel, item: VodItem, details: VodDetails?, fr: FocusRequester, onPlayStarted: () -> Unit) {
    val repo = vm.vod() ?: return
    val key = "movie:${item.id}"
    val progress by produceState<Pair<Long, Long>?>(null, key) { value = vm.vodProgress(key) }
    LaunchedEffect(Unit) { fr.focusSoon() }
    val ext = details?.ext?.ifBlank { null } ?: item.ext
    val p = progress
    val resumable = p != null && p.first > 60_000 && p.second - p.first > 60_000
    fun start(at: Long) {
        vm.playVod(VodPlay(item.name, details?.year ?: "", key, repo.movieUrl(item, ext), item.kind.name), at)
        onPlayStarted()
    }
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (resumable) {
            TvButton(stringResource(R.string.resume_from, mmss(p!!.first)), modifier = Modifier.width(240.dp), focusRequester = fr) { start(p.first) }
            TvButton(stringResource(R.string.from_beginning), modifier = Modifier.width(200.dp)) { start(0) }
        } else {
            TvButton(stringResource(R.string.action_play), modifier = Modifier.width(200.dp), focusRequester = fr) { start(0) }
        }
    }
}

@Composable
private fun SeriesEpisodes(vm: AppViewModel, item: VodItem, info: SeriesInfo, fr: FocusRequester, onPlayStarted: () -> Unit) {
    val repo = vm.vod() ?: return
    val seasons = info.seasons.keys.toList()
    if (seasons.isEmpty()) {
        Text(stringResource(R.string.list_empty), color = Palette.sub, fontSize = 15.sp)
        return
    }
    var season by remember(item.id) { mutableIntStateOf(seasons.first()) }
    LaunchedEffect(Unit) { fr.focusSoon() }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 12.dp)) {
        itemsIndexed(seasons) { i, s ->
            TvButton(
                stringResource(R.string.season_n, s),
                modifier = Modifier.width(130.dp),
                selected = s == season,
                focusRequester = if (i == 0) fr else null,
            ) { season = s }
        }
    }
    val eps = info.seasons[season].orEmpty()
    LazyColumn(contentPadding = PaddingValues(bottom = 24.dp)) {
        itemsIndexed(eps, key = { _, e -> e.id }) { _, ep ->
            EpisodeRow(vm, item, ep, onPlay = { at ->
                val sub = "S%02dE%02d %s".format(ep.season, ep.number, ep.title)
                vm.playVod(VodPlay(item.name, sub, "ep:${ep.id}", repo.episodeUrl(ep), item.kind.name), at)
                onPlayStarted()
            })
        }
    }
}

@Composable
private fun EpisodeRow(vm: AppViewModel, series: VodItem, ep: Episode, onPlay: (Long) -> Unit) {
    val key = "ep:${ep.id}"
    val progress by produceState<Pair<Long, Long>?>(null, key) { value = vm.vodProgress(key) }
    val p = progress
    val resumeAt = if (p != null && p.first > 60_000 && p.second - p.first > 60_000) p.first else 0L
    TvRow(
        modifier = Modifier.fillMaxWidth().height(58.dp).padding(bottom = 4.dp),
        idleColor = Color(0x14FFFFFF),
        onClick = { onPlay(resumeAt) },
    ) { f ->
        Text(
            "E%02d".format(ep.number),
            color = if (f) Color.White else LocalAccent.current,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.width(64.dp).padding(start = 14.dp),
        )
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                ep.title.ifBlank { series.name },
                color = Color.White,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (p != null && p.second > 0) {
                Spacer(Modifier.height(4.dp))
                ProgressLine(p.first.toFloat() / p.second, color = if (f) Color.White else LocalAccent.current)
            }
        }
        if (ep.duration.isNotBlank()) {
            Text(ep.duration, color = if (f) Color.White else Palette.dim, fontSize = 13.sp, modifier = Modifier.padding(end = 14.dp))
        }
    }
}
