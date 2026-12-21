package com.cantus.player.ui

import androidx.compose.ui.semantics.stateDescription

import androidx.compose.material.icons.filled.MoreVert

import androidx.compose.material.icons.outlined.Circle

import androidx.compose.material.icons.filled.CheckCircle

import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.systemBars
import android.net.Uri
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import androidx.compose.ui.draw.clipToBounds
import com.cantus.player.data.pictureOnly
import com.cantus.player.data.framingOrNull
import com.cantus.player.data.AudioFormat
import com.cantus.player.data.Song
import com.cantus.player.data.infoLine
import com.cantus.player.playback.PlayerState
import com.cantus.player.ui.theme.badgeColors
import com.cantus.player.ui.theme.placeholderGradients
import kotlin.math.abs

fun albumArtUri(albumId: Long): Uri? = if (albumId > 0) Uri.parse("content://media/external/audio/albumart/$albumId") else null

fun gradientFor(key: String): Brush {
    val (a, b) = placeholderGradients[abs(key.hashCode()) % placeholderGradients.size]
    return Brush.linearGradient(listOf(a, b))
}

/** Album art, or a colourful square with a music note when there is none. */
@Composable
fun Artwork(
    model: Any?,
    key: String,
    size: Dp,
    modifier: Modifier = Modifier,
    corner: Dp = 8.dp,
    icon: ImageVector = Icons.Filled.MusicNote,
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(corner)).background(gradientFor(key)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White.copy(alpha = 0.9f), modifier = Modifier.size(size * 0.4f))
        // A list = several pictures in order of preference: if one can't be loaded, the next is tried.
        val models = when (model) { null -> emptyList(); is List<*> -> model.filterNotNull(); else -> listOf(model) }
        if (models.isNotEmpty()) {
            var i by remember(models) { mutableIntStateOf(0) }
            if (i < models.size) PictureIn(models[i], Modifier.fillMaxSize(), onError = { i++ })
        }
        overlay()
    }
}

/** Draws [framing] the same way everywhere: cover (or fit) the frame, zoom, then slide to x / y. */
class FramingScale(private val f: com.cantus.player.data.Framing) : ContentScale {
    override fun computeScaleFactor(srcSize: androidx.compose.ui.geometry.Size, dstSize: androidx.compose.ui.geometry.Size): androidx.compose.ui.layout.ScaleFactor {
        val s = com.cantus.player.data.FramingMath.scale(srcSize.width, srcSize.height, dstSize.width, dstSize.height, f)
        return androidx.compose.ui.layout.ScaleFactor(s, s)
    }
}

/** x / y (0–1) as a Compose alignment: (frame − picture) × x, exactly like [com.cantus.player.data.FramingMath.offset]. */
fun com.cantus.player.data.Framing.alignment() = androidx.compose.ui.BiasAlignment(x * 2 - 1, y * 2 - 1)

/**
 * A picture placed by its [framing] (where you moved / zoomed it). The picture is decoded at the size it is shown
 * (times the zoom), so a song row never loads a full-size wallpaper. Used by the editor's preview too, so what you
 * see while adjusting is what you get.
 */
@Composable
fun FramedImage(
    model: Any, framing: com.cantus.player.data.Framing, modifier: Modifier = Modifier,
    colorFilter: androidx.compose.ui.graphics.ColorFilter? = null, contentDescription: String? = null, onError: () -> Unit = {},
) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.foundation.layout.BoxWithConstraints(modifier.clipToBounds()) {
        val bounded = constraints.hasBoundedWidth && constraints.hasBoundedHeight
        val w = constraints.maxWidth; val h = constraints.maxHeight
        val z = framing.zoom
        val request = remember(model, w, h, z, framing.fit) {
            coil.request.ImageRequest.Builder(ctx).data(model.pictureOnly())
                .apply { if (bounded && w > 0 && h > 0) size((w * z).toInt().coerceIn(1, 4096), (h * z).toInt().coerceIn(1, 4096)) }
                .scale(if (framing.fit) coil.size.Scale.FIT else coil.size.Scale.FILL)
                .build()
        }
        AsyncImage(request, contentDescription, Modifier.fillMaxSize(), contentScale = FramingScale(framing), alignment = framing.alignment(),
            colorFilter = colorFilter, onError = { onError() })
    }
}

