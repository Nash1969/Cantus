@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.cantus.player.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.cantus.player.data.ArtKeys
import com.cantus.player.data.ArtResolver
import com.cantus.player.data.PageBg
import kotlinx.coroutines.launch
import java.io.File

// ───────────────────────── Page backgrounds ─────────────────────────

/** This page's background choice: its own, else the default from Appearance. Null = no background. */
@Composable
fun rememberPageBg(vm: MainViewModel, page: String): PageBg? {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    val own = data.backgrounds[page]
    val bg = own ?: PageBg("art", s.bgDim, s.bgBlur, s.bgGray)
    return bg.takeIf { s.pageBackgrounds && it.source != "off" && it.source != "plain" }
}

/** The pictures behind [page] (your chosen background first, else the page's own picture). */
@Composable
fun pageBackgroundModels(vm: MainViewModel, page: String, source: String, pagePicture: List<Any>): List<Any> {
    val art = rememberArtwork()
    return remember(art, page, source, pagePicture) { ArtResolver.background(art, page, source, pagePicture) }
}

/**
 * The layered background behind a song list: picture → blur / black-and-white → a scrim in the theme's
 * background colour (stronger towards the bottom, so the song rows stay easy to read). Draws nothing when
 * backgrounds are off or there is no picture. Only reads pictures that are already saved or shown elsewhere.
 */
@Composable
fun PageBackdrop(models: List<Any>, bg: PageBg, modifier: Modifier = Modifier, framing: com.cantus.player.data.Framing = bg.framing) {
    if (models.isEmpty()) return
    val base = MaterialTheme.colorScheme.background
    Box(modifier.fillMaxSize()) {
        var i by remember(models) { mutableIntStateOf(0) }
        val filter = remember(bg.gray, bg.saturation) { pictureFilter(bg) }
        if (i < models.size) FramedImage(
            models[i], framing, Modifier.fillMaxSize().then(if (bg.blur > 0) Modifier.blur((bg.blur * 8).dp) else Modifier),
            colorFilter = filter, onError = { i++ },
        )
        Box(Modifier.fillMaxSize().background(pageScrim(base, bg)))
    }
}

/**
 * A Now Playing background saved before the editor existed is shown without blur or colour changes (see
 * [PlayerBackdrop]); start the editor from what is really on screen.
 */
fun playerBgAsShown(bg: PageBg): PageBg = if (bg.frame == null) bg.copy(blur = 0, gray = false, saturation = 1f) else bg

/** Black-and-white, or more / less colour (null = the picture as it is). */
fun pictureFilter(bg: PageBg): ColorFilter? = when {
    bg.gray -> ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    kotlin.math.abs(bg.saturation - 1f) > 0.01f -> ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(bg.saturation.coerceIn(0f, 2f)) })
    else -> null
}

/** The theme-coloured veil over a page picture: [PageBg.dim] overall, stronger towards the bottom by [PageBg.gradient]. */
fun pageScrim(base: Color, bg: PageBg): Brush {
    val d = bg.dim.coerceIn(0f, 1f)
    val g = bg.gradient.coerceIn(0f, 1.5f)
    return Brush.verticalGradient(listOf(base.copy(alpha = (d * (1f - 0.3f * g)).coerceIn(0f, 1f)), base.copy(alpha = d), base.copy(alpha = (d + 0.12f * g).coerceIn(0f, 1f))))
}

/** A small preview of a page's background (used in the picker's "now" box). */
@Composable
fun PageBackgroundThumb(vm: MainViewModel, page: String, size: Dp) {
    val art = rememberArtwork()
    val file = remember(art, page) { ArtResolver.background(art, page, "custom", emptyList()) }
    Artwork(file.ifEmpty { null }, page, size, corner = 16.dp, icon = Icons.Filled.Wallpaper)
}

/**
 * Page background settings (page ⋮ → Page background): the picture (the page's own, your own, a colour, off),
 * dim, blur, black-and-white and position, with a live preview. Saving never changes the page's own picture.
 */
