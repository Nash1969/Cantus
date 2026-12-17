package com.cantus.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

/** One possible match shown in "Find the right match". */
data class Candidate(
    val recordingId: String,
    val title: String,
    val artists: String,
    val releaseId: String?,
    val releaseTitle: String?,
    val year: String?,
    val lengthMs: Long,
    /** 0–100: how well it fits the song on the phone. */
    val match: Int,
    val date: String? = null,
    val type: String? = null,
    val trackNumber: Int? = null,
    val trackCount: Int? = null,
    /** MusicBrainz or iTunes. */
    val source: String = "MusicBrainz",
    val coverUrl: String? = null,
    val isrc: String? = null,
    /** Who the album/collection is credited to (iTunes: "Various Artists" for compilations). */
    val releaseArtist: String? = null,
)

/**
 * Talks to MusicBrainz (musicbrainz.org), a free, open music database.
 * Only used when "Song info" is switched on. Sends only the cleaned title, artist and length.
 * MusicBrainz allows one request per second, so every call waits its turn.
 */
object MusicBrainz {

    /**
     * MusicBrainz asks every app to say who made it, so they can get in touch if something goes wrong.
     * TODO(owner): put a website or email you're happy to share here, e.g. "https://github.com/you/cantus".
     */
    private const val CONTACT = ""
    private val userAgent = "Cantus/1.0.0" + if (CONTACT.isNotBlank()) " ( $CONTACT )" else ""

    private const val BASE = "https://musicbrainz.org/ws/2/"
    private val lock = Mutex()
    private var lastCall = 0L

    /** Times of recent "busy" answers (503 / 429). */
    private val busyAt = ArrayDeque<Long>()
    /** MusicBrainz is skipped until this time (0 = not resting). */
    @Volatile var restUntil = 0L
        private set

    /** Circuit breaker: three "busy" answers within two minutes → leave MusicBrainz alone for ten minutes. */
    fun resting(): Boolean = System.currentTimeMillis() < restUntil

    private fun noteBusy() {
        val now = System.currentTimeMillis()
        synchronized(busyAt) {
            busyAt.addLast(now)
            while (busyAt.isNotEmpty() && now - busyAt.first() > 120_000) busyAt.removeFirst()
            if (busyAt.size >= 3) { restUntil = now + 10 * 60_000L; busyAt.clear(); SourceLog.add("MusicBrainz", "Busy again and again: resting for 10 minutes (other sources carry on)") }
        }
    }

    private suspend fun get(path: String): JSONObject? = lock.withLock {
        if (!Net.allowed()) return@withLock null // "Wi-Fi only" is on and the phone is on mobile data
        if (resting()) return@withLock null
        val wait = 1_100 - (System.currentTimeMillis() - lastCall)
        if (wait > 0) delay(wait)
        lastCall = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            runCatching {
                val c = URL(BASE + path).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", userAgent)
                c.setRequestProperty("Accept", "application/json")
                c.connectTimeout = 10_000; c.readTimeout = 15_000
                try {
                    SourceHealth.lastWasRateLimit = c.responseCode == 503 || c.responseCode == 429
                    if (c.responseCode == 429) SourceHealth.rateLimitCount++
                    if (c.responseCode == 503 || c.responseCode == 429) {
                        if (c.responseCode == 503) SourceHealth.busyCount++
                        noteBusy()
                        val w = ((c.getHeaderField("Retry-After")?.toLongOrNull() ?: 2) * 1000).coerceIn(1_000, 30_000); SourceLog.add("MusicBrainz", "Busy (HTTP ${c.responseCode}). Waited ${w / 1000} s and tried again"); delay(w); null }
                    else if (c.responseCode !in 200..299) null
                    else JSONObject(c.inputStream.bufferedReader().readText())
                } finally { c.disconnect() }
            }.onFailure { SourceLog.add("MusicBrainz", "Couldn't be reached") }.getOrNull()
        }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun lucene(s: String) = s.replace(Regex("[+\\-&|!(){}\\[\\]^\"~*?:\\\\/]"), " ").trim()

