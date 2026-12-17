package com.cantus.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Library → Storage figures come straight from the songs (nothing estimated). */
class StorageStatsTest {
    private fun song(id: Long, format: AudioFormat, bytes: Long, bitrate: Int, ms: Long = 200_000): Song {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val s = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Song::class.java) as Song
        fun set(name: String, v: Any?) = Song::class.java.getDeclaredField(name).apply { isAccessible = true }.set(s, v)
        set("id", id); set("format", format); set("sizeBytes", bytes); set("bitrate", bitrate); set("durationMs", ms); set("title", "s$id")
        return s
    }

    private val mp3 = AudioFormat.values().first { !it.lossless }
    private val flac = AudioFormat.FLAC

    @Test fun formatsAddUpAndBiggestComesFirst() {
        val songs = listOf(song(1, mp3, 5, 320_000), song(2, mp3, 4, 128_000), song(3, flac, 30, 900_000))
        val f = StorageStats.formats(songs)
        assertEquals(listOf(flac.label, mp3.label), f.map { it.name })
        assertEquals(StorageStats.totalBytes(songs), f.sumOf { it.bytes })
        assertEquals(3, f.sumOf { it.count })
    }

    @Test fun losslessIsNotCountedByBitrate() {
        val q = StorageStats.bitrates(listOf(song(1, flac, 30, 900_000), song(2, mp3, 5, 320_000), song(3, mp3, 4, 128_000), song(4, mp3, 4, 0)))
        assertEquals(mapOf("Lossless" to 1, "320 kbps or more" to 1, "128–191 kbps" to 1, "Unknown" to 1), q.associate { it.name to it.count })
    }

    @Test fun unknownBitrateIsReportedAsUnknown() {
        assertEquals("Unknown", StorageStats.bitrates(listOf(song(1, mp3, 5, 0))).single().name)
    }

    @Test fun percentHandlesEmptyTotal() {
        assertEquals(0, StorageStats.Share("x", 0, 10).percentOf(0))
        assertEquals(50, StorageStats.Share("x", 1, 5).percentOf(10))
    }
}
