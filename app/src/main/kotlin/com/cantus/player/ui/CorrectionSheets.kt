package com.cantus.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.Matching
import com.cantus.player.data.songCount

/*
 * 9.1–9.7 · Fixing how the library is grouped, by hand: merge albums, move songs to another album,
 * "same person as", separate names, and the list of your corrections with Undo.
 * Nothing in your music files changes; every correction can be undone.
 */

/** 9.1 · Album page ⋮ menu. */
@Composable
fun AlbumCorrectionsMenu(vm: MainViewModel, nav: AppNav, album: Album, onBackground: () -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    var merge by remember { mutableStateOf(false) }
    var move by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Merge with another album") }, { menu = false; merge = true }, leadingIcon = { Icon(Icons.Filled.Merge, null) })
            DropdownMenuItem({ Text("Move songs to another album") }, { menu = false; move = true }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallSplit, null) })
            DropdownMenuItem({ Text("Change cover") }, { menu = false; nav.artPicker = ArtTarget.ForAlbum(album) }, leadingIcon = { Icon(Icons.Filled.Image, null) })
            DropdownMenuItem({ Text("Page background") }, { menu = false; onBackground() }, leadingIcon = { Icon(Icons.Filled.Wallpaper, null) })
        }
    }
    if (merge) MergeAlbumSheet(vm, album) { merge = false }
    if (move) MoveSongsSheet(vm, album) { move = false }
}

/** Albums whose names are close to [album]'s: shown first as "likely the same". */
private fun likelySame(album: Album, all: List<Album>): List<Album> {
    val mine = album.names.ifEmpty { listOf(album.title) }.map { LibraryBuilder.albumKey(it) }
    return all.filter { it.key != album.key }.filter { other ->
        other.names.ifEmpty { listOf(other.title) }.map { LibraryBuilder.albumKey(it) }.any { o ->
            mine.any { m -> m.isNotEmpty() && (m == o || (minOf(m.length, o.length) >= 4 && Matching.osaDistance(m, o) <= 2) || Matching.similarity(m, o) >= 75) }
        }
    }
}

@Composable
private fun SectionHead(text: String) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 24.dp, top = 10.dp, bottom = 4.dp))

@Composable
private fun SearchField(q: String, hint: String, onChange: (String) -> Unit) =
    TextField(q, onChange, singleLine = true, placeholder = { Text(hint) }, leadingIcon = { Icon(Icons.Filled.Search, null) },
        shape = RoundedCornerShape(28.dp), colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp))

@Composable
private fun PickRow(title: String, sub: String, highlight: Boolean, leading: @Composable () -> Unit, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick)
            .then(if (highlight) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)) else Modifier)
            .padding(horizontal = 24.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** 9.2 + 9.3 · Merge this album into another (with a confirmation). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MergeAlbumSheet(vm: MainViewModel, album: Album, onDismiss: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<Album?>(null) }
    val likely = remember(lib.albums, album.key) { likelySame(album, lib.albums) }
    val all = lib.albums.filter { it.key != album.key && (q.isBlank() || it.title.contains(q.trim(), true)) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.navigationBarsPadding().heightIn(max = 640.dp)) {
            item {
                Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
                    Text("Merge “${album.title}” into…", style = MaterialTheme.typography.headlineSmall)
                    Text("Pick the album these songs really belong to. Nothing in your files changes, and you can undo it later.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SearchField(q, "Search albums") { q = it }
            }
            if (q.isBlank() && likely.isNotEmpty()) {
                item { SectionHead("Likely the same") }
                items(likely, key = { "l" + it.key }) { a ->
                    PickRow(a.title, listOfNotNull(a.year, songCount(a.songs.size), "similar name").joinToString(" • "), true, { AlbumCover(vm, a, 48.dp, corner = 10.dp) }) { target = a }
                }
            }
            item { SectionHead("All albums") }
            items(all, key = { it.key }) { a ->
                PickRow(a.title, listOfNotNull(a.year, songCount(a.songs.size)).joinToString(" • "), false, { AlbumCover(vm, a, 48.dp, corner = 10.dp) }) { target = a }
            }
        }
    }
    target?.let { t ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text("Merge ${album.title} into ${t.title}?") },
            text = { Text("${songCount(album.songs.size)} move${if (album.songs.size == 1) "s" else ""} to ${t.title}. Their own pictures, plays and favourites stay. Undo any time in More → Source health and song info → Song info → Your corrections.") },
            confirmButton = { Button(onClick = { vm.mergeAlbum(album, t); target = null; onDismiss() }) { Text("Merge") } },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancel") } },
        )
    }
}

