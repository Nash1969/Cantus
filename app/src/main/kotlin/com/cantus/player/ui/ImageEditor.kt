@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cantus.player.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.cantus.player.data.ArtKind
import com.cantus.player.data.Framing
import com.cantus.player.data.FramingMath
import com.cantus.player.data.PageBg
import com.cantus.player.data.pictureOnly

/** What the picture is for: decides the frame's shape and the preview drawn inside it. */
enum class FramePurpose(val label: String) {
    SQUARE("square"), ROUND("round"), PLAYER_BG("Now Playing background"), PAGE_BG("page background");

    companion object {
        fun of(t: ArtTarget): FramePurpose = when {
            t is ArtTarget.ForBackground && (t.page == "player" || t.page.startsWith("song:")) -> PLAYER_BG
            t is ArtTarget.ForBackground -> PAGE_BG
            t.kind == ArtKind.ARTIST -> ROUND
            else -> SQUARE
        }
        fun of(d: ImportDest): FramePurpose = when {
            d.kind == ArtKind.BACKGROUND && (d.entity == "player" || d.entity.startsWith("song:")) -> PLAYER_BG
            d.kind == ArtKind.BACKGROUND -> PAGE_BG
            d.kind == ArtKind.ARTIST -> ROUND
            else -> SQUARE
        }
    }
}

private val FramingSaver = listSaver<Framing, Any>(
    save = { listOf(it.x, it.y, it.zoom, it.fit) },
    restore = { Framing(it[0] as Float, it[1] as Float, it[2] as Float, it[3] as Boolean) },
)
private val BgSaver = listSaver<PageBg?, Any>(
    save = { b -> if (b == null) emptyList() else listOf(b.source, b.dim, b.blur, b.gray, b.saturation, b.gradient) },
    restore = { l -> if (l.isEmpty()) null else PageBg(l[0] as String, l[1] as Float, l[2] as Int, l[3] as Boolean, saturation = l[4] as Float, gradient = l[5] as Float) },
)

/**
 * 7.4 · Adjust picture. The picture moves freely under a fixed frame shaped like where it will be shown
 * (square artwork, round artist photo, the Now Playing screen, a page). Drag to move, pinch or double-tap
 * to zoom, or use the slider and the arrow buttons. Backgrounds also get a Look tab (dim, blur, colour,
 * gradient) and a live preview of the real screen on top. Nothing is saved until Apply; the picture file is
 * never changed — only where it sits ([Framing]) and its look ([PageBg]).
 */
@Composable
fun ImageEditor(
    model: Any,
    purpose: FramePurpose,
    title: String,
    what: String,
    start: Framing,
    startBg: PageBg?,
    customArt: Int,
    applyLabel: String = "Apply",
    onCancel: () -> Unit,
    onApply: (Framing, PageBg?, Int) -> Unit,
) {
    var f by rememberSaveable(stateSaver = FramingSaver) { mutableStateOf(start) }
    var bg by rememberSaveable(stateSaver = BgSaver) { mutableStateOf(startBg) }
    var art by rememberSaveable { mutableIntStateOf(customArt) }
    var tab by rememberSaveable { mutableStateOf("Position") }
    var overlay by rememberSaveable { mutableStateOf(true) }
    var collapsed by rememberSaveable { mutableStateOf(false) }
    var askDiscard by remember { mutableStateOf(false) }
    val changed = f != start || bg != startBg || art != customArt
    val tryClose = { if (changed) askDiscard = true else onCancel() }
    val isBg = purpose == FramePurpose.PLAYER_BG || purpose == FramePurpose.PAGE_BG

    Dialog(onDismissRequest = { tryClose() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val bars = fullScreenDialogBars()
        BackHandler { tryClose() }
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.fillMaxSize().padding(top = bars.calculateTopPadding(), bottom = bars.calculateBottomPadding())) {
                // Top: close, title, Reset, Apply
                Row(Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { tryClose() }) { Icon(Icons.Filled.Close, "Cancel") }
                    Column(Modifier.weight(1f)) {
                        Text("Adjust picture", style = MaterialTheme.typography.titleLarge)
                        Text("$title • $what", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = { f = Framing.DEFAULT.copy(y = if (purpose == FramePurpose.PAGE_BG) 0f else 0.5f) }, enabled = f.zoom != 1f || f.x != 0.5f || f.fit) { Text("Reset") }
                    Button(onClick = { onApply(f.clamped(), bg, art) }) { Text(applyLabel) }
                }
                FramingArea(model, purpose, f, { f = it }, bg, art, overlay && isBg, title, Modifier.weight(1f).fillMaxWidth())
                // Bottom controls (can be folded away for more room).
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(tab == "Position", { tab = "Position"; collapsed = false }, { Text("Position") })
                        if (isBg) FilterChip(tab == "Look", { tab = "Look"; collapsed = false }, { Text("Look") })
                        if (isBg) FilterChip(overlay, { overlay = !overlay }, { Text("Preview") }, leadingIcon = if (overlay) ({ Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) }) else null)
                    }
                    IconButton(onClick = { collapsed = !collapsed }) { Icon(if (collapsed) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, if (collapsed) "Show controls" else "Hide controls") }
                }
                if (!collapsed) Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
                    if (tab == "Position") PositionControls(f, purpose) { f = it }
                    else LookControls(purpose, bg ?: PageBg(source = "custom"), art, { bg = it }, { art = it })
                }
            }
        }
        if (askDiscard) AlertDialog(
            onDismissRequest = { askDiscard = false },
            title = { Text("Discard your changes?") },
            text = { Text("The picture stays as it was.") },
            confirmButton = { TextButton(onClick = { askDiscard = false; onCancel() }) { Text("Discard") } },
            dismissButton = { TextButton(onClick = { askDiscard = false }) { Text("Keep editing") } },
        )
    }
}

