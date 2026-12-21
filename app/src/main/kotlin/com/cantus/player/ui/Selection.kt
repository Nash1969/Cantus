package com.cantus.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Deselect
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FlipToBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.QueuePlayNext
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.Song
import com.cantus.player.data.songCount

/**
 * What is selected on one screen, by stable id (a song id, an album key or an artist key — never a row number, so
 * the selection stays right when the list is sorted, filtered or a song is removed).
 */
@Stable
class Selection(initial: Set<String> = emptySet()) {
    var keys by mutableStateOf<Set<String>>(LinkedHashSet(initial))
        private set
    val active: Boolean get() = keys.isNotEmpty()
    val size: Int get() = keys.size
    operator fun contains(key: String) = key in keys
    fun toggle(key: String) { keys = if (key in keys) keys - key else LinkedHashSet(keys).apply { add(key) } }
    fun selectAll(all: List<String>) { keys = LinkedHashSet(keys).apply { addAll(all) } }
    fun clear() { keys = emptySet() }
    fun invert(all: List<String>) { keys = all.filterTo(LinkedHashSet()) { it !in keys } }
    /** Items that left the list (deleted, filtered away) leave the selection too. */
    fun retain(all: Collection<String>) { val set = all.toHashSet(); if (keys.any { it !in set }) keys = keys.filterTo(LinkedHashSet()) { it in set } }

    companion object {
        val saver = Saver<Selection, ArrayList<String>>({ ArrayList(it.keys) }, { Selection(it.toSet()) })
    }
}

/** What a selection is made of: songs, or whole albums / artists (their songs are used for the actions). */
enum class SelectKind(val noun: String) { SONGS("song"), ALBUMS("album"), ARTISTS("artist") }

/** The selection currently shown in the bottom action bar, and how to turn it into songs. */
class SelectionHost(
    val kind: SelectKind,
    val selection: Selection,
    val allKeys: () -> List<String>,
    val songsOf: (Set<String>) -> List<Song>,
    /** The user playlist this list is, so "Remove from this playlist" can be offered (never deletes files). */
    val playlistId: Long?,
    val from: String,
)

/**
 * Remembers this screen's selection and, while something is selected, shows the action bar and makes Back clear
 * the selection first. [keys] is the list as shown now (in order); [songsOf] turns selected keys into songs.
 */
@Composable
fun rememberSelection(
    nav: AppNav, id: String, kind: SelectKind, keys: List<String>, from: String, playlistId: Long? = null,
    songsOf: (Set<String>) -> List<Song>,
): Selection {
    val sel = rememberSaveable(id, saver = Selection.saver) { Selection() }
    LaunchedEffect(keys) { sel.retain(keys) }
    val latestKeys by rememberUpdatedState(keys)
    val latestSongs by rememberUpdatedState(songsOf)
    val host = remember(sel, kind, playlistId, from) { SelectionHost(kind, sel, { latestKeys }, { latestSongs(it) }, playlistId, from) }
    if (sel.active) {
        DisposableEffect(host) {
            nav.selection = host
            onDispose { if (nav.selection === host) nav.selection = null }
        }
        BackHandler { sel.clear() }
    }
    return sel
}

/**
 * The bar at the bottom while selecting (in place of the mini player and tabs): how many are selected, select all,
 * the most used actions, and ⋮ for the rest.
 */
@Composable
fun SelectionBar(vm: MainViewModel, nav: AppNav, host: SelectionHost) {
    val sel = host.selection
    val all = host.allKeys()
    val songs = remember(sel.keys, all) { host.songsOf(sel.keys) }
    var menu by remember { mutableStateOf(false) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, tonalElevation = 3.dp) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = sel::clear) { Icon(Icons.Filled.Close, "Cancel selection") }
                Column(Modifier.weight(1f)) {
                    Text("${sel.size} selected", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    if (host.kind != SelectKind.SONGS) Text("${songCount(songs.size)} in ${sel.size} ${host.kind.noun}${if (sel.size == 1) "" else "s"}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { sel.selectAll(all) }, enabled = sel.size < all.size) { Icon(Icons.Filled.SelectAll, "Select all") }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "More selection options") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Select all (${all.size})") }, { menu = false; sel.selectAll(all) }, leadingIcon = { Icon(Icons.Filled.SelectAll, null) })
                        DropdownMenuItem({ Text("Deselect all") }, { menu = false; sel.clear() }, leadingIcon = { Icon(Icons.Filled.Deselect, null) })
                        DropdownMenuItem({ Text("Invert selection") }, { menu = false; sel.invert(all) }, leadingIcon = { Icon(Icons.Filled.FlipToBack, null) })
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp), horizontalArrangement = Arrangement.SpaceAround) {
                BarAction(Icons.Filled.PlayArrow, "Play") { vm.player.play(songs, 0, host.from); sel.clear() }
                BarAction(Icons.Filled.Shuffle, "Shuffle") { vm.player.play(songs, 0, host.from, shuffle = true); sel.clear() }
                BarAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist") { nav.sheet = Sheet.AddToPlaylist(songs.map { it.id }) }
                if (host.kind == SelectKind.SONGS) BarAction(Icons.Filled.Delete, "Delete") { nav.sheet = Sheet.DeleteSongs(songs.map { it.id }); sel.clear() }
                else BarAction(Icons.Filled.QueuePlayNext, "Play next") { vm.player.playNext(songs); vm.toast("${songCount(songs.size)} will play next"); sel.clear() }
                BarAction(Icons.Filled.MoreVert, "More") { nav.sheet = Sheet.Bulk(songs.map { it.id }, host.playlistId, host.kind) }
            }
        }
    }
}

