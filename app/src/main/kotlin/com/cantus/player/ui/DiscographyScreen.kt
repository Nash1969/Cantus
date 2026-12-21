package com.cantus.player.ui

import androidx.compose.material.icons.outlined.Circle

import androidx.compose.material.icons.filled.CheckCircle

import com.cantus.player.data.songCount
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.material.icons.filled.FilterList
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.MusicBrainz
import com.cantus.player.data.NameCleaner
import com.cantus.player.data.Song
import com.cantus.player.data.formatDuration
import com.cantus.player.data.formatLongDuration
import java.text.SimpleDateFormat
import java.util.Locale

/** Album cover: the phone's own album art, or the Cover Art Archive cover if allowed. */
@Composable
fun AlbumCover(vm: MainViewModel, album: Album, size: androidx.compose.ui.unit.Dp, modifier: Modifier = Modifier, corner: androidx.compose.ui.unit.Dp = 16.dp, overlay: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {}) {
    val data by vm.data.collectAsStateWithLifecycle()
    val local = album.songs.firstOrNull()?.let { albumArtUri(it.albumId) }
    // Only the verified release's cover (never a cover borrowed from a compilation a song was found in).
    val online = if (!data.settings.songInfoEnabled || !data.settings.coverArt || !com.cantus.player.data.Net.allowed()) null
        else album.releaseId?.takeIf { !it.startsWith("it:") && data.releases[it]?.hasCover != false }?.let { MusicBrainz.coverUrl(it) } ?: album.coverUrl
    // Saved cover first; an online cover is saved the first time it is shown (never downloaded again).
    LaunchedEffect(album.key, online) { if (online != null) vm.keepArt(com.cantus.player.data.ArtKind.ALBUM, album.key, online, if (online.contains("mzstatic")) "iTunes" else "Cover Art Archive") }
    val art = rememberArtwork()
    val models = remember(art, album.key, online) { com.cantus.player.data.ArtResolver.album(art, album.key, online, album.songs.map { it.albumId }) }
    Artwork(models.ifEmpty { listOfNotNull(local) }, album.title, size, modifier, corner, icon = Icons.Filled.Album, overlay = overlay)
}

