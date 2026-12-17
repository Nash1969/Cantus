package com.cantus.player.ui

import com.cantus.player.data.ArtCandidate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerFilterTest {
    private fun c(w: Int, h: Int) = ArtCandidate("$w$h", "t", "f", "Openverse", "x", w, h)

    @Test fun shapes() {
        assertEquals("Square", shapeOf(c(600, 600)))
        assertEquals("Portrait", shapeOf(c(1080, 1350)))
        assertEquals("Landscape", shapeOf(c(1280, 720)))
        assertEquals(null, shapeOf(c(0, 0))) // size unknown: only under All
    }

    @Test fun filters() {
        assertTrue(matchesShape(c(0, 0), "All"))
        assertFalse(matchesShape(c(0, 0), "Square"))
        assertTrue(matchesShape(c(2000, 3000), "HD"))
        assertFalse(matchesShape(c(600, 600), "HD"))
        assertTrue(matchesShape(c(900, 1400), "Portrait"))
    }
}
