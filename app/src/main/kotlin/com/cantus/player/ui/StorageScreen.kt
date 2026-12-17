@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, coil.annotation.ExperimentalCoilApi::class)

package com.cantus.player.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.SdStorage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.imageLoader
import com.cantus.player.data.StorageStats
import com.cantus.player.data.appSpace
import com.cantus.player.data.deviceSpace
import com.cantus.player.data.formatLongDuration
import com.cantus.player.data.formatSize
import com.cantus.player.data.songCount
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One coloured part of a bar. */
private data class Part(val label: String, val bytes: Long, val color: Color)

/** A rounded bar split into parts (drawn with Canvas; parts too small to see get 2 dp). */
@Composable
private fun SplitBar(parts: List<Part>, total: Long, modifier: Modifier = Modifier, height: Int = 12) {
    val rest = MaterialTheme.colorScheme.surfaceVariant
    Canvas(modifier.fillMaxWidth().height(height.dp).clip(RoundedCornerShape(height / 2))) {
        drawRect(rest)
        var x = 0f
        val sum = total.coerceAtLeast(1)
        parts.forEach { p ->
            if (p.bytes <= 0) return@forEach
            val w = (size.width * p.bytes / sum).coerceAtLeast(2.dp.toPx())
            drawRoundRect(p.color, Offset(x, 0f), Size(w, size.height), CornerRadius(0f))
            x += w
        }
    }
}

