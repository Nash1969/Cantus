package com.cantus.player.ui

import android.Manifest
import android.app.Activity
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

/** Pages that open on top of a tab. */
sealed interface Route {
    data object Search : Route
    data class PlaylistPage(val kind: PlaylistKind, val id: Long = 0) : Route
    data class ArtistPage(val key: String) : Route
    data class AlbumPage(val key: String) : Route
    data class FolderPage(val path: String) : Route
    data class SongDetails(val id: Long) : Route
    data object HiddenFolders : Route
    data object Duplicates : Route
    data class Compare(val key: String) : Route
    data object Stats : Route
    data object Equalizer : Route
    data object PlayerSettings : Route
    data object Appearance : Route
    data object DataBackup : Route
    data object Settings : Route
    data object MusicFolders : Route
    data object About : Route
    data object Licences : Route
    data object Help : Route
    data object SourceHealth : Route
    data object Navigation : Route
    data object Storage : Route
}

enum class PlaylistKind(val title: String) { FAVORITES("Favourites"), MOST("Most played"), LEAST("Least played"), RECENT("Recently added"), GEMS("Gems"), USER("") }

/** Bottom sheets and dialogs that can open over any screen. */
sealed interface Sheet {
    data class SongOptions(val id: Long, val playlistId: Long? = null) : Sheet
    data class AddToPlaylist(val ids: List<Long>) : Sheet
    data class NewPlaylist(val ids: List<Long>) : Sheet
    data class DeleteSongs(val ids: List<Long>) : Sheet
    /** Everything you can do with selected songs (from the selection bar's ⋮). */
    data class Bulk(val ids: List<Long>, val playlistId: Long?, val kind: SelectKind) : Sheet
    data object SortFilter : Sheet
    data object SleepTimer : Sheet
    data object UpNext : Sheet
    /** Save a gem from the playing song, or edit the saved gem [gemId]. */
    data class SaveGem(val gemId: Long? = null) : Sheet
    data object PlayerMenu : Sheet
    data class FindMatch(val id: Long) : Sheet
    data class FindLyrics(val id: Long) : Sheet
}

/**
 * One page on a tab's stack. [id] names its saved screen state (scroll position, Artists/Albums choice…).
 * [fromPlayer]: opened from Now Playing, so Back goes back to Now Playing.
 */
data class Entry(val route: Route, val id: Long, val fromPlayer: Boolean = false)

/**
 * Which tab is open, the pages opened on top of each tab, Now Playing and the open sheet.
 * Back always follows what you actually did: it closes the top-most thing first (picker, sheet,
 * Now Playing), then the last page you opened, then returns to your start tab, then leaves Cantus
 * (music keeps playing).
 */
class AppNav {
    var tab by mutableStateOf(Tab.HOME)
    /** The tab Back returns to, and Cantus opens on (More → Navigation → Open Cantus on). */
    var home by mutableStateOf(Tab.HOME)
    private val stacks = mutableStateMapOf<Tab, List<Entry>>()
    private var nextId = 1L
    var showPlayer by mutableStateOf(false)
    var sheet by mutableStateOf<Sheet?>(null)
    /** The long-press artwork picker, open over everything (also over Now Playing). */
    var artPicker by mutableStateOf<ArtTarget?>(null)
    /** A picture open full screen (tap on an artist photo, album cover or the player's picture). */
    var viewer by mutableStateOf<ViewerImage?>(null)
    /** Page background settings for [ViewerImage.page] (page ⋮ → Page background, or the viewer's Background). */
    var background by mutableStateOf<ViewerImage?>(null)
    /** The selection on the screen you are looking at (its action bar replaces the mini player and tabs). */
    var selection by mutableStateOf<SelectionHost?>(null)
    /** Called with the state key of a page that was closed, so its saved state is let go. */
    var onForget: (String) -> Unit = {}

    val topEntry: Entry? get() = stacks[tab]?.lastOrNull()
    val top: Route? get() = topEntry?.route

    /** Where the showing screen keeps its state: the tab's own page, or the opened page. */
    fun stateKey(): String = topEntry?.let { "page:${it.id}" } ?: "root:${tab.name}"

    /** Opens [r] on the current tab (the tab you are in stays selected). A double tap doesn't open it twice. */
    fun open(r: Route) {
        val fromPlayer = showPlayer
        showPlayer = false
        val s = stacks[tab].orEmpty()
        if (s.lastOrNull()?.route == r) return
        stacks[tab] = s + Entry(r, nextId++, fromPlayer)
    }

