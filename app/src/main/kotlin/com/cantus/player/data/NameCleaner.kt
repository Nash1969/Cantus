package com.cantus.player.data

/**
 * "Layer 1" clean-up: tidies song names while scanning.
 *
 * Songs downloaded from websites often carry the site's name, e.g.
 *   "Pistah - MassTamilan.com", "Daavudi :: SenSongsMp3.Com", "Aasa Kooda(PagalNew.Com.Se)".
 * This removes that junk (and bits like "128 Kbps") so you see "Pistah", "Daavudi", "Aasa Kooda".
 * Only what Cantus SHOWS changes. The music files are never touched.
 */
object NameCleaner {

    private val siteNames = listOf(
        "masstamilan", "sensongsmp3", "pagalnew", "orutamilsong", "mp3chetta", "mp3bhai",
        "isaimini", "starmusiq", "tamilwire", "kuttyweb", "naasongs", "tamilrockers",
        "pagalworld", "djpunjab", "mr-jatt", "mrjatt", "songspk", "wapking", "tamiltunes",
    )

    private const val TLD = "(?:com|net|org|in|io|dev|so|co|fm|me|info|cc|se|biz|xyz|site|live|ws|pw|to|mobi)"
    private val site =
        "(?:www\\.)?(?:(?:${siteNames.joinToString("|")})(?:\\.[a-z]{2,4}){0,3}|[a-z0-9-]+(?:\\.$TLD)(?:\\.[a-z]{2,3})?)"

    /** "(PagalNew.Com.Se)" or "[www.site.com]" anywhere. */
    private val siteInBrackets = Regex("\\s*[(\\[][^)\\]]*$site[^)\\]]*[)\\]]", RegexOption.IGNORE_CASE)

    /** " - MassTamilan.com", ":: SenSongsMp3.Com", "-Masstamilan", "| site.com" at the end. */
    private val siteAtEnd = Regex("\\s*(?:::|[-–—|_~:])?\\s*$site\\s*$", RegexOption.IGNORE_CASE)

    /** "128 Kbps", "320kbps". */
    private val bitrate = Regex("\\s*[(\\[]?\\b\\d{2,3}\\s*kbps\\b[)\\]]?", RegexOption.IGNORE_CASE)

    /** "(Original Motion Picture Soundtrack)", "[Original Score]". */
    private val soundtrackNote = Regex(
        "\\s*[(\\[]\\s*original\\s+(?:motion\\s+picture\\s+)?(?:soundtrack|score)\\s*[)\\]]",
        RegexOption.IGNORE_CASE,
    )

    /** ' - From "Atta Kathi"', '(From "OG")', '(From Auto Raaja)', ' - From Kushi'. */
    private val fromMovie = Regex(
        "\\s*(?:[-–—]\\s*from\\s+\"[^\"]*\"|[(\\[]\\s*from\\s+\"[^\"]*\"\\s*[)\\]]|" +
            "[(\\[]\\s*from\\s+[^)\\]]*[)\\]]|[-–—]\\s*from\\s+[^-–—\"]+$)",
        RegexOption.IGNORE_CASE,
    )

    /** Separators left hanging at the start or end. (A final dot stays: "Ruth B.") */
    private val looseEnds = Regex("^[\\s\\-–—:|_.,~]+|[\\s\\-–—:|_,~]+$")

    /** Album names that mean nothing (usually a folder or app name). */
    private val meaninglessAlbums = setOf(
        "music", "spotiflac", "unknown", "audio", "download", "downloads", "songs", "single songs",
        "trending mp3 songs", "mp3 songs", "new songs", "telegram audio", "whatsapp audio",
    )

    fun clean(raw: String?): String? {
        if (raw.isNullOrBlank() || raw.trim() == "<unknown>") return null
        var s = raw.replace(Regex("\\s+"), " ")
        s = siteInBrackets.replace(s, "")
        repeat(2) { s = siteAtEnd.replace(s, "") }
        s = bitrate.replace(s, "")
        s = s.replace(" ,", ",")
        s = looseEnds.replace(s, "")
        return s.ifBlank { null }
    }

