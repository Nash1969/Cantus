@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.cantus.player.ui

import com.cantus.player.data.songCount
import com.cantus.player.data.PlayerVisual
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Autorenew
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.automirrored.filled.HelpOutline
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Headset
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.FilterBAndW
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lyrics
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.MonitorHeart
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.annotation.ExperimentalCoilApi
import coil.imageLoader
import com.cantus.player.data.DuplicateGroup
import com.cantus.player.data.ReplayGainMode
import com.cantus.player.data.Song
import com.cantus.player.data.ThemeMode
import com.cantus.player.data.formatDuration
import com.cantus.player.data.formatLongDuration
import com.cantus.player.data.formatSize
import com.cantus.player.data.infoLine
import com.cantus.player.data.shortPath
import com.cantus.player.ui.theme.badgeColors
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun appVersion(context: android.content.Context): String =
    runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "1.0.0"

/** 5.1 · More tab. */
@Composable
fun MoreScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val s = data.settings
    val context = LocalContext.current
    val dupes = remember(lib.songs, data.playCounts) { vm.duplicates(lib) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding()) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(64)
                Text("Cantus", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text("Offline music player • v${appVersion(context)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val hiddenTabs = movableTabs.filter { it.name in s.hiddenTabs }
        if (hiddenTabs.isNotEmpty()) {
            item { SectionLabel("Hidden tabs") }
            item { SettingsCard { hiddenTabs.forEach { t -> SettingsRow(t.icon, t.label) { nav.selectTab(t) } } } }
        }
        item { SectionLabel("Preferences") }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.FilterList, "Hide short clips", "Skip sounds under ${s.minDurationSec} seconds", s.hideShortClips) { on -> vm.settings { it.copy(hideShortClips = on) } }
                SwitchRow(Icons.Filled.VisibilityOff, "Incognito mode", "Don't count plays or add to history", s.incognito) { on -> vm.settings { it.copy(incognito = on) } }
                SwitchRow(Icons.Filled.Wifi, "Wi-Fi only", "Song info, covers and lyrics download only on Wi-Fi", s.wifiOnly) { on -> vm.settings { it.copy(wifiOnly = on) } }
            }
        }
        item { SectionLabel("Library") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.Refresh, "Rescan library") { vm.rescan(); nav.selectTab(Tab.HOME) }
                SettingsRow(Icons.Filled.VisibilityOff, "Hidden folders", if (data.hiddenFolders.isEmpty()) "None" else "${data.hiddenFolders.size} folder${if (data.hiddenFolders.size == 1) "" else "s"} hidden") { nav.open(Route.HiddenFolders) }
                SettingsRow(Icons.Filled.ContentCopy, "Duplicate songs", if (dupes.isEmpty()) "No duplicates found" else "${songCount(dupes.size)} have extra copies • ${formatSize(dupes.sumOf { g -> g.extras.sumOf { it.sizeBytes } })}") { nav.open(Route.Duplicates) }
                SettingsRow(Icons.Filled.BarChart, "Listening statistics") { nav.open(Route.Stats) }
                SettingsRow(Icons.Filled.MonitorHeart, "Source health and song info", "${data.songInfo.size} of ${songCount(lib.songs.size)} matched • is each source working?") { nav.open(Route.SourceHealth) }
            }
        }
        item { SectionLabel("Playback") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.Timer, "Sleep timer") { nav.sheet = Sheet.SleepTimer }
                SettingsRow(Icons.Filled.Equalizer, "Equalizer", if (s.eqEnabled) s.eqPreset else "Off") { nav.open(Route.Equalizer) }
                SettingsRow(Icons.Filled.Tune, "Player settings", "Gapless, crossfade, ReplayGain") { nav.open(Route.PlayerSettings) }
            }
        }
        item { SectionLabel("General") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.Palette, "Appearance", "Theme and colours") { nav.open(Route.Appearance) }
                SettingsRow(Icons.Filled.SpaceBar, "Navigation", "Bottom tabs and labels") { nav.open(Route.Navigation) }
                SettingsRow(Icons.Filled.Storage, "Data & backup", "Playlists, gems and play counts") { nav.open(Route.DataBackup) }
                SettingsRow(Icons.Filled.Settings, "Settings") { nav.open(Route.Settings) }
            }
        }
        item { SectionLabel("Support") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.Info, "About Cantus") { nav.open(Route.About) }
                SettingsRow(Icons.AutoMirrored.Filled.HelpOutline, "Help") { nav.open(Route.Help) }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
fun AppIcon(sizeDp: Int) {
    Box(Modifier.size(sizeDp.dp).background(Brush.linearGradient(listOf(Color(0xFF7E57C2), Color(0xFF5B48B5))), RoundedCornerShape((sizeDp * 0.27f).dp)), contentAlignment = Alignment.Center) {
        Icon(Icons.Filled.MusicNote, null, tint = Color.White, modifier = Modifier.size((sizeDp * 0.55f).dp))
    }
}

/** 5.4 · Hidden folders. */
@Composable
fun HiddenFoldersScreen(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    SubPage("Hidden folders", onBack = { nav.back() }) {
        item { Paragraph("Songs in these folders don't show anywhere in Cantus — not on Home, in search, playlists or Discography. Your files are not changed.") }
        if (lib.hiddenFolders.isEmpty()) item { EmptyState(Icons.Filled.VisibilityOff, "No hidden folders", "") }
        else {
            item { SectionLabel("${lib.hiddenFolders.size} hidden folder${if (lib.hiddenFolders.size == 1) "" else "s"}") }
            item {
                SettingsCard {
                    lib.hiddenFolders.forEach { f ->
                        SettingsRow(Icons.Filled.VisibilityOff, f.name, "${songCount(f.songs.size)} • ${shortPath(f.path)}", chevron = false, trailing = { TextButton(onClick = { vm.showFolder(f.path) }) { Text("Show") } })
                    }
                }
            }
        }
        item { Paragraph("To hide a folder, open it from Library and choose ⋮ → Hide this folder from library.") }
    }
}

