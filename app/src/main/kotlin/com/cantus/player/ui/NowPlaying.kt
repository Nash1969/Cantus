package com.cantus.player.ui

import com.cantus.player.data.songCount
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Diamond
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.palette.graphics.Palette
import coil.imageLoader
import com.cantus.player.data.framingOrNull
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.cantus.player.data.Lyrics
import com.cantus.player.data.Song
import com.cantus.player.data.SongTagReader
import com.cantus.player.data.SongTags
import com.cantus.player.data.formatDuration
import com.cantus.player.playback.Repeat
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Reads a song's tags once (for quality line and lyrics). */
@Composable
fun rememberTags(song: Song?, version: Int = 0): SongTags? {
    val context = LocalContext.current
    val tags by produceState<SongTags?>(null, song?.id, version) { val v = song?.let { SongTagReader.read(context, it) }; value = v }
    return tags
}

/** "24-bit • 48 kHz • 1,411 kbps". */
fun qualityLine(song: Song, tags: SongTags?): String {
    val parts = ArrayList<String>()
    if (tags != null) {
        if (tags.bitsPerSample > 0) parts += "${tags.bitsPerSample}-bit"
        if (tags.sampleRate > 0) parts += (if (tags.sampleRate % 1000 == 0) "${tags.sampleRate / 1000}" else "%.1f".format(tags.sampleRate / 1000f)) + " kHz"
        if (tags.bitrateKbps > 0) parts += "%,d kbps".format(tags.bitrateKbps)
    } else if (song.bitrate > 0) parts += "%,d kbps".format(song.bitrate / 1000)
    return parts.joinToString(" • ")
}