/** One picture in a box: framed if you adjusted it, else simply cropped to fill (centre). */
@Composable
fun PictureIn(model: Any, modifier: Modifier = Modifier, contentDescription: String? = null, onError: () -> Unit = {}) {
    val f = model.framingOrNull()
    if (f != null) FramedImage(model, f, modifier, contentDescription = contentDescription, onError = onError)
    else AsyncImage(model, contentDescription, modifier, contentScale = ContentScale.Crop, onError = { onError() })
}

/** The saved pictures (files/artwork), watched so every screen updates when you change one. */
@Composable
fun rememberArtwork(): Map<String, com.cantus.player.data.ArtRef> {
    val art by com.cantus.player.CantusApplication.store.artwork.collectAsStateWithLifecycle()
    return art
}

@Composable
fun SongArt(song: Song, size: Dp, modifier: Modifier = Modifier, corner: Dp = 8.dp, overlay: @Composable BoxScope.() -> Unit = {}) {
    val art = rememberArtwork()
    val albums by com.cantus.player.data.ArtResolver.albumOf.collectAsStateWithLifecycle()
    val models = remember(art, albums[song.id], song.id) { com.cantus.player.data.ArtResolver.song(art, song.id, song.albumId, albums[song.id]) }
    Artwork(models, song.album ?: song.title, size, modifier, corner, overlay = overlay)
}

/** The coloured FLAC / MP3 / … badge. */
@Composable
fun FormatBadge(format: AudioFormat, modifier: Modifier = Modifier) {
    val (fg, bg) = badgeColors(format, isSystemInDarkTheme())
    Box(modifier.clip(RoundedCornerShape(4.dp)).background(bg).padding(horizontal = 5.dp, vertical = 1.dp)) {
        Text(format.label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.3.sp)
    }
}

/** A song: art, name, and under it the format badge + "4:39 • 30.7 MB". */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongRow(
    song: Song,
    modifier: Modifier = Modifier,
    playing: Boolean = false,
    showBadge: Boolean = true,
    subtitle: String? = null,
    /** Part of the name to show in colour (search matches). */
    highlight: String? = null,
    leading: (@Composable () -> Unit)? = null,
    artOverlay: @Composable BoxScope.() -> Unit = {},
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    /** null = not selecting; true / false = selecting, and whether this row is ticked. */
    selected: Boolean? = null,
    /** Shows the New badge (a song Cantus found recently that you haven't played yet). */
    isNew: Boolean = false,
    /** ⋮ at the end of the row: Song options (long-press selects instead). */
    onMenu: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (selected == true) Modifier.background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)) else Modifier)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .semantics { if (selected != null) stateDescription = if (selected) "Selected" else "Not selected" }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) { leading(); Spacer(Modifier.width(12.dp)) }
        SongArt(song, 48.dp, overlay = {
            artOverlay()
            if (selected != null) Box(Modifier.matchParentSize().background(if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.15f)), contentAlignment = Alignment.Center) {
                Icon(if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle, null, tint = Color.White, modifier = Modifier.size(24.dp))
            }
        })
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            val primary = MaterialTheme.colorScheme.primary
            val name = androidx.compose.runtime.remember(song.title, highlight) {
                androidx.compose.ui.text.buildAnnotatedString {
                    append(song.title)
                    val i = if (highlight.isNullOrBlank()) -1 else song.title.indexOf(highlight, ignoreCase = true)
                    if (i >= 0) addStyle(androidx.compose.ui.text.SpanStyle(color = primary, fontWeight = FontWeight.SemiBold), i, i + highlight!!.length)
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    name, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (playing) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    fontWeight = if (playing) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (isNew) { Spacer(Modifier.width(6.dp)); NewBadge() }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (showBadge) { FormatBadge(song.format); Spacer(Modifier.width(6.dp)) }
                Text(subtitle ?: song.infoLine(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (trailing != null) Row(verticalAlignment = Alignment.CenterVertically, content = trailing)
        if (onMenu != null && selected == null) IconButton(onClick = onMenu, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Filled.MoreVert, "Song options", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * "NEW" next to a song Cantus found recently (Figma 01.15): accent pill, Roboto Bold 10, 5 × 1 padding, 4 dp corners.
 * Uses the theme's primary colours, so it reads in light and dark.
 */
@Composable
fun NewBadge() {
    Box(Modifier.clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.primary).padding(horizontal = 5.dp, vertical = 1.dp)
        .semantics { contentDescription = "New song" }) {
        Text("NEW", color = MaterialTheme.colorScheme.onPrimary, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
    }
}

/**
 * Play count on a thumbnail (Most / Least played), as in Figma 02.07 / 02.08: amber #F5A623, Roboto Bold 12,
 * 5 × 1 padding, tucked into the artwork's bottom-right corner (the artwork's own rounding clips that corner).
 * "0" is shown too (Least played). Same colours in light and dark, so it reads the same on any artwork.
 */
@Composable
fun BoxScope.CornerCount(n: Int) {
    Box(
        Modifier.align(Alignment.BottomEnd).clip(RoundedCornerShape(topStart = 6.dp))
            .background(Color(0xFFF5A623)).padding(horizontal = 5.dp, vertical = 1.dp)
            .semantics { contentDescription = if (n == 1) "1 play" else "$n plays" },
    ) { Text(if (n > 999) "999+" else n.toString(), color = Color(0xFF1D1B20), fontSize = 12.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold) }
}

/** "Good evening" + "Cantus" header used on the tab screens. */
@Composable
fun TabHeader(actions: @Composable RowScope.() -> Unit = {}) {
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greeting = when (hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }
    Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 20.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(greeting, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Cantus", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
        }
        actions()
    }
}

@Composable
fun TitleBlock(title: String, subtitle: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 16.dp, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        trailing()
    }
}

/** A page with a back arrow and a title (all the More sub-pages). */
@Composable
fun SubPage(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: @Composable ColumnScope.() -> Unit = {},
    /** Drawn behind the whole page (e.g. [PageBackdrop]: the artist photo behind the song list). */
    background: @Composable BoxScope.() -> Unit = {},
    /** The list's scroll state (for an A–Z index), and something drawn over the list (the index itself). */
    listState: androidx.compose.foundation.lazy.LazyListState? = null,
    listOverlay: @Composable BoxScope.() -> Unit = {},
    content: LazyListScope.() -> Unit,
) {
    Box(Modifier.fillMaxSize()) {
    background()
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f).padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            actions()
        }
        Box(Modifier.weight(1f)) {
            val st = listState ?: androidx.compose.foundation.lazy.rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize(), state = st, contentPadding = PaddingValues(bottom = 16.dp), content = content)
            listOverlay()
        }
        bottom()
    }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), modifier.padding(start = 28.dp, end = 28.dp, top = 12.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp,
    )
}