@Composable
fun PageBackgroundSheet(vm: MainViewModel, nav: AppNav, page: String, name: String, base: ArtTarget?, pagePicture: List<Any>, onClose: () -> Unit) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    val start = data.backgrounds[page] ?: PageBg("art", s.bgDim, s.bgBlur, s.bgGray)
    var bg by remember { mutableStateOf(start) }
    val hasCustom = data.artwork.containsKey(ArtKeys.background(page))
    val scope = rememberCoroutineScope()
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) scope.launch { if (vm.saveArtFromPhone(ArtTarget.ForBackground(page, name, base), uri)) bg = bg.copy(source = "custom") }
    }
    val models = pageBackgroundModels(vm, page, bg.source, pagePicture)
    var adjusting by remember { mutableStateOf(false) }
    // A song's page ("song:…") and "player" are Now Playing backgrounds: preview them on the player, not on a page.
    val purpose = FramePurpose.of(ArtTarget.ForBackground(page, name, base))
    LaunchedEffect(Unit) { if (purpose == FramePurpose.PLAYER_BG) bg = playerBgAsShown(bg) }
    if (adjusting && models.isNotEmpty()) ImageEditor(
        models.first(), purpose, name, if (purpose == FramePurpose.PLAYER_BG) "Now Playing background" else "Page background", bg.framing, bg, s.customArt, applyLabel = "Done",
        onCancel = { adjusting = false },
        onApply = { f, nb, art -> bg = (nb ?: bg).copy(source = bg.source, frame = f, align = bg.align); if (art != s.customArt) vm.settings { it.copy(customArt = art) }; adjusting = false },
    )
    ModalBottomSheet(onDismissRequest = onClose) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
            Text("Page background", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(horizontal = 24.dp))
            Text("Only this page changes. $name's own picture stays as it is.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
            Row(Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                // Live preview: the same layers as the page, small.
                Box(Modifier.size(96.dp, 140.dp).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.background)) {
                    if (bg.source == "art" || bg.source == "custom") PageBackdrop(models, bg)
                    Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) { repeat(5) { Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.35f))) } }
                }
                FlowRow(Modifier.padding(start = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(bg.source == "art", { bg = bg.copy(source = "art") }, { Text(if (base is ArtTarget.ForArtist) "Artist photo" else "Its picture") })
                    if (hasCustom) FilterChip(bg.source == "custom", { bg = bg.copy(source = "custom") }, { Text("Your picture") })
                    FilterChip(false, { nav.artPicker = ArtTarget.ForBackground(page, name, base); bg = bg.copy(source = "custom") }, { Text("Search online") }, leadingIcon = { Icon(Icons.Filled.Search, null, Modifier.size(18.dp)) })
                    FilterChip(false, { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, { Text("From phone") }, leadingIcon = { Icon(Icons.Filled.Image, null, Modifier.size(18.dp)) })
                    FilterChip(bg.source == "plain", { bg = bg.copy(source = "plain") }, { Text("Theme colour") })
                    FilterChip(bg.source == "off", { bg = bg.copy(source = "off") }, { Text("Off") })
                }
            }
            if (bg.source == "art" || bg.source == "custom") {
                SliderRow("Dim", "${(bg.dim * 100).toInt()}%", bg.dim, 0.3f..0.95f) { bg = bg.copy(dim = it) }
                SliderRow("Blur", listOf("None", "Light", "Medium", "Strong")[bg.blur], bg.blur.toFloat(), 0f..3f, steps = 2) { bg = bg.copy(blur = it.toInt()) }
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Black and white", Modifier.weight(1f)); Switch(bg.gray, { bg = bg.copy(gray = it) })
                }
                // Free position, zoom and the rest of the look, with a preview of the real page.
                FilledTonalButton(onClick = { adjusting = true }, enabled = models.isNotEmpty(), modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)) {
                    Icon(Icons.Filled.Tune, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Adjust position and look")
                }
            }
            Row(Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton({ vm.setPageBg(page, null); onClose() }) { Text("Reset") }
                Button({ vm.setPageBg(page, bg); onClose() }, Modifier.weight(1f)) { Text("Save") }
            }
        }
    }
}

@Composable
private fun SliderRow(label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>, steps: Int = 0, onChange: (Float) -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp)) {
        Row { Text(label, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(value, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium) }
        Slider(v, onChange, valueRange = range, steps = steps)
    }
}

// ───────────────────────── Full-screen image viewer ─────────────────────────

/** A picture opened full screen (tap on an artist photo, album cover or the player's picture). */
data class ViewerImage(val models: List<Any>, val title: String, val target: ArtTarget?, val page: String? = null)

/**
 * Full-screen picture: pinch or double-tap to zoom, drag to move, tap to show/hide the buttons, swipe down
 * (when not zoomed) or Back to close. Share, Save to Pictures/Cantus, Change (the picker), About, Background.
 * Playback is never touched.
 */
