package com.cantus.player.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.FilterChip
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.background
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.Candidate
import com.cantus.player.data.formatDuration
import com.cantus.player.data.formatSize
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale

private fun niceDate(d: String?): String? = d?.let {
    runCatching {
        when (it.length) {
            10 -> SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(it)!!)
            7 -> SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(SimpleDateFormat("yyyy-MM", Locale.US).parse(it)!!)
            else -> it
        }
    }.getOrDefault(it)
}

/** 6.8 · Song details: info from MusicBrainz (if on) and from the file itself. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SongDetailsScreen(vm: MainViewModel, nav: AppNav, id: Long) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val song = lib.byId[id] ?: run { ClosesWhenMissing(nav, lib.ready); return }
    val tags = rememberTags(song)
    val info = data.songInfo[id]
    LaunchedEffect(info?.releaseId) { info?.releaseId?.let { vm.loadRelease(it) } }
    val context = LocalContext.current
    fun copy(v: String) { (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Cantus", v)) }

    androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 16.dp)) {
        item {
            // Big cover across the top that fades into the page, with a round back button on it.
            Box(Modifier.fillMaxWidth().height(300.dp)) {
                SongArt(song, 600.dp, Modifier.fillMaxSize(), corner = 0.dp)
                Box(Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Brush.verticalGradient(
                    0.45f to androidx.compose.ui.graphics.Color.Transparent, 1f to MaterialTheme.colorScheme.background)))
                androidx.compose.material3.FilledTonalIconButton(onClick = { nav.back() }, modifier = Modifier.statusBarsPadding().padding(12.dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
            }
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).offset(y = (-36).dp)) {
                Text(song.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(song.artist, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                song.album?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                    Pill("${song.format.label}${tags?.bitrateKbps?.takeIf { it > 0 }?.let { " • %,d kbps".format(it) } ?: ""}", MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)
                    Pill(formatDuration(song.durationMs), MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)
                    (info?.releaseDate?.take(4) ?: song.validYear.takeIf { it > 0 }?.toString())?.let { Pill(it, MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface) }
                }
            }
        }
        // Where the info comes from.
        item {
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                Row(Modifier.padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Public, null, tint = MaterialTheme.colorScheme.primary)
                    Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                        when {
                            info != null -> { Text("Info from ${info.source}", fontWeight = FontWeight.Medium); Text("${if (info.manual) "Picked by you" else "${info.score}% match"} • checked ${niceDate(SimpleDateFormat("yyyy-MM-dd", Locale.US).format(info.checkedAt))}", style = MaterialTheme.typography.bodySmall) }
                            else -> { Text(if (data.pending[id] == com.cantus.player.data.MetadataWork.NEEDS_REVIEW) "Needs your review" else if (id in data.notFound) "Not found yet" else "Not checked yet", fontWeight = FontWeight.Medium); Text("Showing the info from the file", style = MaterialTheme.typography.bodySmall) }
                        }
                    }
                    TextButton(onClick = { nav.sheet = Sheet.FindMatch(id) }) { Text(if (info != null) "Wrong?" else "Find") }
                }
            }
        }
        item {
            val rows = listOfNotNull(
                "Track name" to (info?.title ?: tags?.first("TITLE") ?: song.title),
                "Artists" to (info?.artists?.joinToString(", ") ?: tags?.all("ARTIST") ?: song.artist),
                (info?.releaseTitle ?: tags?.first("ALBUM") ?: song.album)?.let { "Movie / album" to it },
                (info?.trackNumber?.let { n -> info.trackCount?.let { "$n of $it" } ?: "$n" } ?: tags?.first("TRACKNUMBER"))?.let { "Track number" to it },
                (niceDate(info?.releaseDate) ?: tags?.first("DATE"))?.let { "Release date" to it },
                (info?.language ?: tags?.first("LANGUAGE"))?.let { "Language" to it },
                (info?.composers?.joinToString(", ")?.ifBlank { null } ?: tags?.all("COMPOSER"))?.let { "Composer" to it },
                (info?.lyricists?.joinToString(", ")?.ifBlank { null } ?: tags?.all("LYRICIST"))?.let { "Lyricist" to it },
                (info?.label ?: info?.releaseId?.let { data.releases[it]?.label } ?: tags?.first("LABEL") ?: tags?.first("PUBLISHER"))?.let { "Label" to it },
                tags?.first("GENRE")?.let { "Genre" to it },
                (info?.isrc ?: tags?.first("ISRC"))?.let { "ISRC" to it },
                "Embedded lyrics" to when { tags == null -> "…"; tags.lyrics == null -> "No — none in the file"; com.cantus.player.data.Lyrics.parseSynced(tags.lyrics!!) != null -> "Yes — synced"; else -> "Yes" },
            )
            DetailCard("Metadata", rows) { copy(it) }
        }
        item {
            val quality = listOfNotNull(song.format.label, tags?.bitsPerSample?.takeIf { it > 0 }?.let { "$it-bit" }, tags?.sampleRate?.takeIf { it > 0 }?.let { "${it / 1000.0} kHz".replace(".0 ", " ") }).joinToString(" • ")
            DetailCard("File info", listOfNotNull(
                "Audio quality" to quality,
                "Size" to formatSize(song.sizeBytes),
                tags?.bitrateKbps?.takeIf { it > 0 }?.let { "Bitrate" to "%,d kbps".format(it) },
                tags?.channels?.takeIf { it > 0 }?.let { "Channels" to if (it == 1) "Mono" else if (it == 2) "Stereo" else "$it channels" },
                "File" to song.path,
            )) { copy(it) }
        }
        tags?.lyrics?.let { l -> item { DetailCard("Lyrics", listOf("" to l.take(2000))) { copy(l) } } }
    }
}

@Composable
private fun DetailCard(title: String, rows: List<Pair<String, String>>, onCopy: (String) -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainer, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            rows.forEach { (k, v) ->
                Row(Modifier.fillMaxWidth().clickable { onCopy(v) }.padding(horizontal = 16.dp, vertical = 6.dp)) {
                    if (k.isNotEmpty()) Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(120.dp))
                    Text(v, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    if (k == "ISRC" || k == "File") Icon(Icons.Filled.ContentCopy, "Copy", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** 6.9 · Find the right match: pick the MusicBrainz recording that is really this song. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FindMatchSheet(vm: MainViewModel, id: Long, close: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val data by vm.data.collectAsStateWithLifecycle()
    val song = lib.byId[id] ?: return close()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("${song.title}  ${song.artist.takeIf { it != "Unknown artist" } ?: ""}".trim()) }
    var loading by remember { mutableStateOf(true) }
    var failed by remember { mutableStateOf(false) }
    val current = data.songInfo[id]
    // The selection is one exact result (recording AND release), so the same song on another album can't be picked by mistake.
    var picked by remember { mutableStateOf<String?>(current?.let { it.recordingId + "|" + it.releaseId }) }
    var none by remember { mutableStateOf(false) }
    // "All" or one source. Switching only changes what is shown: every source is searched once per search.
    var only by remember { mutableStateOf<String?>(null) }
    var lastQuery by remember { mutableStateOf<String?>(null) }
    // This search session: (query, source) → results. Same words again = the same list, in the same order.
    val session = remember { mutableStateMapOf<String, List<Candidate>>() }
    var job by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var requestNo by remember { mutableIntStateOf(0) }
    fun keyOf(c: Candidate) = c.recordingId + "|" + c.releaseId
    fun stable(l: List<Candidate>) = l.sortedWith(compareByDescending<Candidate> { it.match }.thenBy { it.source }.thenBy { it.recordingId }.thenBy { it.releaseId ?: "" }).distinctBy { keyOf(it) }
    fun cacheKey(q: String?, src: String?) = (q ?: "") + "\u0001" + (src ?: "All")
    val results: List<Candidate>? = session[cacheKey(lastQuery, only)]
    fun search(q: String?, refresh: Boolean = false) {
        lastQuery = q
        val k = cacheKey(q, only)
        if (!refresh && session.containsKey(k)) { loading = false; failed = false; return }
        job?.cancel() // an older search can never replace newer results
        val my = ++requestNo
        loading = true; failed = false
        val src = only
        job = scope.launch {
            val r = vm.candidates(song, q, src)
            if (my != requestNo) return@launch
            if (r != null) session[k] = stable(r)
            failed = r == null; loading = false
            if (picked == null || (r != null && r.none { keyOf(it) == picked } && picked != current?.let { it.recordingId + "|" + it.releaseId })) picked = session[k]?.firstOrNull()?.let { keyOf(it) }
        }
    }
    LaunchedEffect(id) { search(null) }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.navigationBarsPadding()) {
            Column(Modifier.padding(horizontal = 24.dp)) {
                Text("Find the right match", style = MaterialTheme.typography.titleLarge)
                Text("Pick the recording that is really this song", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(query, { query = it }, singleLine = true, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    leadingIcon = { Icon(Icons.Filled.Search, null) }, trailingIcon = { TextButton(onClick = { search(query) }) { Text("Search") } })
            }
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(start = 24.dp, end = 16.dp, bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(null to "All", "MusicBrainz" to "MusicBrainz", "iTunes" to "iTunes").forEach { (src, label) ->
                    FilterChip(selected = only == src, onClick = { only = src; search(lastQuery) }, label = { Text(label) })
                }
                androidx.compose.material3.AssistChip(onClick = { search(lastQuery, refresh = true) }, label = { Text("Refresh") }, enabled = !loading,
                    leadingIcon = { Icon(Icons.Filled.Refresh, null, Modifier.size(18.dp)) })
            }
            Box(Modifier.fillMaxWidth().height(320.dp)) {
                when {
                    loading -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    failed -> Text(if (!com.cantus.player.data.Net.allowed()) "Wi-Fi only is on. Connect to Wi-Fi to search for song info." else "Can't reach the song info sites. Check your internet and try again.", Modifier.align(Alignment.Center).padding(24.dp))
                    else -> androidx.compose.foundation.lazy.LazyColumn(state = androidx.compose.foundation.lazy.rememberLazyListState()) {
                        results.orEmpty().forEach { c ->
                            item(key = keyOf(c)) {
                                val sel = !none && picked == keyOf(c)
                                Row(Modifier.fillMaxWidth().clickable { picked = keyOf(c); none = false }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RadioButton(sel, { picked = keyOf(c); none = false })
                                    Column(Modifier.weight(1f)) {
                                        Text(c.title, style = MaterialTheme.typography.bodyLarge, fontWeight = if (sel) FontWeight.Medium else FontWeight.Normal)
                                        Text(listOfNotNull(c.artists.ifBlank { null }, c.releaseTitle?.let { t -> t + (c.year?.let { " ($it)" } ?: "") }).joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("${if (c.lengthMs > 0) formatDuration(c.lengthMs) + " • " else ""}${c.match}% match • ${c.source}", style = MaterialTheme.typography.bodySmall, color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline)
                                    }
                                }
                            }
                        }
                        item {
                            HorizontalDivider()
                            Row(Modifier.fillMaxWidth().clickable { none = true }.padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(none, { none = true })
                                Column { Text("None of these"); Text("Keep the info from the file", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                        }
                    }
                }
            }
            // What will change, before anything is saved.
            val chosen = if (none) null else results?.firstOrNull { keyOf(it) == picked }
            if (chosen != null) Text(
                listOfNotNull(
                    "Title → ${chosen.title}".takeIf { chosen.title != (current?.title ?: song.title) },
                    "Movie / album → ${chosen.releaseTitle}".takeIf { chosen.releaseTitle != null && chosen.releaseTitle != current?.releaseTitle },
                    "Artists → ${chosen.artists}".takeIf { chosen.artists.isNotBlank() },
                ).joinToString("\n").ifBlank { "Same as now" } + "\nYour artwork, backgrounds and plays stay as they are. Automatic look-ups never replace your pick.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            )
            var saving by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf<String?>(null) }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 24.dp)) }
            Button(
                onClick = {
                    saving = true; error = null
                    vm.pickMatch(song, chosen, onDone = close, onFail = { e -> saving = false; error = e })
                },
                enabled = !saving && (none || chosen != null),
                modifier = Modifier.fillMaxWidth().padding(24.dp),
            ) { Text(if (saving) "Saving…" else "Use this match") }
        }
    }
}
