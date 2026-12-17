package com.cantus.player.data

/**
 * Tells real movie albums apart from compilations ("Hits of …", "Best of …", jukeboxes) and
 * other versions of a song (remix, lo-fi, 8D…), so song info points at the movie the song is from.
 */
object ReleaseKind {
    private val IC = RegexOption.IGNORE_CASE

    /** Album names that are collections, not the movie's own album. */
    private val compilation = Regex(
        """\b(best of|hits of|hits from|greatest hits|super ?hits|top ?\d+|\d+ (super )?hits|collection|jukebox|compilation|non[- ]?stop|evergreen|melod(y|ies) of|love songs|party songs|mashup|vol\.? ?\d+|volume \d+|various artists|essentials|the very best|hits|songs|playlist|vibes|mix|mixes|trending|chartbusters|romantic|melodies|(19|20)\d0s|\d0s)\b""", IC,
    )

    /** Words that mean "a different version of the song". */
    private val version = Regex("""\b(remix|remixed|reprise|lo-?fi|8d|slowed|reverb|mashup|karaoke|instrumental|cover|dj mix|unplugged|acoustic|sad version|female version|male version)\b""", IC)

    /** [artists]: an album named after its own singer or composer ("A. R. Rahman Vibration") is a collection too. */
    fun isCompilation(album: String?, artists: List<String> = emptyList()): Boolean {
        if (album.isNullOrBlank()) return false
        if (compilation.containsMatchIn(album)) return true
        val a = NameCleaner.key(album)
        return artists.any { val k = NameCleaner.key(it); k.length >= 6 && a.contains(k) && a != k }
    }

    /**
     * A compilation recognised by what it IS, not only its name ("Dhanush Dhamaka", "The Karuthu Tapes" have
     * innocent names): credited to Various Artists, or its tracks come "(From …)" several different movies,
     * or the song says it is "(From "X")" while the collection is called something else.
     */
    fun isCompilationRelease(title: String?, artist: String?, trackTitles: List<String> = emptyList(), songTitle: String? = null): Boolean {
        if (isCompilation(title, listOfNotNull(artist))) return true
        if (artist != null && Regex("""\bvarious artists\b""", IC).containsMatchIn(artist)) return true
        val movies = trackTitles.mapNotNull { movieFrom(it)?.let { m -> Matching.key(cleanAlbum(m)) } }.distinct()
        if (movies.size >= 2) return true
        // The song says "(From X)": fine if the release is X's album, or a single that itself says "(From X)".
        val songMovie = songTitle?.let { movieFrom(it) }
        if (songMovie != null && title != null) {
            val releaseMovie = movieFrom(title)
            val same = if (releaseMovie != null) albumAgrees(songMovie, "", releaseMovie) else albumAgrees(songMovie, "", title)
            if (!same) return true
        }
        return false
    }

    /** "Why This Kolaveri Di - 3" (a single named "song - movie") → "3". */
    fun movieFromSingle(songTitle: String?, releaseTitle: String?): String? {
        if (songTitle.isNullOrBlank() || releaseTitle.isNullOrBlank()) return null
        val parts = cleanAlbum(releaseTitle).split(" - ")
        if (parts.size != 2) return null
        return parts[1].trim().takeIf { it.isNotBlank() && Matching.titleScore(songTitle, parts[0]) >= 85 }
    }

    /** "Kanthaswamy (or) Kandasamy", "Sachein / Sachien" → each name it goes by. */
    fun alternativeNames(name: String): List<String> =
        name.split(Regex("""\s*(?:\((?:or|aka)\)|\baka\b|\s/\s)\s*""", IC)).map { it.trim() }.filter { it.length >= 2 }.ifEmpty { listOf(name) }

    /** "3 [Telugu]", "Padayappa (Hindi)": a dubbed version in another language. */
    private val dub = Regex("""[(\[]\s*(telugu|hindi|malayalam|kannada|tamil|bengali|marathi)(\s+version)?\s*[)\]]|\b(telugu|hindi|malayalam|kannada) version\b""", IC)
    private fun dubLanguage(s: String?) = s?.let { dub.find(it)?.value?.lowercase()?.filter { c -> c.isLetter() }?.removeSuffix("version") }
        ?.takeIf { it != "tamil" } // "2.0 (Tamil)" is the original, not a dub

