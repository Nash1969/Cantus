package com.cantus.player.ui

/**
 * Discography sort and "show" choices. Artists and Albums each keep their own (saved in Settings), so changing one
 * never changes the other. Every choice uses data Cantus really has; nothing is guessed.
 */
object DiscoFilters {
    val artistSorts = listOf("NAME_AZ" to "Name A–Z", "NAME_ZA" to "Name Z–A", "MOST_SONGS" to "Most songs", "LEAST_SONGS" to "Least songs",
        "MOST_PLAYED" to "Most played", "RECENT_PLAYED" to "Recently played", "RECENT_ADDED" to "Recently added")
    val artistShows = listOf("ALL" to "All artists", "COMPOSERS" to "Composers", "SINGERS" to "Singers only", "PHOTO" to "Has a photo", "NO_PHOTO" to "No photo", "BIO" to "Has an About text", "NO_BIO" to "No About text")
    val albumSorts = listOf("NAME_AZ" to "Name A–Z", "NAME_ZA" to "Name Z–A", "YEAR_NEW" to "Year, newest first", "YEAR_OLD" to "Year, oldest first",
        "MOST_ON_DEVICE" to "Most songs on phone", "LEAST_ON_DEVICE" to "Fewest songs on phone", "MOST_PLAYED" to "Most played", "RECENT_ADDED" to "Recently added")
    val albumShows = listOf("ALL" to "All albums", "COMPLETE" to "Complete (every song on phone)", "INCOMPLETE" to "Some songs missing", "UNVERIFIED" to "Track list not checked",
        "SINGLES" to "Singles", "COVER" to "Has a cover", "NO_COVER" to "No cover")

    /** Facts about one artist that the filters need (from Cantus's own data). */
    data class ArtistFacts(val plays: Int, val lastPlayed: Long, val added: Long, val hasPhoto: Boolean, val hasBio: Boolean)
    data class AlbumFacts(val plays: Int, val added: Long, val hasCover: Boolean)

    fun artists(list: List<Artist>, sort: String, show: String, facts: (Artist) -> ArtistFacts): List<Artist> {
        val f = list.associateWith(facts)
        val shown = list.filter { a ->
            val x = f.getValue(a)
            when (show) {
                "COMPOSERS" -> a.role.contains("Composer")
                "SINGERS" -> !a.role.contains("Composer")
                "PHOTO" -> x.hasPhoto; "NO_PHOTO" -> !x.hasPhoto
                "BIO" -> x.hasBio; "NO_BIO" -> !x.hasBio
                else -> true
            }
        }
        val byName = compareBy<Artist> { sortKey(it.name) }
        return when (sort) {
            "NAME_ZA" -> shown.sortedWith(byName.reversed())
            "MOST_SONGS" -> shown.sortedWith(compareByDescending<Artist> { it.songs.size }.then(byName))
            "LEAST_SONGS" -> shown.sortedWith(compareBy<Artist> { it.songs.size }.then(byName))
            "MOST_PLAYED" -> shown.sortedWith(compareByDescending<Artist> { f.getValue(it).plays }.then(byName))
            "RECENT_PLAYED" -> shown.sortedWith(compareByDescending<Artist> { f.getValue(it).lastPlayed }.then(byName))
            "RECENT_ADDED" -> shown.sortedWith(compareByDescending<Artist> { f.getValue(it).added }.then(byName))
            else -> shown.sortedWith(byName)
        }
    }

    fun albums(list: List<Album>, sort: String, show: String, facts: (Album) -> AlbumFacts): List<Album> {
        val f = list.associateWith(facts)
        val shown = list.filter { a ->
            when (show) {
                "COMPLETE" -> a.verified && a.songs.size >= a.totalTracks
                "INCOMPLETE" -> a.verified && a.songs.size < a.totalTracks
                "UNVERIFIED" -> !a.verified
                "SINGLES" -> a.verified && a.totalTracks in 1..2
                "COVER" -> f.getValue(a).hasCover; "NO_COVER" -> !f.getValue(a).hasCover
                else -> true
            }
        }
        val byName = compareBy<Album> { sortKey(it.title) }
        // Albums without a known year go last in year order (never a made-up year).
        fun year(a: Album) = a.year?.take(4)?.toIntOrNull()
        return when (sort) {
            "NAME_ZA" -> shown.sortedWith(byName.reversed())
            "YEAR_NEW" -> shown.sortedWith(compareBy<Album> { year(it) == null }.thenByDescending { year(it) ?: 0 }.then(byName))
            "YEAR_OLD" -> shown.sortedWith(compareBy<Album> { year(it) == null }.thenBy { year(it) ?: 0 }.then(byName))
            "MOST_ON_DEVICE" -> shown.sortedWith(compareByDescending<Album> { it.songs.size }.then(byName))
            "LEAST_ON_DEVICE" -> shown.sortedWith(compareBy<Album> { it.songs.size }.then(byName))
            "MOST_PLAYED" -> shown.sortedWith(compareByDescending<Album> { f.getValue(it).plays }.then(byName))
            "RECENT_ADDED" -> shown.sortedWith(compareByDescending<Album> { f.getValue(it).added }.then(byName))
            else -> shown.sortedWith(byName)
        }
    }

    /** Sorting by name ignores leading punctuation and case ("'Aakko'" sorts under A), without changing the shown name. */
    fun sortKey(name: String): String = name.trimStart { !it.isLetterOrDigit() }.lowercase()

    /** The A–Z index letter for a name: A–Z, or '#' for numbers, symbols and other scripts. */
    fun letterOf(name: String): Char = sortKey(name).firstOrNull()?.uppercaseChar()?.let { if (it in 'A'..'Z') it else '#' } ?: '#'

    /** First position of each letter in [names] (already sorted A–Z or Z–A). */
    fun firstIndex(names: List<String>): Map<Char, Int> {
        val m = HashMap<Char, Int>()
        names.forEachIndexed { i, n -> m.putIfAbsent(letterOf(n), i) }
        return m
    }
}
