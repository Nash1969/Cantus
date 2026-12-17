package com.cantus.player.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlin.math.abs

/*
 * Extra places to look up song info, used automatically (Dec 2026; see More → Source health and song info):
 *  - Apple iTunes: free, no account. Much better than MusicBrainz for Indian film songs.
 *    Tried only when MusicBrainz finds nothing. They get the same cleaned title, artist and length.
 *  - Wikidata: open data (CC0). Gives artists a short description and a photo from Wikimedia Commons.
 *
 * Song and album ids from iTunes start with "it:",
 * so Cantus always knows where to ask again.
 */

/** Shared web helper: obeys "Wi-Fi only", waits [gapMs] between calls, returns null on any problem. */
internal class Web(private val gapMs: Long) {
    private val lock = Mutex()
    private var last = 0L

    /** The same address asked twice within a minute gets the first answer (no second request). */
    private val recent = object : LinkedHashMap<String, Pair<Long, JSONObject>>(64, 0.75f, true) {
        override fun removeEldestEntry(e: MutableMap.MutableEntry<String, Pair<Long, JSONObject>>?) = size > 64
    }

    suspend fun json(url: String): JSONObject? = lock.withLock {
        recent[url]?.let { (at, j) -> if (System.currentTimeMillis() - at < 60_000) return@withLock j }
        var backoff = 1_500L
        repeat(3) { attempt ->
            if (!Net.allowed()) return@withLock null
            val wait = gapMs - (System.currentTimeMillis() - last)
            if (wait > 0) delay(wait)
            last = System.currentTimeMillis()
            // null = try again (busy or timed out); Fail = give up now.
            val r: Any? = withContext(Dispatchers.IO) {
                runCatching {
                    val c = URL(url).openConnection() as HttpURLConnection
                    c.setRequestProperty("User-Agent", "Cantus/1.0.0 (Android music player)")
                    c.setRequestProperty("Accept", "application/json")
                    c.connectTimeout = 10_000; c.readTimeout = 15_000
                    try {
                        when (c.responseCode) {
                            in 200..299 -> JSONObject(c.inputStream.bufferedReader().readText()).takeIf { !it.has("error") } ?: Fail
                            429, 500, 502, 503, 504 -> { SourceHealth.lastWasRateLimit = c.responseCode == 429 || c.responseCode == 503; if (c.responseCode == 429) SourceHealth.rateLimitCount++ else if (c.responseCode == 503) SourceHealth.busyCount++; null }
                            else -> Fail
                        }
                    } finally { c.disconnect() }
                }.getOrNull()
            }
            if (r is JSONObject) { recent[url] = System.currentTimeMillis() to r; return@withLock r }
            if (r === Fail) return@withLock null
            if (attempt < 2) { delay(backoff); backoff *= 2 }
        }
        null
    }

    private object Fail
}

internal fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