    fun cleanTitle(raw: String?, isFileName: Boolean = false): String? {
        var s = clean(raw) ?: return null
        s = fromMovie.replace(s, "").trim()
        // "Chella-Kutty-Unna-Kaana" is really a file name: show spaces instead of dashes.
        if (isFileName && ' ' !in s) s = s.replace('-', ' ').replace('_', ' ')
        return s.ifBlank { null }
    }

    fun cleanAlbum(raw: String?): String? {
        var s = clean(raw) ?: return null
        s = soundtrackNote.replace(s, "")
        s = fromMovie.replace(s, "")
        s = looseEnds.replace(s, "")
        if (s.lowercase() in meaninglessAlbums) return null
        return s.ifBlank { null }
    }

    fun cleanArtist(raw: String?): String? = clean(raw)

    /** "Frangipani - Acoustic - Kaber Vasuki" with no artist tag → title + "Kaber Vasuki". */
    fun splitTitleAndArtist(title: String, artist: String?): Pair<String, String?> {
        if (artist != null) return title to artist
        val parts = title.split(" - ")
        if (parts.size < 2) return title to null
        return parts.dropLast(1).joinToString(" - ") to parts.last()
    }

    private val q = "\"“”‘’'`"
    private val nicknameDash = Regex("^[$q]([^$q]+)[$q]\\s*[-–—]\\s*(.+)$")
    private val wrappedQuotes = Regex("^[$q](.+)[$q]$")
    private val wrappedBrackets = Regex("^\\((.+)\\)$")
    private val digitDotSpace = Regex("(?<=\\b\\d)\\.\\s+(?=\\d\\b)")
    private val rolePrefix = Regex("^[(\\[](rap|rapper|rap vocals?|chorus|backing vocals?|vocals?|additional vocals?|music|lyrics?|lyricist|composer|singer|featuring|feat\\.?)[)\\]]\\s*(.+)$", RegexOption.IGNORE_CASE)

    /**
     * How a name is shown (album or artist): stray quotes and brackets around the whole name removed,
     * "Gana" - Ulaganathan → Gana Ulaganathan, "2. 0" → "2.0", spaces tidied. Real punctuation stays
     * ("A.R. Rahman", "10CM", "Gatta Kusthi 2"). Keys don't change (they use letters and digits only).
     */
    fun tidyName(raw: String): String {
        var s = raw.replace(Regex("\\s+"), " ").trim()
        nicknameDash.matchEntire(s)?.let { s = it.groupValues[1].trim() + " " + it.groupValues[2].trim() }
        repeat(2) {
            wrappedQuotes.matchEntire(s)?.let { m -> if (m.groupValues[1].none { it in q }) s = m.groupValues[1].trim() }
            wrappedBrackets.matchEntire(s)?.let { m -> if ('(' !in m.groupValues[1] && ')' !in m.groupValues[1]) s = m.groupValues[1].trim() }
        }
        s = digitDotSpace.replace(s, ".")
        return s.ifBlank { raw.trim() }
    }

    /** "(Rap) Joe" → ("Joe", "Rap"): a role written in front of the name is a role, not part of the name. */
    fun nameAndRole(raw: String): Pair<String, String?> {
        val t = tidyName(raw)
        val m = rolePrefix.matchEntire(t) ?: return t to null
        return tidyName(m.groupValues[2]) to m.groupValues[1].replaceFirstChar { it.uppercase() }
    }

    /** Up to two letters for a picture without a photo: from letters and digits only ("(Rap) Joe" → "J", "A.R. Rahman" → "AR"). */
    fun initials(name: String): String =
        nameAndRole(name).first.split(' ', '.', '-', '_').mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }.take(2).joinToString("").uppercase().ifEmpty { "?" }

    /** A simple key for comparing names: lower case, letters and digits only. */
    fun key(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }
}
