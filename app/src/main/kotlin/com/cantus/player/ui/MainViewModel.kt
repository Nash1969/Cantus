package com.cantus.player.ui

import com.cantus.player.data.songCount
import android.app.Application
import android.app.RecoverableSecurityException
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.cantus.player.CantusApplication
import com.cantus.player.data.AppData
import com.cantus.player.data.Net
import com.cantus.player.data.ITunes
import com.cantus.player.data.Wikidata
import com.cantus.player.data.ArtistInfo
import com.cantus.player.data.Candidate
import com.cantus.player.data.DuplicateGroup
import com.cantus.player.data.Duplicates
import com.cantus.player.data.Folder
import com.cantus.player.data.Gem
import com.cantus.player.data.MusicBrainz
import com.cantus.player.data.MusicScanner
import com.cantus.player.data.LibraryCache
import com.cantus.player.data.Playlist
import com.cantus.player.data.ReleaseInfo
import com.cantus.player.data.Settings
import com.cantus.player.data.Song
import com.cantus.player.data.SongInfo
import com.cantus.player.data.SortBy
import com.cantus.player.data.formatSize
import com.cantus.player.playback.PlayerController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An artist in Discography. */
data class Artist(val key: String, val name: String, val songs: List<Song>, val mbId: String?, val role: String, /** Every spelling shown under this artist. */ val names: List<String> = listOf(name))

/** An album in Discography. [totalTracks] comes from MusicBrainz when known (e.g. Jailer 2 has 12). */
data class Album(
    val key: String,
    val title: String,
    val artist: String,
    val year: String?,
    val songs: List<Song>,
    val releaseId: String?,
    val totalTracks: Int,
    /** Online cover of the verified release (null = none verified: the songs' own art is shown). */
    val coverUrl: String? = null,
    /** Every name this movie goes by in your files ("Sachein", "Sachien"). */
    val names: List<String> = emptyList(),
    /** The track list comes from a release checked to be this album (not a compilation). */
    val verified: Boolean = false,
)

/** Everything the screens show about the music on the phone. */
data class LibraryState(
    val ready: Boolean = false,
    /** Songs shown in the app (not hidden, not too short, in a ticked folder). */
    val songs: List<Song> = emptyList(),
    /** Every song found, by id, including hidden ones. */
    val byId: Map<Long, Song> = emptyMap(),
    val folders: List<Folder> = emptyList(),
    val hiddenFolders: List<Folder> = emptyList(),
    /** All folders that have audio, for Settings → Music folders. */
    val allFolders: List<Folder> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    /** False for a moment at start-up: songs are shown first, albums and artists follow. */
    val complete: Boolean = false,
)

data class ScanState(val done: Int, val total: Int)
typealias SyncState = com.cantus.player.data.SyncState

sealed interface UiEvent {
    data class Message(val text: String, val action: String? = null, val onAction: (() -> Unit)? = null) : UiEvent
    data class Delete(val sender: IntentSender) : UiEvent
    data class Write(val sender: IntentSender) : UiEvent
}

class MainViewModel(app: Application) : AndroidViewModel(app) {
    /** Set when Cantus is opened from a widget, so the full player shows. */
    val openPlayer = kotlinx.coroutines.flow.MutableStateFlow(false)
    val store = CantusApplication.store
    val data: StateFlow<AppData> = store.data
    val player = PlayerController(app)

    private val allSongs = MutableStateFlow<List<Song>?>(null)
    val scan = MutableStateFlow<ScanState?>(null)
    /** How many new songs the last rescan found (shown as "+5 new"). */
    val newSongs = MutableStateFlow(0)
    /** Song info lookups run in the app's own scope, so they keep going when you leave a screen. */
    val sync: MutableStateFlow<SyncState?> get() = com.cantus.player.data.MetadataWork.progress
    private var started = false

    private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<UiEvent> = _events

    /** What to do after Android confirms a delete (e.g. move playlists to the kept copy). */
    private var afterDelete: (() -> Unit)? = null