/** "Aadi Pona Aavani (From "Atta Kathi")" → "Aadi Pona Aavani", so titles compare fairly. */
private fun plainTitle(s: String) = s.replace(Regex("""\s*[(\[][^)\]]*(from|feat|ft\.|original motion|ost)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "").trim()

/** 0–100: how well a result fits the song on the phone (name, artist and length). */
private fun score(title: String, artist: String?, lengthMs: Long, cTitle: String, cArtist: String, cLengthMs: Long, album: String? = null, cAlbum: String? = null): Int {
    val agrees = ReleaseKind.albumAgrees(album, cTitle, cAlbum)
    val base = Matching.score(title, artist, lengthMs, 0, cTitle, cArtist, cLengthMs, null, agrees, ReleaseKind.albumConflicts(album, cTitle, cAlbum))
    return ReleaseKind.adjust(ReleaseKind.prefixBoost(base, title, cTitle, agrees, lengthMs, cLengthMs), title, album, cTitle, cAlbum, Matching.splitArtists(cArtist))
}


/** Apple iTunes Search (itunes.apple.com): free, no account, about 20 searches a minute. */
object ITunes {
    private val web = Web(gapMs = 3_100) // stay under ~20 calls a minute
    private const val API = "https://itunes.apple.com/"
    private const val COUNTRY = "IN" // Indian store: best for Tamil and other Indian film songs

    private fun art(o: JSONObject) = o.optStr("artworkUrl100")?.replace("100x100bb", "600x600bb")

    suspend fun candidates(title: String, artist: String?, lengthMs: Long, limit: Int = 8, album: String? = null): List<Candidate>? {
        // With the artist first; if nothing good comes back, the song name alone (file artists are often spelled differently).
        val withArtist = !artist.isNullOrBlank() && artist != "Unknown artist"
        // Film songs are best found with the movie name ("Thanjavoor Jillakkari Sura").
        val movie = album?.let { NameCleaner.cleanAlbum(it) }?.takeIf { !ReleaseKind.isCompilation(it) && Matching.key(it) != Matching.key(title) }
        var byMovie = movie?.let { search("${Matching.plainTitle(title)} $it", title, artist, lengthMs, album) }
        if ((byMovie?.firstOrNull()?.match ?: 0) >= Matching.ACCEPT) return byMovie!!.take(limit)
        // iTunes finds a song only when EVERY word matches, so a longer or differently spelled file title finds nothing
        // ("Athiradee Kaalam Sivaji" → 0, "Athiradee Sivaji" → the Sivaji soundtrack). Try the first words with the
        // movie, then the movie's own soundtrack track list. The usual scoring still decides (same movie, length, singers).
        if (movie != null && byMovie != null) {
            for (q in shortForms(title)) {
                val r = search("$q $movie", title, artist, lengthMs, album) ?: break
                byMovie = (byMovie.orEmpty() + r).sortedByDescending { it.match }.distinctBy { it.recordingId }
                if ((byMovie.firstOrNull()?.match ?: 0) >= Matching.ACCEPT) return byMovie.take(limit)
            }
            soundtrack(movie, title, artist, lengthMs, album)?.let { r ->
                byMovie = (byMovie.orEmpty() + r).sortedByDescending { it.match }.distinctBy { it.recordingId }
                if ((byMovie?.firstOrNull()?.match ?: 0) >= Matching.ACCEPT) return byMovie!!.take(limit)
            }
        }
        val first = (search(if (withArtist) "$title $artist" else title, title, artist, lengthMs, album) ?: return byMovie?.take(limit)).let { (it + byMovie.orEmpty()).sortedByDescending { c -> c.match }.distinctBy { c -> c.recordingId } }
        if (!withArtist || (first.firstOrNull()?.match ?: 0) >= 70) return first.take(limit)
        val second = search(title, title, artist, lengthMs, album) ?: return first.take(limit)
        return (first + second).sortedByDescending { it.match }.distinctBy { it.recordingId }.take(limit)
    }

    /** "Athiradee Kaalam" → ["Athiradee"]; "Aadungada Yennai Suththi" → ["Aadungada", "Aadungada Yennai"]. */
    internal fun shortForms(title: String): List<String> {
        val words = Matching.plainTitle(title).replace(Regex("""[(\[][^)\]]*[)\]]"""), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.size < 2) return emptyList()
        return listOf(words.take(1), words.take(2)).filter { it.size < words.size && it.joinToString("").length >= 5 }.map { it.joinToString(" ") }.distinct()
    }

    /**
     * The movie's own soundtrack on iTunes (not compilations), every track scored against your song. Finds songs whose
     * file title is spelled differently ("Yennai Suththi" / "Enna Suthi") or longer than the store's.
     */
    private suspend fun soundtrack(movie: String, title: String, artist: String?, lengthMs: Long, album: String?): List<Candidate>? {
        val json = web.json("${API}search?term=${enc(movie)}&media=music&entity=album&limit=10&country=$COUNTRY") ?: return null
        val res = json.optJSONArray("results") ?: return emptyList()
        val albums = (0 until res.length()).map { res.getJSONObject(it) }.filter { o ->
            val t = o.optString("collectionName")
            ReleaseKind.albumAgrees(movie, "", t) && !ReleaseKind.isCompilationRelease(t, o.optStr("artistName"))
        }.take(2)
        val out = ArrayList<Candidate>()
        for (o in albums) {
            val lj = web.json("${API}lookup?id=${o.optLong("collectionId")}&entity=song&country=$COUNTRY") ?: continue
            val items = lj.optJSONArray("results") ?: continue
            for (i in 0 until items.length()) {
                val r = items.getJSONObject(i)
                if (r.optString("wrapperType") != "track") continue
                val len = r.optLong("trackTimeMillis"); val who = r.optString("artistName"); val date = r.optStr("releaseDate")?.take(10)
                out += Candidate(
                    recordingId = "it:" + r.optLong("trackId"), title = r.optString("trackName"), artists = who,
                    releaseId = "it:" + o.optLong("collectionId"), releaseTitle = r.optStr("collectionName"), year = date?.take(4), lengthMs = len,
                    match = score(title, artist, lengthMs, r.optString("trackName"), who, len, album, r.optStr("collectionName")),
                    date = date, trackNumber = r.optInt("trackNumber").takeIf { it > 0 }, trackCount = r.optInt("trackCount").takeIf { it > 0 },
                    source = "iTunes", coverUrl = art(r), releaseArtist = r.optStr("collectionArtistName") ?: who,
                )
            }
        }
        return out.sortedByDescending { it.match }
    }

    private suspend fun search(term: String, title: String, artist: String?, lengthMs: Long, album: String?): List<Candidate>? {
        val json = web.json("${API}search?term=${enc(term)}&media=music&entity=song&limit=15&country=$COUNTRY") ?: return null
        val res = json.optJSONArray("results") ?: return emptyList()
        val out = ArrayList<Candidate>()
        for (i in 0 until res.length()) {
            val r = res.getJSONObject(i)
            if (r.optString("wrapperType") != "track") continue
            val len = r.optLong("trackTimeMillis")
            val who = r.optString("artistName")
            val date = r.optStr("releaseDate")?.take(10)
            out += Candidate(
                recordingId = "it:" + r.optLong("trackId"),
                title = r.optString("trackName"),
                artists = who,
                releaseId = r.optLong("collectionId").takeIf { it > 0 }?.let { "it:$it" },
                releaseTitle = r.optStr("collectionName"),
                year = date?.take(4),
                lengthMs = len,
                match = score(title, artist, lengthMs, r.optString("trackName"), who, len, album, r.optStr("collectionName")),
                date = date,
                trackNumber = r.optInt("trackNumber").takeIf { it > 0 },
                trackCount = r.optInt("trackCount").takeIf { it > 0 },
                source = "iTunes",
                coverUrl = art(r),
                releaseArtist = r.optStr("collectionArtistName") ?: who,
            )
        }
        return out.sortedByDescending { it.match }.distinctBy { it.recordingId }
    }

    /** iTunes search results already hold everything, so no extra lookup is needed. */
    fun songInfo(c: Candidate, manual: Boolean): SongInfo {
        // From a compilation ("Hits of…", "Dhanush Dhamaka", Various Artists, or the song is "(From X)" in a collection
        // not called X)? Then the song info is kept, but the collection is NOT its album: no release id, track or cover.
        val comp = ReleaseKind.isCompilationRelease(c.releaseTitle, c.releaseArtist, songTitle = c.title)
        return SongInfo(
            recordingId = c.recordingId, title = c.title, artists = c.artists.split(", ", " & ").map { it.trim() }.filter { it.isNotBlank() },
            artistIds = emptyList(),
            releaseId = c.releaseId.takeUnless { comp },
            releaseTitle = if (comp) ReleaseKind.movieFrom(c.title) ?: c.releaseTitle else c.releaseTitle,
            releaseGroupType = if (comp) "Compilation" else null, releaseDate = c.date,
            label = null, trackNumber = c.trackNumber.takeUnless { comp }, trackCount = c.trackCount.takeUnless { comp }, isrc = null, language = null,
            composers = emptyList(), lyricists = emptyList(), score = c.match, checkedAt = System.currentTimeMillis(), manual = manual,
            source = "iTunes", coverUrl = c.coverUrl.takeUnless { comp },
        )
    }

    /**
     * The soundtrack / album called [name]: same name, not a compilation, year within one of [year] (if known),
     * and it must contain at least one of your songs ([localTitles]). Best overlap wins.
     * Returns null when iTunes can't be reached; Pair(null, true) when nothing qualifies.
     */
    suspend fun findAlbum(name: String, year: Int?, localTitles: List<String>): Pair<ReleaseInfo?, Boolean>? {
        val json = web.json("${API}search?term=${enc(name)}&media=music&entity=album&limit=12&country=$COUNTRY") ?: return null
        val res = json.optJSONArray("results") ?: return null to true
        val picks = (0 until res.length()).map { res.getJSONObject(it) }.filter { o ->
            val t = o.optString("collectionName")
            ReleaseKind.albumAgrees(name, "", t) && !ReleaseKind.isCompilationRelease(t, o.optStr("artistName")) &&
                (year == null || o.optStr("releaseDate")?.take(4)?.toIntOrNull()?.let { kotlin.math.abs(it - year) <= 1 } != false)
        }.take(3)
        var best: ReleaseInfo? = null; var bestHits = 0
        for (o in picks) {
            val r = release("it:" + o.optLong("collectionId")) ?: continue
            if (r.type == "Compilation") continue
            val hits = localTitles.count { t -> r.tracks.any { Matching.titleScore(t, it.title) >= 80 } }
            if (hits > bestHits || (hits == bestHits && hits > 0 && r.tracks.size > (best?.tracks?.size ?: 0))) { best = r; bestHits = hits }
        }
        return (if (bestHits > 0) best else null) to true
    }

    /** The whole iTunes album with its track list. */
    suspend fun release(id: String): ReleaseInfo? {
        val json = web.json("${API}lookup?id=${id.removePrefix("it:")}&entity=song&country=$COUNTRY") ?: return null
        val res = json.optJSONArray("results") ?: return null
        val items = (0 until res.length()).map { res.getJSONObject(it) }
        val album = items.firstOrNull { it.optString("wrapperType") == "collection" } ?: return null
        // Disc by disc, then track (several discs used to mix into one list).
        val tracks = items.filter { it.optString("wrapperType") == "track" }.sortedWith(compareBy({ it.optInt("discNumber") }, { it.optInt("trackNumber") })).mapIndexed { i, t ->
            ReleaseTrack(t.optInt("trackNumber").takeIf { it > 0 } ?: (i + 1), t.optString("trackName"), t.optLong("trackTimeMillis"), "it:" + t.optLong("trackId"))
        }
        return ReleaseInfo(
            id = id, title = album.optString("collectionName"), artist = album.optString("artistName"),
            date = album.optStr("releaseDate")?.take(10), label = album.optStr("copyright")?.removePrefix("℗ ")?.replace(Regex("^\\d{4}\\s+"), ""),
            type = when {
                ReleaseKind.isCompilationRelease(album.optString("collectionName"), album.optStr("artistName"), tracks.map { it.title }) -> "Compilation"
                album.optInt("trackCount") <= 2 -> "Single"
                else -> "Album"
            },
            tracks = tracks, hasCover = art(album) != null, coverUrl = art(album), source = "iTunes",
        )
    }
}

/** Wikidata (wikidata.org): open data (CC0). Artist description and a photo from Wikimedia Commons. */
object Wikidata {
    private val web = Web(gapMs = 500)

    /** [qid] like "Q123". Returns the short description, a photo URL and the English Wikipedia article name. */
    suspend fun artist(qid: String): Triple<String?, String?, String?>? {
        val json = web.json("https://www.wikidata.org/wiki/Special:EntityData/$qid.json") ?: return null
        val e = json.optJSONObject("entities")?.optJSONObject(qid) ?: return null
        val desc = e.optJSONObject("descriptions")?.optJSONObject("en")?.optStr("value")
        val file = e.optJSONObject("claims")?.optJSONArray("P18")?.optJSONObject(0)?.optJSONObject("mainsnak")
            ?.optJSONObject("datavalue")?.optStr("value")
        val photo = file?.let { "https://commons.wikimedia.org/wiki/Special:FilePath/" + enc(it.replace(' ', '_')).replace("+", "%20") + "?width=400" }
        val wiki = e.optJSONObject("sitelinks")?.optJSONObject("enwiki")?.optStr("title")
        return Triple(desc, photo, wiki)
    }
}

/**
 * Wikipedia (wikipedia.org): the short "about" text for artists and movies.
 * Only used with "Artist and movie info from Wikidata" switched on.
 */
object Wikipedia {
    private val web = Web(gapMs = 300)
    private const val API = "https://en.wikipedia.org/"

    /** The first few sentences of an article, or null if it can't be read. Skips "may refer to" pages. */
    suspend fun summary(title: String): WikiSummary? {
        val j = web.json(API + "api/rest_v1/page/summary/" + enc(title.replace(' ', '_')).replace("+", "%20")) ?: return null
        if (j.optString("type") == "disambiguation") return null
        val text = j.optStr("extract") ?: return null
        return WikiSummary(text, j.optStr("description"), j.optJSONObject("thumbnail")?.optStr("source"))
    }

    private val musician = Regex("""singer|composer|musician|rapper|lyricist|songwriter|vocalist|playback|music director|band|guitarist|drummer|record producer|\bdj\b|actor|actress""", RegexOption.IGNORE_CASE)

    /** An artist by name (for songs matched without a MusicBrainz artist link). Only accepts pages about musicians. */
    suspend fun person(name: String): WikiSummary? {
        summary(name)?.takeIf { musician.containsMatchIn(it.description.orEmpty()) }?.let { return it }
        val j = web.json(API + "w/api.php?action=query&list=search&srlimit=4&format=json&srsearch=" + enc("\"$name\" musician")) ?: return null
        val hits = j.optJSONObject("query")?.optJSONArray("search") ?: return null
        for (i in 0 until hits.length()) {
            val t = hits.getJSONObject(i).optString("title")
            if (Matching.similarity(Matching.key(t.substringBefore(" (")), Matching.key(name)) < 80) continue
            summary(t)?.takeIf { musician.containsMatchIn(it.description.orEmpty()) }?.let { return it }
        }
        return null
    }

    /**
     * Finds the movie an album is from: searches "<name> <year> film" and takes the first article
     * whose name matches and which Wikipedia describes as a film.
     * Returns null if Wikipedia can't be reached, and a MovieAbout without text if there is no article.
     */
    suspend fun movie(name: String, year: String?): MovieAbout? {
        val q = listOfNotNull("\"$name\"", year, "film").joinToString(" ")
        val j = web.json(API + "w/api.php?action=query&list=search&srlimit=6&format=json&srsearch=" + enc(q)) ?: return null
        val hits = j.optJSONObject("query")?.optJSONArray("search") ?: return MovieAbout(name, null, null, System.currentTimeMillis())
        val titles = (0 until hits.length()).map { hits.getJSONObject(it).optString("title") }
        val want = NameCleaner.key(name)
        val ordered = titles.sortedBy { if (year != null && year in it) 0 else 1 }
        for (t in ordered.take(4)) {
            val plain = t.replace(Regex("""\s*\((\d{4} )?([\w-]+ )?film\)$""", RegexOption.IGNORE_CASE), "")
            if (MusicBrainz.similarity(NameCleaner.key(plain), want) < 80) continue
            val (text, desc) = summary(t) ?: continue
            if (desc?.contains("film", ignoreCase = true) != true && !text.contains(" film", ignoreCase = true)) continue
            // Same name, other film ("Padikkathavan" 1985 vs 2009): the year must agree when we know it.
            val y = year?.toIntOrNull()
            if (y != null && listOf(y - 1, y, y + 1).none { "$it" in t || "$it" in text.take(200) || "$it" in desc.orEmpty() }) continue
            return MovieAbout(t, text, desc, System.currentTimeMillis())
        }
        return MovieAbout(name, null, null, System.currentTimeMillis())
    }
}

/** First sentences of a Wikipedia article, its short description and photo (if any). */
data class WikiSummary(val text: String, val description: String?, val image: String?)


/**
 * TheAudioDB (theaudiodb.com): a community music database. Used only to fill in an artist photo, a background
 * picture ("fanart") and an About text when Wikidata / Wikipedia have none. Uses TheAudioDB's publicly documented
 * free key "123" (not a secret; limited to about 30 requests a minute). Only the artist's name is sent.
 */
object TheAudioDb {
    private val web = Web(gapMs = 2_100)
    private const val API = "https://www.theaudiodb.com/api/v1/json/123/"

    data class Hit(val name: String, val photo: String?, val fanart: String?, val about: String?, val mbId: String?)

    /**
     * The artist called [name]. With a MusicBrainz id, only the entry with that id counts; without one, only an
     * exact name match (letters and digits; "A.R. Rahman" = "A. R. Rahman"). Never a similar name.
     * null = not reachable; Hit with nulls = nothing found.
     */
    suspend fun artist(name: String, mbId: String?): Hit? {
        val json = web.json(API + "search.php?s=" + java.net.URLEncoder.encode(name, "UTF-8")) ?: return null
        val list = json.optJSONArray("artists") ?: return Hit(name, null, null, null, null)
        val key = NameCleaner.key(name)
        for (i in 0 until list.length()) {
            val o = list.getJSONObject(i)
            val theirMb = o.optStr("strMusicBrainzID")
            val names = listOfNotNull(o.optStr("strArtist"), o.optStr("strArtistAlternate")).map { NameCleaner.key(it) }
            val ok = if (mbId != null && theirMb != null) theirMb == mbId else key in names
            if (!ok) continue
            return Hit(o.optString("strArtist"), o.optStr("strArtistThumb"), o.optStr("strArtistFanart"), o.optStr("strBiographyEN")?.take(1200), theirMb)
        }
        return Hit(name, null, null, null, null)
    }
}
