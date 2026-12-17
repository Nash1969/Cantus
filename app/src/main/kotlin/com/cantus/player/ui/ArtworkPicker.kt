@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cantus.player.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.cantus.player.data.ArtCandidate
import com.cantus.player.data.ArtKeys
import com.cantus.player.data.ArtKind
import com.cantus.player.data.ArtResolver
import com.cantus.player.data.ArtState
import com.cantus.player.data.Framing
import com.cantus.player.data.PageBg
import kotlinx.coroutines.launch

/** Shapes you can filter the results by (only pictures whose size is known). */
private val SHAPES = listOf("All", "Square", "Portrait", "Landscape", "HD")

internal fun shapeOf(c: ArtCandidate): String? {
    if (c.width <= 0 || c.height <= 0) return null
    val r = c.width.toFloat() / c.height
    return when { r > 1.15f -> "Landscape"; r < 0.87f -> "Portrait"; else -> "Square" }
}

internal fun matchesShape(c: ArtCandidate, shape: String) = when (shape) {
    "All" -> true
    "HD" -> maxOf(c.width, c.height) >= 1000
    else -> shapeOf(c) == shape
}

/** What the editor is working on: a search result (saved on Apply) or the picture already saved (only its framing changes). */
private sealed interface Editing {
    data class Result(val c: ArtCandidate) : Editing
    data class Current(val model: Any) : Editing
}

