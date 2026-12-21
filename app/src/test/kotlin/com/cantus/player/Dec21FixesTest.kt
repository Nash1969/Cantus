package com.cantus.player

import com.cantus.player.data.AppData
import com.cantus.player.data.AppUpdates
import com.cantus.player.data.AudioFormat
import com.cantus.player.data.GemRange
import com.cantus.player.data.NewSongs
import com.cantus.player.data.PlayerVisual
import com.cantus.player.data.Settings
import com.cantus.player.data.Song
import com.cantus.player.data.SongEdit
import com.cantus.player.playback.ShuffleOrders
import com.cantus.player.ui.Selection
import com.cantus.player.ui.playerVisualFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Android's Uri can't be made in plain unit tests; nothing here reads it, so it is left empty. */
internal fun testSong(id: Long, title: String = "Song $id", size: Long = id * 1000, durationMs: Long = 200_000): Song {
    val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
    val s = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Song::class.java) as Song
    fun set(name: String, v: Any?) = Song::class.java.getDeclaredField(name).apply { isAccessible = true }.set(s, v)
    set("id", id); set("title", title); set("artist", "Artist"); set("album", "Album"); set("sizeBytes", size); set("durationMs", durationMs)
    set("format", AudioFormat.MP3); set("path", "/m/$title.mp3"); set("folder", "/m")
    return s
}

/** Part F · Shuffle: a fresh order each time, every song once, the playing song first. */
class ShuffleTest {
    @Test fun everySizeKeepsEverySongOnce() {
        for (n in listOf(1, 2, 5, 50, 300, 700)) repeat(20) {
            val first = Random.nextInt(n)
            val o = ShuffleOrders.fresh(n, first)
            assertTrue("permutation for $n", ShuffleOrders.isPermutation(o))
            assertEquals("starts with the playing song", first, o[0])
        }
    }

    @Test fun repeatedShuffleGivesNewOrders() {
        val seen = HashSet<List<Int>>()
        var prev: IntArray? = null
        repeat(30) { val o = ShuffleOrders.fresh(50, 0, previous = prev); assertFalse(prev?.contentEquals(o) == true); prev = o; seen += o.toList() }
        assertEquals("30 explicit shuffles of 50 songs are all different", 30, seen.size)
    }

    @Test fun neverTheSameOrderTwiceWhenAnotherExists() {
        // Three songs starting at song 0: only two orders exist; pressing Shuffle again must give the other one.
        var prev = ShuffleOrders.fresh(3, 0)
        repeat(20) { val o = ShuffleOrders.fresh(3, 0, previous = prev); assertFalse(o.contentEquals(prev)); prev = o }
    }

    @Test fun repeatedRandomDrawStillChangesOrder() {
        val stuck = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
        }
        val previous = ShuffleOrders.fresh(3, 0, random = stuck)
        val next = ShuffleOrders.fresh(3, 0, previous = previous, random = stuck)
        assertFalse(previous.contentEquals(next))
        assertEquals(0, next[0])
        assertTrue(ShuffleOrders.isPermutation(next))
    }

    @Test fun twoSongsStillWork() {
        assertEquals(listOf(1, 0), ShuffleOrders.fresh(2, 1).toList())
        assertEquals(listOf(0), ShuffleOrders.fresh(1, 0).toList())
    }

    @Test fun isUnbiasedEnough() {
        // Fisher–Yates: each song lands in each place about equally often.
        val counts = Array(5) { IntArray(5) }
        val r = Random(42)
        repeat(20_000) { val l = MutableList(5) { it }; ShuffleOrders.fisherYates(l, r); l.forEachIndexed { pos, v -> counts[v][pos]++ } }
        counts.forEach { row -> row.forEach { assertTrue("about 4000, was $it", it in 3600..4400) } }
    }

    @Test fun recentlyAddedPartComesFirst() {
        // Songs 0–9 = Recently Added, 10–29 = "continue with All songs": shuffled separately, the first part first.
        repeat(20) {
            val o = ShuffleOrders.fresh(30, 3, split = 10)
            assertTrue(ShuffleOrders.isPermutation(o))
            assertTrue(o.take(10).all { it < 10 }); assertTrue(o.drop(10).all { it >= 10 })
        }
    }

    @Test fun playNextWhileShuffledReallyPlaysNext() {
        // Order 2,0,4,1,3 (playing 2); two songs were added at list positions 3 and 4 (old 3,4 moved to 5,6), and the
        // player put them at random places: 2,3,0,6,4,1,5. "Play next" puts them right after the playing song.
        val placed = ShuffleOrders.placeAdded(intArrayOf(2, 3, 0, 6, 4, 1, 5), from = 3, added = 2, current = 2, next = true)
        assertEquals(listOf(2, 3, 4, 0, 6, 1, 5), placed.toList())
        val queued = ShuffleOrders.placeAdded(intArrayOf(2, 3, 0, 6, 4, 1, 5), from = 3, added = 2, current = 2, next = false)
        assertEquals(listOf(2, 0, 6, 1, 5, 3, 4), queued.toList())
    }
}

/** Part I · Gems: start and end are separate values. */
class GemRangeTest {
    @Test fun startNowAndEndNowKeepSeparateTimes() {
        // Song 4:39; the sheet opened at 0:10 (end proposed 0:40). Start now at 0:45, End now at 1:20.
        val dur = 279_000L
        var (start, end) = 10_000L to 40_000L
        GemRange.startAt(45_000, end, dur).let { start = it.first; end = it.second }
        assertEquals(45_000, start)   // not clamped back to 0:38 as before
        GemRange.endAt(80_000, start, dur).let { start = it.first; end = it.second }
        assertEquals(45_000, start); assertEquals(80_000, end)
        assertEquals(35_000, end - start)
        assertNull(GemRange.problem(start, end, dur))
    }

