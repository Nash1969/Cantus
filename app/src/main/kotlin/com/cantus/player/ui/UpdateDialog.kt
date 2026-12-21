package com.cantus.player.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cantus.player.data.AppUpdates
import com.cantus.player.data.formatSize

/**
 * 05.20 · Update available. Shown once when a check finds a newer Cantus (not again for a day after "Later", never
 * again for that version after "Skip"). Music keeps playing. "Update now" downloads with progress (Cancel keeps
 * what was downloaded), checks the file, then opens Android's own installer — Android asks you to confirm, and if
 * Cantus isn't allowed to install apps yet, Android's setting for that opens first.
 */
@Composable
fun UpdateDialog(vm: MainViewModel) {
    val up by vm.update.collectAsStateWithLifecycle()
    val r = up.release ?: return
    if (!up.prompt) return
    val context = LocalContext.current
    val busy = up.progress != null
    AlertDialog(
        onDismissRequest = { if (!busy) vm.updateLater() },
        icon = { AppIcon(48) },
        title = { Text("Update available") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row { Text("Installed", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(AppUpdates.installedName(context)) }
                Row { Text("Available", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(r.versionName + if (r.prerelease) " (preview)" else "", fontWeight = FontWeight.SemiBold) }
                if (r.publishedAt.length >= 10) Row { Text("Released", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(niceDay(r.publishedAt.take(10))) }
                if (r.sizeBytes > 0) Row { Text("Download", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant); Text(formatSize(r.sizeBytes)) }
                Text("What's new", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 6.dp))
                Text(r.notes.ifBlank { "No notes for this version." }.take(2000), style = MaterialTheme.typography.bodySmall, modifier = Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState()))
                up.progress?.let { p ->
                    LinearProgressIndicator(progress = { p }, Modifier.fillMaxWidth().padding(top = 8.dp), drawStopIndicator = {})
                    Text("Downloading… ${(p * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                }
                up.message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (up.ready != null && !AppUpdates.canInstall(context)) Text("Android needs your OK once to let Cantus open its installer: turn on \"Allow from this source\" for Cantus, then come back and tap Install.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Text("Your songs, playlists, favourites, gems, pictures and settings stay.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            val ready = up.ready
            when {
                busy -> TextButton(onClick = vm::cancelUpdateDownload) { Text("Cancel") }
                ready != null -> Button(onClick = {
                    if (AppUpdates.canInstall(context)) context.startActivity(AppUpdates.installIntent(context, ready))
                    else context.startActivity(AppUpdates.unknownSourcesSettings(context))
                }) { Text(if (AppUpdates.canInstall(context)) "Install" else "Allow installing") }
                else -> Button(onClick = vm::downloadUpdate) { Text(if (up.message != null) "Try again" else "Update now") }
            }
        },
        dismissButton = {
            if (!busy) Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = vm::updateSkip) { Text("Skip this version") }
                TextButton(onClick = vm::updateLater) { Text("Later") }
            }
        },
    )
}

private fun niceDay(isoDay: String): String = runCatching {
    java.text.SimpleDateFormat("d MMM yyyy", java.util.Locale.getDefault()).format(java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).parse(isoDay)!!)
}.getOrDefault(isoDay)