/** The dark area with the frame in the middle. The whole picture shows faintly; inside the frame, the real result. */
@Composable
private fun FramingArea(model: Any, purpose: FramePurpose, f: Framing, onChange: (Framing) -> Unit, bg: PageBg?, art: Int, overlay: Boolean, title: String, modifier: Modifier) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val conf = LocalConfiguration.current
    // The real screen, for background previews (dp).
    val screenW = conf.screenWidthDp.dp
    val screenH = (conf.screenHeightDp + 48).dp
    val aspect = when (purpose) { FramePurpose.SQUARE, FramePurpose.ROUND -> 1f; else -> screenW / screenH }
    // The faint "outside the frame" copy: decoded at most 2048 px, enough for a sharp drag.
    val painter = rememberAsyncImagePainter(remember(model) { ImageRequest.Builder(ctx).data(model.pictureOnly()).size(2048).build() })
    val loaded = painter.state as? AsyncImagePainter.State.Success
    val src = painter.intrinsicSize.takeIf { loaded != null && it.width > 0 && it.height > 0 }
    var dragging by remember { mutableStateOf(false) }
    val latest by rememberUpdatedState(f)
    BoxWithConstraints(modifier.clipToBounds().background(Color(0xFF1D1B20))) {
        val pad = 24.dp
        val availW = maxWidth - pad * 2
        val availH = maxHeight - pad * 2
        val fw: Dp = if (availW / availH > aspect) availH * aspect else availW
        val fh: Dp = fw / aspect
        val left = (maxWidth - fw) / 2
        val top = (maxHeight - fh) / 2
        val fwPx = with(density) { fw.toPx() }
        val fhPx = with(density) { fh.toPx() }
        val shape: Shape = when (purpose) { FramePurpose.ROUND -> CircleShape; FramePurpose.SQUARE -> RoundedCornerShape(16.dp); else -> RoundedCornerShape(0.dp) }
        Box(
            Modifier.fillMaxSize()
                .semantics { contentDescription = "Picture. Drag to move, pinch or double-tap to zoom." }
                .pointerInput(src, fwPx, fhPx) {
                    if (src == null) return@pointerInput
                    detectTransformGestures { _, pan, zoom, _ ->
                        var n = latest
                        if (zoom != 1f) n = n.copy(zoom = (n.zoom * zoom).coerceIn(Framing.MIN_ZOOM, Framing.MAX_ZOOM))
                        onChange(FramingMath.drag(n, pan.x, pan.y, src.width, src.height, fwPx, fhPx))
                    }
                }
                .pointerInput(Unit) {
                    // Guides show while a finger is down (watching only: the gestures above still get every event).
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        dragging = true
                        do { val e = awaitPointerEvent(PointerEventPass.Final) } while (e.changes.any { it.pressed })
                        dragging = false
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onDoubleTap = { onChange(latest.copy(zoom = if (latest.zoom < 1.5f) 2f else 1f)) }) },
        ) {
            // 1 · The whole picture, faint, positioned with the same maths as the frame.
            if (src != null) Canvas(Modifier.fillMaxSize()) {
                val s = FramingMath.scale(src.width, src.height, fwPx, fhPx, f)
                val (ox, oy) = FramingMath.offset(src.width, src.height, fwPx, fhPx, f)
                translate(left.toPx() + ox, top.toPx() + oy) { with(painter) { draw(Size(src.width * s, src.height * s), alpha = 0.35f) } }
            } else Box(Modifier.align(Alignment.Center)) {
                if (painter.state is AsyncImagePainter.State.Error) Text("This picture couldn't be opened.", color = Color.White) else CircularProgressIndicator()
            }
            // 2 · Inside the frame: what it will really look like.
            Box(Modifier.offset(left, top).size(fw, fh).clip(shape)) {
                when (purpose) {
                    FramePurpose.SQUARE, FramePurpose.ROUND -> FramedImage(model, f, Modifier.fillMaxSize())
                    else -> {
                        // The real screen at full size, shrunk to fit the frame, so sizes and blur match.
                        val k = fw / screenW
                        Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(screenW, screenH)
                            .graphicsLayer { scaleX = k; scaleY = k; transformOrigin = TransformOrigin(0f, 0f) }) {
                            if (purpose == FramePurpose.PLAYER_BG) {
                                PlayerBackdrop(listOf(model), "Custom", bg, f) { if (overlay) MockPlayer(title, art) }
                            } else {
                                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                                    PageBackdrop(listOf(model), bg ?: PageBg(source = "custom"), framing = f)
                                    if (overlay) MockPage(title)
                                }
                            }
                        }
                    }
                }
                if (dragging) Canvas(Modifier.fillMaxSize()) {
                    for (i in 1..2) {
                        drawLine(Color.White.copy(alpha = 0.5f), Offset(size.width * i / 3, 0f), Offset(size.width * i / 3, size.height), 1f)
                        drawLine(Color.White.copy(alpha = 0.5f), Offset(0f, size.height * i / 3), Offset(size.width, size.height * i / 3), 1f)
                    }
                }
            }
            Box(Modifier.offset(left, top).size(fw, fh).border(2.dp, Color.White, shape))
        }
    }
}

