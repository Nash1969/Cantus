package com.cantus.player.ui

import com.cantus.player.data.AudioFormat
import com.cantus.player.data.ReleaseInfo
import com.cantus.player.data.ReleaseKind
import com.cantus.player.data.ReleaseTrack
import com.cantus.player.data.Song
import com.cantus.player.data.SongInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for the album / artist problems in the 12 Dec 2026 screenshots. */
class LibraryBuilderTest {

    /** Android's Uri can't be made in plain unit tests; the builder never reads it, so it is left empty. */
    private fun song(id: Long, title: String, artist: String, album: String?, year: Int = 0, track: Int = 0): Song {
        val unsafe = Class.forName("sun.misc.Unsafe").getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val s = unsafe.javaClass.getMethod("allocateInstance", Class::class.java).invoke(unsafe, Song::class.java) as Song
        fun set(name: String, v: Any?) = Song::class.java.getDeclaredField(name).apply { isAccessible = true }.set(s, v)
        set("id", id); set("title", title); set("artist", artist); set("album", album); set("year", year); set("track", track)
        set("format", AudioFormat.values().first()); set("path", "/m/$title.mp3"); set("folder", "/m")
        return s
    }

    private fun info(title: String, release: String?, relId: String?, artists: List<String> = listOf("X"), type: String? = null, cover: String? = null, date: String? = null) =
        SongInfo("r-$title", title, artists, emptyList(), relId, release, type, date, null, 1, 10, null, null, emptyList(), emptyList(), 90, 0, false, source = "iTunes", coverUrl = cover)

    // ---- Duplicate albums ----

