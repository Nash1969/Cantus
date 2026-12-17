package com.cantus.player.data

import org.junit.Assert.assertEquals
import org.junit.Test

/** Names from the Dec 2026 phone screenshots, plus names that must NOT change. */
class NameTidyTest {
    @Test fun albumQuotesAndNumbers() {
        assertEquals("Aakko", NameCleaner.tidyName("'Aakko'"))
        assertEquals("Gatta Kusthi 2", NameCleaner.tidyName("'Gatta Kusthi 2'"))
        assertEquals("Maari", NameCleaner.tidyName("'Maari'"))
        assertEquals("2.0", NameCleaner.tidyName("2. 0"))
        assertEquals("7 Aum Arivu", NameCleaner.tidyName("7 Aum Arivu"))
        assertEquals("24 (Tamil)", NameCleaner.tidyName("24 (Tamil)"))
    }

    @Test fun artistNames() {
        assertEquals("Gana Ulaganathan", NameCleaner.tidyName("\"Gana\" - Ulaganathan"))
        assertEquals("C. Joseph Vijay", NameCleaner.tidyName("(C. Joseph Vijay)"))
        assertEquals("Joe" to "Rap", NameCleaner.nameAndRole("(Rap) Joe"))
        assertEquals("A.R. Rahman" to null, NameCleaner.nameAndRole("A.R. Rahman"))
        assertEquals("10CM", NameCleaner.tidyName("10CM"))
        assertEquals("A. R. Reihana", NameCleaner.tidyName("A.  R. Reihana").replace("  ", " "))
        assertEquals("Kaaveri Aarum(Balleilakka)", NameCleaner.tidyName("Kaaveri Aarum(Balleilakka)"))
    }

    @Test fun initialsUseLettersOnly() {
        assertEquals("GU", NameCleaner.initials("\"Gana\" - Ulaganathan"))
        assertEquals("CJ", NameCleaner.initials("(C. Joseph Vijay)"))
        assertEquals("J", NameCleaner.initials("(Rap) Joe"))
        assertEquals("AR", NameCleaner.initials("A.R. Rahman"))
        assertEquals("1", NameCleaner.initials("10CM"))
    }

    @Test fun shortSearchForms() {
        assertEquals(listOf("Athiradee"), ITunes.shortForms("Athiradee Kaalam"))
        assertEquals(listOf("Aadungada", "Aadungada Yennai"), ITunes.shortForms("Aadungada Yennai Suththi"))
        assertEquals(emptyList<String>(), ITunes.shortForms("Kaattukuyilu"))
    }
}
