package com.cantus.player.ui

import androidx.compose.material.icons.filled.Shuffle

import androidx.compose.material.icons.filled.MoreVert

import androidx.compose.material.icons.outlined.Circle

import androidx.compose.material.icons.filled.CheckCircle

import com.cantus.player.data.songCount
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.SortBy
import com.cantus.player.data.formatDuration
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription

private const val LETTERS = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ"

/** 1.1 · Home — every song on the phone. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val newSongs by vm.newSongs.collectAsStateWithLifecycle()
    // Only the playing song's id: Home doesn't redraw when the position or the queue changes.
    val currentId by remember { vm.player.state.map { it.currentId }.distinctUntilChanged() }.collectAsStateWithLifecycle(null)
    val s = data.settings
    val songs = remember(lib.songs, s.folderFilter, s.formatFilter) { filterSongs(lib.songs, s) }


    Column(Modifier.fillMaxSize()) {
        TabHeader {
            IconButton(onClick = { nav.open(Route.Search) }) { Icon(Icons.Filled.Search, "Search") }
            IconButton(onClick = { vm.rescan() }) { Icon(Icons.Filled.Refresh, "Rescan") }
        }
        val countText = scan?.let { sc -> if (sc.total > 0) "Scanning ${sc.done * 100 / sc.total}% · ${sc.done} of ${songCount(sc.total)}" else "Scanning…" }
            ?: "${songCount(songs.size)}"
        TitleBlock(if (s.folderFilter != null) s.folderFilter.substringAfterLast('/') else "All songs", countText, trailing = {
            if (newSongs > 0 && scan == null) {
                Pill("+$newSongs new"); Spacer(Modifier.width(8.dp))
            }
            // Shuffle all: a fresh random order every time (never the same as last time).
            if (songs.size > 1) { IconButton(onClick = { vm.player.play(songs, 0, "All songs", shuffle = true) }) { Icon(Icons.Filled.Shuffle, "Shuffle all songs") } }
            FilledTonalButton(onClick = { nav.sheet = Sheet.SortFilter }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Icon(Icons.Filled.FilterList, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Filter")
            }
        })
        Box(Modifier.weight(1f)) {
            when {
                !lib.ready -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                songs.isEmpty() -> EmptyState(Icons.Filled.MusicOff, "No music found", "Copy songs to this phone (for example into the Music folder), then tap ⟳.")
                s.gridView -> SongGrid(vm, nav, songs, currentId)
                else -> SongList(vm, nav, songs, currentId, showIndex = s.sortBy == SortBy.TITLE, badges = s.showBadges, from = "All songs")
            }
            SyncBar(vm, Modifier.align(Alignment.BottomCenter))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongList(vm: MainViewModel, nav: AppNav, songs: List<com.cantus.player.data.Song>, currentId: Long?, showIndex: Boolean, badges: Boolean, from: String) {
    val listState = rememberLazyListState()
    // New songs (badge until played, marked as seen, or 7 days old).
    val newMap by remember { vm.data.map { it.newSongs }.distinctUntilChanged() }.collectAsStateWithLifecycle(emptyMap())
    val newIds = remember(newMap) { com.cantus.player.data.NewSongs.current(newMap, System.currentTimeMillis()) }
    val keys = remember(songs) { songs.map { it.id.toString() } }
    val sel = rememberSelection(nav, "home-songs", SelectKind.SONGS, keys, from) { k -> songs.filter { it.id.toString() in k } }
    val scope = rememberCoroutineScope()
    // When the Last Played card first appears and you are at the top, show it (a list keeps its first row in place).
    val hasCard by vm.lastPlayed.collectAsStateWithLifecycle()
    LaunchedEffect(hasCard != null) { if (hasCard != null && listState.firstVisibleItemIndex <= 1 && listState.firstVisibleItemScrollOffset == 0) listState.scrollToItem(0) }
    // Room at the end so the last song isn't hidden behind the "Getting song info" bar.
    val syncing by remember { vm.sync.map { it != null }.distinctUntilChanged() }.collectAsStateWithLifecycle(false)
    var touching by remember { mutableStateOf<Char?>(null) }
    var bubbleY by remember { mutableStateOf(0f) }
    val letterOf = { s: com.cantus.player.data.Song -> s.title.trimStart().firstOrNull()?.uppercaseChar()?.let { if (it in 'A'..'Z') it else '#' } ?: '#' }
    Box(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxSize()) {
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(bottom = if (syncing) 88.dp else 8.dp)) {
                // 1.2 · Last Played: just above the first song (scrolls away with the list).
                item(key = "last-played", contentType = "last-played") { LastPlayedCard(vm, nav) }
                itemsIndexed(songs, key = { _, s -> s.id }, contentType = { _, _ -> "song" }) { i, song ->
                    val key = keys[i]
                    SongRow(song, playing = song.id == currentId, showBadge = badges, isNew = song.id in newIds,
                        selected = if (sel.active) key in sel else null,
                        onLongClick = { sel.toggle(key) }, onMenu = { nav.sheet = Sheet.SongOptions(song.id) }) {
                        if (sel.active) sel.toggle(key) else vm.player.play(songs, i, from)
                    }
                }
            }
            if (showIndex && songs.size > 20) {
                // 1.6 · A–Z jump: touch or drag the letters; a big letter bubble shows where you are.
                val first = remember(songs) { val m = HashMap<Char, Int>(); songs.forEachIndexed { i, s -> m.putIfAbsent(letterOf(s), i) }; m }
                var height by remember { mutableStateOf(1) }
                val jump = rememberUpdatedStateFn { y: Float ->
                    val idx = (y / height * LETTERS.length).toInt().coerceIn(0, LETTERS.lastIndex)
                    val letter = LETTERS[idx]
                    touching = letter; bubbleY = y
                    // The first song with this letter, or the next letter that has songs.
                    val target = first[letter] ?: LETTERS.substring(idx).firstNotNullOfOrNull { first[it] } ?: songs.lastIndex
                    scope.launch { listState.scrollToItem(target + 1) } // + 1: the Last Played card comes first
                }
                val visible = songs.getOrNull((listState.firstVisibleItemIndex - 1).coerceAtLeast(0))?.let(letterOf)
                Column(
                    Modifier.width(24.dp).fillMaxHeight().padding(vertical = 4.dp).systemGestureExclusion().onSizeChanged { height = it.height.coerceAtLeast(1) }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown()
                                down.consume(); jump.value(down.position.y)
                                while (true) {
                                    val e = awaitPointerEvent()
                                    val c = e.changes.firstOrNull() ?: break
                                    if (!c.pressed) break
                                    c.consume(); jump.value(c.position.y)
                                }
                                touching = null
                            }
                        },
                    verticalArrangement = Arrangement.SpaceEvenly, horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    LETTERS.forEach { c ->
                        val on = c == (touching ?: visible)
                        Box(Modifier.size(18.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                            Text(c.toString(), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        touching?.let { letter ->
            val density = androidx.compose.ui.platform.LocalDensity.current
            Box(
                Modifier.align(Alignment.TopEnd).padding(end = 40.dp)
                    .offset { androidx.compose.ui.unit.IntOffset(0, (bubbleY - with(density) { 40.dp.toPx() }).toInt().coerceAtLeast(0)) }
                    .size(80.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(letter.toString(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 36.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

/** Keeps the latest version of a lambda for long-running gesture code. */
@Composable
private fun <T> rememberUpdatedStateFn(f: (T) -> Unit) = androidx.compose.runtime.rememberUpdatedState(f)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SongGrid(vm: MainViewModel, nav: AppNav, songs: List<com.cantus.player.data.Song>, currentId: Long?) {
    val keys = remember(songs) { songs.map { it.id.toString() } }
    val sel = rememberSelection(nav, "home-songs", SelectKind.SONGS, keys, "All songs") { k -> songs.filter { it.id.toString() in k } }
    LazyVerticalGrid(GridCells.Fixed(2), contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "last-played", span = { androidx.compose.foundation.lazy.grid.GridItemSpan(2) }) { LastPlayedCard(vm, nav, inGrid = true) }
        itemsIndexed(songs, key = { _, s -> s.id }) { i, song ->
            val key = keys[i]
            Column(Modifier.combinedClickable(onLongClick = { sel.toggle(key) }) { if (sel.active) sel.toggle(key) else vm.player.play(songs, i, "All songs") }) {
                Box {
                    SongArt(song, 400.dp, Modifier.fillMaxWidth().aspectRatio(1f), corner = 16.dp)
                    if (sel.active) Icon(if (key in sel) Icons.Filled.CheckCircle else Icons.Outlined.Circle, if (key in sel) "Selected" else "Not selected",
                        tint = Color.White, modifier = Modifier.align(Alignment.TopStart).padding(8.dp).size(26.dp))
                    else IconButton(onClick = { nav.sheet = Sheet.SongOptions(song.id) }, modifier = Modifier.align(Alignment.TopEnd)) { Icon(Icons.Filled.MoreVert, "Song options", tint = Color.White) }
                    Box(Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp)) {
                        Text(formatDuration(song.durationMs), color = Color.White, fontSize = 11.sp)
                    }
                }
                Text(song.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    color = if (song.id == currentId) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 6.dp))
                Text(song.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 1.14 · "Getting song info · 124 of 683" bar while MusicBrainz lookups run. */
@Composable
fun SyncBar(vm: MainViewModel, modifier: Modifier = Modifier) {
    val sync by vm.sync.collectAsStateWithLifecycle()
    var hidden by remember { mutableStateOf(false) }
    val st = sync ?: return
    if (hidden) return
    val elapsed = System.currentTimeMillis() - st.startedAt
    val left = if (st.done > 3) (elapsed / st.done) * (st.total - st.done) / 60_000 else (st.total - st.done) * 2L / 60
    Surface(color = MaterialTheme.colorScheme.inverseSurface, shape = RoundedCornerShape(12.dp), modifier = modifier.fillMaxWidth().padding(12.dp)) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(progress = { st.done.toFloat() / st.total.coerceAtLeast(1) }, modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.inversePrimary, strokeWidth = 3.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Getting song info • ${st.done} of ${st.total}", color = MaterialTheme.colorScheme.inverseOnSurface, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("About ${left.coerceAtLeast(1)} min left • Apple iTunes, MusicBrainz", color = MaterialTheme.colorScheme.inverseOnSurface.copy(alpha = 0.75f), style = MaterialTheme.typography.bodySmall)
            }
            TextButton(onClick = { hidden = true }) { Text("Hide", color = MaterialTheme.colorScheme.inversePrimary) }
        }
    }
}

