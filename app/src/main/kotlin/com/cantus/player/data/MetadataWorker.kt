package com.cantus.player.data

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.cantus.player.CantusApplication
import kotlinx.coroutines.flow.MutableStateFlow
import java.util.concurrent.TimeUnit

/** Progress of the song-info look-ups (the "Getting song info" bar). null = nothing running. */
data class SyncState(val done: Int, val total: Int, val startedAt: Long)

/**
 * Song info is looked up automatically (Dec 2026: no switch any more).
 *
 * How it runs: when Cantus finds songs that have no song info yet (first scan, or new songs), it starts ONE background
 * job ([MetadataWorker], Android WorkManager, unique name "song-info"). The job works through only those songs, one at
 * a time, then caches the track lists of the albums it matched, and finishes. Nothing stays running and nothing is
 * repeated: songs with info, songs not found (tried again after 30 days) and songs waiting for your review are skipped.
 * If a source is busy or the network drops, the songs left are retried later by WorkManager (at most 5 times, with
 * growing waits), never marked "not found" for that reason. "Wi-Fi only" = the job only runs on Wi-Fi.
 */
object MetadataWork {
    const val NAME = "song-info"
    /** Per-song states kept in AppData.pending while a song is not finished. */
    const val WAITING_FOR_NETWORK = "WAITING_FOR_NETWORK"
    const val WAITING_FOR_RETRY = "WAITING_FOR_RETRY"
    const val NEEDS_REVIEW = "NEEDS_REVIEW"
    const val FAILED = "FAILED"
    const val QUEUED = "QUEUED"

    /** Shown on Home while the job runs (in the same process as the screens). */
    val progress = MutableStateFlow<SyncState?>(null)
    /** IDLE, QUEUED, RUNNING, WAITING_FOR_NETWORK, WAITING_FOR_RETRY, COMPLETED (for the report and Source health). */
    val state = MutableStateFlow("IDLE")
    @Volatile var lastRun: Long = 0
    @Volatile var lastDurationMs: Long = 0
    @Volatile var lastProcessed: Int = 0

    /** Songs that still need looking up (the queue). Never songs with info, found-nothing, or waiting for your review. */
    fun todo(songs: List<Song>, d: AppData): List<Song> {
        val stale = System.currentTimeMillis() - 30L * 24 * 3600_000
        return songs.filter { s ->
            s.id !in d.songInfo && d.pending[s.id] != NEEDS_REVIEW &&
                (s.id !in d.notFound || (d.notFoundAt[s.id] ?: 0L) < stale)
        }
    }

    /** Starts the job if there is something to do; does nothing (no job) when every song is done. */
    fun enqueueIfNeeded(context: Context, songs: List<Song>) {
        if (todo(songs, CantusApplication.store.data.value).isEmpty()) return
        enqueue(context)
    }

    fun enqueue(context: Context, replace: Boolean = false) {
        val wifiOnly = CantusApplication.store.data.value.settings.wifiOnly
        val request = OneTimeWorkRequestBuilder<MetadataWorker>()
            .setConstraints(Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 2, TimeUnit.MINUTES)
            .build()
        if (state.value == "IDLE" || state.value == "COMPLETED") state.value = QUEUED
        WorkManager.getInstance(context).enqueueUniqueWork(NAME, if (replace) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP, request)
    }

    fun cancel(context: Context) { WorkManager.getInstance(context).cancelUniqueWork(NAME); progress.value = null; state.value = "IDLE" }
}

class MetadataWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    private val store get() = CantusApplication.store

    override suspend fun doWork(): Result {
        val started = System.currentTimeMillis()
        MetadataWork.state.value = "RUNNING"
        val all = LibraryCache.load(applicationContext) ?: run { MetadataWork.state.value = "IDLE"; return Result.success() }
        val s0 = store.data.value
        val minMs = if (s0.settings.hideShortClips) s0.settings.minDurationSec * 1000L else 0L
        val songs = all.filter { it.folder !in s0.excludedFolders && it.durationMs >= minMs }
        var processed = 0
        var waiting = 0
        try {
            // Songs can arrive while the job runs (a rescan): keep going until the queue is really empty.
            var round = 0
            while (round++ < 3) {
                val todo = MetadataWork.todo(songs, store.data.value)
                if (todo.isEmpty()) break
                store.update { d -> d.copy(pending = d.pending + todo.filter { d.pending[it.id] == null }.associate { it.id to MetadataWork.QUEUED }) }
                MetadataWork.progress.value = SyncState(0, todo.size, started)
                // A long queue (first scan): show "Getting song info" so Android lets it finish instead of stopping it
                // every 10 minutes. A few new songs are done quietly.
                if (todo.size > 25) foreground(0, todo.size)
                waiting = 0
                for ((n, song) in todo.withIndex()) {
                    if (isStopped) return Result.retry()
                    if (!Net.allowed()) {
                        val left = todo.drop(n).map { it.id }
                        store.update { d -> d.copy(pending = d.pending + left.associateWith { MetadataWork.WAITING_FOR_NETWORK }) }
                        MetadataWork.state.value = MetadataWork.WAITING_FOR_NETWORK
                        return Result.retry()
                    }
                    val r = SongInfoEngine.bestMatch(song)
                    when (r.outcome) {
                        SongInfoEngine.Outcome.MATCHED -> {
                            if (!SongInfoEngine.applyMatch(song.id, r.best!!, manual = false)) { waiting++; store.update { d -> d.copy(pending = d.pending + (song.id to MetadataWork.WAITING_FOR_RETRY)) } }
                        }
                        SongInfoEngine.Outcome.NOT_FOUND -> store.update { d -> d.copy(notFound = d.notFound + song.id, notFoundAt = d.notFoundAt + (song.id to System.currentTimeMillis()), pending = d.pending - song.id) }
                        SongInfoEngine.Outcome.NEEDS_REVIEW -> store.update { d -> d.copy(pending = d.pending + (song.id to MetadataWork.NEEDS_REVIEW)) }
                        SongInfoEngine.Outcome.WAITING_FOR_RETRY -> { waiting++; store.update { d -> d.copy(pending = d.pending + (song.id to MetadataWork.WAITING_FOR_RETRY)) } }
                    }
                    store.update { d -> d.copy(matchLog = d.matchLog + (song.id to r.attempt.copy(matched = r.outcome == SongInfoEngine.Outcome.MATCHED))) }
                    processed++
                    MetadataWork.progress.value = SyncState(n + 1, todo.size, started)
                    if (todo.size > 25 && (n + 1) % 10 == 0) foreground(n + 1, todo.size)
                }
                if (waiting > 0) break // the rest waits for a retry, not another round now
            }
            // Albums: cache the track lists of the releases songs were matched to, so album pages open with them at once.
            MetadataWork.progress.value = null
            cacheReleases(limit = 40)
            if (waiting > 0) {
                MetadataWork.state.value = MetadataWork.WAITING_FOR_RETRY
                if (runAttemptCount >= 4) {
                    // Bounded: after 5 tries the songs are marked FAILED; they are tried again the next time Cantus finds new songs or you retry.
                    store.update { d -> d.copy(pending = d.pending.mapValues { (_, v) -> if (v == MetadataWork.WAITING_FOR_RETRY) MetadataWork.FAILED else v }) }
                    MetadataWork.state.value = "COMPLETED"
                    return Result.success()
                }
                return Result.retry()
            }
            MetadataWork.state.value = "COMPLETED"
            return Result.success()
        } finally {
            MetadataWork.progress.value = null
            MetadataWork.lastRun = started; MetadataWork.lastDurationMs = System.currentTimeMillis() - started; MetadataWork.lastProcessed = processed
            store.flush()
        }
    }

    /** Runs as a foreground job with a progress notification (silently skipped if Android doesn't allow it right now). */
    private suspend fun foreground(done: Int, total: Int) {
        runCatching {
            val nm = applicationContext.getSystemService(android.app.NotificationManager::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null)
                nm.createNotificationChannel(android.app.NotificationChannel(CHANNEL, "Song info", android.app.NotificationManager.IMPORTANCE_LOW).apply { description = "While Cantus looks up song info for new songs" })
            val n = androidx.core.app.NotificationCompat.Builder(applicationContext, CHANNEL)
                .setSmallIcon(android.R.drawable.stat_sys_download).setContentTitle("Getting song info")
                .setContentText("$done of $total songs • stops by itself when done").setProgress(total, done, false)
                .setOngoing(true).setSilent(true).build()
            val info = if (android.os.Build.VERSION.SDK_INT >= 29) androidx.work.ForegroundInfo(NOTE_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC) else androidx.work.ForegroundInfo(NOTE_ID, n)
            setForeground(info)
        }
    }

    private companion object { const val CHANNEL = "song_info"; const val NOTE_ID = 4711 }

    /** Downloads (once) the track lists of releases that matched songs point to. Compilations are unlinked, as before. */
    private suspend fun cacheReleases(limit: Int) {
        val d = store.data.value
        val ids = d.songInfo.values.mapNotNull { it.releaseId }.filter { it !in d.releases }.distinct().take(limit)
        for (id in ids) {
            if (isStopped || !Net.allowed()) return
            if (!id.startsWith("it:") && MusicBrainz.resting()) continue
            val r = (if (id.startsWith("it:")) ITunes.release(id) else MusicBrainz.release(id)) ?: continue
            SongInfoEngine.saveRelease(id, r)
        }
    }
}
