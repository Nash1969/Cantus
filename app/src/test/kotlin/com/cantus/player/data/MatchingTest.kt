package com.cantus.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MatchingTest {

    // ---- Tamil Unicode ----

    @Test fun tamilVowelSignsAreKept() {
        // "காதல்" (kaadhal): the vowel sign ா and the virama ் are part of the word.
        val k = Matching.key("காதல்")
        assertEquals("காதல்", k)
        assertNotEquals(Matching.key("கதல்"), k) // without the long ā it is a different word
    }

    @Test fun tamilComposedAndDecomposedFormsMatch() {
        val composed = "கொ"              // U+0BCA
        val decomposed = "கொ"      // U+0BC6 + U+0BBE
        assertEquals(Matching.key(composed), Matching.key(decomposed))
    }

    @Test fun latinAccentsAreDropped() {
        assertEquals("beyonce", Matching.key("Beyoncé"))
        assertEquals("arrahman", Matching.key("A. R. Rahman"))
    }

    // ---- English spellings of Tamil words ----

    @Test fun commonSpellingsFoldTogether() {
        assertEquals(Matching.phonetic("Style Style Thaan"), Matching.phonetic("Style Style Than"))
        assertEquals(Matching.phonetic("Endhira Logathu Sundhariye"), Matching.phonetic("Endhira Logathu Sundariye"))
        assertEquals(Matching.phonetic("Kaattukuyilu"), Matching.phonetic("Kattu Kuyilu"))
        assertEquals(Matching.phonetic("Thalapathy"), Matching.phonetic("Thalapathi"))
        assertEquals(Matching.phonetic("Dasavathaaram"), Matching.phonetic("Dhasavatharam"))
    }

    @Test fun transliteratedTitlesScoreHigh() {
        assertTrue(Matching.titleScore("Vena Vena", "Venaam Vennam") >= Matching.MIN_TITLE)
        assertTrue(Matching.titleScore("Singakutty Naanthandi", "Singakutty Naan Thaandi") >= 90)
    }

    @Test fun namesInBracketsCountAsTheSameSong() {
        assertEquals(100, Matching.titleScore("Silambattam (Thamizhanna Naan Oru)", "Silambattam"))
        assertEquals(100, Matching.titleScore("Ulaga Nayagan", "Ulaga Nayagan (Come Dance With Me)"))
        assertTrue(Matching.titleScore("Kaaveri Aarum(Balleilakka)", "Balleilakka") >= 90)
    }

    @Test fun fromMovieNotesAreIgnored() {
        assertEquals(100, Matching.titleScore("Endhira Logathu Sundariye", "Endhira Logathu Sundariye (From \"2. 0\")"))
    }

    // ---- Never use an unrelated song ----

    @Test fun differentSongsWithSameSingersAndLengthAreRejected() {
        // Same singers and the exact length, but another song: must stay below the accept line.
        val s = Matching.score("Raasa Raasa", "K. S. Chithra, Hariharan", 275_000, 0, "Manmatha Raasa", "K. S. Chithra & Hariharan", 275_000, null, albumAgrees = false)
        assertTrue("score $s", s < Matching.ACCEPT)
        val t = Matching.score("Dole Dole Than", "Ranjith, Suchithra", 283_000, 2007, "Never Say Never", "Ranjith", 283_000, 2007, albumAgrees = false)
        assertTrue("score $t", t < Matching.ACCEPT)
    }

    @Test fun sameSongIsAccepted() {
        val s = Matching.score("Mona Gasolina", "Mano, Neeti Mohan & Tanvi Shah", 361_000, 2014, "Mona Gasolina", "A.R. Rahman, Mano, Neeti Mohan, Tanvi Shah & Madhan Karky", 323_000, 2014, albumAgrees = true)
        assertTrue("score $s", s >= Matching.ACCEPT)
    }

    // ---- Several artists, different roles ----

    @Test fun multipleArtistsAreSplit() {
        assertEquals(listOf("Mano", "Neeti Mohan", "Tanvi Shah"), Matching.splitArtists("Mano, Neeti Mohan & Tanvi Shah"))
        assertEquals(listOf("Anirudh", "Mervin Solomon"), Matching.splitArtists("Anirudh feat. Mervin Solomon"))
        assertTrue(Matching.splitArtists("Unknown artist").isEmpty())
    }

    @Test fun artistScoreIsTheShareOfYourArtistsFound() {
        // File lists singers; the store lists the composer first. Both singers are there.
        assertEquals(100, Matching.artistScore("Udit Narayan, Sadhana Sargam", "Sadhana Sargam & Udit Narayan"))
        // A shortened name still counts.
        assertEquals(100, Matching.artistScore("Yuvan", "Yuvan Shankar Raja"))
        // One of two singers found.
        assertEquals(50, Matching.artistScore("Vijay Prakash, Unknown Person", "Vijay Prakash"))
        assertNull(Matching.artistScore("Unknown artist", "Anyone"))
    }

    // ---- Same title, different albums ----

    @Test fun duplicateTitlesPreferTheRightMovie() {
        val right = Matching.score("Soppana Sundari", "Yuvan Shankar Raja", 224_000, 2016, "Soppana Sundari", "Yuvan Shankar Raja", 224_000, 2016, albumAgrees = true)
        val wrong = Matching.score("Soppana Sundari", "Yuvan Shankar Raja", 224_000, 2016, "Soppana Sundari", "Lanka Prabhu Praveen", 271_000, 2023, albumAgrees = false)
        assertTrue(right > wrong)
        assertTrue("wrong $wrong", wrong < Matching.ACCEPT)
    }

    @Test fun yearsHelpOrHurt() {
        assertEquals(5, Matching.yearAdjust(2007, 2008))
        assertEquals(-10, Matching.yearAdjust(2007, 1983))
        assertEquals(0, Matching.yearAdjust(0, 1983))
        assertEquals(0, Matching.yearAdjust(2007, null))
    }

    @Test fun lengthScore() {
        assertEquals(100, Matching.lengthScore(200_000, 200_000))
        assertEquals(0, Matching.lengthScore(200_000, 240_000))
        assertEquals(60, Matching.lengthScore(0, 240_000))
    }

    @Test fun unknownArtistUsesTitleAndLengthOnly() {
        val s = Matching.score("Catch the Train", "Unknown artist", 314_000, 0, "Catch the Train", "Paul the Neighbour", 156_000, null, false)
        assertFalse("score $s", s >= Matching.ACCEPT) // 2½ minutes shorter: another recording
    }
}
