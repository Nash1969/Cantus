package com.cantus.player.ui

import com.cantus.player.data.Matching
import com.cantus.player.data.NameCleaner
import com.cantus.player.data.ReleaseInfo
import com.cantus.player.data.ReleaseKind
import com.cantus.player.data.Song
import com.cantus.player.data.SongInfo

/**
 * Builds Discography's albums and artists from the songs on the phone and their song info.
 * Kept apart from the ViewModel (no Android needed) so the rules are unit tested.
 *
 * Albums are movies (or the real album / single for non-film songs). Rules:
 *  - The album NAME comes from the movie ("(From "X")", "Song - X" singles), else the matched release, else the file's
 *    album tag. A compilation is never the album when a better name exists.
 *  - Different spellings of one movie are one album ("Sachein"/"Sachien", "Kanthaswamy (or) Kandasamy"),
 *    but only when the years don't disagree — two different films with the same name stay apart.
 *  - The TRACK LIST and COVER come only from a verified release: not a compilation (by name OR structure),
 *    and its name agrees with the album. Otherwise the album shows just your songs (no borrowed track list or cover).
 */
object LibraryBuilder {

    /** A group of album names that are the same movie. */
    private class Cluster(val id: String) {
        val keys = HashSet<String>()
        /** The soundtracks its songs are matched to (not compilations). */
        val releases = HashSet<String>()
        val years = HashSet<Int>()
        val names = LinkedHashMap<String, Int>()
        val songs = ArrayList<Song>()
    }

