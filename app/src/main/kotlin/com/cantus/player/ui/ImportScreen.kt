@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cantus.player.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.cantus.player.data.ArtKind
import com.cantus.player.data.IncomingShare
import com.cantus.player.data.ShareLinks
import java.io.File
import kotlinx.coroutines.launch

/**
 * Import picture: what you shared to Cantus (a picture, or a Pinterest Pin link), where it will go,
 * and Apply. Nothing changes until you tap Apply. It opens on top of whatever you were doing, so
 * the page you were on, its scroll position and the music all stay as they were.
 */
@Composable
fun ImportScreen(vm: MainViewModel, share: IncomingShare) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val copies = remember(share.id) { share.files.map { vm.importFile(it) }.filter { it.isFile } }
    var fetched by remember(share.id) { mutableStateOf<File?>(null) }
    var picked by remember(share.id) { mutableStateOf<File?>(null) }
    var how by remember(share.id) { mutableStateOf(if (copies.isNotEmpty()) "copied from the app" else "") }
    var loading by remember(share.id) { mutableStateOf(false) }
    var failure by remember(share.id) { mutableStateOf<String?>(null) }
    var attempt by remember(share.id) { mutableIntStateOf(0) }
    val link = share.urls.firstOrNull { ShareLinks.kind(it) != ShareLinks.Kind.PAGE } ?: share.urls.firstOrNull()
    val isPin = link != null && ShareLinks.kind(link).let { it == ShareLinks.Kind.PIN || it == ShareLinks.Kind.PIN_SHORT }
    LaunchedEffect(share.id, attempt) {
        if (copies.isNotEmpty() || picked != null) return@LaunchedEffect
        if (link == null) { failure = share.problems.firstOrNull() ?: "nothing in it is a picture or a link to one"; return@LaunchedEffect }
        loading = true; failure = null
        val g = vm.fetchLink(link)
        loading = false; how = g.how
        if (g.file != null) fetched = g.file else failure = g.reason
    }
    val all = picked?.let { listOf(it) } ?: (copies + listOfNotNull(fetched))
    var index by remember(share.id) { mutableIntStateOf(0) }
    val file = all.getOrNull(index) ?: all.firstOrNull()
    val pending = remember(share.id) { vm.pendingImport() }
    val fromSearch = remember(share.id) { pending?.let { ImportDest.of(it) } }
    var dest by remember(share.id) { mutableStateOf(fromSearch) }
    var choosing by remember { mutableStateOf(false) }
    // Where the picture sits and how it looks — kept apart from the picture, which is saved whole.
    var framing by remember(share.id) { mutableStateOf(com.cantus.player.data.Framing.DEFAULT) }
    var look by remember(share.id) { mutableStateOf<com.cantus.player.data.PageBg?>(null) }
    var artSize by remember(share.id) { mutableIntStateOf(vm.data.value.settings.customArt) }
    var editing by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val g = vm.copyPicked(uri)
            if (g.file != null) { picked = g.file; how = "chosen from phone"; failure = null; index = 0 } else vm.toast("That picture can't be used: ${g.reason}")
        }
    }
    val source = ShareLinks.appName(share.source)
    fun cancel() = vm.finishImport(share, "cancelled", "", how.ifBlank { "not tried" }, dest)
    val ready = file != null && dest != null && !busy

    Dialog(onDismissRequest = { cancel() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val bars = fullScreenDialogBars() // real status / navigation bar sizes, window pinned to the whole screen
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(bars)) {
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { cancel() }) { Icon(Icons.Filled.Close, "Cancel") }
                    Text("Import picture", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Button(enabled = ready, onClick = {
                        val f = file ?: return@Button; val d = dest ?: return@Button
                        busy = true
                        scope.launch {
                            val provider = "Shared from $source" + if (how == "Pinterest oEmbed") " • Pinterest Pin" else ""
                            val ok = vm.applyImport(f, d, framing, look, artSize, provider)
                            if (ok) { vm.toast("Saved: ${d.title} • ${d.purpose}"); vm.finishImport(share, "applied", "", how, d) }
                            else { vm.toast("That picture couldn't be saved. Nothing was changed."); busy = false }
                        }
                    }) { Text("Apply") }
                }
                if (busy) androidx.compose.material3.LinearProgressIndicator(Modifier.fillMaxWidth())
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
                    when {
                        loading -> Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                CircularProgressIndicator()
                                Text(if (isPin) "Getting the Pin's picture from Pinterest…" else "Downloading the picture…", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                        file == null -> LinkOnly(link, isPin, source, failure ?: "", onOpen = {
                            runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                        }, onPick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, onRetry = { attempt++ })
                        else -> Preview(file, dest?.let { FramePurpose.of(it) }, framing) { if (dest != null) editing = true }
                    }
                    if (all.size > 1) LazyRow(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        itemsIndexed(all) { i, f ->
                            AsyncImage(f, "Picture ${i + 1}", Modifier.size(56.dp).clip(RoundedCornerShape(8.dp)).then(if (f == file) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(8.dp)) else Modifier).clickable { index = i }, contentScale = ContentScale.Crop)
                        }
                    }
                    if (file != null) {
                        val info = remember(file) { pictureInfo(file) }
                        Line("From $source • " + when (how) { "Pinterest oEmbed" -> "Pin link ${ShareLinks.redact(link)}"; "direct link" -> ShareLinks.redact(link); else -> how })
                        Line(info)
                    }
                    // Where it goes.
                    Surface(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainer) {
                        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                val d = dest
                                Text(
                                    when { d == null -> "CHOOSE WHERE IT GOES"; d == fromSearch -> if (file == null) "STILL WAITING FOR" else "FROM YOUR PINTEREST SEARCH"; else -> "USE FOR" },
                                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                                )
                                Text(d?.let { "${it.title} • ${it.purpose}" } ?: "Not chosen yet", style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            OutlinedButton(onClick = { choosing = true }) { Text(if (dest == null) "Choose" else "Change") }
                        }
                    }
                    if (file != null) {
                        dest?.let { d ->
                            Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                val now = remember(d, busy) { vm.savedArtFile(d) }
                                Thumb(now, "Now")
                                Thumb(file, "New", framing)
                            }
                        }
                        dest?.let { d ->
                            FilledTonalButton(onClick = { editing = true }, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                                Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp))
                                Text(if (d.kind == ArtKind.BACKGROUND) "Adjust position and look" else "Adjust position")
                            }
                        }
                        FlowRow(Modifier.padding(horizontal = 16.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { scope.launch { vm.toast(if (vm.savePictureToGallery(file, dest?.title ?: "Cantus picture")) "Saved to Pictures/Cantus" else "Couldn't save to Pictures") } }) {
                                Icon(Icons.Filled.Save, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Save to Pictures")
                            }
                            OutlinedButton(onClick = { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                                Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Other picture")
                            }
                            OutlinedButton(onClick = { cancel() }) { Icon(Icons.Filled.Close, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Cancel") }
                        }
                    }
                    Text(
                        dest?.let { "Only ${it.title}'s ${it.purpose.lowercase()} changes. Nothing else is touched, and nothing changes until you tap Apply." }
                            ?: "Choose where this picture goes. Nothing changes until you tap Apply.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                    )
                    if (pending != null && dest != fromSearch) TextButton(onClick = { vm.cancelPendingImport() }, Modifier.padding(horizontal = 8.dp)) { Text("Forget the Pinterest search for ${pending.title}") }
                }
            }
            if (choosing) DestinationSheet(vm, onPick = { if (it != dest) { framing = com.cantus.player.data.Framing.DEFAULT; look = null }; dest = it; choosing = false }, onClose = { choosing = false })
            val d = dest
            if (editing && file != null && d != null) ImageEditor(
                file, FramePurpose.of(d), d.title, d.purpose, framing,
                if (d.kind == ArtKind.BACKGROUND) (look ?: vm.data.value.backgrounds[d.entity]?.let { b -> if (FramePurpose.of(d) == FramePurpose.PLAYER_BG) playerBgAsShown(b) else b } ?: com.cantus.player.data.PageBg(source = "custom", blur = if (FramePurpose.of(d) == FramePurpose.PLAYER_BG) 0 else 1)) else null,
                artSize, applyLabel = "Done", onCancel = { editing = false },
                onApply = { f, bg, a -> framing = f; look = bg; artSize = a; editing = false },
            )
        }
    }
}