@Composable
private fun PositionControls(f: Framing, purpose: FramePurpose, onChange: (Framing) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Zoom", Modifier.width(64.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            Slider(f.zoom, { onChange(f.copy(zoom = it)) }, Modifier.weight(1f), valueRange = Framing.MIN_ZOOM..Framing.MAX_ZOOM)
            Text("%.1f×".format(f.zoom), Modifier.width(44.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
        }
        // Fine steps: the picture moves the way the arrow points.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Move", Modifier.width(64.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            val step = 0.02f
            OutlinedIconButton(onClick = { onChange(f.copy(x = (f.x + step).coerceIn(0f, 1f))) }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Move picture left") }
            OutlinedIconButton(onClick = { onChange(f.copy(y = (f.y + step).coerceIn(0f, 1f))) }) { Icon(Icons.Filled.ArrowUpward, "Move picture up") }
            OutlinedIconButton(onClick = { onChange(f.copy(y = (f.y - step).coerceIn(0f, 1f))) }) { Icon(Icons.Filled.ArrowDownward, "Move picture down") }
            OutlinedIconButton(onClick = { onChange(f.copy(x = (f.x - step).coerceIn(0f, 1f))) }) { Icon(Icons.AutoMirrored.Filled.ArrowForward, "Move picture right") }
        }
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(!f.fit, { onChange(f.copy(fit = false)) }, { Text("Fill") })
            FilterChip(f.fit, { onChange(f.copy(fit = true)) }, { Text("Fit") })
            listOf("Top" to 0f, "Centre" to 0.5f, "Bottom" to 1f).forEach { (l, y) -> FilterChip(f.y == y && f.x == 0.5f, { onChange(f.copy(x = 0.5f, y = y)) }, { Text(l) }) }
        }
        Text(
            if (purpose == FramePurpose.ROUND) "Drag the picture to move the face into the circle. Pinch or double-tap to zoom."
            else "Drag the picture to move it. Pinch or double-tap to zoom.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 4.dp),
        )
    }
}