    /** Name used for comparing album names: no brackets, no soundtrack notes, doubled letters and h folded. */
    fun albumKey(name: String): String =
        Matching.phonetic(ReleaseKind.cleanAlbum(name).replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), " ").trim().ifBlank { name })

    /** The album id Cantus has always used (so saved covers, movie texts and picks keep pointing at the right album). */
    fun legacyKey(name: String): String =
        NameCleaner.key(name.replace(Regex("""\s*[(\[][^)\]]*[)\]]"""), " ").trim().ifBlank { name }).replace(Regex("(.)\\1+"), "$1").replace("h", "")

    private fun close(a: String, b: String): Boolean {
        if (a == b) return true
        if (a.length < 5 || b.length < 5 || a[0] != b[0]) return false
        return Matching.osaDistance(a, b) <= (if (minOf(a.length, b.length) >= 9) 2 else 1)
    }

    fun buildAlbums(
        songs: List<Song>,
        info: Map<Long, SongInfo>,
        releases: Map<String, ReleaseInfo>,
        /** Album key → a soundtrack release found for it by an album search ("none" = looked, nothing). */
        albumReleases: Map<String, String> = emptyMap(),
        /** Your corrections: song id → "album name\u0001album key to join" (from Merge / Move songs). */
        moves: Map<Long, String> = emptyMap(),
    ): List<Album> {
        val clusters = ArrayList<Cluster>()
        fun place(s: Song, name: String, year: Int?) {
            val keys = ReleaseKind.alternativeNames(name).map { albumKey(it) }.filter { it.isNotEmpty() }
            // The soundtrack this song is matched to (a compilation doesn't count).
            val rel = info[s.id]?.takeIf { it.releaseGroupType != "Compilation" && !ReleaseKind.isCompilation(it.releaseTitle, it.artists) }?.let { i -> i.releaseTitle?.let { albumKey(it) + "@" + (i.releaseDate?.take(4) ?: "?") } }
            val c = clusters.firstOrNull { c ->
                keys.any { k -> c.keys.any { ck -> close(k, ck) } } && (
                    // Matched to the same soundtrack: the same film, even if a file's year tag is wrong.
                    (rel != null && rel in c.releases) ||
                    // Otherwise: same name but years far apart = a different film (e.g. two "Padikkathavan").
                    year == null || c.years.isEmpty() || c.years.any { kotlin.math.abs(it - year) <= 1 })
            } ?: Cluster("album:" + legacyKey(name)).also { clusters += it }
            c.keys += keys; year?.let { c.years += it }; rel?.let { c.releases += it }
            c.names.merge(name, 1, Int::plus)
            c.songs += s
        }
        for (s in songs) {
            if (s.id in moves) continue
            val name = ReleaseKind.albumName(s.album, info[s.id]) ?: continue
            // Only the year in YOUR file can separate two films (online release dates are often re-release dates).
            place(s, name, s.validYear.takeIf { it > 0 })
        }
        // Two clusters may share an id (same first name, different years): give the later ones a year suffix.
        fun keysOf(list: List<Cluster>): List<String> {
            val seen = HashMap<String, Int>()
            return list.map { c -> val n = seen.merge(c.id, 1, Int::plus)!!; if (n == 1) c.id else c.id + "-" + (c.years.minOrNull() ?: n) }
        }
        // Your corrections: join the album you chose (by its key), or start the album you named.
        val byKey = clusters.zip(keysOf(clusters)).associate { (c, k) -> k to c }
        val newAlbums = HashMap<String, Cluster>()
        for (s in songs) {
            val m = moves[s.id] ?: continue
            val name = m.substringBefore('\u0001'); val target = m.substringAfter('\u0001', "")
            val c = byKey[target]
            if (c != null) { c.songs += s; c.names.merge(name, 0, Int::plus) }
            else {
                // A new album you named: its own album (never folded back into a similar name); songs you moved to
                // the same name stay together.
                val n = newAlbums.getOrPut(name.trim().lowercase()) { Cluster("album:" + legacyKey(name) + "-yours").also { clusters += it } }
                n.names.merge(name, 1, Int::plus); n.songs += s
            }
        }
        val finalKeys = keysOf(clusters)
        return clusters.mapIndexed { idx, c ->
            val key = finalKeys[idx]
            val title = c.names.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key.length }).first().key
                .let { com.cantus.player.data.NameCleaner.tidyName(ReleaseKind.alternativeNames(it).first()) }
            val names = c.names.keys.flatMap { ReleaseKind.alternativeNames(it) }
            fun agrees(releaseTitle: String?) = releaseTitle != null && names.any { ReleaseKind.albumAgrees(it, "", releaseTitle) }
            fun usable(id: String): Boolean {
                val r = releases[id]
                if (r != null) return r.type != "Compilation" && !ReleaseKind.isCompilationRelease(r.title, r.artist, r.tracks.map { it.title }) && agrees(r.title)
                // Not downloaded yet: judge by what the song info says about it.
                val i = c.songs.firstNotNullOfOrNull { s -> info[s.id]?.takeIf { it.releaseId == id } } ?: return false
                return i.releaseGroupType != "Compilation" && !ReleaseKind.isCompilation(i.releaseTitle, i.artists) && agrees(i.releaseTitle)
            }
            val counted = c.songs.mapNotNull { info[it.id]?.releaseId }.groupingBy { it }.eachCount()
            val found = albumReleases[key]?.takeIf { it != "none" }
            // Most of your songs' release, if verified; prefer a real album over a single of one song.
            val rel = counted.keys.filter { usable(it) }
                .sortedWith(compareByDescending<String> { counted[it] ?: 0 }.thenByDescending { (releases[it]?.tracks?.size ?: 0) > 2 })
                .firstOrNull()
                ?.let { id -> if ((releases[id]?.type == "Single" || (releases[id]?.tracks?.size ?: 99) <= 2) && found != null && usable(found)) found else id }
                ?: found?.takeIf { usable(it) }
            val r = rel?.let { releases[it] }
            val i = c.songs.firstNotNullOfOrNull { s -> info[s.id]?.takeIf { it.releaseId == rel && rel != null } }
            val local = c.songs.first()
            val fileYear = c.songs.map { it.validYear }.filter { it > 0 }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
            val year = (r?.date ?: i?.releaseDate)?.take(4) ?: fileYear?.toString()
            // Cover: the verified release's, or a song's own matched cover only when that song's release IS this album.
            val cover = r?.coverUrl ?: c.songs.firstNotNullOfOrNull { s ->
                info[s.id]?.takeIf { it.releaseGroupType != "Compilation" && agrees(it.releaseTitle) }?.coverUrl
            }
            Album(
                key = key,
                title = title,
                artist = r?.artist?.takeUnless { Regex("""various artists""", RegexOption.IGNORE_CASE).containsMatchIn(it) }
                    ?: i?.artists?.joinToString(", ") ?: local.artist,
                year = year,
                songs = c.songs.sortedWith(compareBy({ info[it.id]?.takeIf { x -> x.releaseId == rel && rel != null }?.trackNumber ?: it.track }, { it.title })),
                releaseId = rel,
                totalTracks = maxOf(r?.tracks?.size ?: i?.trackCount ?: c.songs.size, c.songs.size),
                coverUrl = cover,
                names = names.distinct(),
                verified = rel != null && r != null,
            )
        }.sortedBy { it.title.lowercase() }
    }

    // ---------------- Artists ----------------

    /**
     * One artist per person, whatever the spelling: "Anthony Daasan" = "Anthony Dasan" (spelling folded),
     * and a short name is the full name when the evidence says so: "Anirudh" = "Anirudh Ravichander" when a song
     * credits "Anirudh" in its file and "Anirudh Ravichander" online, or both appear on the same album.
     * People who merely share a first name ("Karthik" vs "Karthik Raja") stay apart without such evidence.
     */
    fun aliasMap(songs: List<Song>, info: Map<Long, SongInfo>, albums: List<Album>): Map<String, String> {
        val alias = HashMap<String, String>()
        // 1. Song evidence: the file says "Anirudh", the matched info says "Anirudh Ravichander".
        for (s in songs) {
            val i = info[s.id] ?: continue
            val file = Matching.splitArtists(s.artist)
            for (f in file) for (m in i.artists) {
                val fk = Matching.phonetic(f); val mk = Matching.phonetic(m)
                if (fk.isEmpty() || mk.isEmpty() || fk == mk) continue
                val ft = f.trim().split(Regex("\\s+")); val mt = m.trim().split(Regex("\\s+"))
                if (ft.size < mt.size && mt.take(ft.size).map { Matching.phonetic(it) } == ft.map { Matching.phonetic(it) }) alias[NameCleaner.key(f)] = m.trim()
            }
        }
        // 2. Album evidence: a one-word name and exactly one longer name starting with it, on the same album.
        for (a in albums) {
            val names = a.songs.flatMap { s -> (info[s.id]?.artists ?: emptyList()) + Matching.splitArtists(s.artist) }.map { it.trim() }.distinct()
            for (short in names.filter { !it.contains(' ') && it.length >= 4 }) {
                val longer = names.filter { it.contains(' ') && Matching.phonetic(it.substringBefore(' ')) == Matching.phonetic(short) }
                if (longer.size == 1) alias.putIfAbsent(NameCleaner.key(short), longer.first())
            }
        }
        return alias
    }

    /** The key two spellings of one artist share. */
    fun artistKey(name: String, alias: Map<String, String>, same: Map<String, String> = emptyMap(), apart: Set<String> = emptySet()): String {
        val k = NameCleaner.key(name)
        // Your corrections win over the automatic rules.
        same[k]?.let { if (NameCleaner.key(it) != k) return artistKey(it, alias, emptyMap(), apart) }
        if (k in apart) return "apart:$k"
        return Matching.phonetic(alias[k] ?: name).ifEmpty { k }
    }
}
