package com.cantus.player.data

import com.cantus.player.CantusApplication
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** One line in More → Source health → Log. */
data class SourceEvent(val at: Long, val source: String, val text: String)

/**
 * A small diary of what happened with the online sources (busy, blocked, matched…).
 * Kept only on this phone, in files/source-log.json, last 100 events.
 */
object SourceLog {
    // Kept on the phone: the latest 1000 events (the report says so).
    const val MAX = 1000
    private val file get() = File(CantusApplication.app.filesDir, "source-log.json")
    private val _events = MutableStateFlow<List<SourceEvent>>(emptyList())
    val events: StateFlow<List<SourceEvent>> = _events
    private var loaded = false

    @Synchronized private fun ensureLoaded() {
        if (loaded) return
        loaded = true
        _events.value = runCatching {
            val a = JSONArray(file.readText())
            (0 until a.length()).map { a.getJSONObject(it).let { o -> SourceEvent(o.getLong("at"), o.getString("src"), o.getString("text")) } }
        }.getOrDefault(emptyList())
    }

    fun load(): StateFlow<List<SourceEvent>> { ensureLoaded(); return events }

    /** Adds an event. The same message from the same source within 10 minutes is not repeated. */
    @Synchronized fun add(source: String, text: String) {
        ensureLoaded()
        val now = System.currentTimeMillis()
        val last = _events.value.firstOrNull { it.source == source }
        if (last != null && last.text == text && now - last.at < 10 * 60_000) return
        _events.value = (listOf(SourceEvent(now, source, text)) + _events.value).take(MAX)
        save()
    }

    @Synchronized fun clear() { _events.value = emptyList(); save() }

    private fun save() = runCatching {
        file.writeText(JSONArray().apply { _events.value.forEach { put(JSONObject().put("at", it.at).put("src", it.source).put("text", it.text)) } }.toString())
    }
}

/** Result of one quick check. [ms] = how long the answer took. */
data class SourceCheck(val ok: Boolean, val ms: Long, val note: String?)

/** Sends one tiny test request to a source to see if it answers (only when you open Source health). */
object SourceHealth {
    /** The last failed request was "busy / too many requests" (503 or 429), so the song waits instead of failing. */
    @Volatile var lastWasRateLimit = false
    @Volatile var rateLimitCount = 0
    @Volatile var busyCount = 0
    const val MUSICBRAINZ = "MusicBrainz"
    const val ITUNES = "Apple iTunes"
    const val COVERS = "Cover Art Archive"
    const val WIKIDATA = "Wikidata"
    const val WIKIPEDIA = "Wikipedia"
    const val LRCLIB = "LRCLIB"
    const val AUDIODB = "TheAudioDB"
    val ALL = listOf(ITUNES, MUSICBRAINZ, COVERS, LRCLIB, WIKIDATA, WIKIPEDIA, AUDIODB)

    /**
     * Sources in the owner's provider list that Cantus does NOT use, and why (Dec 2026, checked live).
     * Shown in Source health and the report; never pretended to work.
     */
    val UNAVAILABLE = listOf(
        "Deezer" to "Not available in India: searches from India report results but return none (checked 14 Dec 2026)",
        "Last.fm" to "Not configured: needs a private API key, and keys must not be built into the app",
        "Fanart.tv" to "Not configured: needs a private API key, and keys must not be built into the app",
        "JioSaavn" to "Not used: only unofficial APIs exist",
    )

    private val testUrl = mapOf(
        MUSICBRAINZ to "https://musicbrainz.org/ws/2/artist?query=cantus&limit=1&fmt=json",
        ITUNES to "https://itunes.apple.com/search?term=music&media=music&entity=song&limit=1&country=IN",
        COVERS to "https://coverartarchive.org/",
        WIKIDATA to "https://www.wikidata.org/w/api.php?action=wbgetentities&ids=Q42&props=info&format=json",
        WIKIPEDIA to "https://en.wikipedia.org/api/rest_v1/page/summary/Music",
        LRCLIB to "https://lrclib.net/api/search?q=hello",
        AUDIODB to "https://www.theaudiodb.com/api/v1/json/123/search.php?s=coldplay",
    )

    suspend fun check(source: String): SourceCheck = withContext(Dispatchers.IO) {
        if (!Net.allowed()) return@withContext SourceCheck(false, 0, "Waiting for Wi-Fi (Wi-Fi only is on)")
        val start = android.os.SystemClock.elapsedRealtime() // not the wall clock: it can jump when the phone syncs its time
        runCatching {
            val c = URL(testUrl.getValue(source)).openConnection() as HttpURLConnection
            c.setRequestProperty("User-Agent", "Cantus/1.0.0 (Android music player)")
            c.connectTimeout = 10_000; c.readTimeout = 15_000
            try {
                val code = c.responseCode
                val ms = android.os.SystemClock.elapsedRealtime() - start
                when {
                    code == 503 -> SourceCheck(false, ms, "Busy right now (503) — Cantus waits and tries again")
                    code !in 200..399 -> SourceCheck(false, ms, "Answered with error $code")
                    else -> SourceCheck(true, ms, null)
                }
            } finally { c.disconnect() }
        }.getOrElse { SourceCheck(false, android.os.SystemClock.elapsedRealtime() - start, "Can't be reached — check your internet") }
            .also { r -> if (!r.ok && r.note != null) SourceLog.add(source, r.note) }
    }
}