    /** Searches for recordings like [song]. Best match first. */
    /** Returns null when MusicBrainz could not be reached (no internet), so the song is tried again later. */
    suspend fun candidates(title: String, artist: String?, lengthMs: Long, limit: Int = 8, album: String? = null): List<Candidate>? {
        // First with the artist. File artists are often written differently ("D.Velmurugan & Group"),
        // so if that finds nothing good, search again with the song name only.
        val withArtist = !artist.isNullOrBlank() && artist != "Unknown artist"
        val first = search(title, artist.takeIf { withArtist }, lengthMs, album) ?: return null
        if ((first.firstOrNull()?.match ?: 0) >= Matching.ACCEPT) return first.take(limit)
        val second = if (withArtist) search(title, null, lengthMs, album, fileArtist = artist) ?: return first.take(limit) else emptyList()
        val best2 = (first + second).maxOfOrNull { it.match } ?: 0
        // Still nothing: the song name with the movie name ("release") instead of the singers.
        val movie = album?.let { NameCleaner.cleanAlbum(it) }?.takeIf { !ReleaseKind.isCompilation(it) }
        val third = if (best2 < Matching.ACCEPT && movie != null) search(title, null, lengthMs, album, release = movie, fileArtist = artist).orEmpty() else emptyList()
        return (first + second + third).sortedByDescending { it.match }.distinctBy { it.recordingId + it.releaseId }.take(limit)
    }

    private suspend fun search(title: String, artist: String?, lengthMs: Long, album: String?, release: String? = null, fileArtist: String? = artist): List<Candidate>? {
        val q = buildString {
            append("recording:\"").append(lucene(title)).append('"')
            if (artist != null) append(" AND artist:(").append(lucene(artist)).append(')')
            if (release != null) append(" AND release:(").append(lucene(release)).append(')')
        }
        val json = get("recording?query=${enc(q)}&limit=25&fmt=json") ?: return null
        val recs = json.optJSONArray("recordings") ?: return emptyList()
        val out = ArrayList<Candidate>()
        for (i in 0 until recs.length()) {
            val r = recs.getJSONObject(i)
            val len = r.optLong("length", 0)
            val release = pickRelease(r.optJSONArray("releases"), album)
            val mbScore = r.optInt("score", 0)
            // Same rules as iTunes (title, your singers, length, movie), plus a little of MusicBrainz's own ranking.
            // A different title is never used, however high MusicBrainz ranks it.
            val cTitle = r.optString("title"); val cAlbum = release?.optString("title")
            val agrees = ReleaseKind.albumAgrees(album, cTitle, cAlbum)
            val base = Matching.score(title, fileArtist, lengthMs, 0, cTitle, credits(r.optJSONArray("artist-credit")).first.joinToString(", "), len, null, agrees, ReleaseKind.albumConflicts(album, cTitle, cAlbum))
            val raw = if (Matching.titleScore(title, cTitle) < Matching.MIN_TITLE) ReleaseKind.prefixBoost(base, title, cTitle, agrees, lengthMs, len) else (base * 0.8 + mbScore * 0.2).toInt()
            val match = ReleaseKind.adjust(raw.coerceIn(0, 100), title, album, r.optString("title"), release?.optString("title"), credits(r.optJSONArray("artist-credit")).first,
                markedCompilation = release?.optJSONObject("release-group")?.optJSONArray("secondary-types")?.strings()?.contains("Compilation") == true)
            out += Candidate(
                recordingId = r.getString("id"),
                title = r.optString("title"),
                artists = credits(r.optJSONArray("artist-credit")).first.joinToString(", "),
                releaseId = release?.optString("id"),
                releaseTitle = release?.optString("title"),
                year = release?.optString("date")?.take(4)?.ifBlank { null },
                date = release?.optStr("date"),
                type = release?.optJSONObject("release-group")?.let { rg -> val sec = rg.optJSONArray("secondary-types").strings(); if ("Soundtrack" in sec) "Soundtrack" else if ("Compilation" in sec) "Compilation" else rg.optStr("primary-type") },
                trackNumber = release?.optJSONArray("media")?.optJSONObject(0)?.optJSONArray("track")?.optJSONObject(0)?.optString("number")?.toIntOrNull(),
                trackCount = release?.optJSONArray("media")?.optJSONObject(0)?.optInt("track-count")?.takeIf { it > 0 },
                lengthMs = len,
                match = match,
            )
        }
        return out.sortedByDescending { it.match }.distinctBy { it.recordingId + it.releaseId }
    }

