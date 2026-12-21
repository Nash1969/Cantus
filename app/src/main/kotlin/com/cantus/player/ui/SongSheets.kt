package com.cantus.player.ui

import com.cantus.player.data.songCount
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.formatDuration
import com.cantus.player.data.formatSize

@Composable
fun SheetAction(icon: ImageVector, label: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color)
        Spacer(Modifier.width(20.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = color)
    }
}

/** 1.10 · Song options (⋮ on a song row; long-press now selects songs). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongOptionsSheet(vm: MainViewModel, nav: AppNav, id: Long, playlistId: Long?, close: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val song = lib.byId[id] ?: return close()
    val fav = id in data.favorites
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                SongArt(song, 64.dp)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(song.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(song.artist + (song.album?.let { " • $it" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${formatDuration(song.durationMs)} • ${song.format.label} • ${song.shortFolder.trimStart('/')}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, maxLines = 1)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            SheetAction(Icons.Filled.QueuePlayNext, "Play next") { vm.player.playNext(listOf(song)); close() }
            SheetAction(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") { vm.player.addToQueue(listOf(song)); close() }
            SheetAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist…") { nav.sheet = Sheet.AddToPlaylist(listOf(id)) }
            if (playlistId != null) SheetAction(Icons.Filled.PlaylistRemove, "Remove from this playlist") { vm.removeFromPlaylist(playlistId, id); close() }
            SheetAction(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (fav) "Remove from favourites" else "Add to favourites") { vm.toggleFavorite(id); close() }
            albumKeyFor(lib, data, song)?.let { key -> SheetAction(Icons.Filled.Album, "Go to album") { close(); nav.open(Route.AlbumPage(key)) } }
            artistKeyFor(lib, song)?.let { key -> SheetAction(Icons.Filled.Person, "Go to artist") { close(); nav.open(Route.ArtistPage(key)) } }
            SheetAction(Icons.Filled.Info, "Song info") { close(); nav.open(Route.SongDetails(id)) }
            SheetAction(Icons.Filled.Image, "Change artwork") { close(); nav.artPicker = ArtTarget.ForSong(song) }
            if (id in data.newSongs) SheetAction(Icons.Filled.NewReleases, "Mark as seen (not new)") { vm.markSeen(listOf(id)); close() }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SheetAction(Icons.Filled.Delete, "Delete from device", MaterialTheme.colorScheme.error) { nav.sheet = Sheet.DeleteSongs(listOf(id)) }
        }
    }
}

fun albumKeyFor(lib: LibraryState, data: com.cantus.player.data.AppData, song: com.cantus.player.data.Song): String? =
    lib.albums.firstOrNull { a -> a.songs.any { it.id == song.id } }?.key ?: data.songInfo[song.id]?.releaseId

fun artistKeyFor(lib: LibraryState, song: com.cantus.player.data.Song): String? =
    lib.artists.firstOrNull { a -> a.songs.any { it.id == song.id } }?.key

/** 1.11 · Add to playlist. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddToPlaylistSheet(vm: MainViewModel, nav: AppNav, ids: List<Long>, close: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.navigationBarsPadding()) {
            Text("Add to playlist", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SheetAction(Icons.Filled.Add, "New playlist", MaterialTheme.colorScheme.primary) { nav.sheet = Sheet.NewPlaylist(ids) }
            val allFav = ids.all { it in data.favorites }
            PlaylistChoice(Icons.Filled.Favorite, "Favourites", "${songCount(data.favorites.size)}", allFav) {
                ids.forEach { id -> if (allFav || id !in data.favorites) vm.toggleFavorite(id, showMessage = false) }; close()
            }
            LazyColumn {
                items(data.playlists.sortedByDescending { it.createdAt }, key = { it.id }) { p ->
                    PlaylistChoice(Icons.AutoMirrored.Filled.QueueMusic, p.name, "${songCount(p.songIds.size)}", ids.all { it in p.songIds }) { vm.toggleInPlaylist(p.id, ids); close() }
                }
            }
        }
    }
}

@Composable
private fun PlaylistChoice(icon: ImageVector, name: String, sub: String, checked: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Column(Modifier.weight(1f).padding(start = 20.dp)) { Text(name, style = MaterialTheme.typography.bodyLarge); Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (checked) Icon(Icons.Filled.Check, "Already in it", tint = MaterialTheme.colorScheme.primary)
    }
}

/**
 * 1.14 · Delete song(s) from the phone, for good. On Android 11 and newer, Android's own box is the only question,
 * so Cantus doesn't ask first; on older Android, Cantus asks (Android has no box of its own there).
 */
@Composable
fun DeleteSongsDialog(vm: MainViewModel, ids: List<Long>, close: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val songs = ids.mapNotNull { lib.byId[it] }
    if (songs.isEmpty()) return close()
    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
        androidx.compose.runtime.LaunchedEffect(Unit) { vm.requestDelete(songs); close() }
        return
    }
    val title = if (songs.size == 1) "Delete \"${songs[0].title}\"?" else "Delete ${songCount(songs.size)}?"
    ConfirmDialog(
        Icons.Filled.Delete, title,
        "${formatSize(songs.sumOf { it.sizeBytes })} will be deleted from your phone for good. This can't be undone. Playlists only lose the song; your play history stays.",
        "Delete", danger = true, onDismiss = close,
    ) { vm.requestDelete(songs); close() }
}