    @Test fun endBeforeStartIsRefused() {
        val (s, e) = GemRange.endAt(30_000, 45_000, 279_000)
        assertEquals(45_000, s)
        assertTrue(GemRange.problem(s, e, 279_000) != null)
        assertTrue(GemRange.problem(10_000, 11_000, 279_000) != null) // shorter than 2 s
        assertTrue(GemRange.problem(10_000, 300_000, 279_000) != null) // past the end
    }

    @Test fun startAfterEndMovesEndForward() {
        val (s, e) = GemRange.startAt(100_000, 60_000, 279_000)
        assertEquals(100_000, s); assertEquals(130_000, e)
        val (s2, e2) = GemRange.startAt(270_000, 60_000, 279_000) // near the end: end = song end
        assertEquals(270_000, s2); assertEquals(279_000, e2)
    }
}

/** Part E · New songs. */
class NewSongsTest {
    private val day = 24L * 3600 * 1000

    @Test fun firstScanMarksNothingNew() {
        val r = NewSongs.update(null, emptyMap(), null, (1L..700L).map { testSong(it) }, 1_000)
        assertEquals(700, r.knownIds.size); assertTrue(r.newSongs.isEmpty())
    }

    @Test fun onlyReallyNewSongsAreNew() {
        val old = (1L..5L).map { testSong(it) }
        val r = NewSongs.update(old.map { it.id }.toSet(), emptyMap(), old, old + testSong(9), 5 * day)
        assertEquals(setOf(9L), r.newSongs.keys); assertEquals(listOf(9L), r.added)
        // A later ordinary rescan doesn't make anything new or reset the time.
        val r2 = NewSongs.update(r.knownIds, r.newSongs, old + testSong(9), old + testSong(9), 6 * day)
        assertEquals(r.newSongs, r2.newSongs)
    }

    @Test fun expiresAfterSevenDays() {
        val songs = listOf(testSong(1))
        val r = NewSongs.update(setOf(1L), mapOf(1L to 0L), songs, songs, 8 * day)
        assertTrue(r.newSongs.isEmpty())
        assertEquals(emptySet<Long>(), NewSongs.current(mapOf(1L to 0L), 8 * day))
    }

    @Test fun movedFileIsNotNewAndCarriesOver() {
        val a = testSong(1, "A", size = 5_000_000, durationMs = 240_000)
        val moved = testSong(50, "A", size = 5_000_000, durationMs = 240_300) // same file, new id after a move
        val r = NewSongs.update(setOf(1L), emptyMap(), listOf(a), listOf(moved), 1_000)
        assertEquals(mapOf(1L to 50L), r.moved); assertTrue(r.newSongs.isEmpty())
    }

    @Test fun deletedSongLeavesNew() {
        val r = NewSongs.update(setOf(1L, 2L), mapOf(2L to 10L), listOf(testSong(1), testSong(2)), listOf(testSong(1)), 20)
        assertTrue(r.newSongs.isEmpty())
    }
}

/** Part H · Updates: versions are compared as numbers taken from the tag. */
class AppUpdatesTest {
    @Test fun versionCodes() {
        assertEquals(10000, AppUpdates.versionCodeOf("v1.0.0-preview"))
        assertEquals(10100, AppUpdates.versionCodeOf("v1.1.0"))
        assertEquals(10203, AppUpdates.versionCodeOf("1.2.3"))
        assertTrue(AppUpdates.versionCodeOf("v1.10.0")!! > AppUpdates.versionCodeOf("v1.9.9")!!) // not text comparison
        assertNull(AppUpdates.versionCodeOf("latest"))
    }
}

/** Part B · Selection keeps ids, not row numbers. */
class SelectionTest {
    @Test fun selectInvertRetain() {
        val s = Selection()
        s.toggle("3"); s.toggle("7")
        assertEquals(setOf("3", "7"), s.keys)
        s.invert(listOf("1", "3", "5", "7"))
        assertEquals(setOf("1", "5"), s.keys)
        s.selectAll(listOf("1", "3", "5", "7")); assertEquals(4, s.size)
        s.retain(listOf("1", "5", "9")) // 3 and 7 were deleted / filtered away
        assertEquals(setOf("1", "5"), s.keys)
        s.clear(); assertFalse(s.active)
    }
}

/** Part A · The full player never shows the artwork and a background together. */
class PlayerVisualTest {
    @Test fun songChoiceThenDefault() {
        val d = AppData(settings = Settings(playerVisual = PlayerVisual.MINIMAL), songVisual = mapOf(1L to PlayerVisual.BACKGROUND, 2L to PlayerVisual.ARTWORK))
        assertEquals(PlayerVisual.BACKGROUND, playerVisualFor(d, 1, hasBackground = true))
        assertEquals(PlayerVisual.ARTWORK, playerVisualFor(d, 2, hasBackground = true))
        assertEquals(PlayerVisual.MINIMAL, playerVisualFor(d, 3, hasBackground = true)) // follows the default
        // "Background only" for a song without a background shows its artwork (never an empty player).
        assertEquals(PlayerVisual.ARTWORK, playerVisualFor(d, 1, hasBackground = false))
        assertNotEquals(PlayerVisual.BACKGROUND, playerVisualFor(d.copy(songVisual = emptyMap(), settings = Settings(playerVisual = PlayerVisual.BACKGROUND)), 3, false))
    }

    // applyTo (Song.copy) needs Android's Uri, which plain unit tests can't create; it is checked on the emulator.
    @Test fun emptyEditMeansTheFilesInfo() {
        assertTrue(SongEdit().isEmpty)
        assertFalse(SongEdit(title = "Fixed").isEmpty)
    }
}
