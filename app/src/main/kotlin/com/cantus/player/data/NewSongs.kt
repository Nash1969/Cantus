package com.cantus.player.data

/**
 * Which songs are new (pure, so it is unit tested).
 *
 * Why the badge never showed: Cantus only counted "+N new" in memory against the list it had at start-up, so it was
 * lost on restart and no song was ever marked. Now the ids Cantus has seen are saved ([AppData.knownIds]) with the
 * new ones and when they were found ([AppData.newSongs]).
 *
 *  - First scan ever (no saved list): every song is recorded, none is new.
 *  - Later scans: an id not seen before is new, unless it is a file that only moved or was renamed (same size and
 *    length as a song that just disappeared): that is the same song, not a new one.
 *  - A song stops being new when played, when you mark it as seen, or after [TTL_MS] (7 days). The time it was
 *    found never changes, so song info arriving later can't make it "new" again.
 */
object NewSongs {
    const val TTL_MS = 7L * 24 * 3600 * 1000

    data class Result(
        val knownIds: Set<Long>,
        val newSongs: Map<Long, Long>,
        /** Old id → new id for files that moved or were renamed (their playlists, favourites… move along). */
        val moved: Map<Long, Long>,
        val added: List<Long>,
    )

    fun update(known: Set<Long>?, newSongs: Map<Long, Long>, before: List<Song>?, scanned: List<Song>, now: Long): Result {
        val ids = scanned.mapTo(LinkedHashSet()) { it.id }
        if (known == null) return Result(ids, emptyMap(), emptyMap(), emptyList())
        val appeared = scanned.filter { it.id !in known }
        // Files that are gone now, to recognise the same file under a new id (moved, renamed, copied back).
        val vanished = before.orEmpty().filter { it.id !in ids }
        val moved = HashMap<Long, Long>()
        val pool = vanished.toMutableList()
        for (s in appeared) {
            val twin = pool.firstOrNull { it.sizeBytes == s.sizeBytes && kotlin.math.abs(it.durationMs - s.durationMs) < 1_000 }
            if (twin != null) { moved[twin.id] = s.id; pool.remove(twin) }
        }
        val added = appeared.map { it.id }.filter { it !in moved.values }
        val kept = newSongs.filterKeys { it in ids }.filterValues { now - it < TTL_MS } +
            moved.mapNotNull { (old, new) -> newSongs[old]?.let { new to it } }
        return Result(ids, kept + added.associateWith { now }, moved, added)
    }

    /** New songs still shown with the badge at [now]. */
    fun current(newSongs: Map<Long, Long>, now: Long): Set<Long> = newSongs.filterValues { now - it < TTL_MS }.keys
}