/** 9.4 · Move some songs out of this album: into a new album, or into an existing one. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoveSongsSheet(vm: MainViewModel, album: Album, onDismiss: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val picked = remember(album.key) { album.songs.map { false }.toMutableStateList() }
    var toNew by remember { mutableStateOf(true) }
    var name by remember { mutableStateOf(album.title + (album.year?.let { " ($it)" } ?: " (2)")) }
    var existing by remember { mutableStateOf<Album?>(null) }
    var q by remember { mutableStateOf("") }
    val count = picked.count { it }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.navigationBarsPadding().heightIn(max = 680.dp)) {
            item {
                Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
                    Text("Move songs out of “${album.title}”", style = MaterialTheme.typography.headlineSmall)
                    Text("Tick the songs that belong to a different album.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(album.songs.size) { i ->
                val s = album.songs[i]
                PickRow(s.title, listOfNotNull(s.artist, s.validYear.takeIf { it > 0 }?.toString()).joinToString(" • "), false, { Checkbox(picked[i], { picked[i] = it }, Modifier.size(24.dp)) }) { picked[i] = !picked[i] }
            }
            item {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) {
                    SegmentedButton(toNew, { toNew = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("A new album") }
                    SegmentedButton(!toNew, { toNew = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("An existing album") }
                }
            }
            if (toNew) item {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("New album name") }, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp))
            } else {
                item { SearchField(q, "Search albums") { q = it } }
                items(lib.albums.filter { it.key != album.key && (q.isBlank() || it.title.contains(q.trim(), true)) }.take(60), key = { it.key }) { a ->
                    PickRow(a.title, listOfNotNull(a.year, songCount(a.songs.size)).joinToString(" • "), existing?.key == a.key,
                        { if (existing?.key == a.key) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary) else AlbumCover(vm, a, 40.dp, corner = 8.dp) }) { existing = a }
                }
            }
            item {
                Button(
                    onClick = {
                        val songs = album.songs.filterIndexed { i, _ -> picked[i] }
                        val into = if (toNew) null else existing
                        val target = into?.title ?: name.trim()
                        vm.moveSongs(songs, target, into, "MOVE_SONGS", "${songCount(songs.size)} → $target")
                        onDismiss()
                    },
                    enabled = count > 0 && (if (toNew) name.isNotBlank() else existing != null),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                ) { Text(if (count == 0) "Tick songs to move" else "Move ${songCount(count)}") }
            }
        }
    }
}

/** 9.5 / 9.6 · Artist page ⋮ menu. */
@Composable
fun ArtistCorrectionsMenu(vm: MainViewModel, nav: AppNav, artist: Artist, description: String?, onBackground: () -> Unit = {}) {
    var menu by remember { mutableStateOf(false) }
    var same by remember { mutableStateOf(false) }
    var separate by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More") }
        DropdownMenu(menu, { menu = false }) {
            DropdownMenuItem({ Text("Same person as…") }, { menu = false; same = true }, leadingIcon = { Icon(Icons.Filled.Merge, null) })
            if (artist.names.size > 1) DropdownMenuItem({ Text("Separate names") }, { menu = false; separate = true }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.CallSplit, null) })
            DropdownMenuItem({ Text("Change photo") }, { menu = false; nav.artPicker = ArtTarget.ForArtist(artist, description, null) }, leadingIcon = { Icon(Icons.Filled.Image, null) })
            DropdownMenuItem({ Text("Page background") }, { menu = false; onBackground() }, leadingIcon = { Icon(Icons.Filled.Wallpaper, null) })
        }
    }
    if (same) SameArtistSheet(vm, artist) { same = false }
    if (separate) SeparateNamesSheet(vm, artist) { separate = false }
}