/** 1.2 · Search. */
@Composable
fun SearchScreen(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    // Kept when you open a result and come back.
    var q by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    // Keyboard only for a fresh search, not when coming back to your results.
    LaunchedEffect(Unit) { if (q.isEmpty()) focus.requestFocus() }
    val results = remember(q, lib.songs) {
        val t = q.trim().lowercase()
        if (t.isEmpty()) emptyList() else lib.songs.filter { t in it.title.lowercase() || t in it.artist.lowercase() || (it.album?.lowercase()?.contains(t) == true) }
    }
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
                TextField(
                    q, { q = it }, placeholder = { Text("Songs, artists, albums") }, singleLine = true,
                    colors = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent, focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                    modifier = Modifier.weight(1f).focusRequester(focus),
                )
                if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Filled.Close, "Clear") }
            }
        }
        if (q.isNotBlank()) Text("${songCount(results.size)} match “${q.trim()}”", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp))
        val keys = remember(results) { results.map { it.id.toString() } }
        val sel = rememberSelection(nav, "search", SelectKind.SONGS, keys, "Search") { k -> results.filter { it.id.toString() in k } }
        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(results, key = { _, s -> s.id }) { i, song ->
                val key = keys[i]
                SongRow(song, playing = song.id == player.currentId, showBadge = false, highlight = q.trim(), subtitle = song.artist + (song.album?.let { " • $it" } ?: ""),
                    trailing = { Text(com.cantus.player.data.formatDuration(song.durationMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) },
                    isNew = song.id in vm.data.value.newSongs,
                    selected = if (sel.active) key in sel else null,
                    onLongClick = { sel.toggle(key) }, onMenu = { nav.sheet = Sheet.SongOptions(song.id) }) {
                    if (sel.active) sel.toggle(key) else vm.player.play(results, i, "Search")
                }
            }
        }
    }
}