    /** Prefers the album named in your file, then official soundtracks / albums (never "Hits of…" compilations), then the earliest. */
    private fun pickRelease(releases: JSONArray?, fileAlbum: String? = null): JSONObject? {
        if (releases == null || releases.length() == 0) return null
        val list = (0 until releases.length()).map { releases.getJSONObject(it) }
        val mine = fileAlbum?.takeIf { it.isNotBlank() && !ReleaseKind.isCompilation(it) }?.let { NameCleaner.key(ReleaseKind.cleanAlbum(it)) }
        return list.minWithOrNull(compareBy<JSONObject>(
            { if (mine != null && similarity(mine, NameCleaner.key(ReleaseKind.cleanAlbum(it.optString("title")))) >= 80) 0 else 1 },
            { if (ReleaseKind.isCompilation(it.optString("title"))) 1 else 0 },
            { if (it.optString("status") == "Official") 0 else 1 },
            {
                val rg = it.optJSONObject("release-group")
                val secondary = rg?.optJSONArray("secondary-types")?.strings().orEmpty()
                when {
                    "Soundtrack" in secondary -> 0
                    rg?.optString("primary-type") == "Album" && "Compilation" !in secondary -> 1
                    rg?.optString("primary-type") == "Single" -> 2
                    else -> 3
                }
            },
            { it.optString("date").ifBlank { "9999" } },
        ))
    }

    private fun credits(a: JSONArray?): Pair<List<String>, List<String>> {
        if (a == null) return emptyList<String>() to emptyList()
        val names = ArrayList<String>(); val ids = ArrayList<String>()
        for (i in 0 until a.length()) {
            val c = a.getJSONObject(i)
            names += c.optString("name").ifBlank { c.optJSONObject("artist")?.optString("name").orEmpty() }
            ids += c.optJSONObject("artist")?.optString("id").orEmpty()
        }
        return names to ids
    }

    /** Looks up full song info for a chosen recording (and its album). */
    suspend fun songInfo(c: Candidate, manual: Boolean, cache: Map<String, ReleaseInfo>): Pair<SongInfo, ReleaseInfo?>? {
        val rec = get("recording/${c.recordingId}?inc=artist-credits+isrcs+work-rels+work-level-rels+artist-rels&fmt=json") ?: return null
        val (artists, artistIds) = credits(rec.optJSONArray("artist-credit"))
        val composers = LinkedHashSet<String>(); val lyricists = LinkedHashSet<String>(); var language: String? = null
        rec.optJSONArray("relations")?.let { rels ->
            for (i in 0 until rels.length()) {
                val work = rels.getJSONObject(i).optJSONObject("work") ?: continue
                language = language ?: work.optJSONArray("languages")?.strings()?.firstOrNull() ?: work.optStr("language")
                work.optJSONArray("relations")?.let { wr ->
                    for (j in 0 until wr.length()) {
                        val r = wr.getJSONObject(j); val name = r.optJSONObject("artist")?.optString("name") ?: continue
                        when (r.optString("type")) { "composer", "writer" -> composers += name; "lyricist" -> lyricists += name }
                    }
                }
            }
        }
        // The whole album is only fetched later (when you open it), so each song needs just 2 lookups.
        val release = c.releaseId?.let { id -> cache[id] }
        val track = release?.tracks?.firstOrNull { it.recordingId == c.recordingId }
        val info = SongInfo(
            recordingId = c.recordingId,
            title = rec.optString("title"),
            artists = artists,
            artistIds = artistIds,
            releaseId = release?.id ?: c.releaseId,
            releaseTitle = release?.title ?: c.releaseTitle,
            releaseGroupType = release?.type ?: c.type,
            releaseDate = release?.date ?: c.date ?: rec.optStr("first-release-date"),
            label = release?.label,
            trackNumber = track?.number ?: c.trackNumber,
            trackCount = release?.tracks?.size ?: c.trackCount,
            isrc = rec.optJSONArray("isrcs")?.strings()?.firstOrNull(),
            language = (language ?: releaseLanguage[release?.id])?.let { languageName(it) },
            composers = composers.toList(),
            lyricists = lyricists.toList(),
            score = c.match,
            checkedAt = System.currentTimeMillis(),
            manual = manual,
        )
        return info to release
    }