@Composable
private fun LinkOnly(link: String?, isPin: Boolean, source: String, reason: String, onOpen: () -> Unit, onPick: () -> Unit, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(Icons.Filled.CloudOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (link != null) "This is a link, not a picture" else "Nothing to import", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 12.dp))
        Text(
            (if (link != null) "$source shared ${if (isPin) "a Pin's address" else "a link"} (${ShareLinks.redact(link)}), and Cantus couldn't get its picture: $reason."
            else "$source shared something Cantus can't use: $reason.") + " Nothing was changed.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp),
        )
        FlowRow(Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (link != null) Button(onClick = onOpen) { Text(if (isPin) "Open the Pin" else "Open the link") }
            OutlinedButton(onClick = onPick) { Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Choose from phone") }
            if (link != null) OutlinedButton(onClick = onRetry) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Try again") }
        }
        Text(
            if (isPin) "Tip: in Pinterest, tap ••• → Download image, then use Choose from phone. Or share the picture itself to Cantus." else "Tip: save the picture to your phone, then use Choose from phone.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** The picture in the shape of where it goes (square, round, a portrait screen), placed as you adjusted it. Tap to adjust. */
@Composable
private fun Preview(file: File, purpose: FramePurpose?, framing: com.cantus.player.data.Framing, onAdjust: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(320.dp).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
        val conf = androidx.compose.ui.platform.LocalConfiguration.current
        val (shape, m) = when (purpose) {
            null -> RoundedCornerShape(16.dp) to Modifier.fillMaxSize()
            FramePurpose.SQUARE -> RoundedCornerShape(16.dp) to Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)
            FramePurpose.ROUND -> androidx.compose.foundation.shape.CircleShape to Modifier.aspectRatio(1f, matchHeightConstraintsFirst = true)
            else -> RoundedCornerShape(12.dp) to Modifier.aspectRatio(conf.screenWidthDp / (conf.screenHeightDp + 48f), matchHeightConstraintsFirst = true)
        }
        if (purpose == null) AsyncImage(file, "New picture", m.clip(shape), contentScale = ContentScale.Fit)
        else FramedImage(file, framing, m.clip(shape).clickable(onClickLabel = "Adjust position", onClick = onAdjust), contentDescription = "New picture")
    }
}

