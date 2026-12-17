package com.cantus.player.data

import java.text.Normalizer

/**
 * Comparing song names fairly (no Android needed, so it is unit tested).
 *
 * Tamil film songs are written many ways in English letters: "Thaan" / "Than", "Kaattukuyilu" /
 * "Kattu Kuyilu", "Naanthandi" / "Naan Thaandi", "Sundhariye" / "Sundariye". [phonetic] folds those
 * spellings together. Tamil script keeps its vowel signs (they are part of the word).
 */
object Matching {
    /** Below this title likeness a result is never used, however well the artist or length fit. */
    const val MIN_TITLE = 72
    /** Overall score needed to use a result without asking you. */
    const val ACCEPT = 70

    /** Lower case, letters and digits only. Latin accents dropped (é → e); Tamil and other scripts kept whole. */
    fun key(s: String): String {
        val n = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
        val b = StringBuilder(n.length)
        for (c in n) {
            val t = Character.getType(c)
            val mark = t == Character.NON_SPACING_MARK.toInt() || t == Character.COMBINING_SPACING_MARK.toInt()
            when {
                Character.isLetterOrDigit(c) -> b.append(c)
                // A vowel sign after a Tamil (or other non-Latin) letter is part of the word; after a Latin letter it is an accent.
                mark && b.isNotEmpty() && b.last().code >= 0x0370 -> b.append(c)
            }
        }
        return Normalizer.normalize(b, Normalizer.Form.NFC)
    }

    private val phoneticRules = listOf(
        "zh" to "l", "ksh" to "ks", "x" to "ks", "q" to "k", "w" to "v",
        "th" to "t", "dh" to "d", "bh" to "b", "ph" to "p", "kh" to "k", "gh" to "g", "ch" to "c", "sh" to "s", "jh" to "j",
        "ee" to "i", "ii" to "i", "oo" to "u", "uu" to "u", "ou" to "u", "aa" to "a", "ey" to "e",
    )

    /** "Thalapathy" and "Thalapathi", "Kaaveri" and "Kaveri" end up the same. Only for English letters. */
    fun phonetic(s: String): String {
        var k = key(s)
        if (k.any { it.code >= 0x0370 }) return k // not written in English letters
        for ((a, b) in phoneticRules) k = k.replace(a, b)
        k = k.replace(Regex("(.)\\1+"), "$1") // tt → t, nn → n
        k = k.replace(Regex("y$"), "i").replace("h", "")
        return k
    }

