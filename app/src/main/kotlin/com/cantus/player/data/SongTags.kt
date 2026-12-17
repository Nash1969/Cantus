package com.cantus.player.data

import android.content.Context
import com.kyant.taglib.TagLib
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What is stored inside one music file: its tags and its sound details. */
data class SongTags(
    /** Tag name → values, e.g. "ARTIST" → ["Sai Abhyankkar"]. TagLib uses the same names for every format. */
    val tags: Map<String, List<String>>,
    val bitrateKbps: Int,
    val sampleRate: Int,
    val channels: Int,
    val bitsPerSample: Int,
) {
    fun first(key: String): String? = tags[key]?.firstOrNull { it.isNotBlank() }
    fun all(key: String): String? = tags[key]?.filter { it.isNotBlank() }?.joinToString(", ")?.ifBlank { null }
    /** Lyrics saved in the file — ignoring the website adverts some downloads put there instead. */
    val lyrics: String? get() = (first("LYRICS") ?: first("UNSYNCEDLYRICS"))?.takeUnless { Lyrics.isJunk(it) }
}

/** Reads tags with TagLib (MP3, M4A, FLAC, OGG, OPUS, WAV…). */
object SongTagReader {
    suspend fun read(context: Context, song: Song): SongTags? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(song.uri, "r")?.use { pfd ->
                // TagLib closes the handle it gets, so each call gets its own copy (dup).
                val metadata = TagLib.getMetadata(pfd.dup().detachFd(), false)
                val audio = TagLib.getAudioProperties(pfd.dup().detachFd())
                SongTags(
                    tags = metadata?.propertyMap?.mapValues { (_, v) -> v.toList() }.orEmpty(),
                    bitrateKbps = audio?.bitrate ?: 0,
                    sampleRate = audio?.sampleRate ?: 0,
                    channels = audio?.channels ?: 0,
                    bitsPerSample = bitsPerSample(song, audio?.bitrate ?: 0, audio?.sampleRate ?: 0, audio?.channels ?: 0),
                )
            }
        }.getOrNull()
    }

    /** TagLib doesn't give bit depth for every format; for lossless files it can be worked out from the bitrate. */
    private fun bitsPerSample(song: Song, kbps: Int, rate: Int, ch: Int): Int {
        if (!song.format.lossless || rate == 0 || ch == 0) return 0
        if (song.format == AudioFormat.WAV) return (kbps * 1000L / (rate.toLong() * ch)).toInt().let { if (it >= 20) 24 else 16 }
        // FLAC compresses, so use 16 unless the file is clearly bigger than 16-bit CD quality.
        val cdKbps = rate.toLong() * ch * 16 / 1000
        return if (kbps > cdKbps * 0.85) 24 else 16
    }
}

/** A line of synced lyrics. */
data class LyricLine(val timeMs: Long, val text: String)

object Lyrics {
    private val junk = Regex("""(https?:|www\.|\.(com|net|org|in|dev|co|cc|me|site|xyz)\b|download|kbps|mp3 songs|ringtone)""", RegexOption.IGNORE_CASE)

    /** "MassTamilan.dev - Download 320kbps…" is an advert, not lyrics. */
    fun isJunk(text: String): Boolean {
        val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
        return lines.isEmpty() || (lines.size < 4 && junk.containsMatchIn(text))
    }

    private val stamp = Regex("\\[(\\d{1,2}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    /** Parses .lrc-style lyrics ("[01:05.20] text"). Returns null if the lyrics have no time stamps. */
    fun parseSynced(text: String): List<LyricLine>? {
        val lines = ArrayList<LyricLine>()
        for (raw in text.lines()) {
            val stamps = stamp.findAll(raw).toList()
            if (stamps.isEmpty()) continue
            val words = raw.substring(stamps.last().range.last + 1).trim()
            for (m in stamps) {
                val min = m.groupValues[1].toLong(); val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3].let { if (it.isEmpty()) 0L else it.padEnd(3, '0').take(3).toLong() }
                lines += LyricLine(min * 60_000 + sec * 1000 + frac, words)
            }
        }
        return if (lines.size >= 2) lines.sortedBy { it.timeMs } else null
    }
}

/** Saves lyrics inside a music file (the LYRICS tag), so other players see them too. The music itself isn't touched. */
object SongTagWriter {
    suspend fun writeLyrics(context: Context, song: Song, lyrics: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openFileDescriptor(song.uri, "rw")?.use { pfd ->
                val current = TagLib.getMetadata(pfd.dup().detachFd(), false)?.propertyMap ?: HashMap()
                val map = HashMap<String, Array<String>>(current)
                map["LYRICS"] = arrayOf(lyrics)
                TagLib.savePropertyMap(pfd.dup().detachFd(), map)
            } ?: false
        }.getOrDefault(false)
    }
}