/** 6.1 · Now Playing. */
@Composable
fun NowPlayingScreen(vm: MainViewModel, nav: AppNav) {
    val player by vm.player.state.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val song = player.currentId?.let { lib.byId[it] } ?: return
    val lyricsVersion by vm.lyricsVersion.collectAsStateWithLifecycle()
    val tags = rememberTags(song, lyricsVersion)
    // Lyrics are automatic: a song with none in its file gets them looked up (LRCLIB) once, kept inside Cantus.
    LaunchedEffect(song.id, tags) { if (tags != null && tags.lyrics == null) vm.autoFindLyrics(song) }
    val fav = song.id in data.favorites
    var showLyrics by remember { mutableStateOf(false) }
    var heart by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val surface = MaterialTheme.colorScheme.background

    // Album-art colours behind the player.
    val artModels = songArtModels(song)
    // Now Playing look (More → Appearance): Classic, Immersive, Blurred, Gradient, Custom or Plain.
    // A song can have its own background (Share → Cantus, or Background in the picture viewer).
    // It shows behind Now Playing for that song in every look except Plain.
    val artNow = rememberArtwork()
    val songPage = "song:${song.id}"
    val songBg = remember(artNow, songPage, data.backgrounds[songPage]) { com.cantus.player.data.ArtResolver.background(artNow, songPage, data.backgrounds[songPage]?.source ?: "custom", emptyList()) }
    val look = if (songBg.isNotEmpty() && data.settings.playerLook != "Plain") "Custom" else data.settings.playerLook
    val tint by produceState(Color.Transparent, artModels, data.settings.albumArtColors, look) {
        value = Color.Transparent
        if (look == "Plain" || (!data.settings.albumArtColors && look != "Gradient")) return@produceState
        val uri = artModels.firstOrNull() ?: return@produceState
        val r = context.imageLoader.execute(ImageRequest.Builder(context).data(uri).allowHardware(false).size(128).build())
        val bmp = (r as? SuccessResult)?.drawable?.let { (it as? android.graphics.drawable.BitmapDrawable)?.bitmap } ?: return@produceState
        val p = Palette.from(bmp).generate()
        value = Color(p.getVibrantColor(p.getDominantColor(0))).copy(alpha = 0.55f)
    }

    PlayerLookBox(vm, look, artModels, tint, songBg, songPage) {
    val top = if (tint == Color.Transparent) MaterialTheme.colorScheme.surfaceContainer else tint
    Column(
        Modifier.fillMaxSize().then(when (look) {
            "Classic" -> Modifier.background(surface).background(Brush.verticalGradient(listOf(top, surface, surface)))
            "Gradient" -> Modifier.background(surface).background(Brush.verticalGradient(listOf(top.copy(alpha = 0.95f), top.copy(alpha = 0.55f), surface)))
            "Plain" -> Modifier.background(surface)
            else -> Modifier
        })
            .clickable(enabled = false) {}.statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.showPlayer = false }) { Icon(Icons.Filled.ExpandMore, "Close") }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PLAYING FROM", style = MaterialTheme.typography.labelSmall, letterSpacing = 1.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(if (player.gem != null) "Gems" else player.playingFrom.ifBlank { "All songs" }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
            }
            IconButton(onClick = { nav.sheet = Sheet.PlayerMenu }) { Icon(Icons.Filled.MoreVert, "More") }
        }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            if (showLyrics) LyricsView(vm, nav, song, tags)
            else {
                val artSize = if (look == "Custom") data.settings.customArt else 0
                SongArt(song, 400.dp, Modifier.fillMaxSize(if (artSize == 1) 0.6f else 1f).alpha(if (look == "Immersive" || artSize == 2) 0f else 1f)
                    // TalkBack: the same actions as the gestures.
                    .semantics { customActions = listOf(
                        CustomAccessibilityAction("Change artwork") { nav.artPicker = ArtTarget.ForSong(song); true },
                        CustomAccessibilityAction(if (fav) "Remove from favourites" else "Add to favourites") { vm.toggleFavorite(song.id); true },
                    ) }
                    .pointerInput(song.id) {
                    // Double-tap the cover: add to (or remove from) Favourites.
                    detectTapGestures(
                        onDoubleTap = { vm.toggleFavorite(song.id); if (song.id !in vm.data.value.favorites) heart = 0 else heart++ },
                        // Tap the cover: see it full screen.
                        onTap = { nav.viewer = ViewerImage(artModels, song.title, ArtTarget.ForSong(song), "song:${song.id}") },
                        // Long-press the cover: choose another picture for this song.
                        onLongPress = { nav.artPicker = ArtTarget.ForSong(song) },
                    )
                }, corner = 24.dp)
                val pop by animateFloatAsState(if (heart > 0) 1f else 0f, tween(250), label = "heart")
                LaunchedEffect(heart) { if (heart > 0) { delay(700); heart = 0 } }
                if (pop > 0f) Icon(Icons.Filled.Favorite, null, tint = Color.White, modifier = Modifier.size(120.dp).scale(0.6f + 0.4f * pop).alpha(pop))
            }
        }
        Spacer(Modifier.height(24.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(song.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                    FormatBadge(song.format)
                    Text("  " + qualityLine(song, tags), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { nav.sheet = Sheet.SaveGem }) { Icon(Icons.Filled.Diamond, "Save a gem") }
            IconButton(onClick = { vm.toggleFavorite(song.id) }) {
                Icon(if (fav) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder, if (fav) "Remove from favourites" else "Add to favourites", tint = if (fav) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            }
        }
        Spacer(Modifier.height(12.dp))
        LiveSeekBar(vm, player.durationMs)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm.player::toggleShuffle, colors = toggled(player.shuffle), modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Shuffle, "Shuffle") }
            IconButton(onClick = { vm.player.seekBy(-10_000) }, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Replay10, "Back 10 seconds", Modifier.size(28.dp)) }
            IconButton(onClick = vm.player::previous, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.SkipPrevious, "Previous", Modifier.size(34.dp)) }
            FilledIconButton(onClick = vm.player::toggle, modifier = Modifier.size(76.dp)) {
                Icon(if (player.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (player.isPlaying) "Pause" else "Play", Modifier.size(40.dp))
            }
            IconButton(onClick = vm.player::next, modifier = Modifier.size(52.dp)) { Icon(Icons.Filled.SkipNext, "Next", Modifier.size(34.dp)) }
            IconButton(onClick = { vm.player.seekBy(10_000) }, modifier = Modifier.size(44.dp)) { Icon(Icons.Filled.Forward10, "Forward 10 seconds", Modifier.size(28.dp)) }
            IconButton(onClick = vm.player::cycleRepeat, colors = toggled(player.repeat != Repeat.OFF), modifier = Modifier.size(44.dp)) {
                Icon(if (player.repeat == Repeat.ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat, "Repeat", Modifier.size(24.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            val sleep = sleepLabel(player.sleepEndAt, player.sleepEndOfSong)
            AssistChip(onClick = { nav.sheet = Sheet.SleepTimer }, label = { Text(sleep ?: "Sleep timer") }, leadingIcon = { Icon(Icons.Filled.Timer, null, Modifier.size(18.dp)) })
            AssistChip(onClick = { showLyrics = !showLyrics }, label = { Text("Lyrics") }, leadingIcon = { Icon(Icons.Filled.Lyrics, null, Modifier.size(18.dp)) })
            AssistChip(onClick = { nav.sheet = Sheet.UpNext }, label = { Text("Up next") }, leadingIcon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, null, Modifier.size(18.dp)) })
        }
    }
    }
}