/**
 * 7.1–7.5 · Picture search for a song, album, artist or page background (long-press any picture).
 * Search → tap a result to preview it → Use and adjust (the editor) → Apply. Results, words and the scroll
 * position stay as they were when you come back from the preview or the editor. Nothing changes until Apply.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtworkPicker(vm: MainViewModel, target: ArtTarget, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    val art = rememberArtwork()
    val data by vm.data.collectAsStateWithLifecycle()
    val states by vm.artwork.states.collectAsStateWithLifecycle()
    val key = ArtKeys.of(target.kind, target.entity)
    val saved = art[key]
    val purpose = FramePurpose.of(target)
    val round = purpose == FramePurpose.ROUND
    val page = (target as? ArtTarget.ForBackground)?.page
    val albumOf by ArtResolver.albumOf.collectAsStateWithLifecycle()

    var fields by remember { mutableStateOf(vm.searchFields(target)) }
    var mode by remember { mutableStateOf("Smart") }
    var words by remember { mutableStateOf("") }
    var moreOptions by remember { mutableStateOf(false) }
    var runs by remember { mutableStateOf<List<com.cantus.player.data.ProviderRun>>(emptyList()) }
    var limit by remember { mutableIntStateOf(15) }
    var searchNo by remember { mutableIntStateOf(0) }
    var results by remember { mutableStateOf<List<ArtCandidate>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(false) }
    var source by remember { mutableStateOf("All") }
    var shape by remember { mutableStateOf("All") }
    var preview by remember { mutableStateOf<ArtCandidate?>(null) }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val grid = rememberLazyStaggeredGridState()

    // A new search cancels the old one (LaunchedEffect restarts when its keys change).
    LaunchedEffect(searchNo, limit) {
        loading = true; failed = false
        val all = fields + listOfNotNull(words.trim().takeIf { it.isNotEmpty() }?.let { MainViewModel.SearchField("Words", it) })
        val (r, ran) = vm.searchArt(target, mode, all, limit)
        runs = ran
        failed = r == null
        results = r.orEmpty()
        loading = false
    }
    fun search() { limit = 15; searchNo++ }

    val pickPhoto = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) editing = Editing.Result(ArtCandidate(uri.toString(), uri, uri, "From your phone", "Your picture"))
    }
    val clipboard = LocalClipboardManager.current

    val providers = remember(results) { listOf("All") + results.orEmpty().map { it.provider.substringBefore(" • ") }.distinct() }
    var showOthers by remember { mutableStateOf(false) }
    val filtered = results.orEmpty().filter { (source == "All" || it.provider.startsWith(source)) && matchesShape(it, shape) }
    val others = filtered.count { !it.relevant }
    // Pictures that don't mention this album / song / artist are kept apart until you ask for them.
    val shown = if (showOthers) filtered else filtered.filter { it.relevant }
    val kindName = when (target.kind) { ArtKind.SONG -> "Song artwork"; ArtKind.ALBUM -> "Album cover"; ArtKind.ARTIST -> "Artist photo"; ArtKind.BACKGROUND -> "Background" }
    val startBg = page?.let { data.backgrounds[it]?.let { b -> if (purpose == FramePurpose.PLAYER_BG) playerBgAsShown(b) else b } ?: PageBg(source = "custom", dim = data.settings.bgDim, blur = if (purpose == FramePurpose.PLAYER_BG) 0 else data.settings.bgBlur) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val bars = fullScreenDialogBars()
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            BackHandler(enabled = preview != null) { preview = null }
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().padding(top = bars.calculateTopPadding(), bottom = bars.calculateBottomPadding())) {
                    Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Close") }
                        Text(kindName, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                        if (saving) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                    LazyVerticalStaggeredGrid(
                        StaggeredGridCells.Fixed(3), Modifier.weight(1f), state = grid,
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalItemSpacing = 12.dp,
                    ) {
                        item(span = StaggeredGridItemSpan.FullLine, key = "head") {
                            Column {
                                // What it shows now, and what you can do with it.
                                Row(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    CurrentArt(vm, target, round)
                                    Column(Modifier.weight(1f).padding(start = 16.dp)) {
                                        Text(target.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text(listOf(target.subtitle, if (target is ArtTarget.ForBackground) purpose.label else "").filter { it.isNotBlank() }.joinToString(" • "),
                                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        val now = when {
                                            states[key] == ArtState.DOWNLOADING -> "Saving…"
                                            saved == null && target is ArtTarget.ForSong && albumOf[target.song.id]?.let { art[ArtKeys.album(it)]?.manual } == true -> "Now: the album cover"
                                            saved == null -> if (target.kind == ArtKind.SONG) "Now: from the file" else "Now: automatic"
                                            saved.manual -> "Now: your pick • ${saved.provider}"
                                            else -> "Now: ${saved.provider}"
                                        }
                                        Text(now, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSecondaryContainer, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 6.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.secondaryContainer).padding(horizontal = 10.dp, vertical = 4.dp))
                                        val current = remember(art, key) { vm.savedArtFile(ImportDest.of(target)) }
                                        if (current != null) Row {
                                            TextButton(onClick = { editing = Editing.Current(current) }, contentPadding = PaddingValues(horizontal = 4.dp)) { Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Adjust") }
                                            TextButton(onClick = { vm.resetArt(target); if (page != null) vm.setPageBg(page, null); onClose() }, contentPadding = PaddingValues(horizontal = 4.dp)) { Text(if (target.kind == ArtKind.BACKGROUND) "Remove" else "Reset") }
                                        }
                                    }
                                }
                                // Search words: one box with the search button, then the words found in the song's info.
                                TextField(
                                    value = words, onValueChange = { words = it }, singleLine = true,
                                    modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), shape = RoundedCornerShape(28.dp),
                                    leadingIcon = { Icon(Icons.Filled.Search, null) },
                                    trailingIcon = {
                                        Row {
                                            if (words.isNotEmpty()) IconButton(onClick = { words = "" }) { Icon(Icons.Filled.Clear, "Clear words") }
                                            FilledIconButton(onClick = { search() }, enabled = !loading) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Search") }
                                        }
                                    },
                                    placeholder = { Text(if (target.kind == ArtKind.ARTIST) "Add words: portrait, concert…" else "Add words: poster, still…") },
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                    keyboardActions = KeyboardActions(onSearch = { search() }),
                                    colors = TextFieldDefaults.colors(focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent),
                                )
                                Text("SEARCH WITH", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                FlowRow(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    fields.forEachIndexed { i, f ->
                                        FilterChip(f.on, { fields = fields.toMutableList().also { it[i] = f.copy(on = !f.on) } }, label = { Text("${f.kind}: ${f.value}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            leadingIcon = if (f.on) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null)
                                    }
                                    AssistChip({ moreOptions = !moreOptions }, { Text(if (moreOptions) "Fewer options" else "More options") },
                                        trailingIcon = { Icon(if (moreOptions) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null, Modifier.size(18.dp)) })
                                }
                                if (moreOptions) {
                                    Text("Search mode", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Row(Modifier.padding(vertical = 4.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        listOf("Smart", "Song", "Movie", "Artist", "Custom").forEach { m ->
                                            FilterChip(mode == m, { mode = m; search() }, label = { Text(m) }, leadingIcon = if (mode == m) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null)
                                        }
                                    }
                                    Text("Tip: switch words off (tap them) and type your own to combine them differently.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                }
                                // What each source returned (a source with 0 results is different from one that couldn't be reached).
                                if (runs.isNotEmpty()) Text(
                                    runs.groupBy { it.provider }.map { (p, l) -> if (l.all { it.status == "not reachable" }) "$p: not reachable" else "$p ${l.sumOf { it.accepted }}" + (l.sumOf { it.rejected }.takeIf { it > 0 }?.let { " (+$it other)" } ?: "") }.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(vertical = 6.dp),
                                )
                                Row(Modifier.padding(bottom = 6.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SHAPES.forEach { sh -> FilterChip(shape == sh, { shape = sh }, label = { Text(sh) }, leadingIcon = if (shape == sh) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null) }
                                }
                                if (providers.size > 2) Row(Modifier.padding(bottom = 10.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    providers.forEach { p -> FilterChip(source == p, { source = p }, label = { Text(p, maxLines = 1) }, leadingIcon = if (source == p) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null) }
                                }
                                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 10.dp)) }
                            }
                        }
                        when {
                            loading && results == null -> item(span = StaggeredGridItemSpan.FullLine, key = "loading") {
                                Box(Modifier.fillMaxWidth().padding(48.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                            }
                            shown.isEmpty() && !loading -> item(span = StaggeredGridItemSpan.FullLine, key = "empty") {
                                Column(Modifier.fillMaxWidth().padding(top = 24.dp, start = 16.dp, end = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(Icons.Filled.CloudOff, null, Modifier.size(48.dp), tint = MaterialTheme.colorScheme.outline)
                                    Text(if (failed) "Can't reach the picture sources" else if (shape != "All" && results.orEmpty().isNotEmpty()) "No $shape pictures here" else "No pictures found", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                                    Text(
                                        if (failed) "Check the internet (and \"Wi-Fi only\" in More). You can still choose a picture from your phone."
                                        else "Try other words or another shape, or choose a picture from your phone.",
                                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp),
                                    )
                                    if (failed) Button(onClick = { searchNo++ }, Modifier.padding(top = 12.dp)) { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Retry") }
                                }
                            }
                            else -> items(shown, key = { it.id }) { c -> ResultTile(c, round, saved?.sourceUrl == c.full.toString()) { preview = c } }
                        }
                        item(span = StaggeredGridItemSpan.FullLine, key = "foot") {
                            Column {
                                if (others > 0) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    TextButton(onClick = { showOthers = !showOthers }) { Text(if (showOthers) "Hide other results" else "Show other results ($others) — may be unrelated") }
                                }
                                if (shown.isNotEmpty() && target.kind != ArtKind.SONG || shown.size >= 6) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                    if (loading) CircularProgressIndicator(Modifier.padding(8.dp).size(24.dp)) else TextButton(onClick = { limit += 15 }) { Text("Load more") }
                                }
                                Text("OTHER PLACES", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 12.dp))
                                FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(onClick = { pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, enabled = !saving) {
                                        Icon(Icons.Filled.Image, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Choose from phone")
                                    }
                                    // Pinterest has no public picture search for apps: open it with these words; share a picture back to Cantus.
                                    val ctx = LocalContext.current
                                    OutlinedButton(onClick = {
                                        val q = (fields.filter { it.on }.map { it.value } + words).filter { it.isNotBlank() }.joinToString(" ")
                                        // Remember where the picture you share back goes, even if another song is playing by then.
                                        vm.startExternalSearch(target, q)
                                        runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("https://www.pinterest.com/search/pins/?q=" + android.net.Uri.encode(q)))) }
                                    }) { Icon(Icons.AutoMirrored.Filled.OpenInNew, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Search on Pinterest") }
                                    OutlinedButton(onClick = {
                                        val text = clipboard.getText()?.text.orEmpty()
                                        if (vm.importFromLink(text, target)) onClose() else error = "Copy a picture's address (or a Pinterest Pin link) first, then tap Paste picture link."
                                    }) { Icon(Icons.Filled.Link, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Paste picture link") }
                                }
                                Text(
                                    when (target.kind) {
                                        ArtKind.SONG -> "Changes only this song. Its album keeps its own cover."
                                        ArtKind.ALBUM -> "Changes only the album's cover. Songs keep their own pictures (the cover is used only for songs without one)."
                                        ArtKind.ARTIST -> "Pictures marked Wikipedia come from this artist's own Wikipedia page. Commons is a wider search, so check the name before saving."
                                        ArtKind.BACKGROUND -> "Only this background changes. Song, album and artist pictures stay as they are."
                                    } + " Tap a picture to see it bigger before using it.",
                                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 12.dp),
                                )
                                Text("Pinterest opens outside Cantus (it is not searched from here). Find a picture, tap Share → Cantus, and it comes back here for ${target.title}.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 6.dp))
                            }
                        }
                    }
                }
                // 7.3 · Preview: the picture at its real shape, where it came from, and where it would go.
                preview?.let { c ->
                    Column(Modifier.fillMaxSize().background(Color.Black).padding(top = bars.calculateTopPadding(), bottom = bars.calculateBottomPadding()).combinedClickable(onClick = {})) {
                        IconButton(onClick = { preview = null }, modifier = Modifier.padding(4.dp)) { Icon(Icons.Filled.Close, "Back to results", tint = Color.White) }
                        Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            AsyncImage(c.full, c.label, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                        }
                        Text(listOfNotNull(c.provider.substringBefore(" • "), c.width.takeIf { it > 0 }?.let { "$it × ${c.height}" }, shapeOf(c)?.lowercase()).joinToString(" • "),
                            color = Color(0xFFE6E0E9), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp))
                        Text(c.label, color = Color(0xFFCAC4D0), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp))
                        Text("FOR ${target.title.uppercase()} • ${kindName.uppercase()}", color = Color(0xFFD0BCFF), style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp))
                        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Button(onClick = { editing = Editing.Result(c) }, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD0BCFF), contentColor = Color(0xFF381E72))) {
                                Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Use and adjust")
                            }
                            OutlinedButton(onClick = { preview = null }) { Text("Back to results", color = Color(0xFFE6E0E9)) }
                        }
                    }
                }
            }
        }
    }
    // 7.4 · The editor. Apply saves (a new picture first, then its framing); Cancel changes nothing.
    editing?.let { e ->
        val model: Any = when (e) { is Editing.Result -> e.c.full; is Editing.Current -> e.model }
        val start = when (e) {
            is Editing.Current -> if (page != null) startBg?.framing ?: Framing.DEFAULT else saved?.framing ?: Framing.DEFAULT
            is Editing.Result -> if (purpose == FramePurpose.PAGE_BG) Framing(y = 0f) else Framing.DEFAULT
        }
        ImageEditor(
            model, purpose, target.title, kindName + if (page != null) " (${purpose.label})" else "",
            start, startBg, data.settings.customArt,
            onCancel = { editing = null },
            onApply = { f, bg, a ->
                when (e) {
                    is Editing.Current -> { vm.setFraming(target.kind, target.entity, f, bg, a, makeCustom = false); editing = null; onClose() }
                    is Editing.Result -> {
                        editing = null; preview = null; saving = true; error = null
                        scope.launch {
                            val ok = vm.saveArtFramed(target, e.c, f, bg, a)
                            saving = false
                            if (ok) onClose() else error = "Couldn't save that picture, so the current one is kept. Try another."
                        }
                    }
                }
            },
        )
    }
}

/** One result at its own shape (portrait stays tall, landscape stays wide), with where it came from and its size. */
@Composable
private fun ResultTile(c: ArtCandidate, round: Boolean, current: Boolean, onOpen: () -> Unit) {
    val ratio = if (c.width > 0 && c.height > 0) (c.width.toFloat() / c.height).coerceIn(0.56f, 1.8f) else 1f
    Column(Modifier.clickable(onClickLabel = "Preview", onClick = onOpen)) {
        val shape = if (round) CircleShape else RoundedCornerShape(12.dp)
        Box(Modifier.fillMaxWidth().aspectRatio(if (round) 1f else ratio).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
            .then(if (current) Modifier.border(3.dp, MaterialTheme.colorScheme.primary, shape) else Modifier)) {
            // Only the small thumbnail is loaded while browsing.
            AsyncImage(c.thumb, c.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        }
        Text(c.provider.substringBefore(" • "), style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
        // Openly licensed pictures always show who made them and the licence.
        Text(if (current) "In use now" else if (c.provider == "Openverse") c.label.split(" • ").drop(1).joinToString(" • ").ifBlank { c.label } else if (c.width > 0) "${c.width} × ${c.height}" else c.label,
            style = MaterialTheme.typography.bodySmall, color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The picture shown now, 96 dp. */
@Composable
private fun CurrentArt(vm: MainViewModel, t: ArtTarget, round: Boolean) {
    when (t) {
        is ArtTarget.ForBackground -> PageBackgroundThumb(vm, t.page, 96.dp)
        is ArtTarget.ForSong -> SongArt(t.song, 96.dp, corner = 12.dp)
        is ArtTarget.ForAlbum -> AlbumCover(vm, t.album, 96.dp, corner = 12.dp)
        is ArtTarget.ForArtist -> {
            val data by vm.data.collectAsStateWithLifecycle()
            val art = rememberArtwork()
            val online = (t.artist.mbId?.let { data.artists[it] } ?: data.artists["name:" + com.cantus.player.data.NameCleaner.key(t.artist.name)])?.imageUrl
            ArtistAvatar(t.artist.name, 96.dp, ArtResolver.artist(art, t.entity, online))
        }
    }
}