/** Which copy to keep and which extra copies you unticked, shared by the duplicate pages. */
private object DupChoices {
    val keep = mutableStateMapOf<String, Long>()
    val spared = mutableStateMapOf<Long, Boolean>()
}

private fun keepOf(g: DuplicateGroup): Song = g.copies.firstOrNull { it.id == DupChoices.keep[g.key] } ?: g.best

/** 5.5 · Duplicate songs. */
@Composable
fun DuplicatesScreen(vm: MainViewModel, nav: AppNav) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val all = remember(lib.songs, data.playCounts) { vm.duplicates(lib) }
    var exactOnly by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    val groups = if (exactOnly) all.filter { it.hasExact } else all
    fun deletable(g: DuplicateGroup): List<Song> {
        val keep = keepOf(g)
        return g.copies.filter { it.id != keep.id && DupChoices.spared[it.id] != true && (!exactOnly || it.id in g.exactIds || keep.id in g.exactIds) }
    }
    val toDelete = groups.map { keepOf(it) to deletable(it) }.filter { it.second.isNotEmpty() }
    val count = toDelete.sumOf { it.second.size }
    val size = toDelete.sumOf { p -> p.second.sumOf { it.sizeBytes } }
    SubPage("Duplicate songs", onBack = { nav.back() }, bottom = {
        if (count > 0) Button(
            onClick = { confirm = true }, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
        ) { Text("Delete $count extra cop${if (count == 1) "y" else "ies"} • ${formatSize(size)}") }
    }) {
        item {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                Text(if (all.isEmpty()) "No duplicates found" else "${songCount(all.size)} have extra copies", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("${all.sumOf { it.extras.size }} extra files • ${formatSize(all.sumOf { g -> g.extras.sumOf { it.sizeBytes } })} you can free up", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(!exactOnly, { exactOnly = false }, { Text("Same song (${all.size})") })
                    FilterChip(exactOnly, { exactOnly = true }, { Text("Exact copies (${all.count { it.hasExact }})") })
                }
            }
        }
        if (all.isEmpty()) item { EmptyState(Icons.Filled.Check, "All clean", "Cantus looks for the same song saved twice, e.g. once as FLAC and once as MP3.") }
        groups.forEach { g ->
            item(key = g.key) {
                val keep = keepOf(g)
                Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp)) {
                    Column(Modifier.padding(start = 6.dp, end = 6.dp, top = 10.dp, bottom = 4.dp)) {
                        Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(g.best.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${g.best.artist} • ${g.copies.size} copies", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            TextButton(onClick = { nav.open(Route.Compare(g.key)) }) { Text("Compare ›") }
                        }
                        g.copies.forEach { c ->
                            val isKeep = c.id == keep.id
                            val del = !isKeep && DupChoices.spared[c.id] != true && (!exactOnly || c.id in g.exactIds || keep.id in g.exactIds)
                            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(del, { on -> if (!isKeep) DupChoices.spared[c.id] = !on }, enabled = !isKeep,
                                    colors = CheckboxDefaults.colors(checkedColor = MaterialTheme.colorScheme.error))
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) { FormatBadge(c.format); Text("  ${c.infoLine()}", style = MaterialTheme.typography.bodyMedium) }
                                    Text(c.shortFolder + if (c.id in g.exactIds) " • Exact copy" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline)
                                }
                                if (isKeep) Pill(if (c.id == g.best.id) "Keep • best" else "Keep")
                                else if (del) Text("Delete", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(end = 8.dp))
                            }
                        }
                    }
                }
            }
        }
        item { Paragraph("Cantus finds songs with the same name, artist and length (within 2 seconds) in every folder it scans. Nothing leaves your phone.") }
    }
    if (confirm) ConfirmDialog(
        Icons.Filled.Delete, "Delete $count extra cop${if (count == 1) "y" else "ies"}?",
        "The best copy of each of the ${songCount(toDelete.size)} stays. $count files (${formatSize(size)}) are removed from your phone.\n\nPlaylists, Favourites, gems and play counts move to the copy you keep. Android will ask you to confirm.",
        "Delete", danger = true, onDismiss = { confirm = false },
    ) { confirm = false; vm.deleteDuplicates(toDelete) }
}

