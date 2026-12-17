package com.cantus.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseKindTest {

    @Test fun tamilAlbumIsNotTreatedAsADub() {
        // "2.0 (Tamil)" is the original soundtrack of a Tamil song: no penalty.
        assertEquals(80, ReleaseKind.adjust(80, "Endhira Logathu Sundhariye", "2.0", "Endhira Logathu Sundariye", "2.0 (Tamil) [Original Motion Picture Soundtrack]"))
    }

    @Test fun otherLanguageDubIsPenalised() {
        val s = ReleaseKind.adjust(80, "Mona Gasolina", "Lingaa", "Mona Gasolina", "Lingaa (Hindi) [Original Motion Picture Soundtrack]")
        assertTrue("score $s", s < 80)
    }

    @Test fun remixIsTheWrongVersion() {
        assertTrue(ReleaseKind.wrongVersion("Paakathey Paakathey", "Paakaadhae Paakaadhae (Slowed Reverb)", null))
        assertFalse(ReleaseKind.wrongVersion("Some Song (Remix)", "Some Song (Remix)", null))
    }

    @Test fun anotherVersionInYourFileMayMatchAReprise() {
        assertFalse(ReleaseKind.wrongVersion("Muththa Mazhai (Chinmayi Version)", "Muththa Mazhai (Reprise)", "Thug Life"))
        // …but still not a remix.
        assertTrue(ReleaseKind.wrongVersion("Muththa Mazhai (Chinmayi Version)", "Muththa Mazhai (Remix)", null))
    }

    @Test fun compilationsAreRecognised() {
        assertTrue(ReleaseKind.isCompilation("Hits of Vijay"))
        assertTrue(ReleaseKind.isCompilation("Jalsa Pannungada - Youth Hits"))
        assertTrue(ReleaseKind.isCompilation("A. R. Rahman Vibration", listOf("A.R. Rahman")))
        assertFalse(ReleaseKind.isCompilation("Pokkiri"))
    }

    @Test fun albumAgreementIgnoresSpellingAndSoundtrackNotes() {
        assertTrue(ReleaseKind.albumAgrees("Dasavathaaram", "Ulaga Nayagan", "Dhasavathaaram (Original Motion Picture Soundtrack)"))
        assertTrue(ReleaseKind.albumAgrees("Sura", "Thanjavoor Jilla Kaari", "Suraa - EP"))
        assertTrue(ReleaseKind.albumAgrees("Chennai 600028", "Jalsa (From \"Chennai-600028\")", "Jalsa Pannungada - Youth Hits"))
        assertFalse(ReleaseKind.albumAgrees("Manasthan", "Raasa Raasa", "Kingston (Original Motion Picture Soundtrack) - EP"))
    }

    @Test fun shortenedTitleNeedsMovieAndLength() {
        // Same movie, same length to the second: "Jalsa" is "Jalsa Pannungada".
        assertTrue(ReleaseKind.prefixBoost(20, "Jalsa Pannungada", "Jalsa (From \"Chennai-600028\")", true, 237_000, 237_000) >= Matching.ACCEPT)
        // Different movie: no.
        assertEquals(20, ReleaseKind.prefixBoost(20, "Jalsa Pannungada", "Jalsa", false, 237_000, 237_000))
        // Length 10 s apart: no.
        assertEquals(20, ReleaseKind.prefixBoost(20, "Jalsa Pannungada", "Jalsa", true, 237_000, 247_000))
    }

    @Test fun albumNamePrefersTheMovie() {
        val info = SongInfo("x", "Thanjavoor Jilla Kaari (From \"Suraa\")", emptyList(), emptyList(), null, "Hits of Vijay", null, null, null, null, null, null, null, emptyList(), emptyList(), 80, 0, false)
        assertEquals("Suraa", ReleaseKind.albumName("Sura", info))
    }
}