    private val releaseLanguage = HashMap<String, String>()

    /** The whole album: all its tracks, even the ones you don't have. */
    suspend fun release(id: String): ReleaseInfo? {
        val r = get("release/$id?inc=recordings+artist-credits+labels+release-groups&fmt=json") ?: return null
        r.optJSONObject("text-representation")?.optStr("language")?.let { releaseLanguage[id] = it }
        val tracks = ArrayList<ReleaseTrack>()
        r.optJSONArray("media")?.let { media ->
            for (m in 0 until media.length()) media.getJSONObject(m).optJSONArray("tracks")?.let { t ->
                for (k in 0 until t.length()) {
                    val tr = t.getJSONObject(k)
                    tracks += ReleaseTrack(tracks.size + 1, tr.optString("title"), tr.optLong("length", 0), tr.optJSONObject("recording")?.optString("id").orEmpty())
                }
            }
        }
        val rg = r.optJSONObject("release-group")
        val secondary = rg?.optJSONArray("secondary-types")?.strings().orEmpty()
        return ReleaseInfo(
            id = id,
            title = r.optString("title"),
            artist = credits(r.optJSONArray("artist-credit")).first.joinToString(", "),
            date = r.optStr("date"),
            label = r.optJSONArray("label-info")?.let { li -> (0 until li.length()).firstNotNullOfOrNull { li.getJSONObject(it).optJSONObject("label")?.optStr("name") } },
            type = if ("Soundtrack" in secondary) "Soundtrack" else if ("Compilation" in secondary) "Compilation" else rg?.optStr("primary-type"),
            tracks = tracks,
            hasCover = r.optJSONObject("cover-art-archive")?.optBoolean("front") == true,
        )
    }

    suspend fun artist(id: String): ArtistInfo? {
        val a = get("artist/$id?inc=url-rels&fmt=json") ?: return null
        val rels = a.optJSONArray("relations")
        val wd = (0 until (rels?.length() ?: 0)).map { rels!!.getJSONObject(it) }.firstOrNull { it.optString("type") == "wikidata" }
            ?.optJSONObject("url")?.optString("resource")?.substringAfterLast("/")?.takeIf { it.startsWith("Q") }
        return ArtistInfo(id, a.optString("name"), a.optStr("disambiguation"), a.optJSONObject("area")?.optStr("name"), a.optStr("type"), wikidataId = wd)
    }

    fun coverUrl(releaseId: String) = "https://coverartarchive.org/release/$releaseId/front-250"

    private fun languageName(code: String): String =
        if (code == "zxx" || code == "mul") code else Locale(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }

    /** 0–100 similarity of two strings (based on edit distance). */
    fun similarity(a: String, b: String): Int = Matching.similarity(a, b)
}