/** 3.1 / 3.2 · Discography: Artists | Albums. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiscographyScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TabHeader {
            IconButton(onClick = { nav.open(Route.Search) }) { Icon(Icons.Filled.Search, "Search") }
            IconButton(onClick = { vm.rescan() }) { Icon(Icons.Filled.Refresh, "Rescan") }
        }
        val st = data.settings
        val sort = if (page == 0) st.discoArtistSort else st.discoAlbumSort
        val show = if (page == 0) st.discoArtistShow else st.discoAlbumShow
        val art = rememberArtwork()
        val artists = remember(lib.artists, st.discoArtistSort, st.discoArtistShow, data.playCounts, data.lastPlayed, data.artists, art) {
            DiscoFilters.artists(lib.artists, st.discoArtistSort, st.discoArtistShow) { a ->
                val info = a.mbId?.let { data.artists[it] } ?: data.artists["name:" + NameCleaner.key(a.name)]
                DiscoFilters.ArtistFacts(a.songs.sumOf { data.playCounts[it.id] ?: 0 }, a.songs.maxOfOrNull { data.lastPlayed[it.id] ?: 0L } ?: 0L, a.songs.maxOfOrNull { it.dateAddedSec } ?: 0L,
                    art.containsKey(com.cantus.player.data.ArtKeys.artist(com.cantus.player.data.ArtResolver.artistKey(a.mbId, a.name))) || info?.imageUrl != null, info?.about != null)
            }
        }
        val albums = remember(lib.albums, st.discoAlbumSort, st.discoAlbumShow, data.playCounts, art) {
            DiscoFilters.albums(lib.albums, st.discoAlbumSort, st.discoAlbumShow) { a ->
                DiscoFilters.AlbumFacts(a.songs.sumOf { data.playCounts[it.id] ?: 0 }, a.songs.maxOfOrNull { it.dateAddedSec } ?: 0L, a.coverUrl != null || art.containsKey(com.cantus.player.data.ArtKeys.album(a.key)))
            }
        }
        val filtered = show != "ALL"
        var filtering by remember { mutableStateOf(false) }
        TitleBlock("Discography", if (!lib.complete) "Sorting your albums and artists…" else if (page == 0) "${artists.size} of ${lib.artists.size} artists" else "${albums.size} of ${lib.albums.size} albums", trailing = {
            androidx.compose.material3.FilledTonalButton(onClick = { filtering = true }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                Icon(Icons.Filled.FilterList, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text(if (filtered || sort != "NAME_AZ") "Filter •" else "Filter")
            }
        })
        if (!lib.complete) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp)) {
            SegmentedButton(page == 0, { page = 0 }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Artists") }
            SegmentedButton(page == 1, { page = 1 }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Albums") }
        }
        if (filtered) Row(Modifier.padding(horizontal = 20.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Showing: " + ((if (page == 0) DiscoFilters.artistShows else DiscoFilters.albumShows).firstOrNull { it.first == show }?.second ?: show), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            androidx.compose.material3.TextButton(onClick = { vm.settings { if (page == 0) it.copy(discoArtistShow = "ALL") else it.copy(discoAlbumShow = "ALL") } }) { Text("Reset") }
        }
        val alphabetical = sort == "NAME_AZ" || sort == "NAME_ZA"
        val order = if (sort == "NAME_ZA") "ZYXWVUTSRQPONMLKJIHGFEDCBA#" else "#ABCDEFGHIJKLMNOPQRSTUVWXYZ"
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        if (lib.complete && lib.songs.isEmpty()) EmptyState(Icons.Filled.Album, "No music yet", "Songs on this phone appear here, grouped by artist and album.")
        else if (page == 0 && artists.isEmpty() || page == 1 && albums.isEmpty()) EmptyState(Icons.Filled.FilterList, "Nothing matches this filter", "Tap Reset to see everything again.")
        else if (page == 0) {
            val listState = androidx.compose.foundation.lazy.rememberLazyListState()
            // Long-press artists to select them; the actions use all their songs.
            val keys = remember(artists) { artists.map { it.key } }
            val sel = rememberSelection(nav, "disco-artists", SelectKind.ARTISTS, keys, "Artists") { k -> artists.filter { it.key in k }.flatMap { it.songs }.distinctBy { it.id } }
            val first = remember(artists) { DiscoFilters.firstIndex(artists.map { it.name }) }
            Box(Modifier.weight(1f)) {
                LazyColumn(Modifier.fillMaxSize().padding(end = if (alphabetical && artists.size > 20) 24.dp else 0.dp), state = listState) {
                    items(artists, key = { it.key }) { a ->
                        val picked = a.key in sel
                        Row(Modifier.fillMaxWidth().then(if (picked) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)) else Modifier)
                            .combinedClickable(onLongClick = { sel.toggle(a.key) }) { if (sel.active) sel.toggle(a.key) else nav.open(Route.ArtistPage(a.key)) }
                            .padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                ArtistAvatar(a.name, 52.dp, artistPhoto(vm, a))
                                if (sel.active) SelectTick(picked, Modifier.align(Alignment.Center))
                            }
                            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                Text(a.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(listOf(a.role, "${songCount(a.songs.size)}").filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                if (alphabetical && artists.size > 20) AlphabetIndex(first, artists.getOrNull(listState.firstVisibleItemIndex)?.let { DiscoFilters.letterOf(it.name) },
                    { i -> scope.launch { listState.scrollToItem(i) } }, Modifier.align(Alignment.TopEnd).fillMaxHeight(), order, artists.lastIndex)
            }
        } else {
            val gridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
            val keys = remember(albums) { albums.map { it.key } }
            val sel = rememberSelection(nav, "disco-albums", SelectKind.ALBUMS, keys, "Albums") { k -> albums.filter { it.key in k }.flatMap { it.songs }.distinctBy { it.id } }
            val first = remember(albums) { DiscoFilters.firstIndex(albums.map { it.title }) }
            Box(Modifier.weight(1f)) {
                LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize(), state = gridState, contentPadding = PaddingValues(start = 16.dp, top = 16.dp, bottom = 16.dp, end = if (alphabetical && albums.size > 20) 32.dp else 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    items(albums, key = { it.key }) { a ->
                        AlbumTile(vm, a, big = true, selected = if (sel.active) a.key in sel else null, onLongClick = { sel.toggle(a.key) }) { if (sel.active) sel.toggle(a.key) else nav.open(Route.AlbumPage(a.key)) }
                    }
                }
                if (alphabetical && albums.size > 20) AlphabetIndex(first, albums.getOrNull(gridState.firstVisibleItemIndex)?.let { DiscoFilters.letterOf(it.title) },
                    { i -> scope.launch { gridState.scrollToItem(i) } }, Modifier.align(Alignment.TopEnd).fillMaxHeight(), order, albums.lastIndex)
            }
        }
        if (filtering) DiscoFilterSheet(vm, page) { filtering = false }
    }
}

/** The round tick shown on a picture while selecting. */
@Composable
fun SelectTick(on: Boolean, modifier: Modifier = Modifier) {
    Icon(if (on) Icons.Filled.CheckCircle else Icons.Outlined.Circle, if (on) "Selected" else "Not selected",
        tint = Color.White, modifier = modifier.size(26.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.3f), CircleShape))
}

