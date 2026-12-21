package com.cantus.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FramingTest {
    private val eps = 0.01f

    @Test fun defaultCoversAndCentres() {
        // A 2000×1000 picture in a 500×500 square: scaled to 1000×500, centred → 250 px cut on each side.
        val f = Framing.DEFAULT
        assertEquals(0.5f, FramingMath.scale(2000f, 1000f, 500f, 500f, f), eps)
        val (ox, oy) = FramingMath.offset(2000f, 1000f, 500f, 500f, f)
        assertEquals(-250f, ox, eps); assertEquals(0f, oy, eps)
    }

    @Test fun freePositionNotOnlyTopCentreBottom() {
        // x = 0.3 shows 30 % of the way from the left edge — any value, not just three choices.
        val (ox, _) = FramingMath.offset(2000f, 1000f, 500f, 500f, Framing(x = 0.3f))
        assertEquals(-150f, ox, eps)
    }

    @Test fun dragMovesBothWaysAndStopsAtEdges() {
        val start = Framing(zoom = 2f) // 2000×1000 in 500×500 at zoom 2 → 2000×1000 drawn: spare −1500 × −500
        val right = FramingMath.drag(start, 150f, 0f, 2000f, 1000f, 500f, 500f)
        assertEquals(0.4f, right.x, eps) // finger right → picture right → more of its left side
        val down = FramingMath.drag(start, 0f, 50f, 2000f, 1000f, 500f, 500f)
        assertEquals(0.4f, down.y, eps)
        val far = FramingMath.drag(start, 99_999f, -99_999f, 2000f, 1000f, 500f, 500f)
        assertEquals(0f, far.x, eps); assertEquals(1f, far.y, eps)
    }

    @Test fun zoomShrinksVisiblePart() {
        val all = FramingMath.visible(1000f, 1000f, 1f, Framing.DEFAULT)
        val zoomed = FramingMath.visible(1000f, 1000f, 1f, Framing(zoom = 2f))
        assertEquals(1000f, all[2], eps)
        assertEquals(500f, zoomed[2], eps)
        assertEquals(250f, zoomed[0], eps) // centred
    }

    @Test fun sameFramingSameResultOnAnyScreenSize() {
        // The framing is stored as fractions: a phone and a tablet with the same shape show the same part.
        val f = Framing(x = 0.2f, y = 0.7f, zoom = 1.6f)
        val small = FramingMath.visible(3000f, 2000f, 412f / 917f, f)
        val big = FramingMath.visible(3000f, 2000f, 824f / 1834f, f)
        for (i in 0..3) assertEquals(small[i], big[i], 0.5f)
    }

    @Test fun fitShowsWholePicture() {
        val v = FramingMath.visible(2000f, 1000f, 1f, Framing(fit = true))
        assertEquals(2000f, v[2], eps); assertEquals(1000f, v[3], eps)
    }

    @Test fun legacyAlignMapsToY() {
        assertEquals(0f, Framing.fromAlign("top").y, eps)
        assertEquals(0.5f, Framing.fromAlign("centre").y, eps)
        assertEquals(1f, Framing.fromAlign("bottom").y, eps)
        // Old backgrounds without a framing keep their old position.
        assertEquals(1f, PageBg(align = "bottom").framing.y, eps)
        assertEquals(0.3f, PageBg(align = "bottom", frame = Framing(y = 0.3f)).framing.y, eps)
    }

    @Test fun clampKeepsValuesSane() {
        val c = Framing(x = -1f, y = 3f, zoom = 40f).clamped()
        assertEquals(0f, c.x, eps); assertEquals(1f, c.y, eps); assertEquals(Framing.MAX_ZOOM, c.zoom, eps)
        assertTrue(Framing.DEFAULT.isDefault)
    }

    @Test fun framedUnwraps() {
        val f = java.io.File("x.jpg")
        assertEquals(f, Framed(f, Framing(x = 0.1f)).pictureOnly())
        assertEquals(0.1f, Framed(f, Framing(x = 0.1f)).framingOrNull()!!.x, eps)
        assertEquals(null, f.framingOrNull())
    }

    @Test fun resumeQueueWindowKeepsCurrentSong() {
        val ids = (1L..5000L).toList()
        val (q, i) = ResumeStore.window(ids, 1500)
        assertEquals(ResumeStore.MAX_QUEUE, q.size)
        assertEquals(1501L, q[i]) // index 1500 = song 1501
        val (small, j) = ResumeStore.window(listOf(5L, 6L, 7L), 2)
        assertEquals(listOf(5L, 6L, 7L), small); assertEquals(2, j)
        assertTrue(ResumePoint(1, 238_000, 240_000, "", emptyList(), 0, 0).finished)
    }
}
