package com.cantus.player.data

import kotlin.math.abs

/** Songs that are really the same song, with the best copy first. */
data class DuplicateGroup(
    val key: String,
    /** Best copy first. */
    val copies: List<Song>,
    /** Song ids that are byte-for-byte the same file as another copy (same size, format and length). */
    val exactIds: Set<Long>,
) {
    val best: Song get() = copies.first()
    val extras: List<Song> get() = copies.drop(1)
    val hasExact: Boolean get() = exactIds.isNotEmpty()
}

/**
 * Finds duplicate songs on the phone, all on the phone (no internet):
 *  - "Same song": same cleaned title and artist, and lengths within 2 seconds.
 *    (e.g. a FLAC and an MP3 of the same song.)
 *  - "Exact copy": also the same file size and format — the same file saved twice.
 */
object Duplicates {

    fun find(songs: List<Song>, playCounts: Map<Long, Int>): List<DuplicateGroup> {
        val byName = songs.groupBy { NameCleaner.key(it.title) + "|" + NameCleaner.key(it.artist.substringBefore(',')) }
        val groups = ArrayList<DuplicateGroup>()
        for ((key, list) in byName) {
            if (list.size < 2 || key.startsWith("|")) continue
            // Split by length, so a 3-minute edit and a 6-minute remix are not called duplicates.
            val clusters = ArrayList<MutableList<Song>>()
            for (s in list.sortedBy { it.durationMs }) {
                val c = clusters.lastOrNull()
                if (c != null && abs(c.last().durationMs - s.durationMs) <= 2_000) c += s else clusters += mutableListOf(s)
            }
            clusters.filter { it.size > 1 }.forEachIndexed { i, c ->
                val sorted = c.sortedWith(bestFirst(playCounts))
                val exact = HashSet<Long>()
                for (a in sorted.indices) for (b in a + 1 until sorted.size) {
                    val x = sorted[a]; val y = sorted[b]
                    if (x.sizeBytes == y.sizeBytes && x.format == y.format && abs(x.durationMs - y.durationMs) < 1_000) exact += y.id
                }
                groups += DuplicateGroup("$key#$i", sorted, exact)
            }
        }
        return groups.sortedByDescending { g -> g.extras.sumOf { it.sizeBytes } }
    }

    /** Lossless before lossy, then better format, then higher bitrate / bigger file, then more plays. */
    fun bestFirst(playCounts: Map<Long, Int>): Comparator<Song> =
        compareBy<Song>({ !it.format.lossless }, { it.format.tier })
            .thenByDescending { if (it.bitrate > 0) it.bitrate.toLong() else it.sizeBytes * 8_000 / it.durationMs.coerceAtLeast(1) }
            .thenByDescending { playCounts[it.id] ?: 0 }
            .thenBy { it.dateAddedSec }
}
