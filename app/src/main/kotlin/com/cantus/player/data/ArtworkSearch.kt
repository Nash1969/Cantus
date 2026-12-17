package com.cantus.player.data

import android.net.Uri
import org.json.JSONObject

/** One picture you can choose in the artwork picker. Only [thumbUrl] is loaded while browsing. */
data class ArtCandidate(
    /** Unique id for the grid (the full-size address, or a local uri). */
    val id: String,
    val thumb: Any,
    /** What is saved when you pick it: a web address or a local uri. */
    val full: Any,
    val provider: String,
    /** e.g. "Vaseegara (Original Motion Picture Soundtrack)". */
    val label: String,
    val width: Int = 0,
    val height: Int = 0,
    /** Matches the song / album / artist by name. Others are only shown under "Show other results". */
    val relevant: Boolean = true,
    /** The name the source gives this picture (album name, file name), used to judge relevance. */
    val about: String = "",
)

/**
 * Searches for pictures for the long-press artwork picker. Only runs when you open the picker and search.
 * Sources (all free, no account): Apple iTunes (song and album covers), Cover Art Archive
 * (covers of MusicBrainz albums), Wikipedia and Wikimedia Commons (artist photos, movie posters).
 */
object ArtworkSearch {
    private val itunes = Web(gapMs = 3_100)
    private val wiki = Web(gapMs = 300)
    private val caa = Web(gapMs = 1_000)

    private fun big(url100: String?, size: Int) = url100?.replace("100x100bb", "${size}x${size}bb")

    /** Song or album covers from iTunes. [entity] = "song" or "album". [limit] grows with "Load more". */
    suspend fun itunes(term: String, entity: String, limit: Int): List<ArtCandidate>? {
        val j = itunes.json("https://itunes.apple.com/search?term=${enc(term)}&media=music&entity=$entity&limit=$limit&country=IN") ?: return null
        val res = j.optJSONArray("results") ?: return emptyList()
        return (0 until res.length()).mapNotNull { i ->
            val r = res.getJSONObject(i)
            val u = r.optStr("artworkUrl100") ?: return@mapNotNull null
            val name = if (entity == "song") "${r.optString("trackName")} • ${ReleaseKind.cleanAlbum(r.optString("collectionName"))}" else ReleaseKind.cleanAlbum(r.optString("collectionName"))
            ArtCandidate(big(u, 1200)!!, big(u, 300)!!, big(u, 1200)!!, "iTunes", listOfNotNull(name, r.optStr("releaseDate")?.take(4)).joinToString(" • "), 1200, 1200,
                about = listOf(r.optString("collectionName"), r.optString("trackName"), r.optString("artistName")).joinToString(" | "))
        }
    }

    /** Every cover Cover Art Archive has for a MusicBrainz album (front, back, other editions' scans). */
    suspend fun coverArtArchive(releaseId: String, label: String): List<ArtCandidate>? {
        if (releaseId.startsWith("it:")) return emptyList()
        val j = caa.json("https://coverartarchive.org/release/$releaseId") ?: return emptyList() // 404 = no covers
        val imgs = j.optJSONArray("images") ?: return emptyList()
        return (0 until imgs.length()).mapNotNull { i ->
            val o = imgs.getJSONObject(i)
            val full = o.optJSONObject("thumbnails")?.optStr("1200") ?: o.optStr("image") ?: return@mapNotNull null
            val thumb = o.optJSONObject("thumbnails")?.optStr("250") ?: full
            val types = o.optJSONArray("types").strings().joinToString(", ").ifBlank { "Cover" }
            ArtCandidate(full, thumb, full, "Cover Art Archive", "$label • $types")
        }
    }

    /** Pictures used in a Wikipedia article (an artist's page, a movie's poster). */
    suspend fun wikipediaImages(article: String): List<ArtCandidate>? {
        val j = wiki.json(
            "https://en.wikipedia.org/w/api.php?action=query&format=json&redirects=1&generator=images&gimlimit=30&prop=imageinfo&iiprop=url|size|mime&iiurlwidth=400&titles=" + enc(article),
        ) ?: return null
        return imageInfos(j, "Wikipedia", article)
    }