@Composable
private fun Thumb(file: File?, label: String, framing: com.cantus.player.data.Framing? = null) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        if (file != null) { if (framing != null) FramedImage(file, framing, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), contentDescription = label) else AsyncImage(file, label, Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop) }
        else Box(Modifier.size(72.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) { Text("Automatic", style = MaterialTheme.typography.labelSmall) }
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable private fun Line(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp), maxLines = 2, overflow = TextOverflow.Ellipsis)

@Composable private fun Label(text: String) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 2.dp))

private fun pictureInfo(f: File): String {
    val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, b)
    val kind = (b.outMimeType ?: "").substringAfter('/').uppercase().ifBlank { f.extension.uppercase() }
    return "${b.outWidth} × ${b.outHeight} • ${(f.length() + 512) / 1024} KB • $kind"
}

// ───────────────────────── Choose where it goes ─────────────────────────

/** Every place a picture can go: the playing song's pictures, or any song, album, artist or playlist you search for. */
@Composable
private fun DestinationSheet(vm: MainViewModel, onPick: (ImportDest) -> Unit, onClose: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val player by vm.player.state.collectAsStateWithLifecycle()
    val song = player.currentId?.let { lib.byId[it] }
    val album = song?.let { s -> lib.albums.firstOrNull { a -> a.songs.any { it.id == s.id } } }
    val artist = song?.let { s -> lib.artists.firstOrNull { a -> a.songs.any { it.id == s.id } } }
    var q by remember { mutableStateOf("") }
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Use this picture for…", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            if (song != null) {
                Head("Playing now • ${song.title}")
                Dest(Icons.Filled.MusicNote, "Song artwork", song.title) { onPick(ImportDest.of(ArtTarget.ForSong(song))) }
                Dest(Icons.Filled.Wallpaper, "Song background", "Behind Now Playing for this song") { onPick(ImportDest.of(ArtTarget.ForBackground("song:${song.id}", song.title, ArtTarget.ForSong(song)))) }
                album?.let { a ->
                    Dest(Icons.Filled.Album, "Album cover", a.title) { onPick(ImportDest.of(ArtTarget.ForAlbum(a))) }
                    Dest(Icons.Filled.Wallpaper, "Album page background", a.title) { onPick(ImportDest.of(ArtTarget.ForBackground("album:" + a.key, a.title, ArtTarget.ForAlbum(a)))) }
                }
                artist?.let { a ->
                    Dest(Icons.Filled.Person, "Artist photo", a.name) { onPick(ImportDest.of(ArtTarget.ForArtist(a, null, null))) }
                    Dest(Icons.Filled.Wallpaper, "Artist page background", a.name) { onPick(ImportDest.of(ArtTarget.ForBackground("artist:" + a.key, a.name, ArtTarget.ForArtist(a, null, null)))) }
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            Head("Something else")
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth().padding(horizontal = 16.dp), placeholder = { Text("Find a song, album, artist or playlist") }, leadingIcon = { Icon(Icons.Filled.Search, null) }, singleLine = true)
            val t = q.trim()
            if (t.length >= 2) {
                fun has(s: String) = s.contains(t, ignoreCase = true)
                lib.songs.filter { has(it.title) }.take(8).forEach { s ->
                    Found(Icons.Filled.MusicNote, s.title, "Song • ${s.album}", "Artwork" to { onPick(ImportDest.of(ArtTarget.ForSong(s))) },
                        "Background" to { onPick(ImportDest.of(ArtTarget.ForBackground("song:${s.id}", s.title, ArtTarget.ForSong(s)))) })
                }
                lib.albums.filter { has(it.title) }.take(5).forEach { a ->
                    Found(Icons.Filled.Album, a.title, "Album", "Cover" to { onPick(ImportDest.of(ArtTarget.ForAlbum(a))) },
                        "Background" to { onPick(ImportDest.of(ArtTarget.ForBackground("album:" + a.key, a.title, ArtTarget.ForAlbum(a)))) })
                }
                lib.artists.filter { a -> a.names.any { has(it) } }.take(5).forEach { a ->
                    Found(Icons.Filled.Person, a.name, "Artist", "Photo" to { onPick(ImportDest.of(ArtTarget.ForArtist(a, null, null))) },
                        "Background" to { onPick(ImportDest.of(ArtTarget.ForBackground("artist:" + a.key, a.name, ArtTarget.ForArtist(a, null, null)))) })
                }
                data.playlists.filter { has(it.name) }.take(5).forEach { p ->
                    Found(Icons.AutoMirrored.Filled.QueueMusic, p.name, "Playlist (playlists have no cover of their own)", null,
                        "Background" to { onPick(ImportDest.of(ArtTarget.ForBackground("playlist:${p.id}", p.name, null))) })
                }
            }
        }
    }
}

@Composable private fun Head(text: String) =
    Text(text.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 14.dp, bottom = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)

@Composable
private fun Dest(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun Found(icon: ImageVector, title: String, sub: String, first: Pair<String, () -> Unit>?, second: Pair<String, () -> Unit>) {
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f).padding(start = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        first?.let { (l, f) -> TextButton(onClick = f) { Text(l) } }
        TextButton(onClick = second.second) { Text(second.first) }
    }
}