@Composable
private fun LookControls(purpose: FramePurpose, bg: PageBg, art: Int, onBg: (PageBg) -> Unit, onArt: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 20.dp)) {
        @Composable fun slider(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, set: (Float) -> Unit) =
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.width(84.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                Slider(v, set, Modifier.weight(1f), valueRange = range, steps = steps)
                Text(value, Modifier.width(56.dp), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium, maxLines = 1)
            }
        if (purpose == FramePurpose.PAGE_BG) {
            slider("Dim", "${(bg.dim * 100).toInt()}%", bg.dim, 0.3f..0.95f) { onBg(bg.copy(dim = it)) }
            slider("Gradient", "${(bg.gradient * 100).toInt()}%", bg.gradient, 0f..1.5f) { onBg(bg.copy(gradient = it)) }
        }
        slider("Blur", listOf("None", "Light", "Medium", "Strong")[bg.blur.coerceIn(0, 3)], bg.blur.toFloat(), 0f..3f, steps = 2) { onBg(bg.copy(blur = it.toInt())) }
        slider("Colour", "${(bg.saturation * 100).toInt()}%", bg.saturation, 0f..1.5f) { onBg(bg.copy(saturation = it)) }
        Row(verticalAlignment = Alignment.CenterVertically) { Text("Black and white", Modifier.weight(1f)); Switch(bg.gray, { onBg(bg.copy(gray = it)) }) }
        if (purpose == FramePurpose.PLAYER_BG) {
            Text("Song artwork on top", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Large", "Small", "Hidden").forEachIndexed { i, l -> FilterChip(art == i, { onArt(i) }, { Text(l) }) }
            }
            Text("Applies to every song with its own background.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/** Now Playing's layout (name, artwork, seek bar, buttons) at real size, for the background preview. */
@Composable
private fun MockPlayer(title: String, art: Int) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 36.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ExpandMore, null, tint = Color.White)
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("PLAYING FROM", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.78f))
                Text("All songs", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = Color.White)
            }
            Icon(Icons.Filled.MoreVert, null, tint = Color.White)
        }
        Spacer(Modifier.height(20.dp))
        Box(Modifier.fillMaxWidth().aspectRatio(1f), contentAlignment = Alignment.Center) {
            if (art != 2) Box(Modifier.fillMaxSize(if (art == 1) 0.6f else 1f).clip(RoundedCornerShape(24.dp)).background(Color.White.copy(alpha = 0.22f)), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.MusicNote, null, Modifier.size(96.dp), tint = Color.White.copy(alpha = 0.7f))
            }
        }
        Spacer(Modifier.height(24.dp))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
        Text("FLAC • 16-bit • 44.1 kHz", style = MaterialTheme.typography.bodySmall, color = Color.White.copy(alpha = 0.78f))
        Spacer(Modifier.height(16.dp))
        LinearProgressIndicator(progress = { 0.37f }, Modifier.fillMaxWidth(), color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), drawStopIndicator = {})
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            listOf(Icons.Filled.Shuffle, Icons.Filled.Replay10, Icons.Filled.SkipPrevious).forEach { Icon(it, null, Modifier.size(32.dp), tint = Color.White) }
            Box(Modifier.size(76.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) { Icon(Icons.Filled.Pause, null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.onPrimary) }
            listOf(Icons.Filled.SkipNext, Icons.Filled.Forward10, Icons.Filled.Repeat).forEach { Icon(it, null, Modifier.size(32.dp), tint = Color.White) }
        }
    }
}

/** An artist / album / playlist page's header and song rows at real size, for the background preview. */
@Composable
private fun MockPage(title: String) {
    Column(Modifier.fillMaxSize().padding(top = 48.dp)) {
        Box(Modifier.align(Alignment.CenterHorizontally).size(140.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)))
        Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
        Text("24 songs • 3 albums", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
        Spacer(Modifier.height(16.dp))
        repeat(9) { i ->
            Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)).background(gradientFor("row$i")))
                Column(Modifier.padding(start = 16.dp)) {
                    Box(Modifier.size(180.dp, 12.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)))
                    Spacer(Modifier.height(8.dp))
                    Box(Modifier.size(110.dp, 10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)))
                }
            }
        }
    }
}