    /**
     * Songs, folders, albums and artists. Built away from the screen thread. At start-up the songs come first
     * (Home can show them at once) and albums / artists follow. Later changes (song info arriving one song at a
     * time) are grouped: a rebuild waits 0.6 s, and a newer change cancels a waiting one.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val library: StateFlow<LibraryState> = combine(
        allSongs,
        // Only what the build reads: saving e.g. "last scan time" or a play count must not rebuild every album.
        data.map { Triple(it.settings, it.hiddenFolders to it.excludedFolders, LibInputs(it.songInfo, it.releases, it.albumReleases, it.albumMoves, it.artistSame, it.artistApart, it.songEdits)) }
            .distinctUntilChangedBy { (st, f, mb) -> listOf(st.hideShortClips, st.minDurationSec, st.sortBy, st.sortAscending, f, mb) },
    ) { all, inputs -> all?.let { list -> val e = inputs.third.edits; if (e.isEmpty()) list else list.map { s -> e[s.id]?.applyTo(s) ?: s } } to inputs }
        .transformLatest { (all, inputs) ->
            val (settings, folders, mb) = inputs
            if (all == null) { emit(LibraryState()); return@transformLatest }
            if (!builtOnce) emit(com.cantus.player.data.Perf.time("songs only (${all.size})") { songsOnly(all, settings, folders.first, folders.second) })
            // While song info arrives (about one song a second) rebuild at most every 4 s, else after 0.6 s.
            else kotlinx.coroutines.delay(if (com.cantus.player.data.MetadataWork.progress.value != null) 4_000 else 600)
            emit(com.cantus.player.data.Perf.time("library build (${all.size} songs)") { build(all, settings, folders.first, folders.second, mb) })
            builtOnce = true
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, LibraryState())

    init {
        // Permission already given: read the saved song list now, while the first screen is being drawn.
        if (androidx.core.content.ContextCompat.checkSelfPermission(app, audioPermission()) == android.content.pm.PackageManager.PERMISSION_GRANTED) onPermissionGranted()
        viewModelScope.launch { library.first { it.ready }; com.cantus.player.data.Perf.log("first song list shown at ${com.cantus.player.data.Perf.sinceStart()} ms after process start") }
        player.connect()
        viewModelScope.launch { data.map { it.settings.lockScreenArt }.distinctUntilChanged().collect { player.lockScreenArt = it } }
        // Song → album, so a song without its own picture shows the album cover you picked.
        viewModelScope.launch { library.map { l -> l.albums.flatMap { a -> a.songs.map { it.id to a.key } }.toMap() }.distinctUntilChanged().collect { com.cantus.player.data.ArtResolver.albumOf.value = it } }
        // One-time repair of the existing library with the corrected rules (safe to run again: it checks a version).
        viewModelScope.launch { repairLibrary() }
        // A newer Cantus on GitHub? (quietly, a few seconds after start-up, so opening the app is never slowed down)
        viewModelScope.launch { kotlinx.coroutines.delay(5_000); checkForUpdates(manual = false) }
        // When a picture changes, the notification, lock screen and widget follow.
        viewModelScope.launch { store.artwork.drop(1).collect { player.refreshArtwork() } }
    }

    override fun onCleared() {
        if (observing) getApplication<Application>().contentResolver.unregisterContentObserver(mediaObserver)
        player.release(); super.onCleared()
    }

    private fun msg(text: String, action: String? = null, onAction: (() -> Unit)? = null) { _events.tryEmit(UiEvent.Message(text, action, onAction)) }

    // ---------------- Scanning ----------------

    /** Shows the songs saved from last time straight away, then refreshes the list in the background. */
    fun onPermissionGranted() {
        if (started) return
        started = true
        viewModelScope.launch {
            val cached = com.cantus.player.data.Perf.time("library.json read") { LibraryCache.load(getApplication()) }
            com.cantus.player.data.Perf.log("songs from cache at ${com.cantus.player.data.Perf.sinceStart()} ms after process start")
            if (cached != null && allSongs.value == null) allSongs.value = cached
            if (cached == null || data.value.settings.scanOnOpen) rescan(systemScan = false)
            else if (data.value.settings.songInfoEnabled) startSongInfoSync()
            if (!observing) {
                observing = true
                getApplication<Application>().contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, mediaObserver)
            }
        }
    }

    fun rescan(systemScan: Boolean = true) {
        if (scan.value != null) return
        viewModelScope.launch {
            val beforeList = allSongs.value
            scan.value = ScanState(0, 0)
            if (systemScan) withContext(Dispatchers.IO) { MusicScanner.requestSystemScan(getApplication()) }
            val songs = MusicScanner.scan(getApplication(), data.value.settings.cleanNames) { d, t -> scan.value = ScanState(d, t) }
            // New songs (saved, so the badge survives a restart) and files that only moved or were renamed.
            val d0 = data.value
            val r = com.cantus.player.data.NewSongs.update(d0.knownIds, d0.newSongs, beforeList, songs, System.currentTimeMillis())
            if (r.moved.isNotEmpty()) carryOver(r.moved)
            if (r.knownIds != d0.knownIds || r.newSongs != d0.newSongs) store.update { it.copy(knownIds = r.knownIds, newSongs = r.newSongs) }
            // Same songs as last time (the usual case when opening the app): keep the list, no rebuild.
            if (songs != allSongs.value) allSongs.value = songs
            newSongs.value = if (beforeList == null) 0 else r.added.size
            scan.value = null
            LibraryCache.save(getApplication(), songs)
            settings { it.copy(lastScanAt = System.currentTimeMillis()) }
            if (data.value.settings.songInfoEnabled) startSongInfoSync()
        }
    }

    /**
     * A file moved or was renamed, so Android gave it a new id: its favourites, playlists, gems, play counts, song
     * info, lyrics and your choices follow it to the new id.
     */
    private fun carryOver(moved: Map<Long, Long>) = store.update { d ->
        fun <V> Map<Long, V>.moveKeys() = entries.associate { (k, v) -> (moved[k] ?: k) to v }
        d.copy(
            favorites = d.favorites.map { moved[it] ?: it }.distinct(),
            playlists = d.playlists.map { p -> p.copy(songIds = p.songIds.map { moved[it] ?: it }.distinct()) },
            gems = d.gems.map { g -> moved[g.songId]?.let { g.copy(songId = it) } ?: g },
            playCounts = d.playCounts.moveKeys(), lastPlayed = d.lastPlayed.moveKeys(),
            history = d.history.map { e -> moved[e.songId]?.let { e.copy(songId = it) } ?: e },
            songInfo = d.songInfo.moveKeys(), lyrics = d.lyrics.moveKeys(), songVisual = d.songVisual.moveKeys(), songEdits = d.songEdits.moveKeys(),
        )
    }

    /** Rescans by itself (a few seconds after the last change) when songs are added or removed while Cantus is open. */
    private val mediaObserver = object : android.database.ContentObserver(android.os.Handler(android.os.Looper.getMainLooper())) {
        private var job: kotlinx.coroutines.Job? = null
        override fun onChange(selfChange: Boolean) {
            job?.cancel()
            job = viewModelScope.launch { kotlinx.coroutines.delay(3_000); rescan(systemScan = false) }
        }
    }
    private var observing = false

    /** A song's own full-player look (null = follow More → Appearance → Full player). Pictures are never deleted. */
    fun setSongVisual(id: Long, v: com.cantus.player.data.PlayerVisual?) =
        store.update { d -> d.copy(songVisual = if (v == null) d.songVisual - id else d.songVisual + (id to v)) }

    /** Song info edits kept in Cantus (null or empty = back to the file's info). The file is never changed. */
    fun setSongEdit(id: Long, e: com.cantus.player.data.SongEdit?) {
        store.update { d -> d.copy(songEdits = if (e == null || e.isEmpty) d.songEdits - id else d.songEdits + (id to e)) }
        msg(if (e == null || e.isEmpty) "Back to the info from the file" else "Song info saved in Cantus")
    }

    // ---------------- App updates (GitHub Releases) ----------------

    data class UpdateUi(
        val checking: Boolean = false,
        /** A newer version, if found. */
        val release: com.cantus.player.data.AppRelease? = null,
        /** Shown as the update window (set by a check; cleared by Later / Skip / closing). */
        val prompt: Boolean = false,
        val progress: Float? = null,
        val ready: java.io.File? = null,
        val message: String? = null,
    )
    val update = MutableStateFlow(UpdateUi())
    private var updateJob: kotlinx.coroutines.Job? = null

    /**
     * Looks for a newer Cantus. Automatic checks (start-up, coming back to Cantus) run at most every 12 hours, never
     * on mobile data when Wi-Fi only is on, and quietly; "Check for updates" always runs and says what it found.
     */
    fun checkForUpdates(manual: Boolean) {
        val ctx = getApplication<Application>()
        val s = data.value.settings
        if (!manual && (!s.updateChecks || !Net.allowed() || System.currentTimeMillis() - com.cantus.player.data.AppUpdates.lastCheckAt(ctx) < com.cantus.player.data.AppUpdates.AUTO_INTERVAL_MS)) return
        if (update.value.checking) return
        update.value = update.value.copy(checking = true, message = null)
        viewModelScope.launch {
            com.cantus.player.data.AppUpdates.cleanUp(ctx)
            when (val r = com.cantus.player.data.AppUpdates.check(ctx, s.updatePreviews)) {
                is com.cantus.player.data.AppUpdates.Check.Available -> {
                    val rel = r.release
                    val ask = manual || (rel.versionCode != com.cantus.player.data.AppUpdates.skipped(ctx) && !com.cantus.player.data.AppUpdates.askedRecently(ctx, rel.versionCode))
                    update.value = update.value.copy(checking = false, release = rel, prompt = ask)
                }
                com.cantus.player.data.AppUpdates.Check.UpToDate -> { update.value = update.value.copy(checking = false, release = null, message = "Cantus is up to date"); if (manual) msg("Cantus is up to date") }
                is com.cantus.player.data.AppUpdates.Check.Failed -> { update.value = update.value.copy(checking = false, message = r.reason); if (manual) msg(r.reason) }
            }
        }
    }

    fun updateLater() { update.value.release?.let { com.cantus.player.data.AppUpdates.later(getApplication(), it.versionCode) }; update.value = update.value.copy(prompt = false) }
    fun updateSkip() { update.value.release?.let { com.cantus.player.data.AppUpdates.skip(getApplication(), it.versionCode) }; update.value = update.value.copy(prompt = false) }
    fun showUpdate() { if (update.value.release != null) update.value = update.value.copy(prompt = true) }

    /** Downloads, then checks the file (checksum, Cantus, newer, same signing key) before offering to install. */
    fun downloadUpdate() {
        val rel = update.value.release ?: return
        val ctx = getApplication<Application>()
        updateJob?.cancel()
        update.value = update.value.copy(progress = 0f, ready = null, message = null)
        updateJob = viewModelScope.launch {
            val file = runCatching { com.cantus.player.data.AppUpdates.download(ctx, rel) { p -> update.value = update.value.copy(progress = p) } }
                .getOrElse { e ->
                    if (e is kotlinx.coroutines.CancellationException) { update.value = update.value.copy(progress = null, message = "Download stopped • it continues where it left off next time"); throw e }
                    update.value = update.value.copy(progress = null, message = "Download failed: ${e.message ?: "no connection"}. Try again."); return@launch
                }
            val problem = withContext(Dispatchers.IO) { com.cantus.player.data.AppUpdates.verify(ctx, file, rel) }
            if (problem != null) { file.delete(); update.value = update.value.copy(progress = null, message = problem); return@launch }
            update.value = update.value.copy(progress = null, ready = file, message = null)
        }
    }

    fun cancelUpdateDownload() { updateJob?.cancel(); updateJob = null }

    /** The song as the file describes it (before your Cantus edits). */
    fun originalSong(id: Long): Song? = allSongs.value?.firstOrNull { it.id == id }

    /** "Mark as seen": the song loses its New badge. */
    fun markSeen(ids: Collection<Long>) = store.update { d -> d.copy(newSongs = d.newSongs - ids.toSet()) }

    @Volatile private var builtOnce = false

    /** The quick part of [build]: what Home needs (sorted songs, folders), without albums and artists. */
    private fun songsOnly(all: List<Song>, s: Settings, hidden: Set<String>, excluded: Set<String>): LibraryState {
        val minMs = if (s.hideShortClips) s.minDurationSec * 1000L else 0L
        val inScope = all.filter { it.folder !in excluded && it.durationMs >= minMs }
        val visible = inScope.filter { it.folder !in hidden }
        val folderOf = { list: List<Song> -> list.groupBy { it.folder }.map { (p, l) -> Folder(p, l.sortedBy { it.title.lowercase() }) }.sortedByDescending { it.songs.size } }
        return LibraryState(ready = true, songs = sortSongs(visible, s.sortBy, s.sortAscending), byId = all.associateBy { it.id },
            folders = folderOf(visible), hiddenFolders = folderOf(inScope.filter { it.folder in hidden }), allFolders = folderOf(all))
    }

    private fun build(
        all: List<Song>?, s: Settings, hidden: Set<String>, excluded: Set<String>,
        inputs: LibInputs,
    ): LibraryState {
        val info = inputs.info; val releases = inputs.releases
        if (all == null) return LibraryState()
        val minMs = if (s.hideShortClips) s.minDurationSec * 1000L else 0L
        val inScope = all.filter { it.folder !in excluded && it.durationMs >= minMs }
        val visible = inScope.filter { it.folder !in hidden }
        val sorted = sortSongs(visible, s.sortBy, s.sortAscending)
        val folderOf = { list: List<Song> -> list.groupBy { it.folder }.map { (p, l) -> Folder(p, l.sortedBy { it.title.lowercase() }) }.sortedByDescending { it.songs.size } }
        val albums = com.cantus.player.data.Perf.time(" albums") { LibraryBuilder.buildAlbums(visible, info, releases, inputs.albumReleases, inputs.moves) }
        return LibraryState(
            ready = true,
            complete = true,
            songs = sorted,
            byId = all.associateBy { it.id },
            folders = folderOf(visible),
            hiddenFolders = folderOf(inScope.filter { it.folder in hidden }),
            allFolders = folderOf(all),
            albums = albums,
            artists = com.cantus.player.data.Perf.time(" artists") { buildArtists(visible, info, com.cantus.player.data.Perf.time(" alias map") { LibraryBuilder.aliasMap(visible, info, albums) }, inputs.same, inputs.apart) },
        )
    }

    private fun sortSongs(list: List<Song>, by: SortBy, asc: Boolean): List<Song> {
        val c: Comparator<Song> = when (by) {
            SortBy.TITLE -> compareBy { it.title.lowercase() }
            SortBy.ARTIST -> compareBy<Song> { it.artist.lowercase() }.thenBy { it.title.lowercase() }
            SortBy.ALBUM -> compareBy<Song> { (it.album ?: "￿").lowercase() }.thenBy { it.track }
            SortBy.DATE_ADDED -> compareBy { it.dateAddedSec }
            SortBy.DURATION -> compareBy { it.durationMs }
        }
        return if (asc) list.sortedWith(c) else list.sortedWith(c.reversed())
    }

    private fun buildArtists(songs: List<Song>, info: Map<Long, SongInfo>, alias: Map<String, String> = emptyMap(), same: Map<String, String> = emptyMap(), apart: Set<String> = emptySet()): List<Artist> {
        class Acc(val name: String, var id: String?) { val songs = LinkedHashSet<Song>(); var sung = 0; var composed = 0; val roles = LinkedHashSet<String>() }
        val map = LinkedHashMap<String, Acc>()
        fun add(raw: String, id: String?, song: Song, composed: Boolean) {
            // '"Gana" - Ulaganathan' → Gana Ulaganathan, '(Rap) Joe' → Joe (role: Rap). Shown names only; files untouched.
            val (name, role) = com.cantus.player.data.NameCleaner.nameAndRole(raw)
            if (name.isBlank()) return
            val key = id ?: ("n:" + com.cantus.player.data.NameCleaner.key(name))
            val a = map.getOrPut(key) { Acc(name, id) }
            a.songs += song
            role?.let { a.roles += it }
            if (composed) a.composed++ else a.sung++
        }
        for (s in songs) {
            val i = info[s.id]
            if (i != null && i.artists.isNotEmpty()) {
                i.artists.forEachIndexed { n, name -> add(name, i.artistIds.getOrNull(n)?.ifBlank { null }, s, false) }
                i.composers.forEach { c -> if (i.artists.none { it.equals(c, true) }) add(c, null, s, true) }
            } else {
                // Without MusicBrainz, the artist tag is used as it is (only split at commas).
                s.artist.split(",").map { it.trim() }.filter { it.isNotEmpty() }.forEach { add(it, null, s, false) }
            }
        }
        // An artist found both with and without a MusicBrainz id is the same person: merge by name.
        // ...and different spellings of one person ("Anthony Daasan" / "Anthony Dasan", "Anirudh" / "Anirudh Ravichander").
        val merged = map.values.groupBy { LibraryBuilder.artistKey(it.name, alias, same, apart) }.map { (_, list) ->
            // The name you chose (Same person as…) first, then a MusicBrainz name, then the longest spelling.
            val first = list.firstOrNull { a -> same.values.any { com.cantus.player.data.NameCleaner.key(it) == com.cantus.player.data.NameCleaner.key(a.name) } } ?: list.firstOrNull { it.id != null } ?: list.maxBy { it.name.length }
            val all = list.flatMap { it.songs }.distinctBy { it.id }
            val sung = list.sumOf { it.sung }; val composed = list.sumOf { it.composed }
            val role = (listOfNotNull(when {
                composed > 0 && sung > 0 -> "Composer & singer"
                composed > 0 -> "Composer"
                else -> null
            }) + list.flatMap { it.roles }.distinct()).joinToString(" • ")
            Artist(first.id ?: first.name.lowercase(), first.name, all.sortedBy { it.title.lowercase() }, list.firstNotNullOfOrNull { it.id }, role, list.map { it.name }.distinct())
        }
        return merged.filter { it.name != "Unknown artist" }.sortedBy { it.name.lowercase() }
    }

    // ---------------- Settings ----------------

    fun settings(change: (Settings) -> Settings) = store.settings(change)

    // ---------------- Favourites, playlists, gems ----------------

    fun isFavorite(id: Long) = id in data.value.favorites

    fun toggleFavorite(id: Long, showMessage: Boolean = true) {
        val was = isFavorite(id)
        store.update { d -> d.copy(favorites = if (was) d.favorites - id else listOf(id) + d.favorites) }
        if (showMessage) msg(if (was) "Removed from Favourites" else "Added to Favourites", "Undo") { toggleFavorite(id, false) }
    }

    fun createPlaylist(name: String, songIds: List<Long> = emptyList()): Long {
        val id = System.currentTimeMillis()
        store.update { it.copy(playlists = it.playlists + Playlist(id, name.trim(), songIds.distinct(), id)) }
        msg(if (songIds.isEmpty()) "Playlist \"${name.trim()}\" created" else "Saved ${songCount(songIds.size)} to \"${name.trim()}\"")
        return id
    }

    fun renamePlaylist(id: Long, name: String) = store.update { d -> d.copy(playlists = d.playlists.map { if (it.id == id) it.copy(name = name.trim()) else it }) }

    fun deletePlaylist(id: Long) {
        val p = data.value.playlists.firstOrNull { it.id == id } ?: return
        store.update { d -> d.copy(playlists = d.playlists.filter { it.id != id }) }
        msg("Deleted \"${p.name}\"", "Undo") { store.update { d -> d.copy(playlists = d.playlists + p) } }
    }

    fun toggleInPlaylist(playlistId: Long, songIds: List<Long>) {
        val p = data.value.playlists.firstOrNull { it.id == playlistId } ?: return
        val allIn = songIds.all { it in p.songIds }
        store.update { d -> d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(songIds = if (allIn) it.songIds - songIds.toSet() else (it.songIds + songIds).distinct()) else it }) }
        msg(if (allIn) "Removed from \"${p.name}\"" else "Added to \"${p.name}\"")
    }

    /** Selected songs → in or out of Favourites (one message, one Undo). */
    fun setFavorites(ids: List<Long>, on: Boolean) {
        val before = data.value.favorites
        store.update { d -> d.copy(favorites = if (on) (ids.filter { it !in d.favorites } + d.favorites) else d.favorites - ids.toSet()) }
        msg(if (on) "Added ${songCount(ids.size)} to Favourites" else "Removed ${songCount(ids.size)} from Favourites", "Undo") { store.update { it.copy(favorites = before) } }
    }

    /** Takes songs out of a playlist only — the music files stay on the phone. */
    fun removeFromPlaylist(playlistId: Long, ids: List<Long>) {
        val p = data.value.playlists.firstOrNull { it.id == playlistId } ?: return
        store.update { d -> d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds - ids.toSet()) else it }) }
        msg("Removed ${songCount(ids.size)} from \"${p.name}\"", "Undo") { store.update { d -> d.copy(playlists = d.playlists.map { if (it.id == playlistId) p else it }) } }
    }

    /**
     * Looks the songs up again (online song info). Songs whose info you picked yourself keep it: an automatic
     * result never replaces your pick.
     */
    fun refreshSongInfo(ids: List<Long>) {
        val manual = ids.filter { data.value.songInfo[it]?.manual == true }.toSet()
        val redo = ids.filter { it !in manual }.toSet()
        if (redo.isNotEmpty()) {
            store.update { d -> d.copy(songInfo = d.songInfo - redo, notFound = d.notFound - redo, notFoundAt = d.notFoundAt - redo, pending = d.pending - redo, matchLog = d.matchLog - redo) }
            com.cantus.player.data.MetadataWork.enqueue(getApplication(), replace = true)
        }
        msg(when {
            redo.isEmpty() -> "You picked this info yourself, so it is kept"
            manual.isEmpty() -> "Looking up ${songCount(redo.size)} again"
            else -> "Looking up ${songCount(redo.size)} again • ${manual.size} you picked yourself are kept"
        })
    }

    fun removeFromPlaylist(playlistId: Long, songId: Long) =
        store.update { d -> d.copy(playlists = d.playlists.map { if (it.id == playlistId) it.copy(songIds = it.songIds - songId) else it }) }

    fun saveGem(songId: Long, startMs: Long, endMs: Long, label: String) {
        store.update { it.copy(gems = listOf(Gem(System.currentTimeMillis(), songId, startMs, endMs, label)) + it.gems) }
        msg("Gem saved")
    }

    /** Changes a saved gem's start, end and name (the song stays the same). */
    fun updateGem(id: Long, startMs: Long, endMs: Long, label: String) {
        store.update { d -> d.copy(gems = d.gems.map { if (it.id == id) it.copy(startMs = startMs, endMs = endMs, label = label) else it }) }
        msg("Gem updated")
    }

    fun deleteGem(id: Long) {
        val g = data.value.gems.firstOrNull { it.id == id } ?: return
        store.update { d -> d.copy(gems = d.gems.filter { it.id != id }) }
        msg("Gem deleted", "Undo") { store.update { d -> d.copy(gems = listOf(g) + d.gems) } }
    }

    fun clearPlayCounts() {
        store.update { it.copy(playCounts = emptyMap(), lastPlayed = emptyMap(), history = emptyList()) }
        msg("Play counts cleared")
    }

    // ---------------- Folders ----------------

    fun hideFolder(path: String) {
        store.update { it.copy(hiddenFolders = it.hiddenFolders + path) }
        msg("${path.substringAfterLast('/')} hidden from library", "Undo") { showFolder(path) }
    }

    fun showFolder(path: String) = store.update { it.copy(hiddenFolders = it.hiddenFolders - path) }

    fun setFolderScanned(path: String, scanned: Boolean) =
        store.update { it.copy(excludedFolders = if (scanned) it.excludedFolders - path else it.excludedFolders + path) }

    // ---------------- Deleting files ----------------

    /** Songs waiting for Android's answer to a delete request. */
    private var deleting: List<Song> = emptyList()

    /**
     * Deletes the music files from the phone, for good (not a recycle bin).
     *  - Android 11 and newer: Android's own "Allow Cantus to delete …?" box is the only question (Cantus no longer
     *    asks first as well). All the songs go in one request.
     *  - Android 10: Cantus asks first (that dialog is shown by the caller); if Android then needs permission for a
     *    file another app made, it asks once and Cantus tries again.
     *  - Older: Cantus asks first, then deletes.
     * Only after Android says yes and the files are really gone does Cantus tidy up (see [afterFilesDeleted]).
     */
    fun requestDelete(songs: List<Song>, then: (() -> Unit)? = null) {
        if (songs.isEmpty()) return
        afterDelete = then
        deleting = songs
        val resolver = getApplication<Application>().contentResolver
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val pi = MediaStore.createDeleteRequest(resolver, songs.map { it.uri })
            _events.tryEmit(UiEvent.Delete(pi.intentSender))
        } else deleteDirect(songs)
    }

    private fun deleteDirect(songs: List<Song>) {
        val resolver = getApplication<Application>().contentResolver
        viewModelScope.launch(Dispatchers.IO) {
            for (s in songs) {
                try { resolver.delete(s.uri, null, null) }
                catch (e: SecurityException) {
                    // Android 10: a file made by another app needs your OK once; Cantus deletes again after it.
                    val sender = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) (e as? RecoverableSecurityException)?.userAction?.actionIntent?.intentSender else null
                    if (sender != null) { _events.tryEmit(UiEvent.Delete(sender)); return@launch }
                }
            }
            withContext(Dispatchers.Main) { finishDelete() }
        }
    }

    /** Android's answer to the delete box. */
    fun onDeleteResult(ok: Boolean) {
        if (!ok) {
            // Cancelled or refused: nothing changes — the file, its playlists, favourites and the queue stay.
            deleting = emptyList(); afterDelete = null
            msg("Nothing was deleted")
            return
        }
        // Android 10 asked for permission: now delete for real. Android 11+: the files are already deleted.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) deleteDirect(deleting) else finishDelete()
    }

    /** Checks which files are really gone, then tidies up only for those (partial success is reported as such). */
    private fun finishDelete() {
        val asked = deleting
        deleting = emptyList()
        viewModelScope.launch {
            val gone = withContext(Dispatchers.IO) { asked.filter { !stillOnPhone(it) } }
            // First what the caller wanted (e.g. duplicates: move playlists to the copy you keep), then tidy up.
            if (gone.isNotEmpty()) { afterDelete?.invoke(); afterFilesDeleted(gone.map { it.id }.toSet()) }
            afterDelete = null
            msg(when {
                gone.isEmpty() -> "Android didn't delete the file" + if (asked.size > 1) "s" else ""
                gone.size == asked.size -> if (gone.size == 1) "Deleted \"${gone[0].title}\"" else "Deleted ${songCount(gone.size)}"
                else -> "Deleted ${gone.size} of ${songCount(asked.size)} • the rest are still on your phone"
            })
        }
    }

    /** True while Android still lists the song or its file is still there. */
    private fun stillOnPhone(s: Song): Boolean {
        val listed = runCatching {
            getApplication<Application>().contentResolver.query(s.uri, arrayOf(MediaStore.Audio.Media._ID), null, null, null)?.use { it.count > 0 } ?: false
        }.getOrDefault(false)
        return listed || (s.path.isNotBlank() && java.io.File(s.path).exists())
    }

    /**
     * The files are gone: removes them from the song list (so All songs, albums and artists count right away),
     * playlists, Favourites, gems, the play queue, Last Played, New, and their song info, lyrics, pictures and your
     * choices. Play history and play counts are kept (statistics), as before.
     */
    private fun afterFilesDeleted(ids: Set<Long>) {
        allSongs.value = allSongs.value?.filter { it.id !in ids }
        allSongs.value?.let { list -> viewModelScope.launch(Dispatchers.IO) { LibraryCache.save(getApplication(), list) } }
        player.removeSongs(ids)
        resumeStore.state.value?.let { if (it.songId in ids) resumeStore.clear() }
        store.update { d ->
            d.copy(
                favorites = d.favorites - ids, playlists = d.playlists.map { p -> if (p.songIds.any { it in ids }) p.copy(songIds = p.songIds - ids) else p },
                gems = d.gems.filter { it.songId !in ids }, newSongs = d.newSongs - ids, knownIds = d.knownIds?.minus(ids),
                songInfo = d.songInfo - ids, lyrics = d.lyrics - ids, pending = d.pending - ids, notFound = d.notFound - ids, notFoundAt = d.notFoundAt - ids,
                matchLog = d.matchLog - ids, songVisual = d.songVisual - ids, songEdits = d.songEdits - ids, backgrounds = d.backgrounds - ids.map { "song:$it" }.toSet(),
            )
        }
        ids.forEach { id ->
            artwork.reset(com.cantus.player.data.ArtKind.SONG, id.toString())
            artwork.reset(com.cantus.player.data.ArtKind.BACKGROUND, "song:$id")
        }
        // Picture files nothing else uses any more are removed; pictures shared with other songs stay.
        viewModelScope.launch { artwork.cleanUpOrphans() }
    }

    // ---------------- Duplicates ----------------

    fun duplicates(lib: LibraryState): List<DuplicateGroup> = Duplicates.find(lib.songs, data.value.playCounts)

    /** Deletes the extra copies and moves playlists, Favourites, gems and play counts to the kept copy. */
    fun deleteDuplicates(groups: List<Pair<Song, List<Song>>>) {
        val all = groups.flatMap { it.second }
        requestDelete(all) {
            store.update { d ->
                var favs = d.favorites; var counts = d.playCounts; var lists = d.playlists; var gems = d.gems; var last = d.lastPlayed
                for ((keep, extras) in groups) for (x in extras) {
                    if (x.id in favs) favs = (favs - x.id).let { if (keep.id in it) it else it + keep.id }
                    counts[x.id]?.let { c -> counts = counts - x.id + (keep.id to (counts[keep.id] ?: 0) + c) }
                    last[x.id]?.let { t -> last = last - x.id + (keep.id to maxOf(t, last[keep.id] ?: 0)) }
                    lists = lists.map { p -> if (x.id in p.songIds) p.copy(songIds = p.songIds.map { if (it == x.id) keep.id else it }.distinct()) else p }
                    gems = gems.map { if (it.songId == x.id) it.copy(songId = keep.id) else it }
                }
                d.copy(favorites = favs, playCounts = counts, playlists = lists, gems = gems, lastPlayed = last)
            }
        }
    }

    // ---------------- Song info (MusicBrainz) ----------------

    /** Switches iTunes on or off. Turning it on looks again at the songs MusicBrainz could not find. */
    fun useExtraSource(itunes: Boolean) {
        settings { it.copy(useItunes = itunes) }
        if (itunes) { store.update { it.copy(notFound = emptySet()) }; startSongInfoSync() }
    }

    fun enableSongInfo(on: Boolean) {
        settings { it.copy(songInfoEnabled = on, songInfoAsked = true) }
        if (on) startSongInfoSync() else { sync.value = null }
    }

    /**
     * Song info is automatic: this starts the background job ([com.cantus.player.data.MetadataWorker]) when songs are
     * waiting, and does nothing when every song is done. [again] = check all songs again (keeps your own picks).
     */
    fun startSongInfoSync(again: Boolean = false) {
        viewModelScope.launch {
        // Wait until the library list is built (right after a scan it is still empty for a moment).
        val songs = kotlinx.coroutines.withTimeoutOrNull(60_000) { library.first { it.complete && it.songs.isNotEmpty() } }?.songs ?: return@launch
        if (again) store.update { d -> d.copy(songInfo = d.songInfo.filterValues { it.manual }, notFound = emptySet(), pending = emptyMap()) }
        // Once: songs matched before Cantus knew to avoid "Hits of…" compilations and remixes get looked up again (your own picks stay).
        if (data.value.settings.matchFix < 4) {
            val byId = songs.associateBy { it.id }
            store.update { d ->
                val redo = d.songInfo.filter { (id, i) ->
                    val s = byId[id]
                    !i.manual && s != null && (com.cantus.player.data.ReleaseKind.adjust(100, s.title, s.album, i.title, i.releaseTitle, i.artists, i.releaseGroupType == "Compilation") < 100 || com.cantus.player.data.ReleaseKind.albumDisagrees(s.album, i))
                }.keys
                d.copy(songInfo = d.songInfo - redo, notFound = emptySet(), settings = d.settings.copy(matchFix = 4))
            }
        }
        // Once, after the matching rules improved (Dec 2026): songs not found before get one more try.
        if (songs.isNotEmpty() && data.value.settings.matchFix < 5) store.update { it.copy(notFound = emptySet(), settings = it.settings.copy(matchFix = 5)) }
        // Once, after two scoring mistakes were fixed (Dec 2026): saved automatic matches are checked again with
        // the corrected rules (offline). Ones that fail are looked up again; your own picks are never touched.
        if (songs.isNotEmpty() && data.value.settings.matchFix < 9) {
            val byId = songs.associateBy { it.id }
            store.update { d ->
                val bad = d.songInfo.filter { (id, i) -> val s = byId[id]; !i.manual && s != null && !com.cantus.player.data.ReleaseKind.stillTrusted(s.title, s.artist, s.album, s.durationMs, i) }.keys
                if (bad.isNotEmpty()) com.cantus.player.data.SourceLog.add("All", "Re-checked matches: ${bad.size} looked wrong and will be searched again")
                d.copy(songInfo = d.songInfo - bad, notFound = d.notFound - bad, settings = d.settings.copy(matchFix = 9))
            }
        }
        // Once, after searches learned the movie's soundtrack and short titles (Dec 2026): not-found songs get one more try.
        if (songs.isNotEmpty() && data.value.settings.matchFix < 10) store.update { it.copy(notFound = emptySet(), settings = it.settings.copy(matchFix = 10)) }
        if (again) com.cantus.player.data.MetadataWork.enqueue(getApplication(), replace = true)
        else com.cantus.player.data.MetadataWork.enqueueIfNeeded(getApplication(), songs)
        }
    }

    fun hideSync() { /* keeps running; only the bar is hidden by the screen */ }

    /** [only] = search just one source ("MusicBrainz", "iTunes"); null = all switched-on ones. */
    suspend fun candidates(song: Song, query: String?, only: String? = null): List<Candidate>? {
        if (wifiBlocked()) return null
        val q = query?.trim()
        val title = if (q.isNullOrBlank()) song.title else q
        val artist = if (q.isNullOrBlank()) song.artist else null
        val s = data.value.settings
        val lists = listOf(
            if (only == null || only == "MusicBrainz") MusicBrainz.candidates(title, artist, song.durationMs, album = song.album) else emptyList(),
            if (only == "iTunes" || (only == null && s.useItunes)) ITunes.candidates(title, artist, song.durationMs, limit = if (only == null) 5 else 8, album = song.album) else emptyList(),
        )
        if (lists.all { it == null }) return null
        return lists.filterNotNull().flatten().sortedByDescending { it.match }
    }

    // ---------------- Artwork (saved for good in files/artwork) ----------------

    val artwork = com.cantus.player.data.ArtworkStore.get(app, store)

    /**
     * Pictures for the long-press picker, from every source that fits. Nothing is saved here:
     * only small thumbnails are shown. null = no source could be reached.
     */
    /** One search word you can switch on or off in the picker ("Song: Vizhi Moodi", "Movie: Ayan"…). */
    data class SearchField(val kind: String, val value: String, val on: Boolean = true)

    /** The search words Cantus suggests for [t], from its verified info (you can edit them). */
    fun searchFields(t: ArtTarget): List<SearchField> {
        val d = data.value
        return when (t) {
            is ArtTarget.ForSong -> {
                val i = d.songInfo[t.song.id]
                val album = library.value.albums.firstOrNull { a -> a.songs.any { it.id == t.song.id } }
                listOfNotNull(
                    SearchField("Song", com.cantus.player.data.Matching.plainTitle(i?.title ?: t.song.title)),
                    (album?.title ?: t.song.album)?.let { SearchField("Movie", it) },
                    (i?.artists?.firstOrNull() ?: t.song.artist.takeIf { it != "Unknown artist" })?.let { SearchField("Artist", it.substringBefore(",").trim(), false) },
                    (album?.year ?: t.song.validYear.takeIf { it > 0 }?.toString())?.let { SearchField("Year", it, false) },
                )
            }
            is ArtTarget.ForAlbum -> listOfNotNull(
                SearchField("Movie", t.album.title),
                t.album.year?.let { SearchField("Year", it) },
                t.album.artist.takeIf { it.isNotBlank() }?.let { SearchField("Artist", it.substringBefore(",").trim(), false) },
            )
            is ArtTarget.ForArtist -> listOf(SearchField("Artist", t.artist.name)) + t.artist.names.filter { it != t.artist.name }.map { SearchField("Also known as", it, false) }
            is ArtTarget.ForBackground -> t.base?.let { searchFields(it) } ?: listOf(SearchField("Words", t.title))
        }
    }

    /**
     * Picture search for the long-press picker. Only small thumbnails are shown; nothing is saved here.
     * [mode]: Smart (several useful searches), Song, Movie, Artist or Custom (only your own words).
     * The target ([t]) never changes: searching by the movie still saves the picture for that one song.
     * Returns the pictures (null = no source could be reached) and what each source did.
     */
    suspend fun searchArt(t: ArtTarget, mode: String, fields: List<SearchField>, limit: Int): Pair<List<com.cantus.player.data.ArtCandidate>?, List<com.cantus.player.data.ProviderRun>> {
        val S = com.cantus.player.data.ArtworkSearch
        val out = ArrayList<com.cantus.player.data.ArtCandidate>()
        val runs = ArrayList<com.cantus.player.data.ProviderRun>()
        var reached = false
        val on = fields.filter { it.on && it.value.isNotBlank() }
        fun v(kind: String) = on.firstOrNull { it.kind == kind }?.value
        val song = v("Song"); val movie = v("Movie"); val artist = v("Artist") ?: v("Also known as"); val year = v("Year"); val words = v("Words")
        val base = (t as? ArtTarget.ForBackground)?.base ?: t
        suspend fun run(provider: String, query: String, block: suspend () -> List<com.cantus.player.data.ArtCandidate>?) {
            if (query.isBlank()) return
            val r = block()
            if (r != null) { reached = true; out += r }
            runs += com.cantus.player.data.ProviderRun(provider, query, if (r == null) "not reachable" else if (r.isEmpty()) "no results" else "ok", r?.size ?: 0, 0, 0)
        }
        fun join(vararg parts: String?) = parts.filterNotNull().filter { it.isNotBlank() }.joinToString(" ")
        // The song's own file picture is always offered first.
        if (base is ArtTarget.ForSong) out += S.fromFile(base.song.id, "This song's file")
        if (base is ArtTarget.ForAlbum) base.album.songs.distinctBy { it.albumId }.take(6).forEach { out += S.fromFile(it.id, "Song file • " + it.title) }
        if (Net.allowed()) {
            val movieArticle = (base as? ArtTarget.ForAlbum)?.let { data.value.movies[it.album.key] }?.takeIf { it.about != null }?.title
            when (mode) {
                "Song" -> { run("iTunes", join(song, movie, words)) { S.itunes(join(song, movie, words), "song", limit) } }
                "Movie" -> {
                    run("iTunes", join(movie, year, words)) { S.itunes(join(movie, words), "album", limit) }
                    movieArticle?.let { a -> run("Wikipedia", a) { S.wikipediaImages(a)?.map { c -> c.copy(provider = "Movie poster • Wikipedia") } } }
                    run("Openverse", join(movie, year, "film", words)) { com.cantus.player.data.Openverse.search(join(movie, year, "film", words), limit) }
                }
                "Artist" -> {
                    (base as? ArtTarget.ForArtist)?.wikiTitle?.let { a -> run("Wikipedia", a) { S.wikipediaImages(a) } }
                    run("Wikimedia Commons", join(artist, words)) { S.commons(join(artist, words), limit) }
                    run("Openverse", join(artist, words)) { com.cantus.player.data.Openverse.search(join(artist, words), limit) }
                }
                "Custom" -> {
                    val q = join(words) .ifBlank { join(*on.map { it.value }.toTypedArray()) }
                    run("iTunes", q) { S.itunes(q, "song", limit) }
                    run("Wikimedia Commons", q) { S.commons(q, limit) }
                    run("Openverse", q) { com.cantus.player.data.Openverse.search(q, limit) }
                }
                else -> when (base) { // Smart: a few useful searches built from the words you left on
                    is ArtTarget.ForSong -> {
                        run("iTunes", join(song, movie, words)) { S.itunes(join(song, movie, words), "song", limit) }
                        data.value.songInfo[base.song.id]?.releaseId?.let { r -> run("Cover Art Archive", r) { S.coverArtArchive(r, base.song.album ?: base.song.title) } }
                        if (movie != null) run("iTunes", join(movie, words)) { S.itunes(join(movie, words), "album", (limit / 2).coerceAtLeast(5)) }
                        if (movie != null) run("Openverse", join(movie, year, "film")) { com.cantus.player.data.Openverse.search(join(movie, year, "film"), 10) }
                    }
                    is ArtTarget.ForAlbum -> {
                        run("iTunes", join(movie, words)) { S.itunes(join(movie, words), "album", limit) }
                        base.album.releaseId?.let { r -> run("Cover Art Archive", r) { S.coverArtArchive(r, base.album.title) } }
                        movieArticle?.let { a -> run("Wikipedia", a) { S.wikipediaImages(a)?.map { c -> c.copy(provider = "Movie poster • Wikipedia") } } }
                        run("Openverse", join(movie, year, "film")) { com.cantus.player.data.Openverse.search(join(movie, year, "film"), 10) }
                    }
                    is ArtTarget.ForArtist -> {
                        base.wikiTitle?.let { a -> run("Wikipedia", a) { S.wikipediaImages(a) } }
                        run("Wikimedia Commons", join(artist, words)) { S.commons(join(artist, words), limit) }
                        run("Openverse", join(artist, words)) { com.cantus.player.data.Openverse.search(join(artist, words), 10) }
                    }
                    else -> { val q = join(*on.map { it.value }.toTypedArray()); run("Openverse", q) { com.cantus.player.data.Openverse.search(q, limit) }; run("Wikimedia Commons", q) { S.commons(q, limit) } }
                }
            }
        }
        // Relevant = the source's own name for the picture mentions one of the words you searched with (spelling folded).
        val names = on.filter { it.kind != "Year" }.map { it.value }.ifEmpty { listOf(t.title) }
        fun mentions(about: String, name: String): Boolean {
            val ws = name.split(Regex("[^\\p{L}\\p{N}]+")).filter { it.length >= 2 }.map { com.cantus.player.data.Matching.phonetic(it) }.filter { it.isNotEmpty() }
            val hay = about.split(Regex("[^\\p{L}\\p{N}]+")).map { com.cantus.player.data.Matching.phonetic(it) }.toSet()
            return ws.isNotEmpty() && ws.all { w -> w in hay || hay.any { h -> h.length >= 4 && w.length >= 4 && com.cantus.player.data.Matching.similarity(h, w) >= 80 } }
        }
        val judged = out.map { c ->
            val ok = c.provider == "From the file" || c.provider.startsWith("Song file") || c.provider == "Wikipedia" || c.provider.startsWith("Movie poster") ||
                c.provider == "Cover Art Archive" || names.any { mentions(c.about.ifBlank { c.label }, it) }
            c.copy(relevant = ok)
        }
        val unique = S.distinct(judged.sortedByDescending { it.relevant })
        // Count, per source, what was kept as relevant and what went to "other results".
        // Each source's pictures are counted once (on its first search), even when it was searched twice.
        val seen = HashSet<String>()
        val counted = runs.map { r ->
            if (!seen.add(r.provider)) return@map r
            val mine = unique.filter { it.provider.startsWith(r.provider) || (r.provider == "Wikipedia" && it.provider.startsWith("Movie poster")) }
            r.copy(accepted = mine.count { it.relevant }, rejected = mine.count { !it.relevant })
        }
        com.cantus.player.data.ArtSearchLog.add(com.cantus.player.data.ArtSearchRun(System.currentTimeMillis(), t.kind.name, t.entity, mode, on.map { "${it.kind}: ${it.value}" }, counted))
        return unique.takeIf { reached || it.isNotEmpty() } to counted
    }

    /** Saves your pick for good. The old picture stays until the new one is downloaded and checked. */
    suspend fun saveArt(t: ArtTarget, c: com.cantus.player.data.ArtCandidate): Boolean {
        val src = when (val f = c.full) {
            is Uri -> com.cantus.player.data.ArtworkStore.Source.Local(f)
            else -> com.cantus.player.data.ArtworkStore.Source.Web(f.toString())
        }
        // Openverse pictures keep their creator and licence with the saved picture (shown in the viewer's About).
        val provider = if (c.provider == "Openverse") c.label.split(" • ").drop(1).joinToString(" • ").let { if (it.isBlank()) "Openverse" else "Openverse • $it" } else c.provider
        val ok = artwork.save(t.kind, t.entity, src, provider, manual = true) != null
        if (ok) com.cantus.player.data.ArtSearchLog.markSelected(t.entity, c.provider)
        if (ok) { player.refreshArtwork(); viewModelScope.launch { artwork.cleanUpOrphans() } }
        return ok
    }

    suspend fun saveArtFromPhone(t: ArtTarget, uri: Uri): Boolean = saveArt(t, com.cantus.player.data.ArtCandidate(uri.toString(), uri, uri, "From your phone", "Your picture"))

    // ───────────── Home → Last Played ─────────────
    private val resumeStore by lazy { com.cantus.player.data.ResumeStore.get(getApplication()) }
    /** The last song played, its position and its queue (saved by the player service, kept across restarts). */
    val lastPlayed: kotlinx.coroutines.flow.StateFlow<com.cantus.player.data.ResumePoint?> get() = resumeStore.state

    /** Puts the last song back where you left it (and its queue). [play] = start playing; else just load it. */
    fun resumeLast(play: Boolean): Boolean {
        val p = resumeStore.state.value ?: return false
        val ok = player.resume(p, library.value.byId, play)
        if (!ok) msg("That song is no longer on this phone.")
        return ok
    }

    fun hideLastPlayed() = resumeStore.clear()

    /** A short message at the bottom of the screen. */
    fun toast(text: String) = msg(text)

    // ───────────── Share → Cantus: Import picture ─────────────
    private val importer by lazy { com.cantus.player.data.ShareImporter(getApplication()) }

    /** The share on the Import picture screen (null = closed). */
    val importing = MutableStateFlow<com.cantus.player.data.IncomingShare?>(null)

    /** Shows the share waiting in cantus.json (just received, or kept when Android closed the app). */
    fun openIncoming() {
        val i = store.data.value.incoming ?: return
        if (i.expired()) { finishImport(i, "failed", "it waited more than a day", "", null); return }
        importing.value = i
    }

    fun importFile(rel: String) = java.io.File(getApplication<Application>().filesDir, rel)
    suspend fun fetchLink(url: String) = importer.fromLink(url)
    suspend fun copyPicked(uri: Uri) = withContext(Dispatchers.IO) { importer.copyIn(uri) }

    /** "Search on Pinterest": remember where the picture you share back should go. */
    fun startExternalSearch(t: ArtTarget, query: String) {
        val d = ImportDest.of(t)
        store.update { it.copy(pendingImport = com.cantus.player.data.PendingImport(java.util.UUID.randomUUID().toString(), System.currentTimeMillis(), d.kind.name, d.entity, d.title, d.purpose, query, "Artwork picker • " + t.title)) }
    }

    /**
     * Paste picture link (picture search): the copied address goes through the same checks as a shared link
     * (Pinterest Pins by oEmbed, https pictures only, web pages never read) and opens Import picture for [t].
     */
    fun importFromLink(text: String, t: ArtTarget): Boolean {
        val urls = com.cantus.player.data.ShareLinks.urlsIn(text)
        if (urls.isEmpty()) return false
        startExternalSearch(t, "")
        val share = com.cantus.player.data.IncomingShare(java.util.UUID.randomUUID().toString(), System.currentTimeMillis(), com.cantus.player.data.ShareLinks.PASTED,
            "PASTE", "text/plain", emptyList(), urls, com.cantus.player.data.ShareLinks.redact(urls.first()), emptyList())
        store.update { it.copy(incoming = share) }
        importing.value = share
        return true
    }

    fun pendingImport(): com.cantus.player.data.PendingImport? = store.data.value.pendingImport?.takeIf { !it.expired() }
    fun cancelPendingImport() = store.update { it.copy(pendingImport = null) }

    /** The picture saved for [d] now (for "Now" next to "New"). */
    fun savedArtFile(d: ImportDest): java.io.File? = artwork.fileFor(com.cantus.player.data.ArtKeys.of(d.kind, d.entity))

    /**
     * Saves the shared picture for [d] only (the whole picture, never cropped), then where it sits and its look.
     * Nothing else changes.
     */
    suspend fun applyImport(file: java.io.File, d: ImportDest, framing: com.cantus.player.data.Framing, bg: com.cantus.player.data.PageBg?, customArt: Int, provider: String): Boolean {
        val ok = artwork.save(d.kind, d.entity, com.cantus.player.data.ArtworkStore.Source.Local(Uri.fromFile(file)), provider, manual = true) != null
        if (ok) {
            setFraming(d.kind, d.entity, framing, bg, customArt, makeCustom = true)
            player.refreshArtwork(); viewModelScope.launch { artwork.cleanUpOrphans() }
        }
        return ok
    }

    /**
     * Where a picture sits (and, for a background, its look) — for this one song / album / artist / page only.
     * Two places that share the same picture file keep their own framing. [makeCustom] = a new picture was just
     * saved for this background, so show it.
     */
    fun setFraming(kind: com.cantus.player.data.ArtKind, entity: String, f: com.cantus.player.data.Framing, bg: com.cantus.player.data.PageBg?, customArt: Int?, makeCustom: Boolean) {
        val key = com.cantus.player.data.ArtKeys.of(kind, entity)
        if (kind == com.cantus.player.data.ArtKind.BACKGROUND) {
            val old = store.data.value.backgrounds[entity] ?: com.cantus.player.data.PageBg(dim = store.data.value.settings.bgDim, blur = if (entity == "player" || entity.startsWith("song:")) 0 else store.data.value.settings.bgBlur)
            val look = bg ?: old
            val next = look.copy(source = if (makeCustom) "custom" else old.source, frame = f, align = old.align)
            store.update { d -> d.copy(backgrounds = d.backgrounds + (entity to next)) }
            if (entity == "player" && makeCustom) store.settings { it.copy(playerLook = "Custom") }
        } else {
            store.update { d -> d.artwork[key]?.let { r -> d.copy(artwork = d.artwork + (key to r.copy(framing = f, updatedAt = System.currentTimeMillis()))) } ?: d }
            player.refreshArtwork()
        }
        if (customArt != null && customArt != store.data.value.settings.customArt) store.settings { it.copy(customArt = customArt) }
    }

    /** Saves a picture you found and adjusted: the picture first (the old one stays if that fails), then its framing. */
    suspend fun saveArtFramed(t: ArtTarget, c: com.cantus.player.data.ArtCandidate, f: com.cantus.player.data.Framing, bg: com.cantus.player.data.PageBg?, customArt: Int): Boolean {
        val ok = saveArt(t, c)
        if (ok) setFraming(t.kind, t.entity, f, bg, customArt, makeCustom = true)
        return ok
    }

    /** Closes Import picture: logs what happened, forgets the share and its temporary copies. */
    fun finishImport(share: com.cantus.player.data.IncomingShare, status: String, reason: String, retrieval: String, d: ImportDest?) {
        val pending = pendingImport()
        store.update { data ->
            val ev = com.cantus.player.data.ImportEvent(System.currentTimeMillis(), com.cantus.player.data.ShareLinks.appName(share.source), share.action.substringAfterLast('.'), share.mime, share.payload,
                pending?.id ?: "none", d?.title ?: pending?.title ?: "", d?.purpose ?: pending?.purpose ?: "", retrieval, status, reason)
            data.copy(
                incoming = data.incoming?.takeIf { it.id != share.id },
                imports = (listOf(ev) + data.imports).take(50),
                // The search is finished once its picture is applied to the same place.
                pendingImport = if (status == "applied" && d != null && pending != null && pending.entity == d.entity && pending.kind == d.kind.name) null else data.pendingImport,
            )
        }
        importing.value = null
        viewModelScope.launch(Dispatchers.IO) { importer.cleanUp(store.data.value.incoming?.files ?: emptyList()) }
    }

    /** This page's own background (null = back to the default from Appearance). Never touches the page's picture. */
    fun setPageBg(page: String, bg: com.cantus.player.data.PageBg?) {
        store.update { d -> d.copy(backgrounds = if (bg == null) d.backgrounds - page else d.backgrounds + (page to bg)) }
        if (bg == null || bg.source != "custom") viewModelScope.launch {
            if (bg == null) artwork.reset(com.cantus.player.data.ArtKind.BACKGROUND, page)
            artwork.cleanUpOrphans()
        }
    }

    /** The picture as a bitmap (from a saved file, the song file or the image cache — downloaded only if not cached). */
    private suspend fun pictureBitmap(model: Any?): android.graphics.Bitmap? {
        if (model == null) return null
        val app = getApplication<Application>()
        val req = coil.request.ImageRequest.Builder(app).data(model).allowHardware(false).build()
        return (coil.Coil.imageLoader(app).execute(req) as? coil.request.SuccessResult)?.drawable?.let { (it as? android.graphics.drawable.BitmapDrawable)?.bitmap }
    }

    /** A temporary copy for sharing (in the cache folder; replaced each time). */
    suspend fun pictureFile(model: Any?): java.io.File? = withContext(Dispatchers.IO) {
        val b = pictureBitmap(model) ?: return@withContext null
        val dir = java.io.File(getApplication<Application>().cacheDir, "shared").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        java.io.File(dir, "cantus-picture-${System.currentTimeMillis()}.jpg").also { f -> f.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 92, it) } }
    }

    /** Saves the picture to Pictures/Cantus (Android 10+), or Cantus's own Pictures folder on older phones. */
    suspend fun savePictureToGallery(model: Any?, title: String): Boolean = withContext(Dispatchers.IO) {
        val b = pictureBitmap(model) ?: return@withContext false
        val app = getApplication<Application>()
        val name = title.replace(Regex("[^\\p{L}\\p{N} ._-]"), "").take(60).ifBlank { "picture" } + "-" + System.currentTimeMillis() + ".jpg"
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 29) {
                val v = android.content.ContentValues().apply {
                    put(android.provider.MediaStore.Images.Media.DISPLAY_NAME, name); put(android.provider.MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                    put(android.provider.MediaStore.Images.Media.RELATIVE_PATH, android.os.Environment.DIRECTORY_PICTURES + "/Cantus")
                }
                val uri = app.contentResolver.insert(android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return@runCatching false
                app.contentResolver.openOutputStream(uri)!!.use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
            } else {
                val dir = app.getExternalFilesDir(android.os.Environment.DIRECTORY_PICTURES)!!
                java.io.File(dir, name).outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 95, it) }
            }
            true
        }.getOrDefault(false)
    }

    /** Back to automatic: forget your pick (automatic look-ups may save a new one). */
    fun resetArt(t: ArtTarget) {
        artwork.reset(t.kind, t.entity)
        player.refreshArtwork()
        viewModelScope.launch { artwork.cleanUpOrphans() }
    }

    /** Shown online covers and photos are saved once, so they are never downloaded again and work offline. */
    fun keepArt(kind: com.cantus.player.data.ArtKind, entity: String, url: String?, provider: String) {
        if (url == null || data.value.artwork.containsKey(com.cantus.player.data.ArtKeys.of(kind, entity))) return
        viewModelScope.launch { artwork.ensure(kind, entity, url, provider) }
    }

    /** "Try not-found songs again" in Song info: only the songs without info, nothing else. */
    fun retryNotFound() {
        store.update { it.copy(notFound = emptySet()) }
        startSongInfoSync()
        msg("Looking up the songs that weren't found")
    }

    suspend fun applyMatch(songId: Long, c: Candidate, manual: Boolean): Boolean = com.cantus.player.data.SongInfoEngine.applyMatch(songId, c, manual)

    /**
     * "Use this match": saves your pick (or "None of these" = keep the file's info) at once, marked as yours so the
     * automatic look-ups never replace it. On failure nothing changes and [onFail] says why.
     */
    fun pickMatch(song: Song, c: Candidate?, onDone: () -> Unit, onFail: (String) -> Unit = {}) {
        viewModelScope.launch {
            if (c == null) {
                store.update { d -> d.copy(songInfo = d.songInfo - song.id, notFound = d.notFound + song.id, notFoundAt = d.notFoundAt + (song.id to Long.MAX_VALUE / 2), pending = d.pending + (song.id to "KEPT_FILE")) }
                store.flush()
                msg("Keeping the info from the file"); onDone()
            } else if (applyMatch(song.id, c, manual = true)) {
                store.update { d -> d.copy(pending = d.pending - song.id) }
                msg("Song info updated: ${c.title}"); onDone()
            } else onFail("Couldn't get the details from ${c.source} right now (busy or offline). Nothing was changed — try again in a minute.")
        }
    }

    /** Makes sure the full track list of an album is on the phone (downloads it once). */
    fun loadRelease(id: String) {
        if (id in data.value.releases || !data.value.settings.songInfoEnabled) return
        viewModelScope.launch {
            when { id.startsWith("it:") -> ITunes.release(id); else -> MusicBrainz.release(id) }?.let { r -> com.cantus.player.data.SongInfoEngine.saveRelease(id, r) }
        }
    }

    /**
     * Repairs the library once (Dec 2026, version 8), using only what is already on the phone:
     *  1. Song matches stay, but links to compilations ("Dhanush Dhamaka", Various Artists…) are removed, so those
     *     collections no longer give albums their track list or cover.
     *  2. Songs that were showing their album's chosen cover keep it as their OWN picture (so nothing changes on
     *     screen when album and song artwork become independent).
     *  3. Automatic album covers saved from now-rejected releases are forgotten (the right one is saved on next view).
     *  4. Wrong-year movie texts are looked up again. Your own picks are never changed.
     */
    private suspend fun repairLibrary() {
        val lib = library.first { it.ready && it.songs.isNotEmpty() }
        if (data.value.settings.repairVersion >= 1) return
        val log = ArrayList<com.cantus.player.data.RepairEntry>()
        val now = System.currentTimeMillis()
        val K = com.cantus.player.data.ReleaseKind
        store.update { d ->
            val info = d.songInfo.mapValues { (id, i) ->
                val r = i.releaseId?.let { d.releases[it] }
                val comp = i.releaseId != null && !i.manual && (i.releaseGroupType == "Compilation" || r?.type == "Compilation" ||
                    K.isCompilationRelease(r?.title ?: i.releaseTitle, r?.artist, r?.tracks?.map { it.title } ?: emptyList(), songTitle = i.title))
                if (!comp) i else {
                    log += com.cantus.player.data.RepairEntry(now, "SONG", id.toString(), "album: ${i.releaseTitle}", "album: ${K.movieFrom(i.title) ?: "from your file"}", "Release is a compilation, not the song's own album")
                    i.copy(releaseId = null, releaseGroupType = "Compilation", releaseTitle = K.movieFrom(i.title) ?: i.releaseTitle, trackNumber = null, trackCount = null, coverUrl = null)
                }
            }
            val keep = HashMap<String, com.cantus.player.data.ArtRef>()
            for (a in lib.albums) {
                val ref = d.artwork[com.cantus.player.data.ArtKeys.album(a.key)]?.takeIf { it.manual } ?: continue
                for (s in a.songs) {
                    val k = com.cantus.player.data.ArtKeys.song(s.id)
                    if (k !in d.artwork) { keep[k] = ref.copy(kind = com.cantus.player.data.ArtKind.SONG, entity = s.id.toString(), provider = "Album cover (kept)"); log += com.cantus.player.data.RepairEntry(now, "ARTWORK", k, "album cover (inherited)", "own copy of the same picture", "Song and album artwork are now independent") }
                }
            }
            val dropArt = d.artwork.filterValues { it.kind == com.cantus.player.data.ArtKind.ALBUM && !it.manual }.keys
            dropArt.forEach { log += com.cantus.player.data.RepairEntry(now, "ARTWORK", it, "automatic cover", "looked up again from the verified release", "Cover may have come from a compilation") }
            if (d.movies.isNotEmpty()) log += com.cantus.player.data.RepairEntry(now, "ALBUM", "all", "${d.movies.size} movie texts", "looked up again", "Movie text must match the album's year")
            d.copy(songInfo = info, artwork = d.artwork - dropArt + keep, movies = emptyMap(), albumReleases = emptyMap(), settings = d.settings.copy(repairVersion = 1))
        }
        com.cantus.player.data.RepairLog.add(log)
        com.cantus.player.data.SourceLog.add("All", "Library repair: ${log.size} corrections (see Repair history in the report)")
    }

    // ---------------- Your corrections (merge / move / same person / separate) ----------------

    private fun record(c: com.cantus.player.data.Correction) {
        com.cantus.player.data.RepairLog.add(listOf(com.cantus.player.data.RepairEntry(c.at, if (c.kind.endsWith("ARTIST")) "ARTIST" else "ALBUM", c.names.joinToString().ifEmpty { c.before.keys.joinToString() }, c.title, c.detail, "Your correction", automatic = false)))
    }

    /** Moves [songs] into the album [into] (Merge) or a new album named [newName] (Move songs). */
    fun moveSongs(songs: List<Song>, newName: String, into: Album?, kind: String, title: String) {
        if (songs.isEmpty() || newName.isBlank()) return
        val now = System.currentTimeMillis()
        val value = newName.trim() + "\u0001" + (into?.key ?: "")
        val c = com.cantus.player.data.Correction(now, now, kind, title, "${songCount(songs.size)} • " + java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(now)),
            before = songs.associate { it.id to data.value.albumMoves[it.id] })
        store.update { d -> d.copy(albumMoves = d.albumMoves + songs.associate { it.id to value }, corrections = listOf(c) + d.corrections) }
        record(c)
        msg(title, "Undo") { undo(c) }
    }

    fun mergeAlbum(from: Album, into: Album) = moveSongs(from.songs, into.title, into, "MERGE_ALBUM", "${from.title} → ${into.title}")

    /** "[from]" is the same person as [into]: every spelling of [from] shows as [into]. */
    fun sameArtist(from: Artist, into: Artist) {
        val now = System.currentTimeMillis()
        val keys = from.names.map { com.cantus.player.data.NameCleaner.key(it) }
        val c = com.cantus.player.data.Correction(now, now, "SAME_ARTIST", "${from.name} = ${into.name}", "Same person • " + java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(now)), names = keys)
        store.update { d -> d.copy(artistSame = d.artistSame + keys.associateWith { into.name }, artistApart = d.artistApart - keys.toSet(), corrections = listOf(c) + d.corrections) }
        record(c)
        msg("${from.name} now shows as ${into.name}", "Undo") { undo(c) }
    }

    /** [names] are someone else: they get their own artist page and are never joined automatically. */
    fun separateNames(artist: Artist, names: List<String>) {
        if (names.isEmpty()) return
        val now = System.currentTimeMillis()
        val keys = names.map { com.cantus.player.data.NameCleaner.key(it) }
        val c = com.cantus.player.data.Correction(now, now, "SEPARATE_ARTIST", names.joinToString(", ") + " ≠ " + artist.name, "Separated • " + java.text.SimpleDateFormat("d MMM", java.util.Locale.getDefault()).format(java.util.Date(now)), names = keys)
        store.update { d -> d.copy(artistApart = d.artistApart + keys, artistSame = d.artistSame - keys.toSet(), corrections = listOf(c) + d.corrections) }
        record(c)
        msg("Separated from ${artist.name}", "Undo") { undo(c) }
    }

    /** Puts things back exactly as they were before [c]. */
    fun undo(c: com.cantus.player.data.Correction) {
        store.update { d ->
            when (c.kind) {
                "MERGE_ALBUM", "MOVE_SONGS" -> d.copy(albumMoves = c.before.entries.fold(d.albumMoves) { m, (id, old) -> if (old == null) m - id else m + (id to old) })
                "SAME_ARTIST" -> d.copy(artistSame = d.artistSame - c.names.toSet())
                "SEPARATE_ARTIST" -> d.copy(artistApart = d.artistApart - c.names.toSet())
                else -> d
            }.copy(corrections = d.corrections.filter { it.id != c.id })
        }
        com.cantus.player.data.RepairLog.add(listOf(com.cantus.player.data.RepairEntry(System.currentTimeMillis(), "UNDO", c.id.toString(), c.title, "undone", "You undid this correction", automatic = false)))
    }

    /** Looks once for an album's real soundtrack when none of its songs' releases could be verified. */
    fun findAlbumRelease(album: Album) {
        val s = data.value.settings
        if (!s.songInfoEnabled || !s.useItunes || album.key in data.value.albumReleases) return
        val single = album.releaseId?.let { data.value.releases[it] }?.let { it.type == "Single" || it.tracks.size <= 2 } ?: false
        if (album.verified && !single) return
        viewModelScope.launch {
            if (!Net.allowed()) return@launch
            val (r, _) = ITunes.findAlbum(album.title, album.year?.toIntOrNull(), album.songs.map { it.title }) ?: return@launch
            store.update { d -> d.copy(albumReleases = d.albumReleases + (album.key to (r?.id ?: "none")), releases = if (r != null) d.releases + (r.id to r) else d.releases) }
        }
    }

    /** "About the movie" for an album page: looked up once on Wikipedia, then kept on the phone. */
    fun loadMovie(album: Album) {
        val s = data.value.settings
        if (!s.songInfoEnabled || !s.useWikidata || album.key in data.value.movies) return
        viewModelScope.launch {
            val m = com.cantus.player.data.Wikipedia.movie(album.title, album.year) ?: return@launch // not reachable: try next time
            store.update { it.copy(movies = it.movies + (album.key to m)) }
        }
    }

    private val wikidataTried = HashSet<String>()

    /** Artists matched without a MusicBrainz link (e.g. from iTunes): look them up on Wikipedia by name, once. */
    fun loadArtistByName(name: String) {
        val s = data.value.settings
        val key = "name:" + com.cantus.player.data.NameCleaner.key(name)
        if (!s.songInfoEnabled || !s.useWikidata || key in data.value.artists || !wikidataTried.add(key)) return
        viewModelScope.launch {
            if (!com.cantus.player.data.Net.allowed()) { wikidataTried.remove(key); return@launch }
            val w = com.cantus.player.data.Wikipedia.person(name)
            // Nothing (or no photo / text) on Wikipedia: TheAudioDB, exact name only.
            val t = if (w?.image == null || w.text == null) com.cantus.player.data.TheAudioDb.artist(name, null) else null
            // Saved even when nothing was found (type "none"), so Cantus doesn't ask again every time.
            val a = ArtistInfo(key, name, null, null, if (w == null && t?.photo == null && t?.about == null) "none" else null, description = w?.description, imageUrl = w?.image ?: t?.photo, about = w?.text ?: t?.about)
            store.update { it.copy(artists = it.artists + (key to a)) }
        }
    }

    fun loadArtist(id: String) {
        val s = data.value.settings
        if (!s.songInfoEnabled) return
        val cached = data.value.artists[id]
        // Already known; with Wikidata on, look once more for a photo and description (artists saved before had none).
        if (cached != null && (!s.useWikidata || cached.about != null || !wikidataTried.add(id))) return
        viewModelScope.launch {
            var a: ArtistInfo = MusicBrainz.artist(id) ?: return@launch
            if (data.value.settings.useWikidata) a.wikidataId?.let { q ->
                Wikidata.artist(q)?.let { (desc, img, wiki) ->
                    a = a.copy(description = desc, imageUrl = img)
                    wiki?.let { com.cantus.player.data.Wikipedia.summary(it) }?.let { w -> a = a.copy(about = w.text, imageUrl = a.imageUrl ?: w.image) }
                }
            }
            if (a.imageUrl == null || a.about == null) com.cantus.player.data.TheAudioDb.artist(a.name, id)?.let { t -> a = a.copy(imageUrl = a.imageUrl ?: t.photo, about = a.about ?: t.about) }
            store.update { it.copy(artists = it.artists + (id to a)) }
        }
    }

    /** Saves the song info report (Excel or PDF) to Downloads/Cantus and offers to open it. */
    fun exportReport(parts: com.cantus.player.data.ReportParts, pdf: Boolean, checks: Map<String, com.cantus.player.data.SourceCheck>) {
        viewModelScope.launch {
            val app = getApplication<Application>()
            // A problem while building the report shows a message; it never closes Cantus or stops the music.
            val saved = withContext(Dispatchers.IO) { runCatching { library.value.let { l -> com.cantus.player.data.SongInfoReport.export(app, l.songs, data.value, checks, parts, pdf, l.albums, l.artists, l.folders) } }.onFailure { com.cantus.player.data.SourceLog.add("Report", "Couldn't make the report: ${it.javaClass.simpleName}") }.getOrNull() }
            if (saved == null) { msg("Couldn't save the report"); return@launch }
            val (uri, where) = saved
            if (Build.VERSION.SDK_INT >= 29) msg("Saved to $where", "Open") {
                runCatching {
                    app.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW).setDataAndType(uri, if (pdf) "application/pdf" else "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }.onFailure { msg("No app on this phone can open ${if (pdf) "PDF" else "Excel"} files") }
            } else msg("Saved to $where")
        }
    }

    fun clearSongInfoCache() { store.clearCache(); msg("Song info cache cleared") }

    // ---------------- Lyrics found online (LRCLIB) ----------------

    private fun wifiBlocked(): Boolean = !Net.allowed()

    suspend fun searchLyrics(song: Song, query: String?): List<com.cantus.player.data.LyricsResult>? =
        if (wifiBlocked()) null else
        com.cantus.player.data.LrcLib.search(song.title, song.artist, song.durationMs, query)

    /** "Find lyrics online" turned on: quietly fetch the best match for a song with none (shown only in Cantus). */
    fun autoFindLyrics(song: Song) {
        if (!data.value.settings.lyricsOnline || song.id in data.value.lyrics || !Net.allowed()) return
        viewModelScope.launch {
            val best = searchLyrics(song, null)?.firstOrNull()?.text ?: return@launch
            store.update { it.copy(lyrics = it.lyrics + (song.id to best)) }
        }
    }


    /** Uses lyrics found online: kept inside Cantus (cantus.json), shown before searching again. Music files are never changed. */
    fun useLyrics(song: Song, text: String) {
        store.update { it.copy(lyrics = it.lyrics + (song.id to text)) }
        store.flush()
        lyricsVersion.value++
        msg("Lyrics saved in Cantus")
    }

    private var pendingLyrics: Pair<Song, String>? = null

    fun onWriteResult(ok: Boolean) {
        val (song, text) = pendingLyrics ?: return
        pendingLyrics = null
        if (!ok) { msg("The lyrics are saved in Cantus only"); return }
        viewModelScope.launch {
            val saved = com.cantus.player.data.SongTagWriter.writeLyrics(getApplication(), song, text)
            lyricsVersion.value++
            msg(if (saved) "Lyrics saved into \"${song.fileName}\"" else "Couldn't write into this file. The lyrics are saved in Cantus.")
        }
    }

    /** Goes up by one after lyrics are written into a file, so screens read the file again. */
    val lyricsVersion = MutableStateFlow(0)

    // ---------------- Backup ----------------

    fun exportBackup(uri: Uri) = viewModelScope.launch(Dispatchers.IO) {
        val ok = runCatching {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")!!.use { it.write(store.exportJson().toByteArray()) }
        }.isSuccess
        if (ok) settings { it.copy(lastBackupAt = System.currentTimeMillis()) }
        msg(if (ok) "Backup saved" else "Couldn't save the backup")
    }

    /** Reads a backup file and returns a short summary for the "Restore this backup?" box. */
    suspend fun readBackup(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching { getApplication<Application>().contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()
    }

    fun restoreBackup(text: String) { msg(if (store.importJson(text)) "Backup restored" else "That file isn't a Cantus backup") }

    val dataSize: String get() = formatSize(store.fileSize)
}

/** Shared across screens and kept while the app process lives. */

/** Where an imported picture goes: which picture of which song / album / artist / page. */
data class ImportDest(val kind: com.cantus.player.data.ArtKind, val entity: String, val title: String, val purpose: String) {
    companion object {
        fun of(t: ArtTarget): ImportDest = when (t) {
            is ArtTarget.ForSong -> ImportDest(t.kind, t.entity, t.title, "Song artwork")
            is ArtTarget.ForAlbum -> ImportDest(t.kind, t.entity, t.title, "Album cover")
            is ArtTarget.ForArtist -> ImportDest(t.kind, t.entity, t.title, "Artist photo")
            is ArtTarget.ForBackground -> ImportDest(t.kind, t.entity, t.name, pagePurpose(t.page))
        }
        fun pagePurpose(page: String) = when {
            page.startsWith("song:") -> "Song background (Now Playing)"
            page.startsWith("album:") -> "Album page background"
            page.startsWith("artist:") -> "Artist page background"
            page.startsWith("playlist:") -> "Playlist background"
            page == "player" -> "Now Playing background (all songs)"
            else -> "Page background"
        }
        fun of(p: com.cantus.player.data.PendingImport): ImportDest? =
            runCatching { ImportDest(com.cantus.player.data.ArtKind.valueOf(p.kind), p.entity, p.title, p.purpose) }.getOrNull()
    }
}

/** What the long-press artwork picker is changing. */
sealed interface ArtTarget {
    val kind: com.cantus.player.data.ArtKind
    val entity: String
    val title: String
    val subtitle: String
    val query: String
    data class ForSong(val song: Song) : ArtTarget {
        override val kind get() = com.cantus.player.data.ArtKind.SONG
        override val entity get() = song.id.toString()
        override val title get() = song.title
        override val subtitle get() = listOfNotNull(song.album, song.artist.takeIf { it != "Unknown artist" }, song.validYear.takeIf { it > 0 }?.toString()).joinToString(" • ")
        override val query get() = listOfNotNull(song.title, song.album).joinToString(" ")
    }
    data class ForAlbum(val album: Album) : ArtTarget {
        override val kind get() = com.cantus.player.data.ArtKind.ALBUM
        override val entity get() = album.key
        override val title get() = album.title
        override val subtitle get() = listOfNotNull(album.artist, album.year, songCount(album.songs.size)).joinToString(" • ")
        override val query get() = album.title
    }
    /** A page or player background: [page] = "artist:<key>", "album:<key>", "playlist:<id>" or "player". [base] = whose search words to use. */
    data class ForBackground(val page: String, val name: String, val base: ArtTarget?) : ArtTarget {
        override val kind get() = com.cantus.player.data.ArtKind.BACKGROUND
        override val entity get() = page
        override val title get() = name
        override val subtitle get() = "Page background"
        override val query get() = base?.query ?: name
    }
    data class ForArtist(val artist: Artist, val description: String?, val wikiTitle: String?) : ArtTarget {
        override val kind get() = com.cantus.player.data.ArtKind.ARTIST
        override val entity get() = com.cantus.player.data.ArtResolver.artistKey(artist.mbId, artist.name)
        override val title get() = artist.name
        override val subtitle get() = description ?: artist.role
        override val query get() = artist.name
    }
}

/** What the library is built from (besides the songs and settings): matches, releases and your corrections. */
data class LibInputs(
    val info: Map<Long, SongInfo>,
    val releases: Map<String, ReleaseInfo>,
    val albumReleases: Map<String, String>,
    val moves: Map<Long, String>,
    val same: Map<String, String>,
    val apart: Set<String>,
    val edits: Map<Long, com.cantus.player.data.SongEdit> = emptyMap(),
)