    private fun versionWords(s: String?) = if (s.isNullOrBlank()) emptySet() else version.findAll(s).map { it.value.lowercase() }.toSet()

    /** True when the result is a remix / lo-fi / … but the song on the phone is not. */
    fun wrongVersion(fileTitle: String, candTitle: String, candAlbum: String?): Boolean {
        val mine = versionWords(fileTitle)
        val otherVersion = Regex("""[(\[][^)\]]*\bversion\b""", IC).containsMatchIn(fileTitle) // "(Chinmayi Version)"
        val soft = setOf("reprise", "unplugged", "acoustic", "female version", "male version", "sad version")
        return (versionWords(candTitle) + versionWords(candAlbum)).any { it !in mine && !(otherVersion && it in soft) }
    }

    /** "Aadungada Enna Suthi (From "Pokkiri")" → "Pokkiri". */
    fun movieFrom(title: String?): String? =
        Regex("""[(\[]\s*from\s+["“'‘](.+?)["”'’]\s*[)\]]""", IC).find(title ?: "")?.groupValues?.get(1)?.trim()?.ifBlank { null }

    /** "Naadodigal (Original Motion Picture Soundtrack)" → "Naadodigal". */
    fun cleanAlbum(name: String): String = name
        .replace(Regex("""\s*[(\[][^)\]]*(original motion picture|soundtrack|\bost\b|from\s+["“'‘])[^)\]]*[)\]]""", IC), "")
        .replace(Regex("""\s+-\s+(single|ep)$""", IC), "")
        .trim().ifBlank { name }

    /**
     * Changes a 0–100 match score: big minus for the wrong version, smaller minus for compilations,
     * a plus when the album agrees with the album name in your file.
     */
    fun adjust(score: Int, fileTitle: String, fileAlbum: String?, candTitle: String, candAlbum: String?, candArtists: List<String> = emptyList(), markedCompilation: Boolean = false): Int {
        var s = score
        if (wrongVersion(fileTitle, candTitle, candAlbum)) s -= 35
        if (markedCompilation || isCompilation(candAlbum, candArtists)) s -= 15
        // Dubbed into another language ("3 [Telugu]") while your file is not: prefer the original.
        val theirDub = dubLanguage(candAlbum) ?: dubLanguage(candTitle)
        if (theirDub != null && theirDub != (dubLanguage(fileAlbum) ?: dubLanguage(fileTitle))) s -= 20
        val mineAlbum = fileAlbum?.takeIf { it.isNotBlank() && !isCompilation(it) && !it.equals("Unknown album", true) }
        val theirAlbum = movieFrom(candTitle) ?: candAlbum
        if (mineAlbum != null && theirAlbum != null &&
            MusicBrainz.similarity(NameCleaner.key(cleanAlbum(mineAlbum)), NameCleaner.key(cleanAlbum(theirAlbum))) >= 80) s += 10
        return s.coerceIn(0, 100)
    }

