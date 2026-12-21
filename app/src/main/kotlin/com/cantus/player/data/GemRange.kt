package com.cantus.player.data

/**
 * The rules for a gem's start and end (pure, so they are unit tested).
 *
 * Start and end are two separate values. "Start now" changes only the start; if the end would then be before the
 * start, the end moves forward (to start + 30 s, or the song's end). "End now" changes only the end; if that puts it
 * before the start, nothing is moved and [problem] says what is wrong, so Save stays off until you fix it.
 */
object GemRange {
    /** A gem is at least 2 seconds long (the same minimum the slider always used). */
    const val MIN_MS = 2_000L
    /** Where the end goes when it has to move forward. */
    const val DEFAULT_MS = 30_000L

    fun startAt(now: Long, end: Long, durationMs: Long): Pair<Long, Long> {
        val dur = durationMs.coerceAtLeast(MIN_MS)
        val start = now.coerceIn(0, dur - MIN_MS)
        val newEnd = if (end < start + MIN_MS) (start + DEFAULT_MS).coerceAtMost(dur) else end
        return start to newEnd
    }

    fun endAt(now: Long, start: Long, durationMs: Long): Pair<Long, Long> = start to now.coerceIn(0, durationMs.coerceAtLeast(0))

    /** Null when the gem can be saved; otherwise a short reason to show. */
    fun problem(start: Long, end: Long, durationMs: Long): String? = when {
        start < 0 -> "The start can't be before the song begins"
        durationMs > 0 && end > durationMs -> "The end can't be after the song ends"
        end <= start -> "The end must be after the start"
        end - start < MIN_MS -> "A gem must be at least ${MIN_MS / 1000} seconds long"
        else -> null
    }
}