@Composable
fun ArtistAvatar(name: String, size: androidx.compose.ui.unit.Dp, photo: Any? = null) {
    val initials = com.cantus.player.data.NameCleaner.initials(name)
    Box(Modifier.size(size).clip(CircleShape).background(gradientFor(name)), contentAlignment = Alignment.Center) {
        Text(initials, color = Color.White, fontWeight = FontWeight.Bold, fontSize = (size.value * 0.34f).sp)
        // Photo from Wikidata / Wikimedia Commons covers the initials once it has loaded.
        // Saved photo, or the online one; if one can't be loaded the next is tried.
        val models = when (photo) { null -> emptyList(); is List<*> -> photo.filterNotNull(); else -> listOf(photo) }
        var i by remember(models) { mutableIntStateOf(0) }
        if (i < models.size) PictureIn(models[i], Modifier.matchParentSize(), name, onError = { i++ })
    }
}

/** Album cover with "5 of 12 songs" in the corner. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTile(vm: MainViewModel, a: Album, big: Boolean, selected: Boolean? = null, onLongClick: (() -> Unit)? = null, onClick: () -> Unit) {
    Column(Modifier.then(if (big) Modifier else Modifier.width(128.dp)).combinedClickable(onLongClick = onLongClick, onClick = onClick)) {
        AlbumCover(vm, a, if (big) 400.dp else 128.dp, Modifier.fillMaxWidth().aspectRatio(1f)) {
            if (selected != null) SelectTick(selected, Modifier.align(Alignment.TopStart).padding(8.dp))
            Box(Modifier.align(Alignment.BottomStart).padding(8.dp).background(Color.Black.copy(alpha = 0.62f), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 3.dp)) {
                // "3 of 6" only when the full track list is verified; otherwise just how many are on the phone.
                Text(if (a.verified) "${a.songs.size} of ${maxOf(a.totalTracks, a.songs.size)}" + if (big) " songs" else "" else songCount(a.songs.size), color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
        }
        Text(a.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(if (big) listOfNotNull(a.artist, a.year).joinToString(" • ") else a.year ?: a.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** 3.3 · Artist page. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistPage(vm: MainViewModel, nav: AppNav, key: String) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    val artist = lib.artists.firstOrNull { it.key == key } ?: run { ClosesWhenMissing(nav, lib.ready); return }
    LaunchedEffect(artist.mbId) { artist.mbId?.let { vm.loadArtist(it) } ?: vm.loadArtistByName(artist.name) }
    val info = artist.mbId?.let { data.artists[it] } ?: data.artists["name:" + NameCleaner.key(artist.name)]
    val albums = lib.albums.filter { al -> al.songs.any { s -> artist.songs.any { it.id == s.id } } }.sortedByDescending { it.year }
    val photo = artistPhoto(vm, artist)
    val page = "artist:" + artist.key
    val target = ArtTarget.ForArtist(artist, info?.description, artist.name.takeIf { info?.about != null })
    val bg = rememberPageBg(vm, page)
    val bgModels = pageBackgroundModels(vm, page, bg?.source ?: "off", photo)
    val selKeys = remember(artist.songs) { artist.songs.map { it.id.toString() } }
    val sel = rememberSelection(nav, page, SelectKind.SONGS, selKeys, artist.name) { k -> artist.songs.filter { it.id.toString() in k } }
    SubPage(artist.name, onBack = { nav.back() },
        actions = { ArtistCorrectionsMenu(vm, nav, artist, info?.description) { nav.background = ViewerImage(photo, artist.name, target, page) } },
        background = { if (bg != null) PageBackdrop(bgModels, bg) }) {
        item {
            DetailHeader(
                // Long-press the photo: choose another one.
                art = { Box(Modifier.combinedClickable(onClickLabel = "View photo", onClick = { if (photo.isNotEmpty()) nav.viewer = ViewerImage(photo, artist.name, target, page) }, onLongClickLabel = "Change photo", onLongClick = { nav.artPicker = target })) { ArtistAvatar(artist.name, 120.dp, photo) } },
                title = artist.name,
                lines = listOfNotNull(
                    (info?.description?.takeIf { data.settings.useWikidata } ?: info?.disambiguation)?.replaceFirstChar { it.uppercase() } ?: artist.role.ifBlank { null },
                    "${songCount(artist.songs.size)} on your phone • ${albums.size} album${if (albums.size == 1) "" else "s"}" + (info?.area?.let { " • $it" } ?: ""),
                ),
            ) { PlayShuffle({ vm.player.play(artist.songs, 0, artist.name) }, { vm.player.play(artist.songs, 0, artist.name, shuffle = true) }) }
        }
        info?.about?.takeIf { data.settings.useWikidata }?.let { about -> item { AboutBlock("About", about) } }
        if (albums.isNotEmpty()) {
            item { SectionHeader("Albums") }
            item {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(albums, key = { it.key }) { a -> AlbumTile(vm, a, big = false) { nav.open(Route.AlbumPage(a.key)) } }
                }
            }
        }
        item { SectionHeader("Songs on your phone") }
        artist.songs.forEachIndexed { i, s ->
            item(key = s.id) {
                val k = s.id.toString()
                SongRow(s, playing = s.id == player.currentId, showBadge = data.settings.showBadges, selected = if (sel.active) k in sel else null,
                    onLongClick = { sel.toggle(k) }, onMenu = { nav.sheet = Sheet.SongOptions(s.id) }) { if (sel.active) sel.toggle(k) else vm.player.play(artist.songs, i, artist.name) }
            }
        }
    }
}

/** 3.4 · Album page: every track of the album. Tracks not on your phone are grey. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumPage(vm: MainViewModel, nav: AppNav, key: String) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    val album = lib.albums.firstOrNull { it.key == key } ?: run { ClosesWhenMissing(nav, lib.ready); return }
    LaunchedEffect(album.releaseId) { album.releaseId?.let { vm.loadRelease(it) } }
    // No verified soundtrack yet (or only a single)? Look for the real one once.
    LaunchedEffect(album.key, album.verified) { vm.findAlbumRelease(album) }
    LaunchedEffect(album.key) { vm.loadMovie(album) }
    val movie = data.movies[album.key]?.about?.takeIf { data.settings.useWikidata }
    val release = album.releaseId?.let { data.releases[it] }

    // Match each MusicBrainz track to a song on the phone (by recording, else by name).
    data class TrackItem(val number: Int, val title: String, val lengthMs: Long, val song: Song?)
    val rows: List<TrackItem> = if (release != null && release.tracks.isNotEmpty()) {
        val left = album.songs.toMutableList()
        release.tracks.map { t ->
            val s = left.firstOrNull { data.songInfo[it.id]?.recordingId == t.recordingId }
                ?: left.firstOrNull { NameCleaner.key(it.title) == NameCleaner.key(t.title) }
                ?: left.maxByOrNull { com.cantus.player.data.Matching.titleScore(it.title, t.title) }?.takeIf { com.cantus.player.data.Matching.titleScore(it.title, t.title) >= 85 }
            if (s != null) left.remove(s)
            TrackItem(t.number, t.title, t.lengthMs, s)
        } + left.map { TrackItem(0, it.title, it.durationMs, it) }
    } else album.songs.mapIndexed { i, s -> TrackItem(data.songInfo[s.id]?.trackNumber ?: s.track.takeIf { it > 0 } ?: (i + 1), s.title, s.durationMs, s) }
    val owned = rows.mapNotNull { it.song }
    val total = rows.size
    val selKeys = remember(owned) { owned.map { it.id.toString() } }
    val sel = rememberSelection(nav, "album-songs:" + album.key, SelectKind.SONGS, selKeys, album.title) { k -> owned.filter { it.id.toString() in k } }
    val date = release?.date?.let { d -> runCatching { SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(d)!!) }.getOrNull() ?: d } ?: album.year

    val artMap = rememberArtwork()
    val cover = remember(artMap, album.key) { com.cantus.player.data.ArtResolver.album(artMap, album.key, album.coverUrl, album.songs.map { it.albumId }) }
    val page = "album:" + album.key
    val bg = rememberPageBg(vm, page)
    val firstSongArt = songArtModels(album.songs.firstOrNull())
    val bgModels = pageBackgroundModels(vm, page, bg?.source ?: "off", remember(cover, firstSongArt) { cover + firstSongArt })
    SubPage(album.title, onBack = { nav.back() },
        actions = { AlbumCorrectionsMenu(vm, nav, album) { nav.background = ViewerImage(cover, album.title, ArtTarget.ForAlbum(album), page) } },
        background = { if (bg != null) PageBackdrop(bgModels, bg) }) {
        item {
            DetailHeader(
                // Long-press the cover: choose another one.
                art = { AlbumCover(vm, album, 120.dp, Modifier.combinedClickable(onClickLabel = "View cover", onClick = { if (cover.isNotEmpty()) nav.viewer = ViewerImage(cover, album.title, ArtTarget.ForAlbum(album), page) }, onLongClickLabel = "Change cover", onLongClick = { nav.artPicker = ArtTarget.ForAlbum(album) })) },
                title = album.title,
                lines = listOfNotNull(
                    listOfNotNull(album.artist, date).joinToString(" • "),
                    listOfNotNull(release?.type, release?.label, formatLongDuration(rows.sumOf { it.lengthMs })).joinToString(" • "),
                ),
            ) { PlayShuffle({ vm.player.play(owned, 0, album.title) }, { vm.player.play(owned, 0, album.title, shuffle = true) }) }
        }
        if (movie != null) item { AboutBlock("About the movie", movie) }
        // Not checked: say so, instead of presenting the songs on the phone as the whole album.
        if (release == null || !album.verified) item {
            Text("${songCount(owned.size)} on this phone • full track list not checked yet", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
        }
        if (total > owned.size) item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Row {
                    Text("${owned.size} of $total songs on this phone", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text("${total - owned.size} missing", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                }
                Spacer(Modifier.height(6.dp))
                LinearProgressIndicator(progress = { owned.size.toFloat() / total }, Modifier.fillMaxWidth().height(6.dp), drawStopIndicator = {})
            }
        }
        rows.forEachIndexed { i, r ->
            item(key = "t$i") {
                val s = r.song
                if (s != null) {
                    val k = s.id.toString()
                    SongRow(s, playing = s.id == player.currentId, showBadge = data.settings.showBadges, selected = if (sel.active) k in sel else null,
                        leading = { TrackNumber(r.number) }, onLongClick = { sel.toggle(k) }, onMenu = { nav.sheet = Sheet.SongOptions(s.id) }) { if (sel.active) sel.toggle(k) else vm.player.play(owned, owned.indexOf(s), album.title) }
                } else {
                    Row(Modifier.fillMaxWidth().alpha(0.42f).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        TrackNumber(r.number); Spacer(Modifier.width(12.dp))
                        Artwork(null, album.title, 48.dp)
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(r.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("Not on your phone • ${formatDuration(r.lengthMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if (release != null) item {
            Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Public, null, Modifier.size(14.dp), tint = MaterialTheme.colorScheme.outline)
                Text("  Track list from ${release.source}" + if (data.settings.coverArt && release.hasCover) " • Cover from ${data.artwork[com.cantus.player.data.ArtKeys.album(album.key)]?.let { if (it.manual) "your pick (${it.provider})" else it.provider } ?: if (release.source == "MusicBrainz") "Cover Art Archive" else release.source}" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun TrackNumber(n: Int) = Text(if (n > 0) n.toString() else "–", Modifier.width(22.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)


/** An artist's photo: your pick, else the saved photo, else the online one (saved the first time it shows). */
@Composable
fun artistPhoto(vm: MainViewModel, artist: com.cantus.player.ui.Artist): List<Any> {
    val data by vm.data.collectAsStateWithLifecycle()
    val art = rememberArtwork()
    val key = com.cantus.player.data.ArtResolver.artistKey(artist.mbId, artist.name)
    val online = (artist.mbId?.let { data.artists[it] } ?: data.artists["name:" + NameCleaner.key(artist.name)])?.imageUrl?.takeIf { data.settings.useWikidata }
    LaunchedEffect(key, online) { vm.keepArt(com.cantus.player.data.ArtKind.ARTIST, key, online, when { online?.contains("theaudiodb") == true -> "TheAudioDB"; online?.contains("wikipedia/") == true -> "Wikipedia"; else -> "Wikidata" }) }
    return remember(art, key, online) { com.cantus.player.data.ArtResolver.artist(art, key, online) }
}