@Composable
fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
        if (action != null) TextButton(onClick = onAction) { Text(action) }
    }
}

/** A rounded card holding settings rows. */
@Composable
fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), // Figma: cards r16
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) { Column(Modifier.padding(vertical = 4.dp), content = content) }
}

@Composable
fun SettingsRow(
    icon: ImageVector?,
    title: String,
    subtitle: String? = null,
    value: String? = null,
    chevron: Boolean = true,
    enabled: Boolean = true,
    titleColor: Color = Color.Unspecified,
    iconTint: Color = MaterialTheme.colorScheme.primary,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null && enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .alpha(if (enabled) 1f else 0.45f).heightIn(min = 60.dp).padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, tint = iconTint, modifier = Modifier.size(24.dp)); Spacer(Modifier.width(16.dp)) }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (subtitle != null) FontWeight.Medium else FontWeight.Normal, color = titleColor)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp))
        when {
            trailing != null -> trailing()
            chevron && onClick != null -> Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun SwitchRow(icon: ImageVector?, title: String, subtitle: String? = null, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) =
    SettingsRow(icon, title, subtitle, chevron = false, enabled = enabled, onClick = { onChange(!checked) }, trailing = {
        Switch(checked = checked, onCheckedChange = if (enabled) onChange else null, modifier = Modifier.padding(start = 8.dp))
    })

@Composable
fun Paragraph(text: String) {
    Text(text, Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
fun EmptyState(icon: ImageVector, title: String, text: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(48.dp))
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
    }
}

/** Play + Shuffle buttons used on playlist, album, artist and folder pages. */
@Composable
fun PlayShuffle(onPlay: () -> Unit, onShuffle: () -> Unit, playLabel: String = "Play") {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(onClick = onPlay) { Icon(Icons.Filled.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text(playLabel) }
        Spacer(Modifier.width(8.dp))
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onShuffle)) {
            Box(contentAlignment = Alignment.Center) { Icon(Icons.Filled.Shuffle, "Shuffle", tint = MaterialTheme.colorScheme.onPrimaryContainer) }
        }
    }
}