@Composable
private fun toggled(on: Boolean) = if (on) IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.primaryContainer, contentColor = MaterialTheme.colorScheme.onPrimaryContainer) else IconButtonDefaults.iconButtonColors()

@Composable
fun sleepLabel(endAt: Long, endOfSong: Boolean): String? {
    if (endOfSong) return "End of song"
    if (endAt <= 0) return null
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(endAt) { while (true) { now = System.currentTimeMillis(); delay(1000) } }
    val left = endAt - now
    return if (left > 0) formatDuration(left) else null
}

/** The seek bar with the live position (only this part redraws while the song plays). */
@Composable
private fun LiveSeekBar(vm: MainViewModel, duration: Long) {
    val position by vm.player.position.collectAsStateWithLifecycle()
    SeekBar(position, duration) { vm.player.seekTo(it) }
}

@Composable
fun SeekBar(position: Long, duration: Long, onSeek: (Long) -> Unit) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val frac = dragging ?: if (duration > 0) position.toFloat() / duration else 0f
    Slider(value = frac.coerceIn(0f, 1f), onValueChange = { dragging = it }, onValueChangeFinished = { dragging?.let { onSeek((it * duration).toLong()) }; dragging = null })
    Row(Modifier.fillMaxWidth()) {
        Text(formatDuration((frac * duration).toLong()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
        Text(formatDuration(duration), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 6.5 · Lyrics, from the file or found online. Synced lyrics follow the song; tap a line to jump there. */
@Composable
private fun LyricsView(vm: MainViewModel, nav: AppNav, song: Song, tags: SongTags?) {
    val position by vm.player.position.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val fromFile = tags?.lyrics
    val online = data.lyrics[song.id]
    val text = fromFile ?: online
    LaunchedEffect(song.id, tags) { if (tags != null && fromFile == null) vm.autoFindLyrics(song) }
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(24.dp), modifier = Modifier.fillMaxSize()) {
        if (text == null) {
            // 6.6 · No lyrics in this file → find them online.
            Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(Icons.Filled.Lyrics, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(44.dp))
                Text(if (tags == null) "Reading lyrics…" else "No lyrics in this file", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 10.dp))
                if (tags != null) {
                    Text("Cantus can look for them online on LRCLIB, a free lyrics database.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
                    Button(onClick = { nav.sheet = Sheet.FindLyrics(song.id) }, modifier = Modifier.padding(top = 14.dp)) {
                        Icon(Icons.Filled.Search, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Find lyrics online")
                    }
                    Text("Only the song name, artist, album and length are sent", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 10.dp))
                }
            }
            return@Surface
        }
        val source = if (fromFile != null) "from the file" else "from LRCLIB"
        val synced = remember(song.id, text) { Lyrics.parseSynced(text) }
        if (synced == null) {
            LazyColumn(contentPadding = PaddingValues(20.dp)) {
                item { Text("LYRICS • $source", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp)) }
                item { Text(text, style = MaterialTheme.typography.bodyLarge) }
                item { TextButton(onClick = { nav.sheet = Sheet.FindLyrics(song.id) }) { Text("Wrong lyrics? Find others") } }
            }
        } else {
            val current = synced.indexOfLast { it.timeMs <= position }.coerceAtLeast(0)
            val list = rememberLazyListState()
            LaunchedEffect(current) { list.animateScrollToItem((current - 2).coerceAtLeast(0)) }
            LazyColumn(state = list, contentPadding = PaddingValues(20.dp)) {
                item { Text("SYNCED LYRICS • $source", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(bottom = 8.dp)) }
                itemsIndexed(synced) { i, l ->
                    Text(
                        l.text.ifBlank { "♪" },
                        style = if (i == current) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                        fontWeight = if (i == current) FontWeight.Bold else FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (i < current) 0.4f else if (i == current) 1f else 0.7f),
                        modifier = Modifier.fillMaxWidth().clickable { vm.player.seekTo(l.timeMs) }.padding(vertical = 6.dp),
                    )
                }
                item { TextButton(onClick = { nav.sheet = Sheet.FindLyrics(song.id) }) { Text("Wrong lyrics? Find others") } }
            }
        }
    }
}