    @Test fun sacheinAndSachienAreOneAlbum() {
        val songs = listOf(song(1, "Gundu Manga Thoppukkulle", "Jassie Gift", "Sachein", 2005), song(2, "Vaadi Vaadi", "Vijay", "Sachien", 2005))
        val a = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap())
        assertEquals(1, a.size)
        assertEquals(2, a.first().songs.size)
    }

    @Test fun kanthaswamyOrKandasamyIsOneAlbum() {
        val songs = listOf(song(1, "Allegra Allegra", "Rita", "Kanthaswamy", 2009), song(2, "Excuse Me Mr.Kanthaswamy", "Vikram", "Kanthaswamy (or) Kandasamy", 2008))
        val a = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap())
        assertEquals(1, a.size)
        assertEquals("Kanthaswamy", a.first().title)
    }

    @Test fun sameNameDifferentFilmsStayApart() {
        val songs = listOf(song(1, "Old Song", "Ilaiyaraaja", "Padikkathavan", 1985), song(2, "Raangi Rangamma", "Mani Sharma", "Padikkathavan", 2009))
        val a = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap())
        assertEquals(2, a.size)
        assertNotEquals(a[0].key, a[1].key)
    }

    @Test fun reReleaseDateDoesNotSplitAMovie() {
        // Found on the emulator: iTunes dates an old album by its digital re-release, which must not split it.
        val songs = listOf(song(1, "Vasantha Mullai", "Karthik", "Pokkiri", 2007), song(2, "Aadungada", "Naveen", "Pokkiri", 0), song(3, "Dole Dole", "Ranjith", "Pokkiri", 2007))
        val info = mapOf(1L to info("Vasantha Mullai", "Pokkiri", "it:7", date = "2014-03-01"), 2L to info("Aadungada", "Pokkiri", "it:8", date = "2007-01-12"))
        assertEquals(1, LibraryBuilder.buildAlbums(songs, info, emptyMap()).size)
    }

    @Test fun wrongYearTagDoesNotSplitWhenSameSoundtrack() {
        // Found on the emulator: "Yamma Yamma" is tagged 2025, "Mun Andhi" 2011; both are on the 2011 "7 Aum Arivu" soundtrack.
        val songs = listOf(song(1, "Mun Andhi", "Karthik", "7 Aam Arivu", 2011), song(2, "Yamma Yamma", "SPB", "7 Aum Arivu", 2025))
        val ost = { t: String -> info(t, "7 Aum Arivu", "mb-1", type = "Soundtrack", date = "2011-09-22") }
        assertEquals(1, LibraryBuilder.buildAlbums(songs, mapOf(1L to ost("Mun Andhi"), 2L to ost("Yamma Yamma")), emptyMap()).size)
    }

    @Test fun twoFilmsWithOneNameStayApartEvenWhenBothMatched() {
        val songs = listOf(song(1, "Old", "Ilaiyaraaja", "Padikkathavan", 1985), song(2, "New", "Mani Sharma", "Padikkathavan", 2009))
        val i = mapOf(1L to info("Old", "Padikkathavan", "r1", date = "1985-01-01"), 2L to info("New", "Padikkathavan", "r2", date = "2009-01-01"))
        assertEquals(2, LibraryBuilder.buildAlbums(songs, i, emptyMap()).size)
    }

    @Test fun similarButDifferentMoviesStayApart() {
        val songs = listOf(song(1, "A", "X", "Saamy", 2003), song(2, "B", "Y", "Saamy Square", 2018))
        assertEquals(2, LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap()).size)
    }

    // ---- Compilations must not give an album its track list or cover ----

    private val dhanushDhamaka = ReleaseInfo(
        "it:1", "Dhanush Dhamaka", "Various Artists", "2014-07-09", null, "Album",
        listOf(ReleaseTrack(1, "Innum Konjam Naeram (From \"Maryan\")", 0, "a"), ReleaseTrack(2, "Why This Kolaveri Di (From \"3\")", 0, "b"),
            ReleaseTrack(3, "Otha Sollaala (From \"Aadukalam\")", 0, "c")), true, "https://img/dhanush.jpg", "iTunes",
    )

    @Test fun compilationIsRecognisedByStructure() {
        assertTrue(ReleaseKind.isCompilationRelease("Dhanush Dhamaka", "Various Artists"))
        assertTrue(ReleaseKind.isCompilationRelease("The Karuthu Tapes", "Sony", listOf("Manidhi (From \"Iraivi\")", "Ore Kana (From \"Guru\")")))
        assertTrue(ReleaseKind.isCompilationRelease("The Golden Era", null, songTitle = "Kaadhal Vaithu (From \"Deepavali\")"))
        assertFalse(ReleaseKind.isCompilationRelease("Pokkiri (Original Motion Picture Soundtrack)", "Mani Sharma", listOf("Vasantha Mullai", "Aadungada")))
        assertFalse(ReleaseKind.isCompilationRelease("Evolve", "Imagine Dragons", songTitle = "Believer"))
        // A movie song's own single is not a compilation (found on the emulator, 12 Dec 2026).
        assertFalse(ReleaseKind.isCompilationRelease("Vaathi Coming (From \"Master\") - Single", "Anirudh Ravichander", songTitle = "Vaathi Coming (From \"Master\")"))
        assertFalse(ReleaseKind.isCompilationRelease("2.0 (Tamil) [Original Motion Picture Soundtrack] - Single", "A.R. Rahman", songTitle = "Endhira Logathu Sundariye (From \"2. 0\")"))
        assertFalse(ReleaseKind.isCompilationRelease("Aaku Paaku (Love Version) [From \"Think Indie\"] - Single", "X", songTitle = "Aaku Paaku (Love Version) [From \"Think Indie\"]"))
        assertTrue(ReleaseKind.isCompilationRelease("Whistle Podu", "Various Artists", songTitle = "Onnu Rendu"))
        assertTrue(ReleaseKind.isCompilationRelease("Rockstar Anirudh Special", "Anirudh", songTitle = "Yennai Maatrum Kadhale (From \"Naanum Rowdy Dhaan\")"))
    }

    @Test fun albumThreeDoesNotUseDhanushDhamaka() {
        val s = song(1, "Come on Girls", "Anirudh", "3", 2012)
        val i = info("Come on Girls (From \"3\")", "Dhanush Dhamaka", "it:1", cover = "https://img/dhanush.jpg")
        val a = LibraryBuilder.buildAlbums(listOf(s), mapOf(1L to i), mapOf("it:1" to dhanushDhamaka)).single()
        assertEquals("3", a.title)
        assertNull("no compilation track list", a.releaseId)
        assertNull("no compilation cover", a.coverUrl)
        assertFalse(a.verified)
    }

    @Test fun realSoundtrackIsUsed() {
        val ost = ReleaseInfo("it:2", "Pokkiri (Original Motion Picture Soundtrack)", "Mani Sharma", "2007-01-01", null, "Album",
            listOf(ReleaseTrack(1, "Vasantha Mullai", 0, "a"), ReleaseTrack(2, "Aadungada", 0, "b")), true, "https://img/pokkiri.jpg", "iTunes")
        val a = LibraryBuilder.buildAlbums(listOf(song(1, "Vasantha Mullai", "Karthik", "Pokkiri", 2007)), mapOf(1L to info("Vasantha Mullai", ost.title, "it:2")), mapOf("it:2" to ost)).single()
        assertEquals("it:2", a.releaseId)
        assertEquals("https://img/pokkiri.jpg", a.coverUrl)
        assertTrue(a.verified)
    }

    @Test fun singleOfOneSongIsReplacedByTheFoundSoundtrack() {
        val single = ReleaseInfo("it:3", "Paththavaikkum (From \"Devara Part 1\")", "Anirudh", "2024", null, "Single", listOf(ReleaseTrack(1, "Paththavaikkum", 0, "a")), true, null, "iTunes")
        val ost = ReleaseInfo("it:4", "Devara Part 1 (Original Motion Picture Soundtrack)", "Anirudh", "2024", null, "Album",
            listOf(ReleaseTrack(1, "Fear Song", 0, "x"), ReleaseTrack(2, "Paththavaikkum", 0, "y"), ReleaseTrack(3, "Daavudi", 0, "z")), true, null, "iTunes")
        val s = song(1, "Paththavaikkum", "Anirudh", "Devara Part 1", 2024)
        val a = LibraryBuilder.buildAlbums(listOf(s), mapOf(1L to info("Paththavaikkum (From \"Devara Part 1\")", single.title, "it:3", type = "Single")),
            mapOf("it:3" to single, "it:4" to ost), albumReleases = mapOf(LibraryBuilder.buildAlbums(listOf(s), emptyMap(), emptyMap()).single().key to "it:4")).single()
        assertEquals("it:4", a.releaseId)
        assertEquals(3, a.totalTracks)
    }

    @Test fun singleNamedSongDashMovieBelongsToTheMovie() {
        assertEquals("3", ReleaseKind.movieFromSingle("Why this kolaveri di", "Why This Kolaveri Di - 3"))
        assertNull(ReleaseKind.movieFromSingle("Believer", "Evolve"))
    }

    @Test fun nonFilmAlbumStays() {
        val evolve = ReleaseInfo("it:5", "Evolve", "Imagine Dragons", "2017", null, "Album", (1..12).map { ReleaseTrack(it, "T$it", 0, "$it") }, true, "https://img/evolve.jpg", "iTunes")
        val a = LibraryBuilder.buildAlbums(listOf(song(1, "Believer", "Imagine Dragons", "Evolve", 2017)), mapOf(1L to info("Believer", "Evolve", "it:5", listOf("Imagine Dragons"))), mapOf("it:5" to evolve)).single()
        assertEquals("Evolve", a.title); assertTrue(a.verified)
    }

    // ---- Duplicate artists ----

    @Test fun artistSpellingsAndShortNamesMerge() {
        val songs = listOf(
            song(1, "A", "Anirudh", "Ethir Neechal", 2013), song(2, "B", "Anirudh Ravichander", "Ethir Neechal", 2013),
            song(3, "C", "Anthony Daasan", "Romeo Juliet", 2015), song(4, "D", "Anthony Dasan", "Romeo Juliet", 2015),
        )
        val albums = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap())
        val alias = LibraryBuilder.aliasMap(songs, emptyMap(), albums)
        assertEquals(LibraryBuilder.artistKey("Anirudh Ravichander", alias), LibraryBuilder.artistKey("Anirudh", alias))
        assertEquals(LibraryBuilder.artistKey("Anthony Daasan", alias), LibraryBuilder.artistKey("Anthony Dasan", alias))
    }

    @Test fun songEvidenceLinksShortName() {
        val s = song(1, "Kannazhaga", "Andrea", null)
        val i = info("Kannazhaga", "3", "it:9", artists = listOf("Andrea Jeremiah", "Dhanush"))
        val alias = LibraryBuilder.aliasMap(listOf(s), mapOf(1L to i), emptyList())
        assertEquals(LibraryBuilder.artistKey("Andrea Jeremiah", alias), LibraryBuilder.artistKey("Andrea", alias))
    }

    @Test fun sharedFirstNameWithoutEvidenceStaysApart() {
        val songs = listOf(song(1, "A", "Karthik", "Album One", 2010), song(2, "B", "Karthik Raja", "Album Two", 2012))
        val alias = LibraryBuilder.aliasMap(songs, emptyMap(), LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap()))
        assertNotEquals(LibraryBuilder.artistKey("Karthik Raja", alias), LibraryBuilder.artistKey("Karthik", alias))
    }

    // ---- Your corrections ----

    @Test fun mergeJoinsTheChosenAlbumEvenAcrossYears() {
        val songs = listOf(song(1, "A", "X", "Padikkathavan", 2009), song(2, "B", "Y", "Padikkathavan", 1985))
        val apart = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap())
        assertEquals(2, apart.size)
        val target = apart.first { 1L in it.songs.map { s -> s.id } }
        val merged = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap(), moves = mapOf(2L to "Padikkathavan\u0001" + target.key))
        assertEquals(1, merged.size)
        assertEquals(target.key, merged.single().key) // the album keeps its id (its cover and movie text stay)
    }

    @Test fun moveToANewAlbumSplitsIt() {
        val songs = listOf(song(1, "Raangi Rangamma", "Mani Sharma", "Padikkathavan"), song(2, "Oru Kili", "Ilaiyaraaja", "Padikkathavan"))
        val a = LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap(), moves = mapOf(2L to "Padikkathavan (1985)\u0001"))
        assertEquals(2, a.size)
        assertTrue(a.any { it.title == "Padikkathavan (1985)" && it.songs.single().id == 2L })
    }

    @Test fun undoneMoveGoesBack() {
        val songs = listOf(song(1, "A", "X", "Sachein", 2005), song(2, "B", "Y", "Sachien", 2005))
        assertEquals(1, LibraryBuilder.buildAlbums(songs, emptyMap(), emptyMap(), moves = emptyMap()).size)
    }

    @Test fun samePersonAndSeparateOverrideTheRules() {
        val alias = mapOf("anirudh" to "Anirudh Ravichander")
        // Automatic: joined.
        assertEquals(LibraryBuilder.artistKey("Anirudh Ravichander", alias), LibraryBuilder.artistKey("Anirudh", alias))
        // You separated "Anirudh": apart, whatever the rules say.
        assertNotEquals(LibraryBuilder.artistKey("Anirudh Ravichander", alias, apart = setOf("anirudh")), LibraryBuilder.artistKey("Anirudh", alias, apart = setOf("anirudh")))
        // You said "Karthik" is "Karthik Raja": joined, though no rule would.
        val same = mapOf("karthik" to "Karthik Raja")
        assertEquals(LibraryBuilder.artistKey("Karthik Raja", emptyMap(), same), LibraryBuilder.artistKey("Karthik", emptyMap(), same))
    }

    // ---- Matching: same title by someone else ----

    @Test fun sameTitleOtherArtistIsNotAccepted() {
        val s = com.cantus.player.data.Matching.score("FRIENDS", "Marshmello, Anne-Marie", 201_000, 2018, "Friends", "Yoste", 201_000, 2022, albumAgrees = false)
        assertTrue("score $s", s < com.cantus.player.data.Matching.ACCEPT)
    }
}