/** The big header on playlist / album / artist / folder pages. */
@Composable
fun DetailHeader(art: @Composable () -> Unit, title: String, lines: List<String>, buttons: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        art()
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            lines.forEachIndexed { i, l -> Text(l, style = MaterialTheme.typography.bodySmall, color = if (i == 0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outline) }
            Spacer(Modifier.height(10.dp))
            buttons()
        }
    }
}

/** The small player above the tab bar. Tap to open Now Playing. */
@Composable
fun MiniPlayer(state: PlayerState, song: Song?, position: () -> Long, onOpen: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit) {
    if (song == null) return
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(16.dp)).clickable(onClick = onOpen),
    ) {
        Column {
            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SongArt(song, 48.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(song.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(song.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                IconButton(onClick = onToggle) { Icon(if (state.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (state.isPlaying) "Pause" else "Play") }
                IconButton(onClick = onNext) { Icon(Icons.Filled.SkipNext, "Next") }
            }
            LinearProgressIndicator(
                // Read while drawing only: the bar moves without redrawing the rest of the mini player.
                progress = { if (state.durationMs > 0) position().toFloat() / state.durationMs else 0f },
                modifier = Modifier.fillMaxWidth().height(3.dp), drawStopIndicator = {}, gapSize = 0.dp,
            )
        }
    }
}

enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    PLAYLISTS("Playlists", Icons.AutoMirrored.Filled.PlaylistPlay),
    DISCOGRAPHY("Discography", Icons.Filled.LibraryMusic),
    LIBRARY("Library", Icons.Filled.Folder),
    MORE("More", Icons.Filled.MoreHoriz),
}

@Composable
fun CantusNavBar(selected: Tab, tabs: List<Tab> = Tab.entries, labels: Int = 0, onSelect: (Tab) -> Unit) {
    // labels: 0 always, 1 only on the selected tab, 2 never (More → Navigation → Tab names)
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
        tabs.forEach { t ->
            NavigationBarItem(
                selected = t == selected, onClick = { onSelect(t) }, icon = { Icon(t.icon, t.label) },
                label = if (labels == 2) null else ({ Text(t.label, fontSize = 11.sp, maxLines = 1) }), alwaysShowLabel = labels == 0,
            )
        }
    }
}

/** A dialog with one text box, for New playlist / Rename playlist. */
@Composable
fun NameDialog(title: String, initial: String, confirm: String, help: String? = null, onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                OutlinedTextField(
                    value = text, onValueChange = { text = it }, label = { Text("Playlist name") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                if (help != null) Text(help, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        },
        confirmButton = { Button(onClick = { onConfirm(text) }, enabled = text.isNotBlank()) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
fun ConfirmDialog(
    icon: ImageVector?, title: String, text: String, confirm: String, danger: Boolean = false,
    onDismiss: () -> Unit, onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = icon?.let { { Icon(it, null, tint = if (danger) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) } },
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (danger) ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError) else ButtonDefaults.buttonColors(),
            ) { Text(confirm) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Small rounded label ("Keep • best", "Best quality"). */
@Composable
fun Pill(text: String, color: Color = MaterialTheme.colorScheme.primaryContainer, textColor: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = textColor, fontWeight = FontWeight.Medium)
    }
}

val albumIcon = Icons.Filled.Album


/** "About" / "About the movie": a few lines of text from Wikipedia with Read more / Show less. */
@Composable
fun AboutBlock(title: String, text: String) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)) {
        Text(title.uppercase(), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        Text(
            text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = if (open) Int.MAX_VALUE else 4, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 6.dp).animateContentSize(),
        )
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
            TextButton(onClick = { open = !open }, contentPadding = PaddingValues(horizontal = 0.dp)) { Text(if (open) "Show less" else "Read more") }
            Text("•  From Wikipedia", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(start = 8.dp))
        }
    }
}