    /** Edits needed to turn [a] into [b], where swapping two neighbouring letters counts as one ("Sachein" → "Sachien" = 1). */
    fun osaDistance(a: String, b: String): Int {
        val d = Array(a.length + 1) { IntArray(b.length + 1) }
        for (i in 0..a.length) d[i][0] = i
        for (j in 0..b.length) d[0][j] = j
        for (i in 1..a.length) for (j in 1..b.length) {
            val cost = if (a[i - 1] == b[j - 1]) 0 else 1
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + cost)
            if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = minOf(d[i][j], d[i - 2][j - 2] + 1)
        }
        return d[a.length][b.length]
    }

    /** Edit-distance likeness, 0–100. */
    fun similarity(a: String, b: String): Int {
        if (a.isEmpty() || b.isEmpty()) return 0
        if (a == b) return 100
        val d = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = d[0]; d[0] = i
            for (j in 1..b.length) {
                val tmp = d[j]
                d[j] = minOf(d[j] + 1, d[j - 1] + 1, prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return (100 - d[b.length] * 100 / maxOf(a.length, b.length)).coerceAtLeast(0)
    }

    /** "Aadi Pona (From "Atta Kathi")", "Song (feat. X)", "Song - Remastered" → "Aadi Pona", "Song". */
    fun plainTitle(s: String): String = s
        .replace(Regex("""\s*[(\[][^)\]]*(from|feat|ft\.|original motion|ost|version)[^)\]]*[)\]]""", RegexOption.IGNORE_CASE), "")
        .replace(Regex("""\s+-\s+(from|feat|remaster).*$""", RegexOption.IGNORE_CASE), "")
        .trim().ifBlank { s }

    /**
     * How alike two song titles are, 0–100, trying the spelling-folded form too.
     * "Kaaveri Aarum(Balleilakka)" also matches "Balleilakka": a name in brackets counts as another name for the song.
     */
    fun titleScore(mine: String, theirs: String): Int {
        val a = plainTitle(mine); val b = plainTitle(theirs)
        var best = maxOf(similarity(key(a), key(b)), similarity(phonetic(a), phonetic(b)))
        // Each side's names: the title without brackets, and each name in brackets. Only YOUR names are
        // compared with THEIR names (never a title with itself).
        val inBrackets = Regex("""[(\[]([^)\]]+)[)\]]""")
        fun names(t: String) = (listOf(t.replace(inBrackets, " ").trim()) + inBrackets.findAll(t).map { it.groupValues[1].trim() })
            .filter { phonetic(it).length >= 4 }
        for (x in names(a)) for (y in names(b)) best = maxOf(best, similarity(phonetic(x), phonetic(y)))
        return best
    }

    /** "Mano, Neeti Mohan & Tanvi Shah" → [Mano, Neeti Mohan, Tanvi Shah]. */
    fun splitArtists(s: String?): List<String> {
        if (s.isNullOrBlank() || s.equals("Unknown artist", true)) return emptyList()
        return s.split(Regex("""\s*(?:,|&|/|;|\+|\bfeat\.?|\bft\.?|\band\b|\bx\b)\s*""", RegexOption.IGNORE_CASE))
            .map { it.trim().trim('"', '\'', '-', ' ') }.filter { it.length >= 2 }
    }

    /**
     * How well the artists agree, 0–100: the share of your file's artists found among theirs.
     * "Yuvan" counts as "Yuvan Shankar Raja"; spelling differences are folded. null = your file has no artist.
     */
    fun artistScore(mine: String?, theirs: String): Int? {
        val a = splitArtists(mine).map { phonetic(it) }.filter { it.isNotEmpty() }
        if (a.isEmpty()) return null
        val b = splitArtists(theirs).map { phonetic(it) }.filter { it.isNotEmpty() }
        if (b.isEmpty()) return 0
        val whole = phonetic(theirs)
        val found = a.count { x -> whole.contains(x) || b.any { y -> y.contains(x) || x.contains(y) || similarity(x, y) >= 80 } }
        return found * 100 / a.size
    }

    /** Release years: same or a year apart helps a little; far apart hurts (when both are known). */
    fun yearAdjust(mine: Int, theirs: Int?): Int = when {
        mine <= 0 || theirs == null || theirs <= 0 -> 0
        kotlin.math.abs(mine - theirs) <= 1 -> 5
        kotlin.math.abs(mine - theirs) >= 4 -> -10
        else -> 0
    }

    /** Length agreement, 0–100 (30 s apart = 0). Unknown length = 60. */
    fun lengthScore(mine: Long, theirs: Long): Int =
        if (mine <= 0 || theirs <= 0) 60 else (100 - kotlin.math.abs(mine - theirs) / 300).toInt().coerceIn(0, 100)

    /**
     * The overall 0–100 score for one search result (before the album / version rules in [ReleaseKind]).
     * Titles that are too different score 0, so an unrelated song is never used.
     */
    fun score(title: String, artist: String?, lengthMs: Long, year: Int, cTitle: String, cArtist: String, cLengthMs: Long, cYear: Int?, albumAgrees: Boolean, albumDisagrees: Boolean = false): Int {
        val t = titleScore(title, cTitle)
        if (t < MIN_TITLE) return (t / 3)
        val a = artistScore(artist, cArtist)
        // Same name, but another movie AND none of your singers: almost always a different song.
        if (albumDisagrees && a == 0) return ((t * 0.45 + lengthScore(lengthMs, cLengthMs) * 0.30) - 20).toInt().coerceIn(0, 100)
        val len = lengthScore(lengthMs, cLengthMs)
        var s = when {
            a != null -> t * 0.45 + a * 0.25 + len * 0.30
            else -> t * 0.65 + len * 0.35
        }
        // Same movie on both sides: the singers in a file are often a different credit (composer, chorus), so artists matter less.
        if (albumAgrees && a != null && a < 50) s += (50 - a) * 0.25
        s += yearAdjust(year, cYear)
        // Your file names its singers, none of them appear, and nothing else (the movie) confirms it:
        // a same-titled song by someone else ("FRIENDS" by Marshmello vs "Friends" by Yoste). Never accepted automatically.
        if (a == 0 && !albumAgrees) s = minOf(s, ACCEPT - 5.0)
        return s.toInt().coerceIn(0, 100)
    }
}