    /** Only for a page that belongs to another tab (a new playlist opens in Playlists). */
    fun openInTab(t: Tab, r: Route) { tab = t; open(r) }

    fun back(): Boolean {
        if (artPicker != null) { artPicker = null; return true }
        if (viewer != null) { viewer = null; return true }
        if (background != null) { background = null; return true }
        if (sheet != null) { sheet = null; return true }
        if (showPlayer) { showPlayer = false; return true }
        if (popPage()) return true
        if (tab != home) { tab = home; return true }
        return false
    }

    /** Closes the top page of this tab (and goes back to Now Playing if it was opened from there). */
    fun popPage(): Boolean {
        val s = stacks[tab].orEmpty()
        val e = s.lastOrNull() ?: return false
        stacks[tab] = s.dropLast(1)
        onForget("page:${e.id}")
        if (e.fromPlayer) showPlayer = true
        return true
    }

    /** The page for [r] can't be shown (its song, album or folder is gone): close it, once. */
    fun closeMissing(r: Route) { if (top == r) { val e = topEntry!!; stacks[tab] = stacks[tab].orEmpty().dropLast(1); onForget("page:${e.id}") } }

    /** Tapping the tab you are in goes back to its first page. */
    fun selectTab(t: Tab) {
        showPlayer = false
        if (t == tab) { stacks[t].orEmpty().forEach { onForget("page:${it.id}") }; stacks[t] = emptyList() } else tab = t
    }

    // ---- kept across screen rotation, theme changes and Android closing Cantus in the background ----
    fun save(): List<String> = buildList {
        add(tab.name); add(home.name); add(showPlayer.toString()); add(nextId.toString())
        stacks.forEach { (t, l) -> l.forEach { e -> add(listOf(t.name, e.id.toString(), e.fromPlayer.toString(), RouteCodec.encode(e.route)).joinToString(SEP)) } }
    }

    fun restore(l: List<String>) {
        runCatching {
            tab = Tab.valueOf(l[0]); home = Tab.valueOf(l[1]); showPlayer = l[2].toBoolean(); nextId = l[3].toLong()
            l.drop(4).forEach { line ->
                val p = line.split(SEP, limit = 4)
                val r = RouteCodec.decode(p[3]) ?: return@forEach
                val t = Tab.valueOf(p[0])
                stacks[t] = stacks[t].orEmpty() + Entry(r, p[1].toLong(), p[2].toBoolean())
            }
        }
    }

    private companion object { const val SEP = "\u001f" }
}

/** Routes as text, so the open pages survive Android recreating the screen. */
object RouteCodec {
    private const val S = "\u001e"
    private val objects: Map<String, Route> = listOf(
        Route.Search, Route.HiddenFolders, Route.Duplicates, Route.Stats, Route.Equalizer, Route.PlayerSettings,
        Route.Appearance, Route.DataBackup, Route.Settings, Route.MusicFolders, Route.About, Route.Licences, Route.Help,
        Route.SourceHealth, Route.Navigation, Route.Storage,
    ).associateBy { it.toString() }

    fun encode(r: Route): String = when (r) {
        is Route.PlaylistPage -> listOf("Playlist", r.kind.name, r.id.toString()).joinToString(S)
        is Route.ArtistPage -> "Artist$S${r.key}"
        is Route.AlbumPage -> "Album$S${r.key}"
        is Route.FolderPage -> "Folder$S${r.path}"
        is Route.SongDetails -> "Song$S${r.id}"
        is Route.Compare -> "Compare$S${r.key}"
        else -> r.toString()
    }

    fun decode(s: String): Route? = runCatching {
        val p = s.split(S)
        when (p[0]) {
            "Playlist" -> Route.PlaylistPage(PlaylistKind.valueOf(p[1]), p[2].toLong())
            "Artist" -> Route.ArtistPage(p[1])
            "Album" -> Route.AlbumPage(p[1])
            "Folder" -> Route.FolderPage(p[1])
            "Song" -> Route.SongDetails(p[1].toLong())
            "Compare" -> Route.Compare(p[1])
            else -> objects[s]
        }
    }.getOrNull()
}

/** A page whose song, album, artist, folder or playlist no longer exists closes itself (once, not while drawing). */
@Composable
fun ClosesWhenMissing(nav: AppNav, ready: Boolean = true) {
    val r = nav.top ?: return
    LaunchedEffect(ready, r) { if (ready) nav.closeMissing(r) }
}

fun audioPermission() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE

@Composable
fun CantusApp(vm: MainViewModel) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED) }
    LaunchedEffect(granted) { if (granted) vm.onPermissionGranted() }
    // If you allow music access in Android Settings and come back, notice it.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        granted = ContextCompat.checkSelfPermission(context, audioPermission()) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose {}
    }
    if (!granted) { WelcomeScreen(onGranted = { granted = true }); return }

    // Kept when Android recreates the screen (rotation, dark mode, coming back after a while).
    val nav = rememberSaveable(saver = androidx.compose.runtime.saveable.Saver<AppNav, List<String>>({ it.save() }, { AppNav().apply { restore(it) } })) { AppNav() }
    val states = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    nav.onForget = { states.removeState(it) }
    var restored by rememberSaveable { mutableStateOf(false) }
    val settings by vm.data.collectAsStateWithLifecycle()
    val st = settings.settings
    val startTab = movableTabs.firstOrNull { it.name == st.startTab && it.name !in st.hiddenTabs } ?: Tab.HOME
    // Open on your start tab only when Cantus starts, not when Android recreates the screen.
    LaunchedEffect(Unit) { if (!restored) { nav.home = startTab; nav.tab = startTab; restored = true } }
    LaunchedEffect(startTab) { nav.home = startTab }
    // Bottom tabs in your order, without hidden ones; More is always last.
    val barTabs = st.tabOrder.mapNotNull { n -> movableTabs.firstOrNull { it.name == n } }.let { it + (movableTabs - it.toSet()) }.filter { it.name !in st.hiddenTabs } + Tab.MORE
    var barShown by remember { mutableStateOf(true) }
    LaunchedEffect(st.hideBarOnScroll) { if (!st.hideBarOnScroll) barShown = true }
    val hideOnScroll = remember(st.hideBarOnScroll) {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                if (st.hideBarOnScroll) { if (available.y < -8f) barShown = false else if (available.y > 8f) barShown = true }
                return androidx.compose.ui.geometry.Offset.Zero
            }
        }
    }
    val openPlayer by vm.openPlayer.collectAsState()
    LaunchedEffect(openPlayer) { if (openPlayer) { nav.showPlayer = true; vm.openPlayer.value = false } }
    val snackbar = remember { SnackbarHostState() }
    val deleteLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.onDeleteResult(it.resultCode == Activity.RESULT_OK) }
    val writeLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { vm.onWriteResult(it.resultCode == Activity.RESULT_OK) }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                is UiEvent.Delete -> deleteLauncher.launch(IntentSenderRequest.Builder(e.sender).build())
                is UiEvent.Write -> writeLauncher.launch(IntentSenderRequest.Builder(e.sender).build())
                is UiEvent.Message -> launch {
                    snackbar.currentSnackbarData?.dismiss()
                    val r = snackbar.showSnackbar(e.text, e.action, duration = SnackbarDuration.Short)
                    if (r == SnackbarResult.ActionPerformed) e.onAction?.invoke()
                }
            }
        }
    }
    BackHandler(enabled = true) { if (!nav.back()) (context as? Activity)?.moveTaskToBack(true) }
    // Coming back to Cantus: maybe look for an update (at most every 12 hours; never blocks anything).
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e -> if (e == androidx.lifecycle.Lifecycle.Event.ON_START) vm.checkForUpdates(manual = false) }
        lifecycle.addObserver(obs); onDispose { lifecycle.removeObserver(obs) }
    }

    val player by vm.player.state.collectAsStateWithLifecycle()
    val position = vm.player.position.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val current = player.currentId?.let { lib.byId[it] }

    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.fillMaxSize()) {
            // Each page keeps its own state (scroll position, Artists/Albums…) while other pages are on top.
            Box(Modifier.weight(1f).nestedScroll(hideOnScroll)) { states.SaveableStateProvider(nav.stateKey()) { Screen(vm, nav) } }
            val selecting = nav.selection
            if (selecting != null) SelectionBar(vm, nav, selecting)
            else {
                MiniPlayer(player, current, { position.value }, onOpen = { nav.showPlayer = true }, onToggle = vm.player::toggle, onNext = vm.player::next)
                AnimatedVisibility(barShown) {
                    CantusNavBar(if (nav.tab in barTabs) nav.tab else Tab.MORE, barTabs, st.tabLabels) { nav.selectTab(it); barShown = true }
                }
                if (!barShown) Spacer(Modifier.navigationBarsPadding()) // keep clear of Android's own buttons while the bar is hidden
            }
        }
        AnimatedVisibility(nav.showPlayer && current != null, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
            NowPlayingScreen(vm, nav)
        }
        nav.viewer?.let { v -> ImageViewer(vm, nav, v) { nav.viewer = null } }
        nav.background?.let { v -> v.page?.let { p -> PageBackgroundSheet(vm, nav, p, v.title, v.target, v.models) { nav.background = null } } }
        nav.artPicker?.let { t -> ArtworkPicker(vm, t) { nav.artPicker = null } }
        // Share → Cantus: Import picture (on top of everything; the page underneath keeps its place).
        val importing by vm.importing.collectAsStateWithLifecycle()
        importing?.let { sh -> androidx.compose.runtime.key(sh.id) { ImportScreen(vm, sh) } }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (nav.showPlayer) 24.dp else 160.dp))
        Sheets(vm, nav)
        UpdateDialog(vm)
    }
}