/** The pictures to try for [song], best first (your pick, saved, the file's own…). Empty for no song. */
@Composable
fun songArtModels(song: Song?): List<Any> {
    val art = rememberArtwork()
    val albums by com.cantus.player.data.ArtResolver.albumOf.collectAsStateWithLifecycle()
    if (song == null) return emptyList()
    return remember(art, albums[song.id], song.id) { com.cantus.player.data.ArtResolver.song(art, song.id, song.albumId, albums[song.id]) }
}

/**
 * Call first inside a full-screen Dialog. Android draws such dialogs full height but starting below
 * the status bar, so their bottom slips under (and past) the navigation bar. This pins the dialog's
 * window to the whole screen and returns the real bar sizes to pad with.
 */
@androidx.compose.runtime.Composable
fun fullScreenDialogBars(): androidx.compose.foundation.layout.PaddingValues {
    val w = (androidx.compose.ui.platform.LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window
    androidx.compose.runtime.SideEffect {
        if (w != null) {
            androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
            w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
            w.addFlags(android.view.WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or android.view.WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS)
        }
    }
    val inside = androidx.compose.foundation.layout.WindowInsets.systemBars.asPaddingValues()
    // Inside the dialog a bar can read 0; the screen's own bar sizes (Android 11+) fill the gap.
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    if (android.os.Build.VERSION.SDK_INT < 30) return inside
    val i = ctx.getSystemService(android.view.WindowManager::class.java)?.currentWindowMetrics?.windowInsets
        ?.getInsetsIgnoringVisibility(android.view.WindowInsets.Type.systemBars()) ?: return inside
    return with(density) {
        androidx.compose.foundation.layout.PaddingValues(
            start = i.left.toDp(), top = maxOf(inside.calculateTopPadding(), i.top.toDp()),
            end = i.right.toDp(), bottom = maxOf(inside.calculateBottomPadding(), i.bottom.toDp()),
        )
    }
}

/**
 * A–Z fast scroll: a thin column of letters along the right edge. Tap or drag; a big letter bubble shows where you are.
 * [first] = the first list position of each letter in the list as shown; a letter with no items jumps to the next one.
 * [order] is the letters top to bottom ("#A…Z", or reversed for Z–A). Kept clear of Android's back gesture.
 */
@Composable
fun AlphabetIndex(first: Map<Char, Int>, current: Char?, onJump: (Int) -> Unit, modifier: Modifier = Modifier, order: String = "#ABCDEFGHIJKLMNOPQRSTUVWXYZ", lastIndex: Int = 0) {
    var touching by remember { mutableStateOf<Char?>(null) }
    var bubbleY by remember { mutableStateOf(0f) }
    var height by remember { mutableStateOf(1) }
    val jump = androidx.compose.runtime.rememberUpdatedState { y: Float ->
        val idx = (y / height * order.length).toInt().coerceIn(0, order.lastIndex)
        val letter = order[idx]
        touching = letter; bubbleY = y
        val target = first[letter] ?: order.substring(idx).firstNotNullOfOrNull { first[it] } ?: lastIndex
        onJump(target)
    }
    Box(modifier) {
        Column(
            Modifier.width(24.dp).fillMaxHeight().padding(vertical = 4.dp).systemGestureExclusion()
                .onSizeChanged { height = it.height.coerceAtLeast(1) }
                .semantics { contentDescription = "Alphabet index. Drag to jump to a letter." }
                .pointerInput(order) {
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
            order.forEach { c ->
                val on = c == (touching ?: current)
                Box(Modifier.size(18.dp).background(if (on) MaterialTheme.colorScheme.primary else Color.Transparent, CircleShape), contentAlignment = Alignment.Center) {
                    Text(c.toString(), fontSize = 10.sp, fontWeight = FontWeight.Medium, color = if (on) MaterialTheme.colorScheme.onPrimary else if (c in first) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.outlineVariant)
                }
            }
        }
        touching?.let { letter ->
            val density = androidx.compose.ui.platform.LocalDensity.current
            Box(
                Modifier.offset { androidx.compose.ui.unit.IntOffset(with(density) { (-96).dp.roundToPx() }, (bubbleY - with(density) { 40.dp.toPx() }).toInt().coerceAtLeast(0)) }
                    .size(80.dp).background(MaterialTheme.colorScheme.primary, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(letter.toString(), color = MaterialTheme.colorScheme.onPrimary, fontSize = 36.sp, fontWeight = FontWeight.Bold) }
        }
    }
}