/** 1.3 · Sort & filter sheet. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SortFilterSheet(vm: MainViewModel, close: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val s = data.settings
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sort & filter", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                TextButton(onClick = { vm.settings { it.copy(sortBy = SortBy.TITLE, sortAscending = true, folderFilter = null, formatFilter = emptySet(), gridView = false) } }) { Text("Reset") }
            }
            Label("View")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(!s.gridView, { vm.settings { it.copy(gridView = false) } }, SegmentedButtonDefaults.itemShape(0, 2), icon = { Icon(Icons.AutoMirrored.Filled.ViewList, null, Modifier.size(18.dp)) }) { Text("List") }
                SegmentedButton(s.gridView, { vm.settings { it.copy(gridView = true) } }, SegmentedButtonDefaults.itemShape(1, 2), icon = { Icon(Icons.Filled.GridView, null, Modifier.size(18.dp)) }) { Text("Grid") }
            }
            Label("Sort by")
            listOf(SortBy.TITLE to "Title", SortBy.ARTIST to "Artist", SortBy.ALBUM to "Album", SortBy.DATE_ADDED to "Date added", SortBy.DURATION to "Duration").forEach { (by, name) ->
                Row(Modifier.fillMaxWidth().height(40.dp).combinedClickableNoRipple { vm.settings { it.copy(sortBy = by) } }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(s.sortBy == by, { vm.settings { it.copy(sortBy = by) } }); Text(name)
                }
            }
            Label("Order")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                val (a, z) = if (s.sortBy == SortBy.DATE_ADDED || s.sortBy == SortBy.DURATION) "Oldest / shortest" to "Newest / longest" else "A to Z" to "Z to A"
                SegmentedButton(s.sortAscending, { vm.settings { it.copy(sortAscending = true) } }, SegmentedButtonDefaults.itemShape(0, 2), icon = { Icon(Icons.Filled.ArrowDownward, null, Modifier.size(18.dp)) }) { Text(a, maxLines = 1) }
                SegmentedButton(!s.sortAscending, { vm.settings { it.copy(sortAscending = false) } }, SegmentedButtonDefaults.itemShape(1, 2), icon = { Icon(Icons.Filled.ArrowUpward, null, Modifier.size(18.dp)) }) { Text(z, maxLines = 1) }
            }
            Label("Folders")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.folderFilter == null, { vm.settings { it.copy(folderFilter = null) } }, { Text("All folders") }, leadingIcon = if (s.folderFilter == null) ({ Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }) else null)
                lib.folders.forEach { f ->
                    FilterChip(s.folderFilter == f.path, { vm.settings { it.copy(folderFilter = f.path) } }, { Text(f.name) })
                }
            }
            Label("Formats")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(s.formatFilter.isEmpty(), { vm.settings { it.copy(formatFilter = emptySet()) } }, { Text("All formats") }, leadingIcon = if (s.formatFilter.isEmpty()) ({ Icon(Icons.Filled.Check, null, Modifier.size(16.dp)) }) else null)
                lib.songs.map { it.format }.distinct().sortedBy { it.tier }.forEach { f ->
                    val on = f.name in s.formatFilter
                    FilterChip(on, { vm.settings { st -> st.copy(formatFilter = if (on) st.formatFilter - f.name else st.formatFilter + f.name) } }, { FormatBadge(f) })
                }
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hide short clips", style = MaterialTheme.typography.bodyLarge)
                    Text("Skip sounds under ${s.minDurationSec} seconds", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(s.hideShortClips, { on -> vm.settings { it.copy(hideShortClips = on) } })
            }
            val count = filterSongs(lib.songs, s).size
            Button(onClick = close, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) { Text("Show $count songs") }
        }
    }
}

@Composable
private fun Label(t: String) = Text(t, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp, bottom = 6.dp))

/** Click without the grey ripple (for whole-row radio choices). */
@Composable
fun Modifier.combinedClickableNoRipple(onClick: () -> Unit): Modifier =
    this.then(Modifier.pointerInput(onClick) { detectTapGestures { onClick() } })