@Composable
fun ImageViewer(vm: MainViewModel, nav: AppNav, image: ViewerImage, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var drag by remember { mutableFloatStateOf(0f) }
    var controls by remember { mutableStateOf(true) }
    var info by remember { mutableStateOf(false) }
    var i by remember(image) { mutableIntStateOf(0) }
    var picSize by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val model = image.models.getOrNull(i)
    val art = rememberArtwork()
    val ref = image.target?.let { art[ArtKeys.of(it.kind, it.entity)] }
    // Measured outside the dialog (inside it Android may report no bars), so the buttons clear the system bars.
    BackHandler { if (info) info = false else onClose() }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val bars = fullScreenDialogBars() // real status / navigation bar sizes, window pinned to the whole screen
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = (1f - kotlin.math.abs(drag) / 900f).coerceIn(0.4f, 1f)))) {
            if (model != null) AsyncImage(
                model, image.title,
                Modifier.fillMaxSize()
                    .pointerInput(image) {
                        detectTapGestures(onTap = { controls = !controls }, onDoubleTap = { p ->
                            if (scale > 1f) { scale = 1f; offset = androidx.compose.ui.geometry.Offset.Zero }
                            else { scale = 2.5f; offset = (androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f) - p) * 1.5f }
                        })
                    }
                    .pointerInput(image) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            offset = if (scale == 1f) androidx.compose.ui.geometry.Offset.Zero else offset + pan
                        }
                    }
                    .pointerInput(image, scale) {
                        if (scale == 1f) detectVerticalDragGestures(onDragEnd = { if (drag > 220f) onClose() else drag = 0f }, onDragCancel = { drag = 0f }) { _, d -> drag = (drag + d).coerceAtLeast(0f) }
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y + drag },
                contentScale = ContentScale.Fit,
                onError = { i++ },
                onSuccess = { picSize = it.result.drawable.intrinsicWidth to it.result.drawable.intrinsicHeight },
            ) else Text("This picture couldn't be opened.", color = Color.White, modifier = Modifier.align(Alignment.Center))
            AnimatedVisibility(controls, Modifier.align(Alignment.TopCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.6f), Color.Transparent))).padding(top = bars.calculateTopPadding()).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClose) { Icon(Icons.Filled.Close, "Close", tint = Color.White) }
                    Text(image.title, color = Color.White, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                    IconButton({ info = true }) { Icon(Icons.Filled.Info, "About this picture", tint = Color.White) }
                }
            }
            AnimatedVisibility(controls, Modifier.align(Alignment.BottomCenter), enter = fadeIn(), exit = fadeOut()) {
                Row(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)))).padding(bottom = bars.calculateBottomPadding()).padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    ViewerAction(Icons.Filled.Share, "Share") { scope.launch { vm.pictureFile(model)?.let { f -> sharePicture(ctx, f) } ?: vm.toast("This picture couldn't be shared") } }
                    ViewerAction(Icons.Filled.SaveAlt, "Save") { scope.launch { vm.toast(if (vm.savePictureToGallery(model, image.title)) "Saved to Pictures/Cantus" else "Couldn't save this picture") } }
                    if (image.target != null) ViewerAction(Icons.Filled.Edit, "Change") { val t = image.target; onClose(); nav.artPicker = t }
                    if (image.page != null) ViewerAction(Icons.Filled.Wallpaper, "Background") { onClose(); nav.background = image }
                }
            }
            if (info) ModalBottomSheet(onDismissRequest = { info = false }) {
                Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("About this picture", style = MaterialTheme.typography.titleLarge)
                    InfoLine(image.title, image.target?.let { when (it) { is ArtTarget.ForArtist -> "Artist photo"; is ArtTarget.ForAlbum -> "Album cover"; is ArtTarget.ForSong -> "Song picture"; else -> "Background" } + if (ref?.manual == true) " • your pick" else "" } ?: "Picture")
                    picSize?.let { (w, h) -> InfoLine("$w × $h", if (model is File) "${model.length() / 1024} KB" else "") }
                    InfoLine(ref?.provider ?: when (model) { is Uri -> "From the song file"; is String -> "Online (not saved)"; else -> "Saved" }, ref?.sourceUrl?.takeIf { it.startsWith("http") } ?: "")
                    if (ref != null) InfoLine("Saved " + java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(ref.updatedAt)), "Kept on your phone (works offline)")
                }
            }
        }
    }
}

@Composable
private fun ViewerAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick) { Icon(icon, label, tint = Color.White) }
        Text(label, color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun InfoLine(a: String, b: String) {
    Column {
        Text(a, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        if (b.isNotBlank()) Text(b, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2)
    }
}

private fun sharePicture(ctx: android.content.Context, f: File) {
    val uri = androidx.core.content.FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)
    val send = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching { ctx.startActivity(Intent.createChooser(send, "Share picture")) }
}

