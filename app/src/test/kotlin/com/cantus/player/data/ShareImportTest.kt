package com.cantus.player.data

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Share → Cantus: recognising what Pinterest, browsers and galleries send, and the pending search. */
class ShareImportTest {
    @Test fun findsTheLinkInPinterestShareText() {
        // Pinterest's "Share Pin link" text, as sent in EXTRA_TEXT.
        assertEquals(listOf("https://pin.it/4AbCdEf"), ShareLinks.urlsIn("Check out this Pin! https://pin.it/4AbCdEf."))
        assertEquals(listOf("https://in.pinterest.com/pin/123456789012345678/"), ShareLinks.urlsIn("marri\nhttps://in.pinterest.com/pin/123456789012345678/"))
        assertTrue(ShareLinks.urlsIn("no link here").isEmpty())
        assertTrue(ShareLinks.urlsIn(null).isEmpty())
    }

    @Test fun recognisesPinsShortLinksPicturesAndPages() {
        assertEquals(ShareLinks.Kind.PIN_SHORT, ShareLinks.kind("https://pin.it/4AbCdEf"))
        assertEquals(ShareLinks.Kind.PIN, ShareLinks.kind("https://www.pinterest.com/pin/99360735500167749/"))
        assertEquals(ShareLinks.Kind.PIN, ShareLinks.kind("https://in.pinterest.com/pin/99360735500167749/?utm_source=x"))
        assertEquals(ShareLinks.Kind.PIN, ShareLinks.kind("https://pinterest.co.uk/pin/99360735500167749/"))
        assertEquals(ShareLinks.Kind.IMAGE, ShareLinks.kind("https://i.pinimg.com/736x/a7/66/56/a766.jpg"))
        assertEquals(ShareLinks.Kind.IMAGE, ShareLinks.kind("https://example.org/pics/poster.WEBP"))
        assertEquals(ShareLinks.Kind.PAGE, ShareLinks.kind("https://www.pinterest.com/search/pins/?q=dhanush"))
        assertEquals(ShareLinks.Kind.PAGE, ShareLinks.kind("https://example.org/article"))
        // Look-alike hosts are not Pinterest.
        assertEquals(ShareLinks.Kind.PAGE, ShareLinks.kind("https://pinterest.com.evil.example/pin/123456/"))
        assertFalse(ShareLinks.isPinterestHost("notpinterest.com"))
    }

    @Test fun pinIdAndBiggerPicture() {
        assertEquals("99360735500167749", ShareLinks.pinId("https://www.pinterest.com/pin/99360735500167749/"))
        assertNull(ShareLinks.pinId("https://www.pinterest.com/ideas/"))
        assertEquals("https://i.pinimg.com/736x/a7/66/56/x.jpg", ShareLinks.largerPinimg("https://i.pinimg.com/236x/a7/66/56/x.jpg"))
        assertNull(ShareLinks.largerPinimg("https://i.pinimg.com/736x/a7/66/56/x.jpg"))
        assertNull(ShareLinks.largerPinimg("https://example.org/236x/x.jpg"))
    }

    @Test fun redirectsStayInsidePinterestOverHttps() {
        assertTrue(ShareLinks.redirectAllowed("https://api.pinterest.com/url_shortener/abc/redirect/"))
        assertTrue(ShareLinks.redirectAllowed("https://www.pinterest.com/pin/123456/"))
        assertFalse(ShareLinks.redirectAllowed("http://www.pinterest.com/pin/123456/"))
        assertFalse(ShareLinks.redirectAllowed("https://tracker.example/pin/123456/"))
    }

    @Test fun reportsNeverKeepQueryStrings() {
        assertEquals("https://www.pinterest.com/pin/123/", ShareLinks.redact("https://www.pinterest.com/pin/123/?token=SECRET&utm=1#frag"))
        assertEquals("", ShareLinks.redact(null))
    }

    @Test fun pendingSearchExpiresAfterADay() {
        val now = 10_000_000_000L
        val p = PendingImport("id", now - 60_000, "BACKGROUND", "song:42", "Aandipatti", "Song background (Now Playing)", "Aandipatti Dharmadurai", "picker")
        assertFalse(p.expired(now))
        assertTrue(p.copy(at = now - PendingImport.MAX_AGE - 1).expired(now))
    }

    @Test fun cropKeepsTheRightPart() {
        assertArrayEquals(intArrayOf(0, 0, 800, 600), CropMath.rect(800, 600, "Original", 0.5f))
        // Wide picture, square crop: sides are cut; position picks left / centre / right.
        assertArrayEquals(intArrayOf(0, 0, 600, 600), CropMath.rect(800, 600, "Square", 0f))
        assertArrayEquals(intArrayOf(100, 0, 600, 600), CropMath.rect(800, 600, "Square", 0.5f))
        assertArrayEquals(intArrayOf(200, 0, 600, 600), CropMath.rect(800, 600, "Square", 1f))
        // Tall picture, square crop: top and bottom are cut.
        assertArrayEquals(intArrayOf(0, 400, 600, 600), CropMath.rect(600, 1000, "Square", 1f))
        // 9:16 from a 1080 × 1080 square.
        assertArrayEquals(intArrayOf(236, 0, 607, 1080), CropMath.rect(1080, 1080, "Tall", 0.5f))
    }
}
