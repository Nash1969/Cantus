package com.cantus.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/** One set of lyrics found online. */
data class LyricsResult(
    val id: Long,
    val track: String,
    val artist: String,
    val album: String?,
    val durationSec: Int,
    /** "[00:12.15] line" style lyrics, if LRCLIB has them. */
    val synced: String?,
    val plain: String?,
) {
    val text: String? get() = synced ?: plain
    val isSynced: Boolean get() = synced != null
}

/**
 * LRCLIB (lrclib.net): a free, open lyrics database. No account needed.
 * Only used when you tap "Find lyrics online" (or turn on "Find lyrics online" in Settings).
 * Sends just the song name, artist, album and length.
 */
object LrcLib {
    private const val UA = "Cantus/1.0.0 (personal music player)"

    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        if (!Net.allowed()) return@withContext null // "Wi-Fi only" is on and the phone is on mobile data
        runCatching {
            val c = URL(url).openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", UA)
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            try { if (c.responseCode in 200..299) c.inputStream.bufferedReader().readText() else if (c.responseCode == 404) "[]" else null } finally { c.disconnect() }
        }.getOrNull()
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    /** Searches for lyrics. Best match first. Returns null when LRCLIB can't be reached. */
    suspend fun search(title: String, artist: String?, durationMs: Long, query: String? = null): List<LyricsResult>? {
        val url = if (!query.isNullOrBlank()) "https://lrclib.net/api/search?q=${enc(query.trim())}"
        else buildString {
            append("https://lrclib.net/api/search?track_name=").append(enc(title))
            if (!artist.isNullOrBlank() && artist != "Unknown artist") append("&artist_name=").append(enc(artist.substringBefore(',')))
        }
        var body = get(url) ?: return null
        // Nothing for this artist spelling? Try the song name on its own.
        if (body.trim() == "[]" && query.isNullOrBlank()) body = get("https://lrclib.net/api/search?q=${enc(title)}") ?: return null
        val a = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
        val list = (0 until a.length()).map { a.getJSONObject(it) }.filter { !it.optBoolean("instrumental") }.map { o ->
            LyricsResult(
                id = o.optLong("id"), track = o.optString("trackName"), artist = o.optString("artistName"),
                album = o.optStr("albumName"), durationSec = o.optDouble("duration", 0.0).toInt(),
                synced = o.optStr("syncedLyrics"), plain = o.optStr("plainLyrics"),
            )
        }.filter { it.text != null }
        val want = (durationMs / 1000).toInt()
        val key = NameCleaner.key(title)
        return list.sortedWith(compareBy<LyricsResult>(
            { if (NameCleaner.key(it.track) == key) 0 else 1 },
            { if (want > 0 && it.durationSec > 0) abs(it.durationSec - want) / 3 else 5 },
            { if (it.isSynced) 0 else 1 },
        )).take(10)
    }
}