/** Discography → Filter: sort and "show" for the tab you are on (Artists and Albums are separate). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DiscoFilterSheet(vm: MainViewModel, page: Int, close: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val st = data.settings
    val sorts = if (page == 0) DiscoFilters.artistSorts else DiscoFilters.albumSorts
    val shows = if (page == 0) DiscoFilters.artistShows else DiscoFilters.albumShows
    val sort = if (page == 0) st.discoArtistSort else st.discoAlbumSort
    val show = if (page == 0) st.discoArtistShow else st.discoAlbumShow
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding().padding(bottom = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (page == 0) "Artists: sort & filter" else "Albums: sort & filter", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = { vm.settings { if (page == 0) it.copy(discoArtistSort = "NAME_AZ", discoArtistShow = "ALL") else it.copy(discoAlbumSort = "NAME_AZ", discoAlbumShow = "ALL") } }) { Text("Reset") }
            }
            Text("Sort by", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                sorts.forEach { (k, l) -> androidx.compose.material3.FilterChip(sort == k, { vm.settings { if (page == 0) it.copy(discoArtistSort = k) else it.copy(discoAlbumSort = k) } }, { Text(l) }) }
            }
            Text("Show", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 12.dp, bottom = 6.dp))
            androidx.compose.foundation.layout.FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                shows.forEach { (k, l) -> androidx.compose.material3.FilterChip(show == k, { vm.settings { if (page == 0) it.copy(discoArtistShow = k) else it.copy(discoAlbumShow = k) } }, { Text(l) }) }
            }
            Text(if (page == 0) "These choices apply to Artists only; Albums keep their own." else "These choices apply to Albums only; Artists keep their own. A–Z letters show when sorted by name.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 12.dp))
        }
    }
}
