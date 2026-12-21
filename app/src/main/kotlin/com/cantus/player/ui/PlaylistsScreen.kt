package com.cantus.player.ui

import com.cantus.player.data.songCount
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.TrendingDown
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material3.FilterChip
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.Gem
import com.cantus.player.data.Song
import com.cantus.player.data.formatDuration
import com.cantus.player.data.formatLongDuration
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** 2.1 · Playlists tab. */
@Composable
fun PlaylistsScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val favSongs = data.favorites.mapNotNull { lib.byId[it] }
    val recent = recentlyAdded(lib.songs)
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            TabHeader {
                IconButton(onClick = { nav.open(Route.Search) }) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = { vm.rescan() }) { Icon(Icons.Filled.Refresh, "Rescan") }
            }
            TitleBlock("Playlists", "5 built-in • ${data.playlists.size} of yours")
        }
        item { PlaylistRow(Icons.Filled.Favorite, Color(0xFFEC407A) to Color(0xFFAD1457), "Favourites", "${songCount(favSongs.size)} • ${formatLongDuration(favSongs.sumOf { it.durationMs })}") { nav.open(Route.PlaylistPage(PlaylistKind.FAVORITES)) } }
        item { PlaylistRow(Icons.AutoMirrored.Filled.TrendingUp, Color(0xFFFF8F00) to Color(0xFFE53935), "Most played", "Your top songs by plays") { nav.open(Route.PlaylistPage(PlaylistKind.MOST)) } }
        item { PlaylistRow(Icons.AutoMirrored.Filled.TrendingDown, Color(0xFF546E7A) to Color(0xFF263238), "Least played", "Starts with songs never played") { nav.open(Route.PlaylistPage(PlaylistKind.LEAST)) } }
        item { PlaylistRow(Icons.Filled.Schedule, Color(0xFF26A69A) to Color(0xFF00695C), "Recently added", "${songCount(recent.size)} • last 30 days") { nav.open(Route.PlaylistPage(PlaylistKind.RECENT)) } }
        item { PlaylistRow(Icons.Filled.Diamond, Color(0xFF7E57C2) to Color(0xFF5B48B5), "Gems", "${data.gems.size} gems") { nav.open(Route.PlaylistPage(PlaylistKind.GEMS)) } }
        item {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 20.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Your playlists", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                FilledTonalButton(onClick = { nav.sheet = Sheet.NewPlaylist(emptyList()) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                    Icon(Icons.Filled.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(4.dp)); Text("New")
                }
            }
        }
        if (data.playlists.isEmpty()) item { Paragraph("No playlists yet. Tap New to make one, or long-press any song → Add to playlist.") }
        items(data.playlists.sortedByDescending { it.createdAt }, key = { it.id }) { p ->
            val songs = p.songIds.mapNotNull { lib.byId[it] }
            val first = songs.firstOrNull()
            Row(Modifier.fillMaxWidth().clickable { nav.open(Route.PlaylistPage(PlaylistKind.USER, p.id)) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Artwork(songArtModels(first), p.name, 56.dp, corner = 12.dp, icon = Icons.AutoMirrored.Filled.QueueMusic)
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                    Text("${songCount(songs.size)} • ${formatLongDuration(songs.sumOf { it.durationMs })}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PlaylistRow(icon: ImageVector, colors: Pair<Color, Color>, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(colors.first, colors.second))), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = Color.White)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

fun recentlyAdded(songs: List<Song>): List<Song> {
    val since = System.currentTimeMillis() / 1000 - 30L * 24 * 3600
    return songs.filter { it.dateAddedSec >= since }.sortedByDescending { it.dateAddedSec }
}

/** "Today", "Yesterday", "8 Dec". */
private fun dayLabel(sec: Long): String {
    val c = Calendar.getInstance(); val today = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    c.timeInMillis = sec * 1000
    val d = c.get(Calendar.DAY_OF_YEAR) to c.get(Calendar.YEAR)
    return when {
        d == today -> "Today"
        d.second == today.second && d.first == today.first - 1 -> "Yesterday"
        else -> SimpleDateFormat("d MMM", Locale.getDefault()).format(Date(sec * 1000))
    }
}

/** 2.3 · Playlist page, and the built-in ones (2.7 Most played … 2.10 Gems). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistPage(vm: MainViewModel, nav: AppNav, r: Route.PlaylistPage) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    if (r.kind == PlaylistKind.GEMS) return GemsPage(vm, nav)
    val user = if (r.kind == PlaylistKind.USER) data.playlists.firstOrNull { it.id == r.id } else null
    if (r.kind == PlaylistKind.USER && user == null) { ClosesWhenMissing(nav); return }
    val songs: List<Song> = when (r.kind) {
        PlaylistKind.FAVORITES -> data.favorites.mapNotNull { lib.byId[it] }
        PlaylistKind.MOST -> lib.songs.filter { (data.playCounts[it.id] ?: 0) > 0 }.sortedByDescending { data.playCounts[it.id] ?: 0 }.take(100)
        PlaylistKind.LEAST -> lib.songs.sortedWith(compareBy({ data.playCounts[it.id] ?: 0 }, { data.lastPlayed[it.id] ?: 0 })).take(100)
        PlaylistKind.RECENT -> recentlyAdded(lib.songs)
        else -> user!!.songIds.mapNotNull { lib.byId[it] }
    }
    val title = user?.name ?: r.kind.title
    // Recently Added keeps only the last 30 days, but when it has played through, music carries on with the rest of
    // All songs (repeat off). That happens in the play queue only; this list doesn't change.
    val then = if (r.kind == PlaylistKind.RECENT) lib.songs else emptyList()
    val sub = when (r.kind) {
        PlaylistKind.MOST -> "Your top songs • by play count"
        PlaylistKind.LEAST -> "Never played first"
        PlaylistKind.RECENT -> "${songCount(songs.size)} • last 30 days"
        else -> "${songCount(songs.size)} • ${formatLongDuration(songs.sumOf { it.durationMs })}"
    }
    var menu by remember { mutableStateOf(false) }
    var rename by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    val icon = when (r.kind) { PlaylistKind.FAVORITES -> Icons.Filled.Favorite; PlaylistKind.MOST -> Icons.AutoMirrored.Filled.TrendingUp; PlaylistKind.LEAST -> Icons.AutoMirrored.Filled.TrendingDown; PlaylistKind.RECENT -> Icons.Filled.Schedule; else -> Icons.AutoMirrored.Filled.QueueMusic }

    // Playlist background: only one you chose for THIS playlist. (It used to fall back to the first song's picture, so
    // Most played, Least played, Recently added and your playlists often showed the same picture — Dec 2026 fix.)
    val page = "playlist:" + (user?.id?.toString() ?: r.kind.name)
    val firstArt = songArtModels(songs.firstOrNull())
    val bg = rememberPageBg(vm, page)
    val bgModels = pageBackgroundModels(vm, page, bg?.source ?: "off", emptyList())
    // Song order: the playlist's own (your order, most plays, newest…) or A–Z by title (then the A–Z index shows).
    var az by androidx.compose.runtime.saveable.rememberSaveable(page) { mutableStateOf(false) }
    val shown = remember(songs, az) { if (az) songs.sortedBy { DiscoFilters.sortKey(it.title) } else songs }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val headerItems = 2 // header + order chips
    val first = remember(shown) { DiscoFilters.firstIndex(shown.map { it.title }) }
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val newIds = remember(data.newSongs) { com.cantus.player.data.NewSongs.current(data.newSongs, System.currentTimeMillis()) }
    val selKeys = remember(shown) { shown.map { it.id.toString() } }
    val sel = rememberSelection(nav, "playlist:$page", SelectKind.SONGS, selKeys, title, playlistId = user?.id) { k -> shown.filter { it.id.toString() in k } }
    SubPage(title, onBack = { nav.back() }, background = { if (bg != null) PageBackdrop(bgModels, bg) }, listState = listState,
        listOverlay = {
            if (az && shown.size > 20) AlphabetIndex(first, shown.getOrNull((listState.firstVisibleItemIndex - headerItems).coerceAtLeast(0))?.let { DiscoFilters.letterOf(it.title) },
                { i -> scope.launch { listState.scrollToItem(i + headerItems) } }, Modifier.align(Alignment.TopEnd).fillMaxHeight(), lastIndex = shown.lastIndex)
        }, actions = {
        IconButton(onClick = { nav.background = ViewerImage(firstArt, title, null, page) }) { Icon(Icons.Filled.Wallpaper, "Page background") }
        if (user != null) Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            // 2.4 · Playlist menu
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Rename") }, { menu = false; rename = true }, leadingIcon = { Icon(Icons.Filled.Edit, null) })
                DropdownMenuItem({ Text("Delete playlist", color = MaterialTheme.colorScheme.error) }, { menu = false; delete = true }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) })
            }
        }
    }) {
        item {
            DetailHeader(
                art = { Artwork(songArtModels(songs.firstOrNull()), title, 120.dp, corner = 16.dp, icon = icon) },
                title = title, lines = listOf(sub),
            ) { PlayShuffle({ vm.player.play(songs, 0, title, then = then) }, { vm.player.play(songs, 0, title, shuffle = true, then = then) }) }
        }
        item {
            if (songs.size > 1) Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(!az, { az = false }, { Text(when (r.kind) { PlaylistKind.MOST -> "Most plays"; PlaylistKind.LEAST -> "Fewest plays"; PlaylistKind.RECENT -> "Newest first"; else -> "Playlist order" }) })
                FilterChip(az, { az = true }, { Text("A–Z") })
            }
        }
        if (songs.isEmpty()) item {
            EmptyState(icon, "Nothing here yet", when (r.kind) {
                PlaylistKind.FAVORITES -> "Tap ♥ on Now Playing, or double-tap the cover, to add a song."
                PlaylistKind.MOST -> "Play some songs and they'll show up here."
                PlaylistKind.RECENT -> "Songs added to the phone in the last 30 days show up here."
                else -> "Long-press any song → Add to playlist."
            })
        }
        shown.forEachIndexed { i, song ->
            item(key = song.id) {
                val count = data.playCounts[song.id] ?: 0
                SongRow(
                    song, playing = song.id == player.currentId, showBadge = data.settings.showBadges,
                    artOverlay = { if (r.kind == PlaylistKind.MOST || r.kind == PlaylistKind.LEAST) CornerCount(count) },
                    trailing = if (r.kind == PlaylistKind.RECENT) ({ Text(dayLabel(song.dateAddedSec), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurfaceVariant) }) else null,
                    isNew = song.id in newIds,
                    selected = if (sel.active) song.id.toString() in sel else null,
                    onLongClick = { sel.toggle(song.id.toString()) }, onMenu = { nav.sheet = Sheet.SongOptions(song.id, user?.id) },
                    modifier = if (az && shown.size > 20) Modifier.padding(end = 24.dp) else Modifier,
                ) { if (sel.active) sel.toggle(song.id.toString()) else vm.player.play(shown, i, title, then = then) }
            }
        }
    }
    if (rename && user != null) NameDialog("Rename playlist", user.name, "Rename", onDismiss = { rename = false }) { vm.renamePlaylist(user.id, it); rename = false }
    if (delete && user != null) ConfirmDialog(Icons.Filled.Delete, "Delete \"${user.name}\"?", "Only the playlist is deleted. Its ${songCount(user.songIds.size)} stay on your phone.", "Delete", danger = true, onDismiss = { delete = false }) {
        delete = false; vm.deletePlaylist(user.id); nav.back()
    }
}

/** 2.10 · Gems: your favourite parts of songs. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GemsPage(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val gems: List<Pair<Gem, Song>> = data.gems.mapNotNull { g -> lib.byId[g.songId]?.let { g to it } }
    val total = gems.sumOf { it.first.endMs - it.first.startMs }
    SubPage("Gems", onBack = { nav.back() }) {
        item {
            DetailHeader(
                art = { Artwork(null, "gems", 120.dp, corner = 16.dp, icon = Icons.Filled.Diamond) },
                title = "Gems", lines = listOf("${gems.size} gems • ${formatLongDuration(total)}"),
            ) { PlayShuffle({ vm.player.playGems(gems) }, { vm.player.playGems(gems.shuffled()) }, playLabel = "Play gems") }
        }
        if (gems.isEmpty()) item { EmptyState(Icons.Filled.Diamond, "No gems yet", "On Now Playing, tap 💎 to save your favourite part of a song.") }
        itemsIndexed(gems, key = { _, g -> g.first.id }) { i, (g, s) ->
            SongRow(
                s, subtitle = "${g.label} • ${formatDuration(g.startMs)} – ${formatDuration(g.endMs)}", showBadge = false,
                trailing = {
                    Text(formatDuration(g.endMs - g.startMs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    IconButton(onClick = { nav.sheet = Sheet.SaveGem(g.id) }) { Icon(Icons.Filled.Edit, "Edit gem", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                    IconButton(onClick = { vm.deleteGem(g.id) }) { Icon(Icons.Filled.Delete, "Delete gem", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                },
            ) { vm.player.playGems(gems, i) }
        }
    }
}