/** 5.6 · Compare copies of one song and pick the one to keep. */
@Composable
fun CompareCopiesScreen(vm: MainViewModel, nav: AppNav, key: String) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val g = remember(lib.songs) { vm.duplicates(lib).firstOrNull { it.key == key } } ?: run { nav.back(); return }
    var keepId by remember { mutableStateOf(keepOf(g).id) }
    val keep = g.copies.first { it.id == keepId }
    SubPage(g.best.title, onBack = { nav.back() }, bottom = {
        Button(onClick = { DupChoices.keep[g.key] = keepId; g.copies.forEach { DupChoices.spared.remove(it.id) }; nav.back() }, modifier = Modifier.fillMaxWidth().padding(16.dp).height(52.dp)) {
            Text("Keep ${keep.format.label} • delete ${g.copies.size - 1} cop${if (g.copies.size == 2) "y" else "ies"}")
        }
    }) {
        item { Paragraph("${g.copies.size} copies of this song are on your phone. Pick the one to keep — Cantus suggests the best quality.") }
        g.copies.forEach { c ->
            item(key = c.id) {
                val sel = c.id == keepId
                Surface(
                    color = if (sel) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 5.dp).then(if (sel) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)) else Modifier).clickable { keepId = c.id },
                ) {
                    Row(Modifier.padding(10.dp)) {
                        RadioButton(sel, { keepId = c.id })
                        Column(Modifier.weight(1f).padding(top = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FormatBadge(c.format); Text("  ${formatSize(c.sizeBytes)}", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.weight(1f)); if (c.id == g.best.id) Pill("Best quality", MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.primary)
                            }
                            Text(listOfNotNull(c.format.label, c.bitrate.takeIf { it > 0 }?.let { "%,d kbps".format(it / 1000) }, formatDuration(c.durationMs)).joinToString(" • ") + if (c.id in g.exactIds) " • exact copy" else "", style = MaterialTheme.typography.bodySmall)
                            Text(c.shortFolder, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Added ${SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(c.dateAddedSec * 1000))} • ${data.playCounts[c.id] ?: 0} plays", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item { Paragraph("Playlists, Favourites, gems and play counts move to the copy you keep.") }
    }
}

/** 5.8 · Listening statistics. */
@Composable
fun StatsScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    var period by remember { mutableStateOf(1) }
    val days = listOf(7L, 30L, 365L, 100_000L)[period]
    val since = System.currentTimeMillis() - days * 24 * 3600 * 1000
    val events = data.history.filter { it.at >= since }
    val time = events.sumOf { it.listenedMs }
    val topArtists = events.mapNotNull { lib.byId[it.songId] }.groupingBy { it.artist }.eachCount().entries.sortedByDescending { it.value }.take(5)
    val formats = events.mapNotNull { lib.byId[it.songId]?.format }.groupingBy { it }.eachCount().entries.sortedBy { it.key.tier }
    SubPage("Listening statistics", onBack = { nav.back() }) {
        item {
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Week", "Month", "Year", "All time").forEachIndexed { i, l -> FilterChip(period == i, { period = i }, { Text(l) }) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatTile(formatLongDuration(time), "Listening time", Modifier.weight(1f))
                StatTile(events.map { it.songId }.distinct().size.toString(), "Songs played", Modifier.weight(1f))
                StatTile("%,d".format(events.size), "Plays", Modifier.weight(1f))
            }
        }
        if (events.isEmpty()) item { EmptyState(Icons.Filled.BarChart, "Nothing yet", if (data.settings.incognito) "Incognito mode is on, so plays aren't counted." else "Listen to some music and come back.") }
        if (topArtists.isNotEmpty()) {
            item { SectionLabel("Top artists") }
            item {
                SettingsCard {
                    val max = topArtists.first().value.toFloat()
                    topArtists.forEach { (a, n) ->
                        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row { Text(a, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("$n plays", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            LinearProgressIndicator(progress = { n / max }, Modifier.fillMaxWidth().padding(top = 4.dp), drawStopIndicator = {})
                        }
                    }
                }
            }
        }
        if (formats.isNotEmpty()) {
            item { SectionLabel("Listening by format") }
            item {
                SettingsCard {
                    val total = formats.sumOf { it.value }.toFloat()
                    Row(Modifier.fillMaxWidth().padding(16.dp).height(10.dp)) {
                        formats.forEach { (f, n) -> Box(Modifier.weight(n.toFloat()).fillMaxSize().background(badgeColors(f, false).first)) }
                    }
                    Text(formats.joinToString(" • ") { (f, n) -> "${f.label} ${(n * 100 / total).toInt()}%" }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
                }
            }
        }
    }
}

@Composable
private fun StatTile(value: String, label: String, modifier: Modifier) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = modifier) {
        Column(Modifier.padding(12.dp)) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 1, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val presets = linkedMapOf(
    "Flat" to listOf(0, 0, 0, 0, 0),
    "Bass boost" to listOf(600, 400, 0, 100, 300),
    "Vocal" to listOf(-200, 0, 400, 300, 0),
    "Rock" to listOf(500, 300, -100, 300, 500),
    "Pop" to listOf(-100, 200, 400, 200, -100),
    "Classical" to listOf(400, 200, -100, 200, 400),
)

/** 5.9 · Equalizer. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EqualizerScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    val names = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
    SubPage("Equalizer", onBack = { nav.back() }) {
        item { SectionLabel("Sound") }
        item { SettingsCard { SwitchRow(Icons.Filled.Equalizer, "Equalizer", "Shape the sound of every song", s.eqEnabled) { on -> vm.settings { it.copy(eqEnabled = on) } } } }
        item {
            FlowRow(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (presets.keys + "Custom").forEach { p -> FilterChip(s.eqPreset == p, { presets[p]?.let { b -> vm.settings { it.copy(eqPreset = p, eqBands = b, eqEnabled = true) } } }, { Text(p) }, enabled = s.eqEnabled) }
            }
        }
        item {
            SettingsCard {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                    names.forEachIndexed { i, n ->
                        val v = s.eqBands.getOrElse(i) { 0 }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("%+d dB".format(v / 100).replace("+0", "0"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
                            // A normal slider turned upright: drag up for more, down for less.
                            Slider(v.toFloat(), { x -> val b = s.eqBands.toMutableList().also { while (it.size < 5) it += 0 }; b[i] = (x / 100).toInt() * 100; vm.settings { it.copy(eqBands = b, eqPreset = presets.entries.firstOrNull { e -> e.value == b }?.key ?: "Custom") } },
                                valueRange = -1500f..1500f, enabled = s.eqEnabled,
                                modifier = Modifier.padding(vertical = 4.dp).verticalSlider().size(width = 160.dp, height = 44.dp))
                            Text(n, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        item { SectionLabel("Effects") }
        item {
            SettingsCard {
                EffectSlider("Bass boost", s.bassBoost, s.eqEnabled) { v -> vm.settings { it.copy(bassBoost = v) } }
                EffectSlider("Virtualizer (wider sound)", s.virtualizer, s.eqEnabled) { v -> vm.settings { it.copy(virtualizer = v) } }
            }
        }
        item { TextButton(onClick = { vm.settings { it.copy(eqPreset = "Flat", eqBands = presets["Flat"]!!, bassBoost = 0, virtualizer = 0) } }, modifier = Modifier.padding(horizontal = 16.dp)) { Text("Reset to Flat") } }
        item { Paragraph("Some phones don't allow apps to change the sound. If nothing changes, your phone may have its own sound settings.") }
    }
}

@Composable
private fun EffectSlider(name: String, value: Int, enabled: Boolean, onChange: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row { Text(name, Modifier.weight(1f)); Text("$value%", color = MaterialTheme.colorScheme.primary) }
        Slider(value.toFloat(), { onChange(it.toInt()) }, valueRange = 0f..100f, enabled = enabled)
    }
}

/** 5.10 · Player settings. */
@Composable
fun PlayerSettingsScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    var speedDialog by remember { mutableStateOf(false) }
    var fadeDialog by remember { mutableStateOf(false) }
    SubPage("Player settings", onBack = { nav.back() }) {
        item { SectionLabel("Playback") }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.MusicNote, "Gapless playback", "No pause between songs on the same album", s.gapless) { on -> vm.settings { it.copy(gapless = on) } }
                SwitchRow(Icons.Filled.Timer, "Crossfade", "Fade one song into the next", s.crossfade) { on -> vm.settings { it.copy(crossfade = on) } }
                if (s.crossfade) Row(Modifier.padding(start = 56.dp, end = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Slider(s.crossfadeSec.toFloat(), { v -> vm.settings { it.copy(crossfadeSec = v.toInt()) } }, valueRange = 1f..12f, steps = 10, modifier = Modifier.weight(1f))
                    Text("${s.crossfadeSec} s", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 12.dp))
                }
                SettingsRow(Icons.Filled.Speed, "Playback speed", value = "%.2f×".format(s.speed).replace(".00", ".0")) { speedDialog = true }
                SwitchRow(Icons.Filled.FilterList, "Skip silence", "Jump over quiet parts in songs", s.skipSilence) { on -> vm.settings { it.copy(skipSilence = on) } }
            }
        }
        item { SectionLabel("Volume (ReplayGain)") }
        item {
            Paragraph("Evens out loudness between songs that were mastered louder or quieter. Uses the ReplayGain saved in the file.")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                ReplayGainMode.entries.forEachIndexed { i, m ->
                    SegmentedButton(s.replayGain == m, { vm.settings { it.copy(replayGain = m) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) }
                }
            }
        }
        item { SectionLabel("Headphones") }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.Headset, "Pause when headphones are unplugged", null, s.pauseOnUnplug) { on -> vm.settings { it.copy(pauseOnUnplug = on) } }
                SwitchRow(Icons.Filled.Headset, "Resume when headphones connect", "Bluetooth and wired", s.resumeOnConnect) { on -> vm.settings { it.copy(resumeOnConnect = on) } }
            }
        }
    }
    if (speedDialog) {
        var v by remember { mutableStateOf(s.speed) }
        AlertDialog(onDismissRequest = { speedDialog = false }, title = { Text("Playback speed") },
            text = { Column { Text("%.2f×".format(v), style = MaterialTheme.typography.headlineSmall); Slider(v, { v = (it * 20).toInt() / 20f }, valueRange = 0.5f..2f) } },
            confirmButton = { Button(onClick = { vm.settings { it.copy(speed = v) }; speedDialog = false }) { Text("Done") } },
            dismissButton = { TextButton(onClick = { vm.settings { it.copy(speed = 1f) }; speedDialog = false }) { Text("Reset") } })
    }
    if (fadeDialog) {
        var v by remember { mutableStateOf(s.crossfadeSec.toFloat()) }
        AlertDialog(onDismissRequest = { fadeDialog = false }, title = { Text("Crossfade length") },
            text = { Column { Text("${v.toInt()} seconds", style = MaterialTheme.typography.headlineSmall); Slider(v, { v = it }, valueRange = 1f..12f, steps = 10) } },
            confirmButton = { Button(onClick = { vm.settings { it.copy(crossfadeSec = v.toInt()) }; fadeDialog = false }) { Text("Done") } })
    }
}

