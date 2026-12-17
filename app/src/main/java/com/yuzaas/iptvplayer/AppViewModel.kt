package com.yuzaas.iptvplayer

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yuzaas.iptvplayer.data.Catchup
import com.yuzaas.iptvplayer.data.Channel
import com.yuzaas.iptvplayer.data.ChannelOverride
import com.yuzaas.iptvplayer.data.Http
import com.yuzaas.iptvplayer.data.Playlist
import com.yuzaas.iptvplayer.data.Prefs
import com.yuzaas.iptvplayer.data.Programme
import com.yuzaas.iptvplayer.data.Repository
import com.yuzaas.iptvplayer.data.Updater
import com.yuzaas.iptvplayer.data.PlaylistType
import com.yuzaas.iptvplayer.data.VodKind
import com.yuzaas.iptvplayer.data.VodRepository
import com.yuzaas.iptvplayer.player.PlayerController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

const val G_FAV = "\u0001fav"
const val G_RECENT = "\u0001recent"
const val G_ALL = "\u0001all"

private const val TAG = "App"
private const val BACKGROUND_DELAY_MS = 5_000L
/** Bump when the terms change materially: users are asked to accept again. */
const val TERMS_VERSION = 1

data class ToastMsg(val text: String, val id: Long = System.nanoTime())
data class ArchiveInfo(val channel: Channel, val programme: Programme)

/** A movie or an episode that is playing now. key = resume-position key. */
data class VodPlay(val title: String, val subtitle: String, val key: String, val url: String, val origin: String)

class AppViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = Prefs(app)
    val repo = Repository(app, prefs)
    val ctl = PlayerController(app, prefs.buffer)
    val recorder = com.yuzaas.iptvplayer.player.Recorder(app, viewModelScope)

    var playlists by mutableStateOf(prefs.playlists())
        private set
    var active by mutableStateOf<Playlist?>(null)
        private set
    /** Visible channels: hidden ones removed, custom names applied. */
    var channels by mutableStateOf<List<Channel>>(emptyList())
        private set
    /** Raw playlist as downloaded. */
    var allChannels by mutableStateOf<List<Channel>>(emptyList())
        private set
    var hiddenGroups by mutableStateOf<Set<String>>(emptySet())
        private set
    var overrides by mutableStateOf<Map<String, ChannelOverride>>(emptyMap())
        private set
    var groups by mutableStateOf<List<String>>(emptyList())
        private set
    var favorites by mutableStateOf<List<String>>(emptyList())
        private set
    var recent by mutableStateOf<List<String>>(emptyList())
        private set
    var locked by mutableStateOf<Set<String>>(emptySet())
        private set
    var loading by mutableStateOf(false)
        private set
    var epgLoading by mutableStateOf(false)
        private set
    var epgVersion by mutableIntStateOf(0)
        private set
    var current by mutableStateOf<Channel?>(null)
        private set
    var currentGroup by mutableStateOf(G_ALL)
        private set
    var archive by mutableStateOf<ArchiveInfo?>(null)
        private set
    var toast by mutableStateOf<ToastMsg?>(null)
        private set
    var pinPrompt by mutableStateOf<(() -> Unit)?>(null)
        private set

    // settings mirrored as state
    var accent by mutableIntStateOf(prefs.accent)
        private set
    var resize by mutableIntStateOf(prefs.resize)
        private set
    var bufferMode by mutableIntStateOf(prefs.buffer)
        private set
    var invertZap by mutableStateOf(prefs.invertZap)
        private set
    var autoplay by mutableStateOf(prefs.autoplay)
        private set
    var epgShift by mutableIntStateOf(prefs.epgShift)
        private set
    var pinSet by mutableStateOf(prefs.pin.isNotEmpty())
        private set
    var termsAccepted by mutableStateOf(prefs.termsVersion >= TERMS_VERSION)
        private set
    /** First start: language first, then terms. Users who already accepted terms are not asked. */
    var languageChosen by mutableStateOf(prefs.languageChosen || prefs.termsVersion > 0)
        private set

    // ---------------------------------------------------------------- updates (GitHub build only)

    var update by mutableStateOf<Updater.Release?>(null)
        private set
    /** null = not downloading, 0..1 = progress */
    var updateProgress by mutableStateOf<Float?>(null)
        private set
    var updateError by mutableStateOf<String?>(null)
        private set
    var updateReady by mutableStateOf<java.io.File?>(null)
        private set
    var autoUpdate by mutableStateOf(prefs.autoUpdate)
        private set
    private var downloadJob: Job? = null

    fun changeAutoUpdate(v: Boolean) {
        prefs.autoUpdate = v
        autoUpdate = v
    }

    fun checkForUpdate(manual: Boolean) {
        if (!Updater.enabled) return
        viewModelScope.launch {
            try {
                val r = Updater.check()
                when {
                    r == null -> if (manual) showToast(R.string.update_none)
                    !manual && r.versionCode == prefs.skippedUpdate -> AppLog.i("Update", "version ${r.version} skipped by user")
                    else -> {
                        updateError = null
                        updateReady = null
                        update = r
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.w("Update", "check failed", e)
                if (manual) showToast(R.string.update_check_failed)
            }
        }
    }

    fun dismissUpdate(skip: Boolean) {
        val r = update ?: return
        if (skip) prefs.skippedUpdate = r.versionCode
        downloadJob?.cancel()
        updateProgress = null
        update = null
    }

    fun downloadUpdate() {
        val r = update ?: return
        downloadJob?.cancel()
        updateError = null
        updateProgress = 0f
        downloadJob = viewModelScope.launch {
            try {
                val f = Updater.download(getApplication(), r) { p -> updateProgress = p }
                updateReady = f
                updateProgress = null
                installUpdate()
            } catch (e: CancellationException) {
                updateProgress = null
                throw e
            } catch (e: Exception) {
                AppLog.e("Update", "download failed", e)
                updateProgress = null
                updateError = str(if (e is SecurityException) R.string.update_bad_signature else R.string.update_download_failed)
            }
        }
    }

    /** Opens the installer, or first the "install unknown apps" permission. Returns false if that screen is missing. */
    fun installUpdate(): Boolean {
        val f = updateReady ?: return true
        val ctx = getApplication<Application>()
        if (!Updater.canInstall(ctx)) return Updater.openInstallPermission(ctx)
        Updater.install(ctx, f)
        return true
    }

    fun chooseLanguage(lang: String) {
        prefs.language = lang
        prefs.languageChosen = true
        languageChosen = true
        AppLog.i(TAG, "first start: language '$lang'")
    }

    fun acceptTerms() {
        prefs.termsVersion = TERMS_VERSION
        termsAccepted = true
        AppLog.i(TAG, "terms v$TERMS_VERSION accepted")
    }
    /** Custom remote buttons: keycode -> RemoteAction name. */
    var keymap by mutableStateOf(prefs.keymap())
        private set

    fun bindKey(code: Int, action: String) {
        keymap = keymap + (code to action)
        prefs.saveKeymap(keymap)
        AppLog.i(TAG, "remote: key $code -> $action")
    }

    fun unbindKey(code: Int) {
        keymap = keymap - code
        prefs.saveKeymap(keymap)
    }
    val language: String get() = prefs.language

    var vodPlaying by mutableStateOf<VodPlay?>(null)
        private set
    /** Wall-clock time when live TV was paused (timeshift), null = not paused. */
    var pausedAt by mutableStateOf<Long?>(null)
        private set
    /** Remembered browse position per VOD kind: selected category id. */
    val vodCategory = androidx.compose.runtime.mutableStateMapOf<VodKind, String>()
    private var vodRepo: VodRepository? = null
    private var vodRepoFor: String? = null

    private var unlocked = false
    private var epgMap: Map<String, String> = emptyMap()
    private var byId: Map<String, Channel> = emptyMap()
    private var loadJob: Job? = null

    init {
        val pl = playlists.firstOrNull { it.id == prefs.activeId } ?: playlists.firstOrNull()
        if (pl != null) {
            activate(pl.id, force = false)
        } else if (Updater.enabled && prefs.autoUpdate) {
            // nothing to play yet: check for a newer app version right away
            checkForUpdate(manual = false)
        }
    }

    private fun str(id: Int, vararg args: Any): String =
        LocaleHelper.wrap(getApplication(), prefs.language).getString(id, *args)

    private fun plural(id: Int, n: Int): String =
        LocaleHelper.wrap(getApplication(), prefs.language).resources.getQuantityString(id, n, n)

    fun showToast(text: String) {
        toast = ToastMsg(text)
    }

    fun showToast(id: Int, vararg args: Any) = showToast(str(id, *args))

    fun clearToast(id: Long) {
        if (toast?.id == id) toast = null
    }

    // ---------------------------------------------------------------- playlists

    fun activate(id: String, force: Boolean) {
        val pl = playlists.firstOrNull { it.id == id } ?: return
        AppLog.i(TAG, "activate playlist '${pl.name}' (${pl.type}) force=$force")
        if (active?.id != pl.id) {
            ctl.stop()
            current = null
            archive = null
            channels = emptyList()
            allChannels = emptyList()
            byId = emptyMap()
            groups = emptyList()
            overrides = emptyMap()
            hiddenGroups = emptySet()
            epgMap = emptyMap()
            currentGroup = G_ALL
        }
        active = pl
        prefs.activeId = pl.id
        favorites = prefs.favorites(pl.id)
        recent = prefs.recent(pl.id)
        locked = prefs.locked(pl.id)
        if (force) refresh(pl, playAfter = current == null) else startup(pl)
    }

    /**
     * Fast start: play the last channel immediately (before reading anything),
     * show cached channels, and only after the stream is running refresh
     * the playlist and the EPG in the background.
     */
    private fun startup(pl: Playlist) {
        loadJob?.cancel()
        val t0 = System.currentTimeMillis()
        val last = prefs.lastChannelFull(pl.id)
        if (current == null && prefs.autoplay && last != null && last.group !in locked) {
            AppLog.i(TAG, "startup: instant play of last channel '${last.name}'")
            play(last, prefs.lastGroup(pl.id).ifEmpty { G_ALL })
        }
        loadJob = viewModelScope.launch {
            loadOverrides(pl)
            val cached = repo.cachedChannels(pl)
            if (active?.id != pl.id) return@launch
            if (cached != null) {
                applyChannels(cached)
                AppLog.i(TAG, "startup: ${cached.size} channels from cache in ${System.currentTimeMillis() - t0} ms")
                if (current == null) autoplayFrom(pl)
            } else {
                AppLog.i(TAG, "startup: no cache yet, downloading playlist first")
                if (!fetchPlaylist(pl)) return@launch
                if (current == null) autoplayFrom(pl)
            }

            if (current != null) {
                ctl.awaitStarted(20_000)
                AppLog.i(TAG, "startup: playback running after ${System.currentTimeMillis() - t0} ms, starting background work")
            }
            rebuildEpgMap(pl)

            if (current != null) delay(BACKGROUND_DELAY_MS)
            if (cached != null && repo.isPlaylistStale(pl)) {
                AppLog.i(TAG, "background: playlist cache is stale, refreshing")
                fetchPlaylist(pl)
                rebuildEpgMap(pl)
            }
            updateEpg(pl, force = false)
            if (Updater.enabled && prefs.autoUpdate) checkForUpdate(manual = false)
        }
    }

    /** Manual refresh / new or edited playlist: download now. */
    private fun refresh(pl: Playlist, playAfter: Boolean) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (!fetchPlaylist(pl)) return@launch
            if (playAfter && current == null) autoplayFrom(pl)
            rebuildEpgMap(pl)
            updateEpg(pl, force = true)
        }
    }

    private suspend fun loadOverrides(pl: Playlist) {
        val lib = repo.lib(pl.id)
        val (ov, hg) = withContext(Dispatchers.IO) {
            try {
                lib.overrides() to lib.hiddenGroups()
            } catch (e: Exception) {
                AppLog.e(TAG, "loading channel edits failed", e)
                emptyMap<String, ChannelOverride>() to emptySet<String>()
            }
        }
        overrides = ov
        hiddenGroups = hg
    }

    private suspend fun fetchPlaylist(pl: Playlist): Boolean {
        if (overrides.isEmpty()) loadOverrides(pl)
        loading = true
        val t0 = System.currentTimeMillis()
        try {
            val list = repo.fetchChannels(pl)
            if (active?.id != pl.id) return false
            applyChannels(list)
            AppLog.i(TAG, "playlist '${pl.name}': ${list.size} channels, ${groups.size} groups in ${System.currentTimeMillis() - t0} ms")
            return true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "playlist '${pl.name}' download failed after ${System.currentTimeMillis() - t0} ms", e)
            showToast(R.string.error_load, AppLog.mask(e.message ?: e.javaClass.simpleName))
            return false
        } finally {
            loading = false
        }
    }

    private fun applyChannels(list: List<Channel>) {
        allChannels = list
        rebuildVisible()
        // The channel started from prefs may have changed in the new playlist
        val cur = current
        if (cur != null && archive == null) {
            val fresh = byId[cur.id]
            if (fresh != null && fresh != cur) {
                current = fresh
                if (fresh.url != cur.url) {
                    AppLog.i(TAG, "current channel URL changed in playlist, restarting stream")
                    ctl.play(fresh.url, uaFor(fresh), fresh.referrer, live = true)
                }
            }
        }
    }

    /** Applies hidden/renamed/hidden-group edits on top of the raw playlist. */
    private fun rebuildVisible() {
        val ov = overrides
        val hg = hiddenGroups
        val vis = ArrayList<Channel>(allChannels.size)
        for (c in allChannels) {
            val o = ov[c.id]
            if (o?.hidden == true || c.group in hg) continue
            vis += if (o?.name != null) c.copy(name = o.name) else c
        }
        channels = vis
        byId = vis.associateBy { it.id }
        val gs = LinkedHashSet<String>()
        vis.forEach { gs += it.group }
        groups = gs.toList()
    }

    // ---------------------------------------------------------------- channel management

    private fun storeOverride(id: String, o: ChannelOverride) {
        val pl = active ?: return
        val empty = o.name == null && !o.hidden && o.sort == null
        overrides = if (empty) overrides - id else overrides + (id to o)
        rebuildVisible()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.lib(pl.id).saveOverride(id, o)
            } catch (e: Exception) {
                AppLog.e(TAG, "saving channel edit failed", e)
            }
        }
    }

    fun originalName(id: String): String = allChannels.firstOrNull { it.id == id }?.name ?: ""

    fun renameChannel(ch: Channel, name: String) {
        val clean = name.trim()
        val orig = originalName(ch.id)
        val o = (overrides[ch.id] ?: ChannelOverride()).copy(name = if (clean.isEmpty() || clean == orig) null else clean)
        AppLog.i(TAG, "rename '${orig}' -> '${o.name ?: orig}'")
        storeOverride(ch.id, o)
        if (current?.id == ch.id) current = byId[ch.id] ?: current
    }

    fun setChannelHidden(id: String, hidden: Boolean) {
        storeOverride(id, (overrides[id] ?: ChannelOverride()).copy(hidden = hidden))
        showToast(if (hidden) R.string.channel_hidden else R.string.channel_shown)
    }

    fun setGroupHidden(group: String, hidden: Boolean) {
        val pl = active ?: return
        hiddenGroups = if (hidden) hiddenGroups + group else hiddenGroups - group
        rebuildVisible()
        viewModelScope.launch(Dispatchers.IO) { repo.lib(pl.id).setGroupHidden(group, hidden) }
        showToast(if (hidden) R.string.group_hidden else R.string.group_shown)
    }

    fun hiddenChannels(): List<Channel> = allChannels.filter { overrides[it.id]?.hidden == true }

    fun canReorder(group: String) = group != G_ALL && group != G_RECENT

    /** Saves a new order for a group (or the favorites list). */
    fun saveOrder(group: String, ids: List<String>) {
        val pl = active ?: return
        if (group == G_FAV) {
            favorites = ids
            prefs.saveFavorites(pl.id, ids)
            return
        }
        val m = overrides.toMutableMap()
        ids.forEachIndexed { i, id -> m[id] = (m[id] ?: ChannelOverride()).copy(sort = i) }
        overrides = m
        val snapshot = m.toMap()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                repo.lib(pl.id).saveOrder(ids, snapshot)
            } catch (e: Exception) {
                AppLog.e(TAG, "saving order failed", e)
            }
        }
    }

    private fun autoplayFrom(pl: Playlist) {
        if (!prefs.autoplay) return
        val target = byId[prefs.lastChannel(pl.id)] ?: channels.firstOrNull { it.group !in locked }
        if (target != null && target.group !in locked) play(target, G_ALL)
    }

    private suspend fun rebuildEpgMap(pl: Playlist) {
        val list = allChannels
        epgMap = withContext(Dispatchers.IO) {
            try {
                repo.epgMap(pl.id, list)
            } catch (e: Exception) {
                AppLog.e("EPG", "mapping failed", e)
                emptyMap()
            }
        }
        epgVersion++
    }

    private suspend fun updateEpg(pl: Playlist, force: Boolean) {
        epgLoading = true
        val t0 = System.currentTimeMillis()
        try {
            val n = repo.updateEpg(pl, allChannels, force)
            when {
                n >= 0 -> {
                    AppLog.i("EPG", "updated: $n programmes in ${System.currentTimeMillis() - t0} ms")
                    rebuildEpgMap(pl)
                    if (force) showToast(plural(R.plurals.epg_updated, n))
                }
                n == -1 -> AppLog.i("EPG", "still fresh, update skipped")
                else -> {
                    AppLog.w("EPG", "no EPG source for this playlist")
                    if (force) showToast(R.string.epg_none)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("EPG", "update failed after ${System.currentTimeMillis() - t0} ms", e)
            showToast(R.string.error_epg, AppLog.mask(e.message ?: e.javaClass.simpleName))
        } finally {
            epgLoading = false
        }
    }

    fun refreshEpg() {
        val pl = active ?: return
        viewModelScope.launch { updateEpg(pl, force = true) }
    }

    fun refreshActive() {
        val pl = active ?: return
        refresh(pl, playAfter = false)
    }

    fun savePlaylist(p: Playlist) {
        val l = playlists.toMutableList()
        val i = l.indexOfFirst { it.id == p.id }
        if (i >= 0) l[i] = p else l.add(p)
        playlists = l
        prefs.savePlaylists(l)
        if (i >= 0 && active?.id == p.id) {
            active = p
            refresh(p, playAfter = false)
        } else if (i < 0) {
            activate(p.id, force = true)
        }
    }

    fun deletePlaylist(id: String) {
        val l = playlists.filter { it.id != id }
        playlists = l
        prefs.savePlaylists(l)
        val wasActive = active?.id == id
        repo.deletePlaylistData(id)
        if (wasActive) {
            ctl.stop()
            active = null
            current = null
            archive = null
            channels = emptyList()
            groups = emptyList()
            epgMap = emptyMap()
            l.firstOrNull()?.let { activate(it.id, force = false) }
        }
    }

    // ---------------------------------------------------------------- channels

    fun channelsIn(group: String): List<Channel> = when (group) {
        G_ALL -> channels
        G_FAV -> favorites.mapNotNull { byId[it] }
        G_RECENT -> recent.mapNotNull { byId[it] }
        else -> {
            val l = channels.filter { it.group == group }
            val ov = overrides
            if (l.none { ov[it.id]?.sort != null }) {
                l
            } else {
                l.withIndex().sortedBy { (i, c) -> ov[c.id]?.sort ?: (1_000_000 + i) }.map { it.value }
            }
        }
    }

    fun isFavorite(ch: Channel) = ch.id in favorites
    fun isLockedGroup(g: String) = g in locked

    fun toggleFavorite(ch: Channel) {
        val pl = active ?: return
        val l = favorites.toMutableList()
        val added = if (l.remove(ch.id)) false else {
            l.add(ch.id)
            true
        }
        favorites = l
        prefs.saveFavorites(pl.id, l)
        showToast(if (added) R.string.fav_added else R.string.fav_removed)
    }

    private fun uaFor(ch: Channel): String {
        val pl = active
        return ch.userAgent.ifBlank { pl?.userAgent?.ifBlank { null } ?: Http.DEFAULT_UA }
    }

    // ---------------------------------------------------------------- VOD

    /** Movies/series source, only for Xtream playlists. */
    fun vod(): VodRepository? {
        val pl = active ?: return null
        if (pl.type != PlaylistType.XTREAM) return null
        if (vodRepoFor != pl.id || vodRepo == null) {
            vodRepo = VodRepository(pl, repo.uaFor(pl))
            vodRepoFor = pl.id
            vodCategory.clear()
        }
        return vodRepo
    }

    suspend fun vodProgress(key: String): Pair<Long, Long>? {
        val pl = active ?: return null
        return withContext(Dispatchers.IO) { runCatching { repo.lib(pl.id).progress(key) }.getOrNull() }
    }

    fun playVod(p: VodPlay, startMs: Long) {
        val pl = active ?: return
        saveVodProgress()
        AppLog.i(TAG, "VOD ${p.origin} '${p.title}' ${p.subtitle} from ${startMs / 1000}s")
        pausedAt = null
        archive = null
        vodPlaying = p
        ctl.play(p.url, repo.uaFor(pl), "", live = false, startMs = startMs)
    }

    fun saveVodProgress() {
        val p = vodPlaying ?: return
        val pl = active ?: return
        val pos = ctl.position()
        val dur = ctl.duration()
        if (dur <= 0) return
        val stored = if (ctl.ended || dur - pos < 60_000) dur else pos
        viewModelScope.launch(Dispatchers.IO) { runCatching { repo.lib(pl.id).saveProgress(p.key, stored, dur) } }
    }

    /** Leaves VOD playback and returns to the live channel (if any). */
    fun stopVod() {
        if (vodPlaying == null) return
        saveVodProgress()
        vodPlaying = null
        val ch = current
        if (ch != null) ctl.play(ch.url, uaFor(ch), ch.referrer, live = true) else ctl.stop()
    }

    // ---------------------------------------------------------------- pause live / timeshift

    /**
     * Pause/resume. Live TV: short pauses resume from the buffer; longer ones continue
     * from the pause moment through the provider's archive (real timeshift), if the channel has one.
     */
    fun togglePause() {
        if (vodPlaying != null || archive != null) {
            ctl.togglePause()
            return
        }
        val ch = current ?: return
        val p = pausedAt
        if (p == null) {
            pausedAt = System.currentTimeMillis()
            ctl.setPaused(true)
            AppLog.i(TAG, "live paused on '${ch.name}'")
            return
        }
        pausedAt = null
        val gap = System.currentTimeMillis() - p
        when {
            gap < 20_000 -> ctl.setPaused(false)
            ch.hasArchive -> {
                AppLog.i(TAG, "timeshift: resuming '${ch.name}' from archive, ${gap / 1000}s behind live")
                viewModelScope.launch {
                    val title = nowNext(ch).first?.title ?: ch.name
                    playArchiveReal(ch, p, title)
                }
            }
            else -> {
                ctl.resume()
                showToast(R.string.timeshift_live)
            }
        }
    }

    /** Archive playback from a real (not EPG-shifted) start time. */
    private fun playArchiveReal(ch: Channel, startReal: Long, title: String) {
        val now = System.currentTimeMillis()
        val stop = startReal + 4 * 3600_000L
        val url = Catchup.url(ch, startReal, stop, now) ?: return
        current = ch
        archive = ArchiveInfo(ch, Programme(startReal, stop, title, ""))
        ctl.play(url, uaFor(ch), ch.referrer, live = false)
    }

    // ---------------------------------------------------------------- recording

    fun toggleRecording() {
        if (recorder.active != null) {
            recorder.stop()
            showToast(R.string.rec_stopped)
            return
        }
        val ch = current ?: return
        if (vodPlaying != null || archive != null) {
            showToast(R.string.rec_live_only)
            return
        }
        viewModelScope.launch {
            val cur = nowNext(ch).first
            val stopAt = cur?.let { repo.unshift(it.stop) + 2 * 60_000L } ?: (System.currentTimeMillis() + 3 * 3600_000L)
            val title = ch.name + (cur?.let { " - " + it.title } ?: "")
            recorder.start(title, ch.url, uaFor(ch), stopAt) { _, err ->
                showToast(if (err == null) R.string.rec_saved else R.string.rec_failed)
            }
            showToast(R.string.rec_started)
        }
    }

    fun playRecording(f: java.io.File) {
        viewModelScope.launch {
            val key = "rec:${f.name}"
            val p = vodProgress(key)
            val at = if (p != null && p.second - p.first > 60_000) p.first else 0L
            playVod(VodPlay(f.nameWithoutExtension.replace('_', ' '), "", key, android.net.Uri.fromFile(f).toString(), "RECORDINGS"), at)
        }
    }

    fun play(ch: Channel, group: String = currentGroup) {
        pausedAt = null
        if (vodPlaying != null) {
            saveVodProgress()
            vodPlaying = null
        }
        AppLog.i(TAG, "channel ${ch.number} '${ch.name}'")
        withGroupPin(ch.group) {
            currentGroup = group
            current = ch
            archive = null
            ctl.play(ch.url, uaFor(ch), ch.referrer, live = true)
            val pl = active
            if (pl != null) {
                prefs.saveLastChannel(pl.id, ch.id)
                prefs.saveLastChannelFull(pl.id, ch)
                prefs.saveLastGroup(pl.id, group)
                val r = recent.toMutableList()
                r.remove(ch.id)
                r.add(0, ch.id)
                while (r.size > 30) r.removeAt(r.size - 1)
                recent = r
                prefs.saveRecent(pl.id, r)
            }
        }
    }

    fun playArchive(ch: Channel, p: Programme) {
        AppLog.i(TAG, "archive '${ch.name}' ${p.title} (${ch.catchupType})")
        val now = System.currentTimeMillis()
        val url = Catchup.url(ch, repo.unshift(p.start), repo.unshift(p.stop), now)
        if (url == null) {
            showToast(R.string.no_archive)
            return
        }
        withGroupPin(ch.group) {
            if (vodPlaying != null) {
                saveVodProgress()
                vodPlaying = null
            }
            current = ch
            archive = ArchiveInfo(ch, p)
            ctl.play(url, uaFor(ch), ch.referrer, live = false)
        }
    }

    /** Restart the programme that is on air now from its beginning (needs archive). */
    fun watchFromStart(ch: Channel) {
        viewModelScope.launch {
            val cur = nowNext(ch).first
            if (cur != null && ch.hasArchive) playArchive(ch, cur) else showToast(R.string.no_archive)
        }
    }

    fun backToLive() {
        val ch = current ?: return
        play(ch, currentGroup)
    }

    fun canPlayArchive(ch: Channel, p: Programme, now: Long): Boolean =
        ch.hasArchive && p.start < now && now - p.start <= ch.catchupDays * 24 * 3600_000L

    fun zap(delta: Int) {
        val list = channelsIn(currentGroup).ifEmpty { channels }
        if (list.isEmpty()) return
        val idx = list.indexOfFirst { it.id == current?.id }
        val next = if (idx < 0) list.first() else list[(idx + delta).mod(list.size)]
        play(next, currentGroup)
    }

    fun playNumber(n: Int) {
        val ch = channels.firstOrNull { it.number == n }
        if (ch != null) play(ch, G_ALL) else showToast(R.string.not_available)
    }

    fun previousChannel() {
        val prev = recent.getOrNull(1)?.let { byId[it] } ?: return
        play(prev, currentGroup)
    }

    fun hasEpg(ch: Channel) = epgMap.containsKey(ch.id)

    suspend fun programmes(ch: Channel, from: Long, to: Long): List<Programme> {
        val pl = active ?: return emptyList()
        val id = epgMap[ch.id] ?: return emptyList()
        return withContext(Dispatchers.IO) {
            try {
                repo.programmes(pl.id, id, from, to)
            } catch (e: Exception) {
                emptyList()
            }
        }
    }

    suspend fun nowNext(ch: Channel): Pair<Programme?, Programme?> {
        val now = System.currentTimeMillis()
        val l = programmes(ch, now, now + 12 * 3600_000L)
        val cur = l.firstOrNull { it.isLive(now) }
        val next = l.firstOrNull { it.start >= (cur?.stop ?: now) }
        return Pair(cur, next)
    }

    // ---------------------------------------------------------------- PIN

    fun requirePin(action: () -> Unit) {
        if (prefs.pin.isEmpty()) action() else pinPrompt = action
    }

    private fun withGroupPin(group: String, action: () -> Unit) {
        if (group in locked && !unlocked && prefs.pin.isNotEmpty()) {
            pinPrompt = {
                unlocked = true
                action()
            }
        } else {
            action()
        }
    }

    fun openGroup(group: String, action: () -> Unit) = withGroupPin(group, action)

    fun submitPin(pin: String?) {
        val a = pinPrompt
        pinPrompt = null
        if (pin == null || a == null) return
        if (pin == prefs.pin) {
            unlocked = true
            a()
        } else {
            showToast(R.string.pin_wrong)
        }
    }

    fun changePin(pin: String) {
        prefs.pin = pin
        pinSet = pin.isNotEmpty()
        unlocked = false
        showToast(if (pin.isEmpty()) R.string.pin_removed else R.string.pin_set_done)
    }

    fun toggleLock(group: String) {
        val pl = active ?: return
        val s = locked.toMutableSet()
        if (!s.remove(group)) s.add(group)
        locked = s
        prefs.saveLocked(pl.id, s)
    }

    // ---------------------------------------------------------------- settings

    fun changeAccent(i: Int) {
        prefs.accent = i
        accent = i
    }

    fun changeResize(i: Int) {
        prefs.resize = i
        resize = i
    }

    fun changeBuffer(i: Int) {
        prefs.buffer = i
        bufferMode = i
        ctl.rebuild(i)
    }

    fun changeInvertZap(v: Boolean) {
        prefs.invertZap = v
        invertZap = v
    }

    fun changeAutoplay(v: Boolean) {
        prefs.autoplay = v
        autoplay = v
    }

    fun changeEpgShift(h: Int) {
        prefs.epgShift = h
        epgShift = h
        epgVersion++
    }

    fun changeLanguage(lang: String) {
        prefs.language = lang
    }

    // ---------------------------------------------------------------- backup / phone access

    /** Full backup as JSON (playlists incl. passwords, settings, favorites, channel edits). PIN excluded. */
    fun exportBackup(): String {
        val root = org.json.JSONObject()
        root.put("app", "IPTVPlayer").put("format", 1).put("created", System.currentTimeMillis())
        root.put("active", prefs.activeId)
        root.put("playlists", org.json.JSONArray().also { a -> playlists.forEach { a.put(it.toJson()) } })
        root.put(
            "settings",
            org.json.JSONObject()
                .put("language", prefs.language).put("accent", prefs.accent).put("resize", prefs.resize)
                .put("buffer", prefs.buffer).put("invertZap", prefs.invertZap).put("autoplay", prefs.autoplay)
                .put("epgShift", prefs.epgShift),
        )
        root.put("keymap", org.json.JSONObject().also { o -> keymap.forEach { (k, v) -> o.put(k.toString(), v) } })
        val data = org.json.JSONObject()
        for (pl in playlists) {
            val lib = repo.lib(pl.id)
            val o = org.json.JSONObject()
            o.put("favorites", org.json.JSONArray(prefs.favorites(pl.id)))
            o.put("locked", org.json.JSONArray(prefs.locked(pl.id).toList()))
            o.put("hiddenGroups", org.json.JSONArray(runCatching { lib.hiddenGroups().toList() }.getOrDefault(emptyList())))
            val ov = org.json.JSONArray()
            runCatching { lib.overrides() }.getOrDefault(emptyMap()).forEach { (id, x) ->
                ov.put(org.json.JSONObject().put("id", id).put("name", x.name ?: org.json.JSONObject.NULL).put("hidden", x.hidden).put("sort", x.sort ?: org.json.JSONObject.NULL))
            }
            o.put("overrides", ov)
            data.put(pl.id, o)
        }
        root.put("data", data)
        AppLog.i(TAG, "backup exported (${playlists.size} playlists)")
        return root.toString(2)
    }

    /** Restores a backup. Called from the phone server thread; applies on the main thread. */
    fun importBackup(json: String): String {
        val root = try {
            org.json.JSONObject(json)
        } catch (e: Exception) {
            return str(R.string.phone_bad_backup)
        }
        if (root.optString("app") != "IPTVPlayer") return str(R.string.phone_bad_backup)
        val pls = root.optJSONArray("playlists") ?: org.json.JSONArray()
        val list = (0 until pls.length()).mapNotNull { runCatching { Playlist.fromJson(pls.getJSONObject(it)) }.getOrNull() }
        val data = root.optJSONObject("data") ?: org.json.JSONObject()
        // per-playlist data (blocking IO is fine on the server thread)
        for (pl in list) {
            val o = data.optJSONObject(pl.id) ?: continue
            fun strings(k: String): List<String> = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList()
            prefs.saveFavorites(pl.id, strings("favorites"))
            prefs.saveLocked(pl.id, strings("locked").toSet())
            val ovArr = o.optJSONArray("overrides") ?: org.json.JSONArray()
            val ovs = (0 until ovArr.length()).mapNotNull { i ->
                val x = ovArr.optJSONObject(i) ?: return@mapNotNull null
                x.optString("id") to ChannelOverride(
                    name = if (x.isNull("name")) null else x.optString("name"),
                    hidden = x.optBoolean("hidden"),
                    sort = if (x.isNull("sort")) null else x.optInt("sort"),
                )
            }
            runCatching { repo.lib(pl.id).importOverrides(ovs, strings("hiddenGroups").toSet()) }
                .onFailure { AppLog.e(TAG, "restore of channel edits failed", it) }
        }
        val st = root.optJSONObject("settings")
        val km = root.optJSONObject("keymap")
        val activeId = root.optString("active")
        viewModelScope.launch {
            prefs.savePlaylists(list)
            playlists = list
            if (st != null) {
                prefs.language = st.optString("language", prefs.language)
                changeAccent(st.optInt("accent", accent))
                changeResize(st.optInt("resize", resize))
                changeInvertZap(st.optBoolean("invertZap", invertZap))
                changeAutoplay(st.optBoolean("autoplay", autoplay))
                changeEpgShift(st.optInt("epgShift", epgShift))
                val b = st.optInt("buffer", bufferMode)
                if (b != bufferMode) changeBuffer(b)
            }
            if (km != null) {
                val m = HashMap<Int, String>()
                km.keys().forEach { k -> k.toIntOrNull()?.let { m[it] = km.optString(k) } }
                keymap = m
                prefs.saveKeymap(m)
            }
            ctl.stop()
            active = null
            current = null
            val target = list.firstOrNull { it.id == activeId } ?: list.firstOrNull()
            if (target != null) activate(target.id, force = false)
            showToast(plural(R.plurals.phone_restored, list.size))
        }
        AppLog.i(TAG, "backup restored: ${list.size} playlists")
        return plural(R.plurals.phone_restored, list.size)
    }

    /** Playlist sent from the phone page. */
    fun addPlaylistFromPhone(form: Map<String, String>): String {
        val type = if (form["type"] == "xtream") PlaylistType.XTREAM else PlaylistType.M3U
        val url = form["url"].orEmpty().trim()
        if (url.isEmpty() || (type == PlaylistType.XTREAM && (form["user"].isNullOrBlank() || form["pass"].isNullOrBlank()))) {
            return str(R.string.form_required)
        }
        val host = runCatching { java.net.URI(url).host }.getOrNull()
        val pl = Playlist(
            id = java.util.UUID.randomUUID().toString().replace("-", "").take(12),
            name = form["name"].orEmpty().trim().ifBlank { host ?: "Playlist" },
            type = type,
            url = url,
            username = form["user"].orEmpty().trim(),
            password = form["pass"].orEmpty().trim(),
            epgUrl = form["epg"].orEmpty().trim(),
            userAgent = form["ua"].orEmpty().trim(),
        )
        viewModelScope.launch { savePlaylist(pl) }
        AppLog.i(TAG, "playlist '${pl.name}' added from phone")
        return str(R.string.phone_added, pl.name)
    }

    // ---------------------------------------------------------------- lifecycle

    fun onBackground() = ctl.stop()
    fun onForeground() = ctl.resume()

    override fun onCleared() {
        ctl.release()
        super.onCleared()
    }
}
