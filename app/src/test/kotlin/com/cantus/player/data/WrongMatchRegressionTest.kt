package com.cantus.player.data
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
/** The two wrong matches found while checking the 55-song retry (Dec 2026). */
class WrongMatchRegressionTest {
    @Test fun bracketNameIsNotComparedWithItself() {
        assertTrue(Matching.titleScore("Achacho Punnagai", "Love Pannu (Oru Punnagai Poove)") < Matching.MIN_TITLE)
    }
    @Test fun sameNameOtherMovieNoSingersIsRejected() {
        val s = Matching.score("Raasa Raasa", "K. S. Chithra, Hariharan", 275_000, 0, "Raasa Raasa", "M.M. Monissha", 258_000, null,
            albumAgrees = false, albumDisagrees = ReleaseKind.albumConflicts("Manasthan", "Raasa Raasa", "Vanmham"))
        assertTrue("score $s", s < Matching.ACCEPT)
    }
    @Test fun savedWrongMatchesFailTheRecheck() {
        fun info(t: String, album: String, artists: List<String>) = SongInfo("x", t, artists, emptyList(), null, album, null, null, null, null, null, null, null, emptyList(), emptyList(), 80, 0, false)
        assertFalse(ReleaseKind.stillTrusted("Raasa Raasa", "K. S. Chithra, Hariharan", "Manasthan", 275_000, info("Raasa Raasa", "Vanmham", listOf("M.M. Monissha"))))
        assertFalse(ReleaseKind.stillTrusted("Achacho Punnagai", "Mani Sharma", "Shahjahan", 268_000, info("Love Pannu (Oru Punnagai Poove)", "12 B", listOf("Harris Jayaraj"))))
        // A good one stays.
        assertTrue(ReleaseKind.stillTrusted("Thanjavoor Jillakkari", "Vedala Hemachandra, Saindhavi", "Sura", 321_000, info("Thanjavoor Jilla Kaari", "Suraa - EP", listOf("Karthik", "Rita"))))
        assertTrue(ReleaseKind.stillTrusted("Vena Vena", "Udit Narayan, Sadhana Sargam", "Vaseegara", 282_000, info("Venaam Vennam", "Vaseegara (Original Motion Picture Soundtrack) - EP", listOf("Sadhana Sargam", "Udit Narayan"))))
    }
}