/** 5.11 · Appearance. */
@Composable
fun AppearanceScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    SubPage("Appearance", onBack = { nav.back() }) {
        item { SectionLabel("Theme") }
        item {
            // Figma 05.03: the System / Light / Dark buttons sit inside a card like every other setting.
            SettingsCard {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 12.dp)) {
                    ThemeMode.entries.forEachIndexed { i, m -> SegmentedButton(s.themeMode == m, { vm.settings { it.copy(themeMode = m) } }, SegmentedButtonDefaults.itemShape(i, 3)) { Text(m.name.lowercase().replaceFirstChar { it.uppercase() }) } }
                }
            }
        }
        item { SectionLabel("Accent colour") }
        item {
            SettingsCard {
                // Figma: 36 dp swatches in 46 dp rings, 12 dp apart, from the left.
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    com.cantus.player.ui.theme.accentColors.forEachIndexed { i, c ->
                        val on = s.accent == i && !s.dynamicColor
                        Box(Modifier.size(46.dp).clip(androidx.compose.foundation.shape.CircleShape).then(if (on) Modifier.border(2.dp, c, androidx.compose.foundation.shape.CircleShape) else Modifier)
                            .clickable(onClickLabel = "Use this accent colour") { vm.settings { it.copy(accent = i, dynamicColor = false) } }, contentAlignment = Alignment.Center) {
                            Box(Modifier.size(36.dp).background(c, androidx.compose.foundation.shape.CircleShape))
                        }
                    }
                }
                SwitchRow(Icons.Filled.Palette, "Use wallpaper colours", if (Build.VERSION.SDK_INT >= 31) "Android 12 and newer" else "Needs Android 12 or newer", s.dynamicColor, enabled = Build.VERSION.SDK_INT >= 31) { on -> vm.settings { it.copy(dynamicColor = on) } }
            }
        }
        item { SectionLabel("Now Playing & lists") }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.Image, "Album art colours on Now Playing", "Background takes the cover's colours", s.albumArtColors) { on -> vm.settings { it.copy(albumArtColors = on) } }
                SwitchRow(Icons.Filled.FilterList, "Show format badges", "FLAC, MP3 … on song rows", s.showBadges) { on -> vm.settings { it.copy(showBadges = on) } }
            }
        }
        // 05.03 · Full player: ONE picture at a time — the song's artwork, its own background picture, or neither.
        // A single choice (not two separate switches), so artwork and background can never both show.
        item { SectionLabel("Full player") }
        item {
            SettingsCard {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp)) {
                    PlayerVisual.entries.forEachIndexed { i, v ->
                        SegmentedButton(s.playerVisual == v, { vm.settings { it.copy(playerVisual = v) } }, SegmentedButtonDefaults.itemShape(i, PlayerVisual.entries.size)) {
                            Text(when (v) { PlayerVisual.ARTWORK -> "Artwork"; PlayerVisual.BACKGROUND -> "Background"; PlayerVisual.MINIMAL -> "Minimal" }, maxLines = 1)
                        }
                    }
                }
                // The two switches follow the same single choice: turning one on turns the other off; both off = Minimal.
                SwitchRow(Icons.Filled.Image, "Show song artwork", "The song's picture, large", s.playerVisual == PlayerVisual.ARTWORK) { on ->
                    vm.settings { it.copy(playerVisual = if (on) PlayerVisual.ARTWORK else PlayerVisual.MINIMAL) } }
                SwitchRow(Icons.Filled.Wallpaper, "Show custom background image", "The song's own background, full screen (songs without one show their artwork)", s.playerVisual == PlayerVisual.BACKGROUND) { on ->
                    vm.settings { it.copy(playerVisual = if (on) PlayerVisual.BACKGROUND else PlayerVisual.MINIMAL) } }
                if (s.playerVisual == PlayerVisual.BACKGROUND) Column(Modifier.padding(horizontal = 16.dp)) {
                    Text("Background dim  ${(s.playerBgDim * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                    Slider(s.playerBgDim, { v -> vm.settings { it.copy(playerBgDim = v) } }, valueRange = 0.1f..0.85f)
                    Text("Background blur  " + listOf("None", "Light", "Medium", "Strong")[s.playerBgBlur.coerceIn(0, 3)], style = MaterialTheme.typography.bodyMedium)
                    Slider(s.playerBgBlur.toFloat(), { v -> vm.settings { it.copy(playerBgBlur = v.toInt()) } }, valueRange = 0f..3f, steps = 2)
                }
                if (s.playerVisual == PlayerVisual.ARTWORK) {
                    Text("Artwork style", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 16.dp, top = 8.dp))
                    val looks = listOf("Classic" to "Picture in a card", "Immersive" to "Picture fills the screen", "Blurred" to "Soft blurred picture", "Gradient" to "Colours from the picture")
                    androidx.compose.foundation.layout.FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        looks.forEach { (k, sub) ->
                            FilterChip(s.playerLook == k, { vm.settings { it.copy(playerLook = k) } }, label = { Column(Modifier.padding(vertical = 6.dp)) { Text(k); Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) } })
                        }
                    }
                }
                val custom = data.songVisual.size
                Text("This is the default. Each song can have its own: in Now Playing tap ⋮ → Player look." + if (custom > 0) " ${songCount(custom)} have their own now." else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                androidx.compose.material3.TextButton(onClick = {
                    vm.settings { it.copy(playerVisual = PlayerVisual.ARTWORK, playerLook = "Classic", playerBgDim = 0.45f, playerBgBlur = 0) }
                }, modifier = Modifier.padding(start = 8.dp, bottom = 4.dp)) { Text("Restore default appearance") }
            }
        }
        // Pictures behind song lists (artist, album and playlist pages). Each page can have its own (page ⋮ → Page background).
        item { SectionLabel("Page backgrounds") }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.Wallpaper, "Picture behind song lists", "Artist photo, album cover or playlist picture", s.pageBackgrounds) { on -> vm.settings { it.copy(pageBackgrounds = on) } }
                if (s.pageBackgrounds) {
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text("Dim  ${(s.bgDim * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium)
                        Slider(s.bgDim, { v -> vm.settings { it.copy(bgDim = v) } }, valueRange = 0.3f..0.95f)
                        Text("Blur  " + listOf("None", "Light", "Medium", "Strong")[s.bgBlur.coerceIn(0, 3)], style = MaterialTheme.typography.bodyMedium)
                        Slider(s.bgBlur.toFloat(), { v -> vm.settings { it.copy(bgBlur = v.toInt()) } }, valueRange = 0f..3f, steps = 2)
                    }
                    SwitchRow(Icons.Filled.FilterBAndW, "Black and white", "For every page without its own setting", s.bgGray) { on -> vm.settings { it.copy(bgGray = on) } }
                }
            }
        }
    }
}