/** Home's folder + format filters (from the Sort & filter sheet). */
fun filterSongs(all: List<com.cantus.player.data.Song>, s: com.cantus.player.data.Settings): List<com.cantus.player.data.Song> =
    all.filter { (s.folderFilter == null || it.folder == s.folderFilter) && (s.formatFilter.isEmpty() || it.format.name in s.formatFilter) }


/**
 * 1.2 · Last Played card: the last song, where you stopped and a Resume button. Tap the card to open Now Playing
 * for it. Shows the live state when it is the song playing now. Hidden when nothing has been played yet.
 */
@Composable
fun LastPlayedCard(vm: MainViewModel, nav: AppNav, inGrid: Boolean = false) {
    val point by vm.lastPlayed.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    val p = point ?: return
    if (!lib.ready) return
    val song = lib.byId[p.songId]
    val isCurrent = player.currentId == p.songId
    val playing = isCurrent && player.isPlaying
    val desc = if (song == null) "Last played song is no longer on this phone" else "Last played: ${song.title} by ${song.artist}. Tap to open the player."
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = if (inGrid) 0.dp else 16.dp, vertical = 4.dp)
            .semantics(mergeDescendants = true) { contentDescription = desc }
            .clickable(enabled = song != null, onClickLabel = "Open the player") { if (!isCurrent) vm.resumeLast(play = false); nav.showPlayer = true },
    ) {
        Row(Modifier.padding(start = 12.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (song != null) SongArt(song, 56.dp, corner = 12.dp)
            else Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) { Icon(Icons.Filled.MusicOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(if (isCurrent) "PLAYING NOW" else "LAST PLAYED", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
                Text(song?.title ?: "Song not found", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(song?.let { listOfNotNull(it.artist, it.album?.takeIf { a -> a.isNotBlank() && a != it.title }).joinToString(" • ") } ?: "It is no longer on this phone",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (song != null) LastPlayedProgress(vm, if (isCurrent) null else p.positionMs, p.durationMs.takeIf { it > 0 } ?: song.durationMs)
            }
            if (song == null) TextButton(onClick = { vm.hideLastPlayed() }) { Text("Hide") }
            else androidx.compose.material3.FilledIconButton(onClick = { if (isCurrent) vm.player.toggle() else vm.resumeLast(play = true) }, modifier = Modifier.size(48.dp)) {
                Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Resume")
            }
        }
    }
}

/** "1:42 / 4:39" and a thin bar. Follows the live position only for the song playing now (only this redraws). */
@Composable
private fun LastPlayedProgress(vm: MainViewModel, saved: Long?, duration: Long) {
    val live by vm.player.position.collectAsStateWithLifecycle()
    val pos = saved ?: live
    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.LinearProgressIndicator(
            progress = { if (duration > 0) (pos.toFloat() / duration).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.weight(1f).height(4.dp), drawStopIndicator = {}, gapSize = 0.dp,
        )
        Text("${formatDuration(pos)} / ${formatDuration(duration)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
    }
}