    /** Wikimedia Commons search, e.g. "A. R. Rahman" or "Ilaiyaraaja singer". */
    suspend fun commons(query: String, limit: Int): List<ArtCandidate>? {
        val j = wiki.json(
            "https://commons.wikimedia.org/w/api.php?action=query&format=json&generator=search&gsrnamespace=6&gsrlimit=$limit&prop=imageinfo&iiprop=url|size|mime&iiurlwidth=400&gsrsearch=" + enc(if (query.contains('"')) query else "\"$query\""),
        ) ?: return null
        return imageInfos(j, "Wikimedia Commons", null)
    }

    private val skipFiles = Regex("""(logo|icon|flag|signature|symbol|commons-|wiki|edit-|question|ambox|map|disambig|\.svg$)""", RegexOption.IGNORE_CASE)

    private fun imageInfos(j: JSONObject, provider: String, article: String?): List<ArtCandidate> {
        val pages = j.optJSONObject("query")?.optJSONObject("pages") ?: return emptyList()
        return pages.keys().asSequence().mapNotNull { k ->
            val p = pages.getJSONObject(k)
            val title = p.optString("title")
            if (skipFiles.containsMatchIn(title)) return@mapNotNull null
            val info = p.optJSONArray("imageinfo")?.optJSONObject(0) ?: return@mapNotNull null
            val mime = info.optString("mime")
            if (mime != "image/jpeg" && mime != "image/png" && mime != "image/webp") return@mapNotNull null
            val w = info.optInt("width"); val h = info.optInt("height")
            if (w < 200 || h < 200) return@mapNotNull null
            val full = info.optStr("url") ?: return@mapNotNull null
            val thumb = info.optStr("thumburl") ?: full
            val name = title.removePrefix("File:").substringBeforeLast('.')
            ArtCandidate(full, thumb, full, provider, if (article != null) "$name • $article" else name, w, h, about = name)
        }.toList()
    }

    /** The song file's own picture (what Android shows for it), as a choice. */
    fun fromFile(songId: Long, label: String) = Uri.parse("content://media/external/audio/media/$songId/albumart").let {
        ArtCandidate(it.toString(), it, it, "From the file", label)
    }

    /** Removes repeats: the same address, or iTunes' same artwork under different albums. */
    fun distinct(list: List<ArtCandidate>): List<ArtCandidate> {
        val seen = HashSet<String>()
        return list.filter { c ->
            val k = c.id.substringBefore('?').replace(Regex("""/\d+x\d+bb\.(jpg|png|webp)$"""), "")
            seen.add(k)
        }
    }
}

/** Openverse (openverse.org): openly licensed images (Wikimedia, Flickr…), no account needed. Shows who made each picture. */
object Openverse {
    private val web = Web(gapMs = 1_200)

    suspend fun search(query: String, limit: Int): List<ArtCandidate>? {
        val j = web.json("https://api.openverse.org/v1/images/?mature=false&page_size=${limit.coerceIn(5, 40)}&q=" + enc(query)) ?: return null
        val res = j.optJSONArray("results") ?: return emptyList()
        return (0 until res.length()).mapNotNull { i ->
            val o = res.getJSONObject(i)
            val full = o.optStr("url") ?: return@mapNotNull null
            val w = o.optInt("width"); val h = o.optInt("height")
            if (w in 1..199 || h in 1..199) return@mapNotNull null
            val title = o.optString("title")
            val by = o.optStr("creator")
            val lic = listOfNotNull(o.optStr("license")?.uppercase(), o.optStr("license_version")).joinToString(" ")
            ArtCandidate(full, o.optStr("thumbnail") ?: full, full, "Openverse", listOfNotNull(title.ifBlank { null }, by?.let { "by $it" }, lic.ifBlank { null }?.let { "CC $it" }).joinToString(" • "), w, h, about = "$title ${o.optString("tags")}")
        }
    }
}

/** What one source did in one picture search (for the picker's "Sources" line and the report). */
data class ProviderRun(val provider: String, val query: String, val status: String, val returned: Int, val accepted: Int, val rejected: Int)

/** One picture search (kept for the report: the latest 50). */
data class ArtSearchRun(val at: Long, val kind: String, val entity: String, val mode: String, val fields: List<String>, val runs: List<ProviderRun>, var selected: String? = null)

object ArtSearchLog {
    private const val MAX = 50
    private val list = ArrayList<ArtSearchRun>()
    @Synchronized fun add(r: ArtSearchRun) { list.add(0, r); while (list.size > MAX) list.removeAt(list.size - 1) }
    @Synchronized fun all(): List<ArtSearchRun> = list.toList()
    @Synchronized fun markSelected(entity: String, what: String) { list.firstOrNull { it.entity == entity }?.selected = what }
}