/** 5.12 · Data & backup (with 5.13 restore and 5.14 clear play counts). */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun DataBackupScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var restoreText by remember { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    var artSize by remember { mutableStateOf(context.imageLoader.diskCache?.size ?: 0L) }
    val savedArt by produceState(0L, data.artwork) { val v = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { vm.artwork.totalBytes() }; value = v }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let { vm.exportBackup(it) } }
    val import = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { scope.launch { restoreText = vm.readBackup(it) ?: "" } } }
    SubPage("Data & backup", onBack = { nav.back() }) {
        item { SectionLabel("Backup") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.FileUpload, "Export backup", "Saves playlists, Favourites, gems, play counts and song matches to a file") { export.launch("cantus-backup.json") }
                SettingsRow(Icons.Filled.FileDownload, "Import backup", "Restore from a Cantus backup file") { import.launch(arrayOf("application/json", "*/*")) }
            }
            val last = data.settings.lastBackupAt
            Paragraph(if (last > 0) "Last backup: ${SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(last))}. Backups stay on your phone unless you move them." else "No backup yet. Backups stay on your phone unless you move them.")
        }
        item { SectionLabel("Storage") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.Description, "Cantus data", "Playlists, history and settings", value = vm.dataSize, chevron = false)
                SettingsRow(Icons.Filled.Public, "Song info cache", "MusicBrainz details (${data.releases.size} albums)", chevron = false, trailing = { TextButton(onClick = { vm.clearSongInfoCache() }) { Text("Clear") } })
                SettingsRow(Icons.Filled.Image, "Saved artwork", "Covers and photos kept for offline • not cleared with the cache", value = formatSize(savedArt), chevron = false)
                SettingsRow(Icons.Filled.Image, "Artwork cache", "Pictures shown while browsing (safe to clear)", value = formatSize(artSize), chevron = false, trailing = {
                    TextButton(onClick = { context.imageLoader.diskCache?.clear(); context.imageLoader.memoryCache?.clear(); artSize = 0 }) { Text("Clear") }
                })
            }
        }
        item { SectionLabel("Reset") }
        item { SettingsCard { SettingsRow(Icons.Filled.Delete, "Clear play counts", "Most played and Least played start again", titleColor = MaterialTheme.colorScheme.error, iconTint = MaterialTheme.colorScheme.error, chevron = false) { clear = true } } }
    }
    restoreText?.let { text ->
        val summary = runCatching {
            val o = JSONObject(text)
            "${o.optJSONArray("playlists")?.length() ?: 0} playlists, ${o.optJSONArray("favorites")?.length() ?: 0} Favourites, ${o.optJSONArray("gems")?.length() ?: 0} gems and ${o.optJSONObject("playCounts")?.length() ?: 0} play counts."
        }.getOrNull()
        if (summary == null) ConfirmDialog(Icons.Filled.FileDownload, "Not a Cantus backup", "This file can't be read as a Cantus backup.", "OK", onDismiss = { restoreText = null }) { restoreText = null }
        else ConfirmDialog(Icons.Filled.FileDownload, "Restore this backup?", "$summary\n\nThis replaces what Cantus has now. Your music files are not changed.", "Restore", onDismiss = { restoreText = null }) { vm.restoreBackup(text); restoreText = null }
    }
    if (clear) ConfirmDialog(Icons.Filled.Delete, "Clear all play counts?", "Most played and Least played start again from zero. Songs, playlists, Favourites and gems stay.", "Clear", danger = true, onDismiss = { clear = false }) { vm.clearPlayCounts(); clear = false }
}