    /** Your file's album (movie) and the result's album or "(From …)" movie are the same film. */
    fun albumAgrees(fileAlbum: String?, candTitle: String, candAlbum: String?): Boolean {
        val mine = fileAlbum?.takeIf { it.isNotBlank() && !isCompilation(it) && !it.equals("Unknown album", true) } ?: return false
        val theirs = movieFrom(candTitle) ?: candAlbum ?: return false
        val a = Matching.key(cleanAlbum(mine)); val b = Matching.key(cleanAlbum(theirs))
        // "2.0 (Tamil)" = "2. 0", "Lingaa (Tamil) [OST]" = "Lingaa": language and other notes in brackets don't count.
        fun bare(s: String) = Matching.key(cleanAlbum(s).replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), " ").trim().ifBlank { s })
        if (bare(mine).isNotEmpty() && bare(mine) == bare(theirs)) return true
        return Matching.similarity(a, b) >= 80 || Matching.similarity(Matching.phonetic(cleanAlbum(mine)), Matching.phonetic(cleanAlbum(theirs))) >= 85
    }

    /** Your file names a real movie and the result is clearly from another one. */
    fun albumConflicts(fileAlbum: String?, candTitle: String, candAlbum: String?): Boolean {
        val mine = fileAlbum?.takeIf { it.isNotBlank() && !isCompilation(it) && !it.equals("Unknown album", true) } ?: return false
        val theirs = movieFrom(candTitle) ?: candAlbum?.takeIf { !isCompilation(it) } ?: return false
        return !albumAgrees(mine, candTitle, theirs)
    }

    /**
     * Re-check of a saved automatic match with today's rules (no internet needed).
     * false = the title is really another song, or it is another movie with none of your singers.
     */
    fun stillTrusted(fileTitle: String, fileArtist: String?, fileAlbum: String?, lengthMs: Long, info: SongInfo, infoLengthMs: Long = 0): Boolean {
        val agrees = albumAgrees(fileAlbum, info.title, info.releaseTitle)
        val t = Matching.titleScore(fileTitle, info.title)
        if (t < Matching.MIN_TITLE && prefixBoost(0, fileTitle, info.title, agrees, lengthMs, if (infoLengthMs > 0) infoLengthMs else lengthMs) < Matching.ACCEPT) return false
        val artists = Matching.artistScore(fileArtist, info.artists.joinToString(", "))
        if (albumConflicts(fileAlbum, info.title, info.releaseTitle) && artists == 0) return false
        // None of your singers and no movie to confirm it: a same-titled song by someone else.
        if (artists == 0 && !agrees && !info.manual) return false
        return true
    }

    /**
     * "Jalsa Pannungada" on your phone, "Jalsa (From "Chennai-600028")" online: a shortened title only counts
     * when the movie agrees and the length is within 3 seconds.
     */
    fun prefixBoost(score: Int, fileTitle: String, candTitle: String, albumAgrees: Boolean, mineMs: Long, theirsMs: Long): Int {
        if (score >= Matching.ACCEPT || !albumAgrees || mineMs <= 0 || theirsMs <= 0 || kotlin.math.abs(mineMs - theirsMs) > 3_000) return score
        val a = Matching.phonetic(Matching.plainTitle(fileTitle)); val b = Matching.phonetic(Matching.plainTitle(candTitle).substringBefore('(').substringBefore('['))
        return if (b.length >= 4 && (a.startsWith(b) || b.startsWith(a))) maxOf(score, 78) else score
    }

    /** Your file names a real album (e.g. "Padayappa") but the match is from a quite different one. */
    fun albumDisagrees(fileAlbum: String?, info: SongInfo): Boolean {
        val mine = fileAlbum?.takeIf { it.isNotBlank() && !isCompilation(it) && !it.equals("Unknown album", true) } ?: return false
        if (movieFrom(info.title) != null) return false
        val theirs = info.releaseTitle ?: return false
        return MusicBrainz.similarity(NameCleaner.key(cleanAlbum(mine)), NameCleaner.key(cleanAlbum(theirs))) < 60
    }

    /** The album a song belongs to: the movie if known, never a compilation when a better name exists. */
    fun albumName(fileAlbum: String?, info: SongInfo?): String? {
        val movie = movieFrom(info?.title) ?: movieFromSingle(info?.title, info?.releaseTitle)
        val matched = info?.releaseTitle
        val file = fileAlbum?.takeIf { it.isNotBlank() && !it.equals("Unknown album", true) }
        return when {
            movie != null -> movie
            matched != null && info.releaseGroupType != "Compilation" && !isCompilation(matched, info.artists) -> cleanAlbum(matched)
            file != null && !isCompilation(file) -> cleanAlbum(file)
            else -> (matched ?: file)?.let { cleanAlbum(it) }
        }
    }
}