@Composable
private fun Legend(parts: List<Part>, total: Long) {
    FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        parts.forEach { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(p.color))
                Text("  ${p.label} ${formatSize(p.bytes)}" + if (total > 0) " (${p.bytes * 100 / total}%)" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private fun palette(i: Int) = listOf(Color(0xFF5B48B5), Color(0xFF0B6E4F), Color(0xFFB3261E), Color(0xFF8A5A00), Color(0xFF1D4E89), Color(0xFF7F67BE), Color(0xFF3D405B))[i % 7]

/** Library tab: a compact storage card (tap for details). Only real figures: nothing is estimated. */
@Composable
fun StorageCard(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val space = remember(lib.songs.size) { deviceSpace() }
    val music = lib.folders.sumOf { it.sizeBytes }
    val hidden = lib.hiddenFolders.sumOf { it.songs.size }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(16.dp)).clickable { nav.open(Route.Storage) }) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.SdStorage, null, tint = MaterialTheme.colorScheme.primary)
                Text("Internal storage", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(start = 12.dp))
                Text("Details", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
            }
            if (space != null) {
                Spacer(Modifier.height(10.dp))
                val used = space.total - space.free
                SplitBar(listOf(Part("Music", music, MaterialTheme.colorScheme.primary), Part("Other", (used - music).coerceAtLeast(0), MaterialTheme.colorScheme.primary.copy(alpha = 0.35f))), space.total, height = 10)
                Text("Music ${formatSize(music)} • other ${formatSize((used - music).coerceAtLeast(0))} • ${formatSize(space.free)} free of ${formatSize(space.total)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 6.dp))
            }
            Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Stat("${lib.songs.size}", "songs"); Stat("${lib.folders.size}", "folders")
                Stat(formatLongDuration(lib.songs.sumOf { it.durationMs }).substringBefore(" min").substringBefore(" •"), "of music"); Stat("$hidden", "hidden")
            }
            Text(data.settings.lastScanAt.takeIf { it > 0 }?.let { "Last scan " + SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(it)) } ?: "Not rescanned yet",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun Stat(a: String, b: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(a, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(b, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** Library → Storage: phone space, your music (formats, quality), what Cantus keeps, and safe clean-ups. */
@Composable
fun StorageScreen(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val scan by vm.scan.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var refresh by remember { mutableIntStateOf(0) }
    val space = remember(refresh) { deviceSpace() }
    val app by produceState<com.cantus.player.data.AppSpace?>(null, refresh) { val v = withContext(Dispatchers.IO) { appSpace(ctx, ctx.imageLoader.diskCache?.size ?: 0) }; value = v }
    val songs = lib.songs
    val music = StorageStats.totalBytes(songs)
    val missing by produceState<Int?>(null, songs, refresh) { val v = withContext(Dispatchers.IO) { songs.count { !java.io.File(it.path).exists() } }; value = v }
    var showLargest by remember { mutableStateOf(false) }
    val primary = MaterialTheme.colorScheme.primary
    SubPage("Storage", onBack = { nav.back() }) {
        item { SectionLabel("Phone storage") }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                if (space == null) Text("Android didn't report the phone's storage.", style = MaterialTheme.typography.bodySmall)
                else {
                    val used = space.total - space.free
                    val parts = listOf(Part("Music", music, primary), Part("Other apps & files", (used - music).coerceAtLeast(0), primary.copy(alpha = 0.35f)))
                    SplitBar(parts, space.total)
                    Legend(parts + Part("Free", space.free, MaterialTheme.colorScheme.surfaceVariant), space.total)
                }
            }
        }
        item { SectionLabel("Your music") }
        item {
            val all = lib.byId.values
            val hidden = lib.hiddenFolders.sumOf { it.songs.size }
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("${songCount(songs.size)} shown • $hidden in hidden folders • ${(all.size - songs.size - hidden).coerceAtLeast(0)} skipped (short or unticked folders)", style = MaterialTheme.typography.bodyMedium)
                Text("${lib.folders.size} folders • ${formatSize(music)} • ${formatLongDuration(StorageStats.totalMs(songs))}" + if (songs.isNotEmpty()) " • average ${formatSize(music / songs.size)}" else "", style = MaterialTheme.typography.bodyMedium)
                songs.maxByOrNull { it.sizeBytes }?.let { Text("Largest: ${it.title} (${it.format.label}, ${formatSize(it.sizeBytes)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                songs.minByOrNull { it.sizeBytes }?.let { Text("Smallest: ${it.title} (${formatSize(it.sizeBytes)})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                missing?.takeIf { it > 0 }?.let { Text("$it song${if (it == 1) "" else "s"} no longer found on the phone (Rescan to update)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
            }
        }
        item { SectionLabel("Formats") }
        item {
            val f = StorageStats.formats(songs)
            val parts = f.mapIndexed { i, s -> Part("${s.name} ${s.count}", s.bytes, palette(i)) }
            Column(Modifier.padding(horizontal = 20.dp)) { SplitBar(parts, music); Legend(parts, music) }
        }
        item { SectionLabel("Quality") }
        item {
            val q = StorageStats.bitrates(songs)
            Column(Modifier.padding(horizontal = 20.dp)) {
                q.forEach { s ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(130.dp))
                        Box(Modifier.weight(1f)) { SplitBar(listOf(Part(s.name, s.count.toLong(), primary)), songs.size.toLong().coerceAtLeast(1), height = 8) }
                        Text("  ${s.count}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(44.dp))
                    }
                }
                Text("From the bitrate Android reports for each file (Android 11 and newer). \"Unknown\" = not reported.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 4.dp))
            }
        }
        item { SectionLabel("What Cantus keeps") }
        item {
            Column(Modifier.padding(horizontal = 20.dp)) {
                val a = app
                if (a == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else {
                    val parts = listOf(
                        Part("Your data", a.data, palette(0)), Part("Song pictures", a.songPics, palette(1)), Part("Album covers", a.albumPics, palette(4)),
                        Part("Artist photos", a.artistPics, palette(5)), Part("Backgrounds", a.backgrounds, palette(3)), Part("Image cache", a.imageCache, palette(2)), Part("Other cache", a.otherCache, palette(6)),
                    )
                    SplitBar(parts, a.total); Legend(parts, a.total)
                    Text("Total ${formatSize(a.total)}. Saved pictures stay until you change them; the image cache only holds pictures shown online and is safe to clear.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 6.dp))
                }
            }
        }
        item { SectionLabel("Tidy up") }
        item {
            FlowRow(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ vm.rescan(); refresh++ }, enabled = scan == null) { Text(if (scan != null) "Scanning…" else "Rescan") }
                OutlinedButton({ showLargest = !showLargest }) { Text(if (showLargest) "Hide largest files" else "Largest files") }
                OutlinedButton({ nav.open(Route.Duplicates) }) { Text("Duplicates") }
                OutlinedButton({ scope.launch { withContext(Dispatchers.IO) { ctx.imageLoader.diskCache?.clear() }; ctx.imageLoader.memoryCache?.clear(); refresh++; vm.toast("Image cache cleared (saved pictures kept)") } }) { Text("Clear image cache") }
                OutlinedButton({ scope.launch { val n = vm.artwork.cleanUpOrphans(); refresh++; vm.toast(if (n == 0) "No unused pictures" else "Removed $n unused picture" + if (n == 1) "" else "s") } }) { Text("Remove unused pictures") }
                OutlinedButton({ refresh++ }) { Text("Refresh") }
            }
        }
        if (showLargest) songs.sortedByDescending { it.sizeBytes }.take(15).forEach { s ->
            item(key = "big" + s.id) {
                Row(Modifier.fillMaxWidth().clickable { nav.open(Route.SongDetails(s.id)) }.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(s.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                        Text("${s.format.label} • ${s.shortFolder}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                    }
                    Text(formatSize(s.sizeBytes), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