/** 5.15 · Settings. */
@Composable
fun SettingsScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    val s = data.settings
    var minDialog by remember { mutableStateOf(false) }
    SubPage("Settings", onBack = { nav.back() }) {
        item { SectionLabel("Library") }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.Refresh, "Scan for new songs when Cantus opens", null, s.scanOnOpen) { on -> vm.settings { it.copy(scanOnOpen = on) } }
                SettingsRow(Icons.Filled.FilterList, "Ignore songs shorter than", value = "${s.minDurationSec} s") { minDialog = true }
                SettingsRow(Icons.Filled.Folder, "Music folders", "Choose which folders Cantus reads", value = if (data.excludedFolders.isEmpty()) "All" else "${lib.allFolders.size - data.excludedFolders.size} of ${lib.allFolders.size}") { nav.open(Route.MusicFolders) }
                SwitchRow(Icons.Filled.AutoFixHigh, "Clean up song names", "Remove website names like \"MassTamilan.com\"", s.cleanNames) { on -> vm.settings { it.copy(cleanNames = on) }; vm.rescan(systemScan = false) }
            }
        }
        item {
            SettingsCard {
                SwitchRow(Icons.Filled.Public, "Get song info from MusicBrainz", "Sends cleaned titles and artists only", s.songInfoEnabled) { vm.enableSongInfo(it) }
                SettingsRow(Icons.Filled.Refresh, "Match all songs again", "${lib.songs.count { it.id in data.songInfo }} of ${lib.songs.size} matched • ${lib.songs.count { it.id in data.notFound }} not found", enabled = s.songInfoEnabled) { vm.startSongInfoSync(again = true) }
                SwitchRow(Icons.Filled.Image, "Use album covers from Cover Art Archive", "Downloads covers for albums", s.coverArt, enabled = s.songInfoEnabled) { on -> vm.settings { it.copy(coverArt = on) } }
                SwitchRow(Icons.Filled.Search, "Also search Apple iTunes", "Finds Indian film songs MusicBrainz misses", s.useItunes, enabled = s.songInfoEnabled) { vm.useExtraSource(it) }
                SwitchRow(Icons.Filled.Person, "Artist and movie info from Wikidata", "Photos and short descriptions • Wikipedia", s.useWikidata, enabled = s.songInfoEnabled) { on -> vm.settings { it.copy(useWikidata = on) } }
            }
        }
        item { SectionLabel("Lyrics") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.Lyrics, "Lyrics", "Found automatically (LRCLIB) when a song has none in its file • ${songCount(data.lyrics.size)} saved in Cantus • music files are never changed", chevron = false)
            }
        }
        item { SectionLabel("Lock screen & notification") }
        item { SettingsCard { SwitchRow(Icons.Filled.Notifications, "Show album art on lock screen", "Takes effect from the next song you play", s.lockScreenArt) { on -> vm.settings { it.copy(lockScreenArt = on) } } } }
    }
    if (minDialog) AlertDialog(
        onDismissRequest = { minDialog = false }, title = { Text("Ignore songs shorter than") },
        text = { Column { listOf(0, 10, 30, 60, 120).forEach { sec -> Row(Modifier.fillMaxWidth().clickable { vm.settings { it.copy(minDurationSec = sec, hideShortClips = sec > 0) }; minDialog = false }, verticalAlignment = Alignment.CenterVertically) { RadioButton(s.minDurationSec == sec, null); Text(if (sec == 0) "Show everything" else "$sec seconds") } } } },
        confirmButton = { TextButton(onClick = { minDialog = false }) { Text("Close") } },
    )
}