@Composable
private fun Screen(vm: MainViewModel, nav: AppNav) {
    when (val r = nav.top) {
        null -> when (nav.tab) {
            Tab.HOME -> HomeScreen(vm, nav)
            Tab.PLAYLISTS -> PlaylistsScreen(vm, nav)
            Tab.DISCOGRAPHY -> DiscographyScreen(vm, nav)
            Tab.LIBRARY -> LibraryScreen(vm, nav)
            Tab.MORE -> MoreScreen(vm, nav)
        }
        Route.Search -> SearchScreen(vm, nav)
        is Route.PlaylistPage -> PlaylistPage(vm, nav, r)
        is Route.ArtistPage -> ArtistPage(vm, nav, r.key)
        is Route.AlbumPage -> AlbumPage(vm, nav, r.key)
        is Route.FolderPage -> FolderPage(vm, nav, r.path)
        is Route.SongDetails -> SongDetailsScreen(vm, nav, r.id)
        Route.HiddenFolders -> HiddenFoldersScreen(vm, nav)
        Route.Duplicates -> DuplicatesScreen(vm, nav)
        is Route.Compare -> CompareCopiesScreen(vm, nav, r.key)
        Route.Stats -> StatsScreen(vm, nav)
        Route.Equalizer -> EqualizerScreen(vm, nav)
        Route.PlayerSettings -> PlayerSettingsScreen(vm, nav)
        Route.Appearance -> AppearanceScreen(vm, nav)
        Route.DataBackup -> DataBackupScreen(vm, nav)
        Route.Settings -> SettingsScreen(vm, nav)
        Route.MusicFolders -> MusicFoldersScreen(vm, nav)
        Route.About -> AboutScreen(vm, nav)
        Route.Licences -> LicencesScreen(nav)
        Route.Help -> HelpScreen(nav)
        Route.SourceHealth -> SourceHealthScreen(vm, nav)
        Route.Navigation -> NavigationScreen(vm, nav)
        Route.Storage -> StorageScreen(vm, nav)
    }
}

@Composable
private fun Sheets(vm: MainViewModel, nav: AppNav) {
    val close = { nav.sheet = null }
    when (val s = nav.sheet) {
        null -> {}
        is Sheet.SongOptions -> SongOptionsSheet(vm, nav, s.id, s.playlistId, close)
        is Sheet.AddToPlaylist -> AddToPlaylistSheet(vm, nav, s.ids, close)
        is Sheet.NewPlaylist -> NameDialog("New playlist", "", "Create", help = "Add songs later from any song's options", onDismiss = close) { name ->
            val id = vm.createPlaylist(name, s.ids); close()
            if (s.ids.isEmpty()) nav.openInTab(Tab.PLAYLISTS, Route.PlaylistPage(PlaylistKind.USER, id))
        }
        is Sheet.DeleteSongs -> DeleteSongsDialog(vm, s.ids, close)
        is Sheet.Bulk -> BulkActionsSheet(vm, nav, s.ids, s.playlistId, s.kind, close)
        Sheet.SortFilter -> SortFilterSheet(vm, close)
        Sheet.SleepTimer -> SleepTimerSheet(vm, close)
        Sheet.UpNext -> UpNextSheet(vm, nav, close)
        is Sheet.SaveGem -> SaveGemSheet(vm, s.gemId, close)
        Sheet.PlayerMenu -> PlayerMenuSheet(vm, nav, close)
        is Sheet.FindMatch -> FindMatchSheet(vm, s.id, close)
        is Sheet.FindLyrics -> FindLyricsSheet(vm, s.id, close)
    }
}

/** Remembers a list across recompositions (small helper for screens). */
@Composable
fun <T> rememberList() = remember { mutableStateListOf<T>() }