/** 9.5 · "[artist]" is the same person as… */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SameArtistSheet(vm: MainViewModel, artist: Artist, onDismiss: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    var q by remember { mutableStateOf("") }
    var target by remember { mutableStateOf<Artist?>(null) }
    val first = Matching.phonetic(artist.name.substringBefore(' '))
    val likely = remember(lib.artists, artist.key) {
        lib.artists.filter { it.key != artist.key }.filter { a ->
            Matching.phonetic(a.name.substringBefore(' ')) == first || Matching.similarity(Matching.phonetic(a.name), Matching.phonetic(artist.name)) >= 75
        }.sortedByDescending { it.songs.size }.take(8)
    }
    val all = lib.artists.filter { it.key != artist.key && (q.isBlank() || it.name.contains(q.trim(), true)) }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        LazyColumn(Modifier.navigationBarsPadding().heightIn(max = 640.dp)) {
            item {
                Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
                    Text("“${artist.name}” is the same person as…", style = MaterialTheme.typography.headlineSmall)
                    Text("Their songs show under one name. You can separate them again later.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SearchField(q, "Search artists") { q = it }
            }
            if (q.isBlank() && likely.isNotEmpty()) {
                item { SectionHead("Likely the same") }
                items(likely, key = { "l" + it.key }) { a -> PickRow(a.name, "${songCount(a.songs.size)} • similar name", true, { ArtistAvatar(a.name, 48.dp, artistPhoto(vm, a)) }) { target = a } }
            }
            item { SectionHead("All artists") }
            items(all, key = { it.key }) { a -> PickRow(a.name, songCount(a.songs.size), false, { ArtistAvatar(a.name, 48.dp, artistPhoto(vm, a)) }) { target = a } }
        }
    }
    target?.let { t ->
        AlertDialog(
            onDismissRequest = { target = null },
            title = { Text("Show ${artist.name} as ${t.name}?") },
            text = { Text("${songCount(artist.songs.size)} will show under ${t.name}. Undo any time in More → Source health and song info → Song info → Your corrections.") },
            confirmButton = { Button(onClick = { vm.sameArtist(artist, t); target = null; onDismiss() }) { Text("Same person") } },
            dismissButton = { TextButton(onClick = { target = null }) { Text("Cancel") } },
        )
    }
}

/** 9.6 · Untick a name that is really someone else. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SeparateNamesSheet(vm: MainViewModel, artist: Artist, onDismiss: () -> Unit) {
    val keep = remember(artist.key) { artist.names.map { true }.toMutableStateList() }
    val counts = artist.names.map { n -> artist.songs.count { s -> Matching.splitArtists(s.artist).any { Matching.phonetic(it) == Matching.phonetic(n) } } }
    val off = artist.names.filterIndexed { i, _ -> !keep[i] }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().padding(bottom = 16.dp)) {
            Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)) {
                Text("Names shown as “${artist.name}”", style = MaterialTheme.typography.headlineSmall)
                Text("Untick a name that is really someone else. Its songs get their own artist page.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            artist.names.forEachIndexed { i, n ->
                PickRow(n, if (!keep[i]) "will be separated" else if (counts[i] > 0) "${songCount(counts[i])} in your files" else "from song info", false,
                    { Checkbox(keep[i], { keep[i] = it }, Modifier.size(24.dp)) }) { keep[i] = !keep[i] }
            }
            Button(onClick = { vm.separateNames(artist, off); onDismiss() }, enabled = off.isNotEmpty() && off.size < artist.names.size,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp)) {
                Text(if (off.isEmpty()) "Untick a name to separate it" else "Separate ${off.size} name${if (off.size == 1) "" else "s"}")
            }
        }
    }
}

/** 9.7 · Your corrections, with Undo (shown on the Song info page). */
@Composable
fun YourCorrections(vm: MainViewModel) {
    val data by vm.data.collectAsStateWithLifecycle()
    if (data.corrections.isEmpty()) return
    Column {
        SectionLabel("Your corrections • ${data.corrections.size}")
        SettingsCard {
            data.corrections.forEach { c ->
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    Icon(if (c.kind == "MOVE_SONGS" || c.kind == "SEPARATE_ARTIST") Icons.AutoMirrored.Filled.CallSplit else Icons.Filled.Merge, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f)) {
                        Text(c.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(c.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = { vm.undo(c) }) { Icon(Icons.AutoMirrored.Filled.Undo, null, Modifier.size(18.dp)); Text(" Undo") }
                }
            }
        }
    }
}

