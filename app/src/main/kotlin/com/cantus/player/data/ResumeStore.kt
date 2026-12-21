package com.cantus.player.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The last song you played, where you were in it and what was playing around it (for Home's Last Played card).
 * [queue] is capped so the saved record stays small.
 */
data class ResumePoint(
    val songId: Long,
    val positionMs: Long,
    val durationMs: Long,
    val from: String,
    val queue: List<Long>,
    val index: Int,
    val at: Long,
    /** Shuffle was on: [queue] is saved in the order the songs were going to play, and shuffle comes back on. */
    val shuffled: Boolean = false,
) {
    /** Played almost to the end: resume from the start instead. */
    val finished get() = durationMs > 0 && positionMs >= durationMs - 3_000
}

/**
 * Kept in its own small file (SharedPreferences "resume"), not in cantus.json: the position is saved every few
 * seconds while music plays, and rewriting the big cantus.json that often would waste time and battery.
 */
class ResumeStore private constructor(context: Context) {
    private val prefs = context.getSharedPreferences("resume", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<ResumePoint?> = _state.asStateFlow()

    private fun read(): ResumePoint? {
        val id = prefs.getLong("song", -1L).takeIf { it >= 0 } ?: return null
        val queue = prefs.getString("queue", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }
        return ResumePoint(id, prefs.getLong("pos", 0), prefs.getLong("dur", 0), prefs.getString("from", "").orEmpty(), queue, prefs.getInt("index", 0), prefs.getLong("at", 0), prefs.getBoolean("shuffled", false))
    }

    fun save(p: ResumePoint) {
        val old = _state.value
        // Same song, a second apart: nothing worth writing.
        if (old != null && old.songId == p.songId && old.queue == p.queue && old.from == p.from && old.shuffled == p.shuffled && kotlin.math.abs(old.positionMs - p.positionMs) < 1_000) return
        _state.value = p
        prefs.edit().putLong("song", p.songId).putLong("pos", p.positionMs).putLong("dur", p.durationMs).putString("from", p.from)
            .putString("queue", p.queue.take(MAX_QUEUE).joinToString(",")).putInt("index", p.index.coerceAtMost(MAX_QUEUE - 1)).putLong("at", p.at).putBoolean("shuffled", p.shuffled).apply()
    }

    /** "Hide" on the card (or the song was deleted). */
    fun clear() { _state.value = null; prefs.edit().clear().apply() }

    companion object {
        // Enough for a whole library of this size (a few kilobytes), so a restored shuffle keeps every song.
        const val MAX_QUEUE = 3000
        @Volatile private var instance: ResumeStore? = null
        fun get(context: Context): ResumeStore = instance ?: synchronized(this) { instance ?: ResumeStore(context.applicationContext).also { instance = it } }

        /** The part of a long queue around the current song that fits in [MAX_QUEUE], and the song's place in it. */
        fun window(ids: List<Long>, index: Int): Pair<List<Long>, Int> {
            if (ids.size <= MAX_QUEUE) return ids to index
            val start = (index - MAX_QUEUE / 2).coerceIn(0, ids.size - MAX_QUEUE)
            return ids.subList(start, start + MAX_QUEUE) to index - start
        }
    }
}