@Composable
private fun BarAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(vertical = 2.dp)) {
        IconButton(onClick = onClick) { Icon(icon, label) }
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
    }
}

/**
 * Every action for the selected songs. "Remove from this playlist" only takes them out of the playlist; "Delete from
 * device" deletes the files for good (Android asks first) — the two are kept apart on purpose.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BulkActionsSheet(vm: MainViewModel, nav: AppNav, ids: List<Long>, playlistId: Long?, kind: SelectKind, close: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val songs = ids.mapNotNull { lib.byId[it] }
    if (songs.isEmpty()) return close()
    val context = LocalContext.current
    val done = { nav.selection?.selection?.clear(); close() }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.navigationBarsPadding()) {
            Text("${songCount(songs.size)} selected", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp))
            SheetAction(Icons.Filled.PlayArrow, "Play selected") { vm.player.play(songs, 0, nav.selection?.from ?: "Selected songs"); done() }
            SheetAction(Icons.Filled.Shuffle, "Shuffle selected") { vm.player.play(songs, 0, nav.selection?.from ?: "Selected songs", shuffle = true); done() }
            SheetAction(Icons.Filled.QueuePlayNext, "Play next") { vm.player.playNext(songs); vm.toast("${songCount(songs.size)} will play next"); done() }
            SheetAction(Icons.AutoMirrored.Filled.QueueMusic, "Add to queue") { vm.player.addToQueue(songs); vm.toast("Added ${songCount(songs.size)} to the queue"); done() }
            SheetAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist…") { nav.sheet = Sheet.AddToPlaylist(ids) }
            SheetAction(Icons.AutoMirrored.Filled.PlaylistAdd, "New playlist from selection") { nav.sheet = Sheet.NewPlaylist(ids) }
            val notFav = songs.filter { it.id !in data.favorites }
            if (notFav.isNotEmpty()) SheetAction(Icons.Filled.Favorite, "Add to favourites") { vm.setFavorites(notFav.map { it.id }, true); done() }
            if (notFav.size < songs.size) SheetAction(Icons.Filled.FavoriteBorder, "Remove from favourites") { vm.setFavorites(songs.map { it.id }, false); done() }
            if (playlistId != null && kind == SelectKind.SONGS) SheetAction(Icons.Filled.PlaylistRemove, "Remove from this playlist") { vm.removeFromPlaylist(playlistId, ids); done() }
            if (songs.any { it.id in data.newSongs }) SheetAction(Icons.Filled.NewReleases, "Mark as seen (not new)") { vm.markSeen(ids); done() }
            SheetAction(Icons.Filled.Share, "Share audio files") { shareSongs(context, songs); close() }
            SheetAction(Icons.Filled.Refresh, "Refresh song info") { vm.refreshSongInfo(ids); done() }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SheetAction(Icons.Filled.Delete, "Delete from device…", MaterialTheme.colorScheme.error) { nav.sheet = Sheet.DeleteSongs(ids); nav.selection?.selection?.clear() }
        }
    }
}

/** Shares the music files themselves with another app (Android's share box). */
fun shareSongs(context: android.content.Context, songs: List<Song>) {
    if (songs.isEmpty()) return
    val intent = if (songs.size == 1) android.content.Intent(android.content.Intent.ACTION_SEND).apply { putExtra(android.content.Intent.EXTRA_STREAM, songs[0].uri) }
    else android.content.Intent(android.content.Intent.ACTION_SEND_MULTIPLE).apply { putParcelableArrayListExtra(android.content.Intent.EXTRA_STREAM, ArrayList(songs.map { it.uri })) }
    intent.type = "audio/*"
    intent.addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(android.content.Intent.createChooser(intent, if (songs.size == 1) "Share \"${songs[0].title}\"" else "Share ${songCount(songs.size)}"))
}
