package com.cantus.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DragIndicator
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SpaceBar
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab as TabItem
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.SourceCheck
import com.cantus.player.data.SourceHealth
import com.cantus.player.data.SourceLog
import com.cantus.player.data.songCount
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Good = Color(0xFF2E7D32)
private val Bad = Color(0xFFC62828)

/** 5.20 / 5.21 · Source health: is each online source switched on and answering? Plus a small log. */
@Composable
fun SourceHealthScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val events by remember { SourceLog.load() }.collectAsStateWithLifecycle()
    val s = data.settings
    var page by rememberSaveable { mutableIntStateOf(0) }
    val results = remember { mutableStateMapOf<String, SourceCheck>() }
    var checking by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    // Which sources are switched on, and what each one has done for you so far.
    val on = mapOf(
        SourceHealth.MUSICBRAINZ to s.songInfoEnabled,
        SourceHealth.ITUNES to (s.songInfoEnabled && s.useItunes),
        SourceHealth.COVERS to (s.songInfoEnabled && s.coverArt),
        SourceHealth.WIKIDATA to (s.songInfoEnabled && s.useWikidata),
        SourceHealth.WIKIPEDIA to (s.songInfoEnabled && s.useWikidata),
        SourceHealth.LRCLIB to true, // lyrics are looked up automatically
        SourceHealth.AUDIODB to true, // artist photos and About text when Wikipedia has none
    )
    val used = mapOf(
        SourceHealth.MUSICBRAINZ to "Song info and albums • ${songCount(data.songInfo.values.count { it.source == "MusicBrainz" })}",
        SourceHealth.ITUNES to "Indian film songs • ${songCount(data.songInfo.values.count { it.source == "iTunes" })}",
        SourceHealth.COVERS to "Album covers • ${data.releases.values.count { it.source == "MusicBrainz" && it.hasCover }.let { n -> "$n album${if (n == 1) "" else "s"}" }}",
        SourceHealth.WIKIDATA to "Artist photos • ${data.artists.values.count { it.imageUrl != null }.let { n -> "$n artist${if (n == 1) "" else "s"}" }}",
        SourceHealth.WIKIPEDIA to "About artists and movies • ${data.movies.values.count { it.about != null } + data.artists.values.count { it.about != null }} pages",
        SourceHealth.LRCLIB to "Lyrics • ${songCount(data.lyrics.size)}",
        SourceHealth.AUDIODB to "Artist photos and About text (fallback)",
    )
    fun checkAll() {
        if (checking) return
        checking = true
        scope.launch {
            SourceHealth.ALL.filter { on[it] == true }.map { src -> async { src to SourceHealth.check(src) } }
                .forEach { d -> val (src, r) = d.await(); results[src] = r }
            checking = false
        }
    }
    LaunchedEffect(Unit) { checkAll() }

    SubPage("Source health", onBack = { nav.back() }) {
        item {
            TabRow(selectedTabIndex = page, containerColor = Color.Transparent) {
                listOf("Sources", "Song info", "Log").forEachIndexed { i, t -> TabItem(selected = page == i, onClick = { page = i }, text = { Text(t) }) }
            }
        }
        if (page == 0) {
            item {
                val active = on.count { it.value }
                val blocked = results.values.count { !it.ok }
                val okTimes = results.values.filter { it.ok }.map { it.ms }
                Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Row(Modifier.padding(vertical = 18.dp, horizontal = 24.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat("$active", "Sources on", Good)
                        Stat("$blocked", "Not working", if (blocked > 0) Bad else MaterialTheme.colorScheme.onSurfaceVariant)
                        Stat(if (okTimes.isEmpty()) "—" else "${okTimes.average().toInt()} ms", "Avg. response", MaterialTheme.colorScheme.primary)
                    }
                }
            }
            item { SectionLabel("Sources") }
            item {
                SettingsCard {
                    SourceHealth.ALL.forEach { src ->
                        val r = results[src]
                        val isOn = on[src] == true
                        val color = when { !isOn -> MaterialTheme.colorScheme.outline; r == null -> MaterialTheme.colorScheme.outline; r.ok -> Good; else -> Bad }
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).background(color, CircleShape))
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(src, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(if (!isOn) "Not available" else r?.note ?: used[src] ?: "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                when { !isOn -> "Off"; r == null -> if (checking) "…" else "—"; r.ok -> "${r.ms} ms"; else -> "Not working" },
                                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                                color = if (r != null && !r.ok && isOn) Bad else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
            item { SectionLabel("Not used") }
            item {
                SettingsCard {
                    SourceHealth.UNAVAILABLE.forEach { (name, why) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(12.dp).background(MaterialTheme.colorScheme.outlineVariant, CircleShape))
                            Spacer(Modifier.width(16.dp))
                            Column(Modifier.weight(1f)) {
                                Text(name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
            item {
                Button(onClick = { results.clear(); checkAll() }, enabled = !checking, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text(if (checking) "Checking…" else "Check all now")
                }
            }
            item {
                androidx.compose.material3.OutlinedButton(onClick = { exporting = true }, modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                    Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Export report (Excel or PDF)")
                }
            }
            item { Paragraph("Checks happen only when you open this page or tap the button: one tiny test request to each source. Nothing about you is sent.") }
        } else if (page == 1) {
            songInfoStatus(vm, nav)
        } else {
            if (events.isEmpty()) item { Paragraph("All fine. Nothing has gone wrong so far.") }
            else {
                item { SectionLabel("Latest") }
                item {
                    SettingsCard {
                        val fmt = SimpleDateFormat("d MMM, h:mm a", Locale.getDefault())
                        events.forEachIndexed { i, e ->
                            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                                Text(fmt.format(Date(e.at)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.width(96.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(e.source, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(e.text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
                item { Paragraph("Only the last 100 events are kept, on this phone.") }
                item { TextButton(onClick = { SourceLog.clear() }, modifier = Modifier.padding(horizontal = 8.dp)) { Text("Clear log") } }
            }
        }
    }
    if (exporting) ExportSheet(onDismiss = { exporting = false }) { parts, pdf -> exporting = false; vm.exportReport(parts, pdf, results.toMap()) }
}

/** 5.24 · Export song info report: Excel or PDF, and what to include. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun ExportSheet(onDismiss: () -> Unit, onExport: (com.cantus.player.data.ReportParts, Boolean) -> Unit) {
    var pdf by remember { mutableStateOf(false) }
    var parts by remember { mutableStateOf(com.cantus.player.data.ReportParts()) }
    androidx.compose.material3.ModalBottomSheet(onDismissRequest = onDismiss, sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding().verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 24.dp)) {
            Text("Export library report", style = MaterialTheme.typography.titleLarge)
            Text("Saved to your Downloads folder. Nothing is uploaded.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Format", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(selected = !pdf, onClick = { pdf = false }, shape = SegmentedButtonDefaults.itemShape(0, 2)) { Text("Excel (.xlsx)") }
                SegmentedButton(selected = pdf, onClick = { pdf = true }, shape = SegmentedButtonDefaults.itemShape(1, 2)) { Text("PDF") }
            }
            Text("Include", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 16.dp, bottom = 4.dp))
            listOf(
                Triple("Matched songs", "Each song and where its info came from", parts.matched) to { v: Boolean -> parts = parts.copy(matched = v) },
                Triple("Songs not found", "Songs no source could match", parts.notFound) to { v: Boolean -> parts = parts.copy(notFound = v) },
                Triple("Source status", "Which sources are on and how fast they answer", parts.sources) to { v: Boolean -> parts = parts.copy(sources = v) },
                Triple("Log", "The latest ${com.cantus.player.data.SourceLog.MAX} events", parts.log) to { v: Boolean -> parts = parts.copy(log = v) },
                Triple("Library, albums and artists", "Songs, albums, track lists, artists, duplicates, playlists, lyrics, settings, repairs", parts.library) to { v: Boolean -> parts = parts.copy(library = v) },
                Triple("Artwork", "Every saved picture and what is missing", parts.artwork) to { v: Boolean -> parts = parts.copy(artwork = v) },
                Triple("Listening statistics", "Plays and listening time per song, artist and album", parts.listening) to { v: Boolean -> parts = parts.copy(listening = v) },
                Triple("Play history", "Every play with its time (private)", parts.history) to { v: Boolean -> parts = parts.copy(history = v) },
                Triple("Full file paths", "Otherwise only file names (private)", parts.filePaths) to { v: Boolean -> parts = parts.copy(filePaths = v) },
            ).forEach { (info, set) ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.material3.Checkbox(checked = info.third, onCheckedChange = set)
                    Column(Modifier.padding(start = 8.dp)) {
                        Text(info.first, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(info.second, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Button(onClick = { onExport(parts, pdf) }, modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
                Icon(Icons.Filled.Download, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Export")
            }
        }
    }
}

@Composable
private fun Stat(big: String, small: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(big, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = color)
        Text(small, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The four tabs you can move or hide (More always stays, last). */
val movableTabs = listOf(Tab.HOME, Tab.PLAYLISTS, Tab.DISCOGRAPHY, Tab.LIBRARY)

/** 5.22 · Navigation: tab order, hidden tabs, tab names, hide-on-scroll and start tab. */
@Composable
fun NavigationScreen(vm: MainViewModel, nav: AppNav) {
    val data by vm.data.collectAsStateWithLifecycle()
    val s = data.settings
    val order = s.tabOrder.mapNotNull { n -> movableTabs.firstOrNull { it.name == n } }.let { it + (movableTabs - it.toSet()) }
    val visible = order.filter { it.name !in s.hiddenTabs }
    val hidden = order.filter { it.name in s.hiddenTabs }
    var pickStart by remember { mutableStateOf(false) }

    SubPage("Navigation", onBack = { nav.back() }) {
        item { SectionLabel("Bottom bar") }
        item {
            SettingsCard {
                Text("Tab names", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 16.dp, top = 12.dp))
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
                    listOf("Always", "Selected", "Never").forEachIndexed { i, label ->
                        SegmentedButton(selected = s.tabLabels == i, onClick = { vm.settings { it.copy(tabLabels = i) } }, shape = SegmentedButtonDefaults.itemShape(i, 3)) { Text(label) }
                    }
                }
                SwitchRow(Icons.Filled.SpaceBar, "Hide bar while scrolling", "Scroll down to hide it, up to bring it back", s.hideBarOnScroll) { on -> vm.settings { it.copy(hideBarOnScroll = on) } }
                SettingsRow(Icons.Filled.Home, "Open Cantus on", value = (movableTabs.firstOrNull { it.name == s.startTab } ?: Tab.HOME).label) { pickStart = true }
            }
        }
        item { SectionLabel("Tabs") }
        item {
            SettingsCard {
                TabOrderList(visible, onMove = { from, to ->
                    val v = visible.toMutableList(); v.add(to, v.removeAt(from))
                    vm.settings { it.copy(tabOrder = (v + hidden).map { t -> t.name }) }
                }, onHide = { t ->
                    if (visible.size > 1) vm.settings { st -> st.copy(hiddenTabs = st.hiddenTabs + t.name, startTab = if (st.startTab == t.name) (visible - t).first().name else st.startTab) }
                })
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Tab.MORE.icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text("More", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text("Always shown", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Filled.Lock, "Can't be hidden", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(end = 12.dp))
                }
            }
        }
        item { SectionLabel("Hidden tabs") }
        item {
            SettingsCard {
                if (hidden.isEmpty()) Text("None. Tap the eye on a tab to hide it — it moves into More.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(16.dp))
                hidden.forEach { t ->
                    SettingsRow(t.icon, t.label, "Find it at the top of More", chevron = false, trailing = {
                        IconButton(onClick = { vm.settings { it.copy(hiddenTabs = it.hiddenTabs - t.name) } }) { Icon(Icons.Filled.VisibilityOff, "Show ${t.label} again", tint = MaterialTheme.colorScheme.outline) }
                    })
                }
            }
        }
        item {
            TextButton(onClick = { vm.settings { it.copy(tabOrder = movableTabs.map { t -> t.name }, hiddenTabs = emptySet(), tabLabels = 0, hideBarOnScroll = false, startTab = "HOME") } }, modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)) { Text("Reset to default") }
        }
    }
    if (pickStart) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pickStart = false },
            title = { Text("Open Cantus on") },
            text = {
                Column {
                    visible.forEach { t ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            androidx.compose.material3.RadioButton(selected = s.startTab == t.name, onClick = { vm.settings { it.copy(startTab = t.name) }; pickStart = false })
                            Text(t.label)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { pickStart = false }) { Text("Close") } },
        )
    }
}

/** Tabs you can reorder: touch and hold the handle, then drag up or down. */
@Composable
private fun TabOrderList(tabs: List<Tab>, onMove: (Int, Int) -> Unit, onHide: (Tab) -> Unit) {
    val rowPx = with(LocalDensity.current) { 56.dp.toPx() }
    var dragging by remember { mutableIntStateOf(-1) }
    var offset by remember { mutableFloatStateOf(0f) }
    val currentTabs by androidx.compose.runtime.rememberUpdatedState(tabs)
    val move by androidx.compose.runtime.rememberUpdatedState(onMove)
    tabs.forEachIndexed { i, t -> androidx.compose.runtime.key(t) {
        Row(
            Modifier.fillMaxWidth().height(56.dp)
                .graphicsLayer { if (i == dragging) { translationY = offset; shadowElevation = 8f } }
                .background(if (i == dragging) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(t.icon, null, tint = MaterialTheme.colorScheme.primary); Spacer(Modifier.width(16.dp))
            Text(t.label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
            Icon(
                Icons.Filled.DragIndicator, "Drag to move ${t.label}", tint = MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(48.dp).padding(12.dp).pointerInput(Unit) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { dragging = currentTabs.indexOf(t); offset = 0f },
                        onDragEnd = { dragging = -1; offset = 0f },
                        onDragCancel = { dragging = -1; offset = 0f },
                    ) { change, amount ->
                        change.consume()
                        offset += amount.y
                        val cur = dragging
                        if (cur < 0) return@detectDragGesturesAfterLongPress
                        if (offset > rowPx / 2 && cur < currentTabs.lastIndex) { move(cur, cur + 1); dragging = cur + 1; offset -= rowPx }
                        else if (offset < -rowPx / 2 && cur > 0) { move(cur, cur - 1); dragging = cur - 1; offset += rowPx }
                    }
                },
            )
            IconButton(onClick = { onHide(t) }, enabled = tabs.size > 1) { Icon(Icons.Filled.Visibility, "Hide ${t.label}", tint = MaterialTheme.colorScheme.primary) }
        }
    }}
}


/**
 * Song info status (it used to be its own settings page; song info is now automatic). Counts that always add up,
 * the background job's state, retry buttons, songs that need you, and your corrections.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.songInfoStatus(vm: MainViewModel, nav: AppNav) {
    item {
        val data by vm.data.collectAsStateWithLifecycle()
        val lib by vm.library.collectAsStateWithLifecycle()
        val sync by vm.sync.collectAsStateWithLifecycle()
        val job by com.cantus.player.data.MetadataWork.state.collectAsStateWithLifecycle()
        val W = com.cantus.player.data.MetadataWork
        val ids = lib.songs.map { it.id }
        val matched = ids.count { it in data.songInfo }
        val manual = ids.count { data.songInfo[it]?.manual == true }
        val review = ids.count { it !in data.songInfo && data.pending[it] == W.NEEDS_REVIEW }
        val notFound = ids.count { it !in data.songInfo && it in data.notFound && data.pending[it] != W.NEEDS_REVIEW }
        val waiting = ids.count { it !in data.songInfo && it !in data.notFound && data.pending[it] != W.NEEDS_REVIEW }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text("$matched of ${songCount(ids.size)} matched", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(progress = { matched.toFloat() / ids.size.coerceAtLeast(1) }, Modifier.fillMaxWidth().padding(vertical = 6.dp), drawStopIndicator = {})
            Text(listOfNotNull("$manual picked by you".takeIf { manual > 0 }, "$review need your review".takeIf { review > 0 }, "$notFound not found", "$waiting waiting".takeIf { waiting > 0 }).joinToString(" • "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Background job: " + when { sync != null -> "running • ${sync!!.done} of ${sync!!.total}"; else -> job.lowercase().replace('_', ' ') } +
                (if (W.lastRun > 0) " • last run ${SimpleDateFormat("d MMM, h:mm a", Locale.getDefault()).format(Date(W.lastRun))} (${W.lastProcessed} songs, ${W.lastDurationMs / 1000} s)" else ""),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 4.dp))
            Text("Song info is looked up automatically when new songs arrive, then the job stops. Only cleaned titles, artists and lengths are sent (Apple iTunes India, then MusicBrainz).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline, modifier = Modifier.padding(top = 4.dp))
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                androidx.compose.material3.OutlinedButton(onClick = { vm.retryNotFound() }, enabled = sync == null && notFound + waiting > 0) { Text("Try not-found again") }
                androidx.compose.material3.OutlinedButton(onClick = { vm.startSongInfoSync(again = true) }, enabled = sync == null) { Text("Match all again") }
            }
        }
    }
    item { YourCorrections(vm) }
    item {
        val data by vm.data.collectAsStateWithLifecycle()
        val lib by vm.library.collectAsStateWithLifecycle()
        val W = com.cantus.player.data.MetadataWork
        val review = lib.songs.filter { it.id !in data.songInfo && data.pending[it.id] == W.NEEDS_REVIEW }
        val notFound = lib.songs.filter { it.id !in data.songInfo && it.id in data.notFound && data.pending[it.id] != W.NEEDS_REVIEW }
        Column {
            for ((label, list) in listOf("Needs your review" to review, "Not found" to notFound)) {
                if (list.isEmpty()) continue
                SectionLabel("$label • ${songCount(list.size)}")
                SettingsCard {
                    list.take(80).forEach { song ->
                        val why = data.matchLog[song.id]?.reason
                        SettingsRow(Icons.Filled.MusicNote, song.title, listOfNotNull(song.artist, why).joinToString(" • "), chevron = false, onClick = { nav.sheet = Sheet.FindMatch(song.id) },
                            trailing = { TextButton(onClick = { nav.sheet = Sheet.FindMatch(song.id) }) { Text("Find match") } })
                    }
                }
            }
        }
    }
}