/** 6.7 · Find lyrics (online, LRCLIB) and 6.8 · Save lyrics into this file? */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindLyricsSheet(vm: MainViewModel, id: Long, close: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val song = lib.byId[id] ?: return close()
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var query by remember { mutableStateOf("${song.title}  ${song.artist.takeIf { it != "Unknown artist" } ?: ""}".trim()) }
    var results by remember { mutableStateOf<List<com.cantus.player.data.LyricsResult>?>(null) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Long?>(null) }
    var confirm by remember { mutableStateOf(false) }
    fun search(q: String?) {
        loading = true; failed = false
        scope.launch {
            val r = vm.searchLyrics(song, q)
            results = r; failed = r == null; loading = false
            picked = r?.firstOrNull()?.id
        }
    }
    LaunchedEffect(id) { search(null) }
    val chosen = results?.firstOrNull { it.id == picked }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Find lyrics", style = MaterialTheme.typography.titleLarge)
                Text("Pick the lyrics that match this song • from LRCLIB", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(query, { query = it }, singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, trailingIcon = { TextButton(onClick = { search(query) }) { Text("Search") } })
            }
            Box(Modifier.fillMaxWidth().height(250.dp)) {
                when {
                    loading -> androidx.compose.material3.CircularProgressIndicator(Modifier.align(Alignment.Center))
                    failed -> Text(if (!com.cantus.player.data.Net.allowed()) "Wi-Fi only is on. Connect to Wi-Fi to search for lyrics." else "Can't reach LRCLIB. Check your internet and try again.", Modifier.align(Alignment.Center).padding(24.dp), textAlign = TextAlign.Center)
                    results.isNullOrEmpty() -> Text("No lyrics found. Try a shorter search, like just the song name.", Modifier.align(Alignment.Center).padding(24.dp), textAlign = TextAlign.Center)
                    else -> LazyColumn {
                        itemsIndexed(results.orEmpty(), key = { _, r -> r.id }) { _, r ->
                            val sel = r.id == picked
                            Row(Modifier.fillMaxWidth().background(if (sel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else Color.Transparent).clickable { picked = r.id }.padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                androidx.compose.material3.RadioButton(sel, { picked = r.id })
                                Column(Modifier.weight(1f)) {
                                    Text(r.track, style = MaterialTheme.typography.bodyLarge, fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal)
                                    Text(listOfNotNull(r.artist, r.album).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (r.durationSec > 0) Text(formatDuration(r.durationSec * 1000L) + "  ", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                        Pill(if (r.isSynced) "Synced" else "Plain text", if (r.isSynced) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                            if (r.isSynced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (chosen != null) {
                val preview = remember(chosen.id) { chosen.text.orEmpty().lines().map { it.replace(Regex("\\[[0-9:.]+]"), "").trim() }.filter { it.isNotEmpty() }.take(3) }
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 6.dp)) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("PREVIEW", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        preview.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                    }
                }
            }
            Text("Kept inside Cantus. Your music files are never changed.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(horizontal = 24.dp))
            Button(onClick = { chosen?.text?.let { vm.useLyrics(song, it) }; close() }, enabled = chosen != null, modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 12.dp)) { Text("Use these lyrics") }
        }
    }
}

/** 6.7 · Sleep timer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SleepTimerSheet(vm: MainViewModel, close: () -> Unit) {
    val player by vm.player.state.collectAsStateWithLifecycle()
    val picked = lastSleepMinutes
    var custom by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.navigationBarsPadding()) {
            Text("Sleep timer", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            sleepLabel(player.sleepEndAt, player.sleepEndOfSong)?.let {
                Text(if (player.sleepEndOfSong) "Music stops at the end of this song" else "Music stops in $it", color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            }
            HorizontalDivider(Modifier.padding(vertical = 8.dp))
            listOf(15, 30, 45, 60).forEach { m -> TimerOption(if (m == 60) "1 hour" else "$m minutes", player.sleepEndAt > 0 && picked == m) { lastSleepMinutes = m; vm.player.setSleepTimer(m, false); close() } }
            TimerOption("End of this song", player.sleepEndOfSong) { vm.player.setSleepTimer(0, true); close() }
            TimerOption("Custom…", false) { custom = true }
            if (player.sleepEndAt > 0 || player.sleepEndOfSong) SheetAction(Icons.Filled.Close, "Turn off timer", MaterialTheme.colorScheme.error) { vm.player.setSleepTimer(0, false); close() }
        }
    }
    if (custom) {
        var text by remember { mutableStateOf("20") }
        AlertDialog(
            onDismissRequest = { custom = false },
            title = { Text("Stop music after") },
            text = { OutlinedTextField(text, { text = it.filter(Char::isDigit).take(3) }, label = { Text("Minutes") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)) },
            confirmButton = { Button(onClick = { text.toIntOrNull()?.takeIf { it > 0 }?.let { vm.player.setSleepTimer(it, false) }; custom = false; close() }) { Text("Start") } },
            dismissButton = { TextButton(onClick = { custom = false }) { Text("Cancel") } },
        )
    }
}

/** 6.4 · Up next: the queue. Drag ⠿ to reorder, ✕ to remove. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpNextSheet(vm: MainViewModel, nav: AppNav, close: () -> Unit) {
    val player by vm.player.state.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val current = player.currentId?.let { lib.byId[it] }
    val next = player.upNextIds.mapNotNull { lib.byId[it] }
    var dragFrom by remember { mutableStateOf(-1) }
    var dragOffset by remember { mutableFloatStateOf(0f) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding()) {
            Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Up next", style = MaterialTheme.typography.titleLarge)
                    Text("Playing from ${player.playingFrom.ifBlank { "All songs" }} • ${songCount(player.queueSize)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = { nav.sheet = Sheet.NewPlaylist(vm.player.queueIds()) }) { Text("Save") }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(player.shuffle, vm.player::toggleShuffle, { Text("Shuffle") }, leadingIcon = { Icon(Icons.Filled.Shuffle, null, Modifier.size(16.dp)) })
                FilterChip(player.repeat != Repeat.OFF, vm.player::cycleRepeat, { Text(when (player.repeat) { Repeat.ONE -> "Repeat one"; else -> "Repeat all" }) }, leadingIcon = { Icon(Icons.Filled.Repeat, null, Modifier.size(16.dp)) })
            }
            if (current != null) {
                Text("Now playing", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 24.dp, top = 8.dp))
                SongRow(current, playing = true, trailing = { Icon(Icons.Filled.GraphicEq, null, tint = MaterialTheme.colorScheme.primary) }) {}
            }
            Text("Next • ${songCount(next.size)}" + if (player.shuffle) " (shuffled)" else "", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 24.dp, top = 8.dp))
            LazyColumn(Modifier.height(420.dp)) {
                itemsIndexed(next, key = { i, s -> "$i-${s.id}" }) { i, s ->
                    val rowHeight = 64.dp
                    Box(Modifier.graphicsLayer { if (dragFrom == i) { translationY = dragOffset; shadowElevation = 8f } }) {
                        SongRow(s, trailing = {
                            IconButton(onClick = { vm.player.removeFromQueue(s.id) }) { Icon(Icons.Filled.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }, leading = if (player.shuffle) null else ({
                            Icon(Icons.Filled.DragIndicator, "Drag to move", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.pointerInput(i) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { dragFrom = i; dragOffset = 0f },
                                        onDragEnd = {
                                            val to = (i + (dragOffset / rowHeight.toPx()).roundToInt()).coerceIn(0, next.lastIndex)
                                            if (to != i) vm.player.moveInUpNext(i, to)
                                            dragFrom = -1; dragOffset = 0f
                                        },
                                        onDragCancel = { dragFrom = -1; dragOffset = 0f },
                                    ) { change, d -> change.consume(); dragOffset += d.y }
                                })
                        })) { vm.player.jumpTo(s.id) }
                    }
                }
            }
        }
    }
}

/** 6.6 · Save a gem: keep your favourite part of the song. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SaveGemSheet(vm: MainViewModel, close: () -> Unit) {
    val player by vm.player.state.collectAsStateWithLifecycle()
    val now by vm.player.position.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val song = player.currentId?.let { lib.byId[it] } ?: return close()
    val dur = player.durationMs.coerceAtLeast(1)
    var start by remember { mutableStateOf(now.coerceAtMost(dur - 1000).toFloat()) }
    var end by remember { mutableStateOf((now + 30_000).coerceAtMost(dur).toFloat()) }
    var label by remember { mutableStateOf("Chorus") }
    var customLabel by remember { mutableStateOf(false) }
    var previewing by remember { mutableStateOf(false) }
    val close2 = { vm.player.stopPreview(); close() }
    ModalBottomSheet(onDismissRequest = close2, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 24.dp).navigationBarsPadding()) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Filled.Diamond, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(10.dp)); Text("Save a gem", style = MaterialTheme.typography.titleLarge) }
            Text("Keep your favourite part of \"${song.title}\"", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row { Text(formatDuration(start.toLong()), fontWeight = FontWeight.SemiBold); Spacer(Modifier.weight(1f)); Text(formatDuration(end.toLong()), fontWeight = FontWeight.SemiBold) }
            RangeSlider(value = start..end, onValueChange = { r -> start = r.start; end = maxOf(r.endInclusive, r.start + 2000f).coerceAtMost(dur.toFloat()) }, valueRange = 0f..dur.toFloat(),
                onValueChangeFinished = { if (previewing) vm.player.previewPart(start.toLong(), end.toLong()) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.FilledTonalButton(onClick = { start = now.toFloat().coerceAtMost(end - 2000) }, modifier = Modifier.weight(1f)) { Text("Start = now (${formatDuration(now)})", maxLines = 1) }
                androidx.compose.material3.FilledTonalButton(onClick = { end = now.toFloat().coerceAtLeast(start + 2000) }, modifier = Modifier.weight(1f)) { Text("End = now (${formatDuration(now)})", maxLines = 1) }
            }
            Text("Name this gem", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 12.dp, bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Hook", "Chorus", "Verse", "Intro", "Drop").forEach { l -> FilterChip(label == l && !customLabel, { label = l; customLabel = false }, { Text(l) }) }
                FilterChip(customLabel, { customLabel = true; label = "" }, { Text("Custom…") })
            }
            if (customLabel) OutlinedTextField(label, { label = it.take(30) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FilledIconButton(onClick = {
                        if (previewing) vm.player.stopPreview() else vm.player.previewPart(start.toLong(), end.toLong())
                        previewing = !previewing
                    }) { Icon(if (previewing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (previewing) "Stop preview" else "Preview") }
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(if (previewing) "Previewing  ${label.ifBlank { "Gem" }} • ${formatDuration(start.toLong())} – ${formatDuration(end.toLong())}" else "Preview ${formatDuration((end - start).toLong())}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        if (previewing) Text("${formatDuration((now - start.toLong()).coerceAtLeast(0))} / ${formatDuration((end - start).toLong())} • repeats until you stop", style = MaterialTheme.typography.bodySmall)
                        if (previewing) androidx.compose.material3.LinearProgressIndicator(progress = { ((now - start) / (end - start)).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().padding(top = 4.dp), drawStopIndicator = {})
                    }
                    Icon(Icons.Filled.Repeat, "Repeats", tint = MaterialTheme.colorScheme.primary)
                }
            }
            Button(onClick = { vm.saveGem(song.id, start.toLong(), end.toLong(), label.ifBlank { "Gem" }); close2() }, modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
                Icon(Icons.Filled.Check, null); Spacer(Modifier.width(6.dp)); Text("Save gem")
            }
        }
    }
}

/** 6.3 · Player menu (⋮ on Now Playing). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerMenuSheet(vm: MainViewModel, nav: AppNav, close: () -> Unit) {
    val player by vm.player.state.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val song = player.currentId?.let { lib.byId[it] } ?: return close()
    ModalBottomSheet(onDismissRequest = close) {
        Column(Modifier.navigationBarsPadding()) {
            SheetAction(Icons.AutoMirrored.Filled.PlaylistAdd, "Add to playlist…") { nav.sheet = Sheet.AddToPlaylist(listOf(song.id)) }
            albumKeyFor(lib, data, song)?.let { k -> SheetAction(Icons.Filled.Album, "Go to album") { close(); nav.open(Route.AlbumPage(k)) } }
            artistKeyFor(lib, song)?.let { k -> SheetAction(Icons.Filled.Person, "Go to artist") { close(); nav.open(Route.ArtistPage(k)) } }
            SheetAction(Icons.Filled.Info, "Song details") { close(); nav.open(Route.SongDetails(song.id)) }
            SheetAction(Icons.Filled.Image, "Change artwork") { close(); nav.artPicker = ArtTarget.ForSong(song) }
            // This song's own background (separate from its artwork). The picture search has Adjust and Remove too.
            val bgPage = "song:${song.id}"
            val hasBg = data.artwork.containsKey(com.cantus.player.data.ArtKeys.background(bgPage))
            SheetAction(Icons.Filled.Wallpaper, if (hasBg) "Change or adjust background" else "Add a background for this song") {
                close(); nav.artPicker = ArtTarget.ForBackground(bgPage, song.title, ArtTarget.ForSong(song))
            }
            if (hasBg) SheetAction(Icons.Filled.HideImage, "Remove this song's background") {
                close(); vm.resetArt(ArtTarget.ForBackground(bgPage, song.title, ArtTarget.ForSong(song))); vm.setPageBg(bgPage, null); vm.toast("Background removed • ${song.title}")
            }
            SheetAction(Icons.Filled.Search, "Find the right song info") { nav.sheet = Sheet.FindMatch(song.id) }
            SheetAction(Icons.Filled.Equalizer, "Equalizer") { close(); nav.open(Route.Equalizer) }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            SheetAction(Icons.Filled.Delete, "Delete from device", MaterialTheme.colorScheme.error) { nav.sheet = Sheet.DeleteSongs(listOf(song.id)) }
        }
    }
}


/** The minutes last picked in the sleep timer (to show the tick). */
private var lastSleepMinutes = 0

@Composable
private fun TimerOption(text: String, on: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 24.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = if (on) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.weight(1f))
        if (on) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary)
    }
}

/**
 * The layers behind Now Playing for each look. Immersive / Blurred / Custom put a picture behind everything
 * and switch the text to light colours; a new song's picture fades in. All controls stay the same.
 */
@Composable
private fun PlayerLookBox(vm: MainViewModel, look: String, artModels: List<Any>, tint: Color, songBg: List<Any>, songPage: String, content: @Composable () -> Unit) {
    val art = rememberArtwork()
    val data by vm.data.collectAsStateWithLifecycle()
    // Only this song's own background: one picture is never put behind every song (Dec 2026).
    val custom = songBg
    val pictured = look == "Immersive" || look == "Blurred" || (look == "Custom" && custom.isNotEmpty())
    if (!pictured) { content(); return }
    val models = if (look == "Custom") custom else artModels
    // The song's own background keeps its own framing and look; else the one for every song.
    val bg = if (look == "Custom") data.backgrounds[songPage] else null
    PlayerBackdrop(models, look, bg) {
        // Light text and icons on the picture.
        val cs = MaterialTheme.colorScheme
        MaterialTheme(colorScheme = cs.copy(onSurface = Color.White, onSurfaceVariant = Color.White.copy(alpha = 0.78f), onBackground = Color.White, outline = Color.White.copy(alpha = 0.6f), surfaceContainer = Color.White.copy(alpha = 0.12f), background = Color.Transparent)) {
            androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color.White) { content() }
        }
    }
}

/**
 * The layers behind Now Playing for a pictured look: the picture (framed, blurred / recoloured as saved in [bg]),
 * then a shade that is darker where the song name and controls sit. Also used by the picture editor's preview,
 * so the preview and the real player match.
 */
@Composable
fun PlayerBackdrop(models: List<Any>, look: String, bg0: com.cantus.player.data.PageBg?, framing: com.cantus.player.data.Framing? = null, content: @Composable () -> Unit) {
    // Backgrounds saved before the editor existed have no framing: keep them exactly as they looked (no blur / filter).
    val bg = bg0?.takeIf { it.frame != null || framing != null }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        val f = framing ?: bg?.frame ?: com.cantus.player.data.Framing.DEFAULT
        val filter = remember(bg?.gray, bg?.saturation) { bg?.let { pictureFilter(it) } }
        val blur = when { look == "Blurred" -> 40.dp; bg != null && bg.blur > 0 -> (bg.blur * 8).dp; else -> 0.dp }
        androidx.compose.animation.Crossfade(models, animationSpec = tween(450), label = "player look") { m ->
            var i by remember(m) { mutableIntStateOf(0) }
            // Immersive / Blurred stretch the song's square artwork over the whole screen: keep where you centred it,
            // but not its zoom (a zoom chosen for a small square is far too much for a full screen).
            if (i < m.size) FramedImage(m[i], if (look == "Custom") f else (m[i].framingOrNull()?.copy(zoom = 1f, fit = false) ?: com.cantus.player.data.Framing.DEFAULT),
                Modifier.fillMaxSize().then(if (blur > 0.dp) Modifier.blur(blur) else Modifier), colorFilter = filter, onError = { i++ })
        }
        val shade = if (look == "Immersive") arrayOf(0f to Color.Black.copy(alpha = 0.4f), 0.3f to Color.Black.copy(alpha = 0.08f), 0.5f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.92f))
            else arrayOf(0f to Color.Black.copy(alpha = 0.45f), 0.5f to Color.Black.copy(alpha = 0.55f), 1f to Color.Black.copy(alpha = 0.8f))
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(*shade)))
        content()
    }
}
