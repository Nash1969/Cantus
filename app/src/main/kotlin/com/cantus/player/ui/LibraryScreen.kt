package com.cantus.player.ui

import androidx.compose.material3.FilterChip
import com.cantus.player.data.songCount
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.Folder
import com.cantus.player.data.formatLongDuration
import com.cantus.player.data.formatSize
import com.cantus.player.data.shortPath
import com.cantus.player.ui.theme.badgeColors
import androidx.compose.foundation.isSystemInDarkTheme

/** 4.1 · Library: music folders on the phone. */
@Composable
fun LibraryScreen(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    var sort by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf("Name") }
    val folders = when (sort) { "Songs" -> lib.folders.sortedByDescending { it.songs.size }; "Size" -> lib.folders.sortedByDescending { it.sizeBytes }; else -> lib.folders.sortedBy { it.name.lowercase() } }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            TabHeader {
                IconButton(onClick = { nav.open(Route.Search) }) { Icon(Icons.Filled.Search, "Search") }
                IconButton(onClick = { vm.rescan() }) { Icon(Icons.Filled.Refresh, "Rescan") }
            }
            TitleBlock("Library", "${lib.folders.size} folders • ${songCount(lib.songs.size)}")
            StorageCard(vm, nav)
            // Folder order: name, number of songs or size.
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Name", "Songs", "Size").forEach { k -> FilterChip(sort == k, { sort = k }, { Text(k) }) }
            }
        }
        items(folders, key = { it.path }) { f -> FolderRow(f) { nav.open(Route.FolderPage(f.path)) } }
        if (lib.hiddenFolders.isNotEmpty()) {
            item { SectionHeader("Hidden folders") }
            items(lib.hiddenFolders, key = { "h" + it.path }) { f ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.VisibilityOff, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(f.name, style = MaterialTheme.typography.bodyLarge)
                        Text("${songCount(f.songs.size)} • not shown anywhere", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.showFolder(f.path) }) { Text("Show") }
                }
            }
        }
    }
}

@Composable
fun FolderRow(f: Folder, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Folder, null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(f.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text("${songCount(f.songs.size)} • ${formatSize(f.sizeBytes)} • ${com.cantus.player.data.formatLongDuration(f.durationMs)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(shortPath(f.path), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 4.2 · Folder page, with 4.3 menu and 4.5 delete. */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun FolderPage(vm: MainViewModel, nav: AppNav, path: String) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    val folder = lib.folders.firstOrNull { it.path == path } ?: run { ClosesWhenMissing(nav, lib.ready); return }
    var menu by remember { mutableStateOf(false) }
    var delete by remember { mutableStateOf(false) }
    val songs = folder.songs
    val crumbs = shortPath(path).trim('/').split('/').dropLast(1)
    val selKeys = remember(songs) { songs.map { it.id.toString() } }
    val sel = rememberSelection(nav, "folder:$path", SelectKind.SONGS, selKeys, folder.name) { k -> songs.filter { it.id.toString() in k } }
    SubPage(folder.name, onBack = { nav.back() }, actions = {
        Box {
            IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
            DropdownMenu(menu, { menu = false }) {
                DropdownMenuItem({ Text("Play next") }, { menu = false; vm.player.playNext(songs) }, leadingIcon = { Icon(Icons.Filled.QueuePlayNext, null) })
                DropdownMenuItem({ Text("Add to queue") }, { menu = false; vm.player.addToQueue(songs) }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null) })
                DropdownMenuItem({ Text("Hide this folder from library") }, { menu = false; vm.hideFolder(path); nav.back() }, leadingIcon = { Icon(Icons.Filled.VisibilityOff, null) })
                HorizontalDivider()
                DropdownMenuItem({ Text("Delete folder from device", color = MaterialTheme.colorScheme.error) }, { menu = false; delete = true }, leadingIcon = { Icon(Icons.Filled.Delete, null, tint = MaterialTheme.colorScheme.error) })
            }
        }
    }) {
        item {
            Row(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)) {
                (listOf("Internal storage") + crumbs).forEach { Text("$it  ›  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Text(folder.name, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
            }
            DetailHeader(
                art = { Box(Modifier.size(120.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.primaryContainer), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Folder, null, Modifier.size(56.dp), tint = MaterialTheme.colorScheme.primary) } },
                title = folder.name,
                lines = listOf("${songCount(songs.size)} • ${formatLongDuration(folder.durationMs)} • ${formatSize(folder.sizeBytes)}"),
            ) { PlayShuffle({ vm.player.play(songs, 0, folder.name) }, { vm.player.play(songs, 0, folder.name, shuffle = true) }) }
        }
        item { FormatBreakdown(folder) }
        songs.forEachIndexed { i, s ->
            item(key = s.id) {
                val k = s.id.toString()
                SongRow(s, playing = s.id == player.currentId, showBadge = data.settings.showBadges, selected = if (sel.active) k in sel else null,
                    onLongClick = { sel.toggle(k) }, onMenu = { nav.sheet = Sheet.SongOptions(s.id) }) { if (sel.active) sel.toggle(k) else vm.player.play(songs, i, folder.name) }
            }
        }
    }
    if (delete) ConfirmDialog(
        Icons.Filled.Delete, "Delete folder \"${folder.name}\"?",
        "All ${songCount(songs.size)} in this folder (${formatSize(folder.sizeBytes)}) will be removed from your phone. This can't be undone. Android will ask you to confirm.",
        "Delete all", danger = true, onDismiss = { delete = false },
    ) { delete = false; vm.requestDelete(songs) { nav.back() } }
}

/** The coloured bar: how much of the folder is FLAC, M4A, MP3… */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FormatBreakdown(folder: Folder) {
    val counts = folder.songs.groupingBy { it.format }.eachCount().entries.sortedBy { it.key.tier }
    val total = folder.songs.size.coerceAtLeast(1)
    val lossless = folder.songs.count { it.format.lossless } * 100 / total
    val dark = isSystemInDarkTheme()
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
        Column {
            Row {
                Text("Formats", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("$lossless% lossless", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, color = Color(0xFFB8860B))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp))) {
                counts.forEach { (f, n) -> Box(Modifier.weight(n.toFloat()).fillMaxSize().background(badgeColors(f, false).first.let { if (dark) it.copy(alpha = 0.8f) else it })) }
            }
            Spacer(Modifier.height(8.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                counts.forEach { (f, n) -> Row(verticalAlignment = Alignment.CenterVertically) { FormatBadge(f); Text(" $n", style = MaterialTheme.typography.bodySmall); Spacer(Modifier.width(4.dp)) } }
            }
        }
    }
    @Suppress("UNUSED_VARIABLE") val unused = dark
}