/** 5.16 · Music folders: which folders Cantus scans. */
@Composable
fun MusicFoldersScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val lib by vm.library.collectAsStateWithLifecycle()
    SubPage("Music folders", onBack = { nav.back() }) {
        item { Paragraph("Cantus only looks for songs in the ticked folders. New folders with music are ticked for you.") }
        item { SectionLabel("Folders with audio") }
        item {
            SettingsCard {
                lib.allFolders.forEach { f ->
                    val on = f.path !in data.excludedFolders
                    SettingsRow(Icons.Filled.Folder, f.name, "${shortPath(f.path)} • ${f.songs.size} files", chevron = false, onClick = { vm.setFolderScanned(f.path, !on) },
                        trailing = { Checkbox(on, { vm.setFolderScanned(f.path, it) }) })
                }
            }
        }
    }
}

/** 5.17 · About Cantus. */
@Composable
fun AboutScreen(vm: MainViewModel, nav: AppNav) {
    val context = LocalContext.current
    val data by vm.data.collectAsStateWithLifecycle()
    val up by vm.update.collectAsStateWithLifecycle()
    SubPage("About Cantus", onBack = { nav.back() }) {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(88)
                Text("Cantus", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                Text("Version ${com.cantus.player.data.AppUpdates.installedName(context)} • build ${com.cantus.player.data.AppUpdates.installedCode(context)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // 05.12 · Updates: new versions come from GitHub Releases (a public page; no account, nothing about you is sent).
        item { SectionLabel("Updates") }
        item {
            SettingsCard {
                val last = com.cantus.player.data.AppUpdates.lastCheckAt(context)
                val sub = when {
                    up.checking -> "Checking…"
                    up.release != null -> "Version ${up.release!!.versionName} is available"
                    last > 0 -> (up.message ?: "Up to date") + " • checked " + java.text.SimpleDateFormat("d MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(last))
                    else -> "Not checked yet"
                }
                SettingsRow(Icons.Filled.SystemUpdate, if (up.release != null) "Update available" else "Check for updates", sub) {
                    if (up.release != null) vm.showUpdate() else vm.checkForUpdates(manual = true)
                }
                up.release?.let { r ->
                    Text("What's new in ${r.versionName}", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                    Text(r.notes.ifBlank { "No notes for this version." }.take(1200), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
                }
                SwitchRow(Icons.Filled.Autorenew, "Check automatically", "When Cantus opens, at most twice a day", data.settings.updateChecks) { on -> vm.settings { it.copy(updateChecks = on) } }
                SwitchRow(Icons.Filled.Science, "Include preview versions", "Test versions that may not be finished", data.settings.updatePreviews) { on -> vm.settings { it.copy(updatePreviews = on) } }
                SettingsRow(Icons.Filled.Public, "Cantus on GitHub", com.cantus.player.data.AppUpdates.REPO_URL.removePrefix("https://")) {
                    runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(com.cantus.player.data.AppUpdates.REPO_URL + "/releases"))) }
                }
            }
        }
        item { SectionLabel("Privacy") }
        item { SettingsCard { SettingsRow(Icons.Filled.Shield, "Private by design", "No accounts and no tracking. Your music never leaves your phone. For song info, covers and lyrics, only cleaned song names, artists, lengths and movie names are looked up (Apple iTunes, MusicBrainz, LRCLIB, Wikidata, Wikipedia, TheAudioDB). Update checks only read Cantus's public release list on GitHub.", chevron = false) } }
        item { SectionLabel("Made with") }
        item {
            SettingsCard {
                SettingsRow(Icons.Filled.MusicNote, "Media3 (ExoPlayer)", "Playback") { nav.open(Route.Licences) }
                SettingsRow(Icons.Filled.Description, "TagLib", "Reading song tags") { nav.open(Route.Licences) }
                SettingsRow(Icons.Filled.Public, "MusicBrainz • Cover Art Archive", "Song info and album covers (open data)") { nav.open(Route.Licences) }
                SettingsRow(Icons.Filled.Public, "Apple iTunes • Wikidata • Wikipedia", "Extra song info, photos and descriptions (only if you turn them on)") { nav.open(Route.Licences) }
                SettingsRow(Icons.Filled.Palette, "Coil • Material Design", "Artwork and icons") { nav.open(Route.Licences) }
                SettingsRow(Icons.Filled.Description, "Open-source licences") { nav.open(Route.Licences) }
            }
        }
    }
}

/** 5.18 · Open-source licences. */
@Composable
fun LicencesScreen(nav: AppNav) {
    SubPage("Open-source licences", onBack = { nav.back() }) {
        item { Paragraph("Cantus is built with these free and open projects.") }
        item { SectionLabel("Libraries") }
        item {
            SettingsCard {
                listOf(
                    "AndroidX Media3 (ExoPlayer)" to "Apache License 2.0", "Jetpack Compose & Material 3" to "Apache License 2.0",
                    "Kotlin & kotlinx.coroutines" to "Apache License 2.0", "Coil" to "Apache License 2.0", "AndroidX Palette" to "Apache License 2.0",
                    "TagLib (via kyant0/taglib)" to "LGPL 2.1 / MPL 1.1", "LRCLIB lyrics" to "Free lyrics database (lrclib.net)", "Material Symbols" to "Apache License 2.0", "Guava" to "Apache License 2.0",
                ).forEach { (n, l) -> SettingsRow(Icons.Filled.Description, n, l, chevron = false) }
            }
        }
        item { SectionLabel("Data") }
        item { SettingsCard { SettingsRow(Icons.Filled.Public, "MusicBrainz • Cover Art Archive", "Core data CC0 (public domain) • covers belong to their owners", chevron = false) } }
        item { SettingsCard { SettingsRow(Icons.Filled.Public, "Apple iTunes", "Song details and covers from its free public search • covers belong to their owners", chevron = false) } }
        item { SettingsCard { SettingsRow(Icons.Filled.Public, "Wikidata • Wikimedia Commons", "Artist descriptions CC0 • photos under their own free licences", chevron = false) } }
    }
}

/** 5.19 · Help. */
@Composable
fun HelpScreen(nav: AppNav) {
    val faq = listOf(
        "Why are some songs missing?" to "Cantus hides sounds under 30 seconds and songs in hidden or unticked folders. Change this in Settings → Ignore songs shorter than, Library → Hidden folders, and Settings → Music folders. New files may need ⟳ Rescan.",
        "What if a song's info is wrong?" to "Open the song's info (⋮ next to the song → Song info, or press and hold the title on the full player) and tap \"Wrong?\". Pick the right recording from MusicBrainz, or choose \"None of these\" to keep the info from the file.",
        "What are Gems?" to "A gem is your favourite part of a song. On Now Playing tap 💎, choose a start and end, and save. Play all your gems from Playlists → Gems.",
        "How do I back up my playlists?" to "More → Data & backup → Export backup saves a small file. Keep it somewhere safe; Import backup brings everything back.",
        "Why does Android ask before deleting?" to "Android protects your files: any app must ask you before deleting music. Cantus never deletes anything without that confirmation.",
        "What do the FLAC / MP3 colours mean?" to "Each format has its own colour, from best to lowest quality: WAV (teal), FLAC (gold), OPUS (green), M4A (blue), OGG (purple), MP3 (red).",
        "How are duplicate songs found?" to "Songs with the same cleaned name and artist and nearly the same length are \"the same song\". If size and format also match, it's an exact copy. Everything is checked on your phone.",
    )
    SubPage("Help", onBack = { nav.back() }) {
        item { SectionLabel("Common questions") }
        item {
            SettingsCard {
                faq.forEachIndexed { i, (q, a) ->
                    var open by remember { mutableStateOf(i == 0) }
                    if (i > 0) androidx.compose.material3.HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    Column(Modifier.fillMaxWidth().animateContentSize().clickable { open = !open }.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(q, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                            Icon(if (open) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore, null)
                        }
                        if (open) Text(a, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 8.dp))
                    }
                }
            }
        }
        item { Paragraph("Cantus is made for personal use and shared with friends as an app file (APK).") }
    }
}


/** Turns a horizontal slider upright (used by the equalizer bands). */
private fun Modifier.verticalSlider() = this
    .graphicsLayer { rotationZ = 270f; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f) }
    .layout { measurable, constraints ->
        val p = measurable.measure(androidx.compose.ui.unit.Constraints(minWidth = constraints.minHeight, maxWidth = constraints.maxHeight, minHeight = constraints.minWidth, maxHeight = constraints.maxWidth))
        layout(p.height, p.width) { p.place(-p.width, 0) }
    }
