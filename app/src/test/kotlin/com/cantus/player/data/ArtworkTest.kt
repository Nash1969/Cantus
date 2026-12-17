package com.cantus.player.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ArtworkTest {

    // ---- Picture checks (invalid / corrupted images are refused) ----

    @Test fun recognisesSupportedPictures() {
        assertEquals("image/jpeg", ImageCheck.mimeOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())))
        assertEquals("image/png", ImageCheck.mimeOf(byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)))
        assertEquals("image/webp", ImageCheck.mimeOf("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray(Charsets.ISO_8859_1)))
        assertEquals("image/gif", ImageCheck.mimeOf("GIF89a".toByteArray()))
    }

    @Test fun refusesNonPictures() {
        assertNull(ImageCheck.mimeOf("<html><body>Not found</body></html>".toByteArray()))
        assertNull(ImageCheck.mimeOf(ByteArray(0)))
        assertNull(ImageCheck.mimeOf(byteArrayOf(0xFF.toByte(), 0xD8.toByte()))) // cut-off JPEG header
    }

    @Test fun refusesTinyOrHugePictures() {
        assertTrue(ImageCheck.sizeOk(600, 600))
        assertTrue(!ImageCheck.sizeOk(1, 1))       // tracking pixel
        assertTrue(!ImageCheck.sizeOk(40, 600))
        assertTrue(!ImageCheck.sizeOk(20_000, 600))
    }

    @Test fun sameBytesSameName() {
        val a = ImageCheck.sha256("picture".toByteArray())
        assertEquals(a, ImageCheck.sha256("picture".toByteArray()))
        assertNotEquals(a, ImageCheck.sha256("picture2".toByteArray()))
        assertEquals(64, a.length)
    }

    // ---- Which picture is shown (manual picks win; a song's pick doesn't touch its album) ----

    private lateinit var dir: File

    private fun ref(kind: ArtKind, entity: String, name: String, manual: Boolean): ArtRef {
        val f = File(dir, "artwork/${kind.folder}/$name.jpg").apply { parentFile!!.mkdirs(); writeText(name) }
        return ArtRef(kind, entity, "artwork/${kind.folder}/${f.name}", null, "Test", 600, 600, "image/jpeg", f.length(), name, manual, 0, 0)
    }

    @Before fun setUp() {
        dir = Files.createTempDirectory("cantus-art").toFile()
        ArtResolver.init(dir)
    }

    private fun names(l: List<Any>) = l.filterIsInstance<File>().map { it.nameWithoutExtension }

    @Test fun songPickComesFirst() {
        val art = mapOf(
            ArtKeys.song(7) to ref(ArtKind.SONG, "7", "song-pick", manual = true),
            ArtKeys.album("album:pokkiri") to ref(ArtKind.ALBUM, "album:pokkiri", "album-pick", manual = true),
        )
        assertEquals(listOf("song-pick", "album-pick"), names(ArtResolver.song(art, 7, 0, "album:pokkiri")))
    }

    @Test fun songUsesAlbumPickWhenItHasNone() {
        val art = mapOf(ArtKeys.album("album:pokkiri") to ref(ArtKind.ALBUM, "album:pokkiri", "album-pick", manual = true))
        assertEquals("album-pick", names(ArtResolver.song(art, 8, 0, "album:pokkiri")).first())
    }

    @Test fun songPickDoesNotChangeTheAlbum() {
        val art = mapOf(
            ArtKeys.song(7) to ref(ArtKind.SONG, "7", "song-pick", manual = true),
            ArtKeys.album("album:pokkiri") to ref(ArtKind.ALBUM, "album:pokkiri", "album-auto", manual = false),
        )
        assertEquals(listOf("album-auto"), names(ArtResolver.album(art, "album:pokkiri", null, emptyList())))
        // Another song of the same album keeps the album's cover.
        assertTrue("song-pick" !in names(ArtResolver.song(art, 9, 0, "album:pokkiri")))
    }

    @Test fun savedPictureBeatsOnlineAndNeedsNoDownload() {
        val art = mapOf(ArtKeys.artist("name:arrahman") to ref(ArtKind.ARTIST, "name:arrahman", "photo", manual = false))
        val l = ArtResolver.artist(art, "name:arrahman", "https://example.org/photo.jpg")
        assertEquals(1, l.size) // the online address isn't even offered: nothing to download
        assertEquals("photo", (l.first() as File).nameWithoutExtension)
    }

    @Test fun onlineIsUsedOnlyWhenNothingIsSaved() {
        assertEquals(listOf<Any>("https://example.org/photo.jpg"), ArtResolver.artist(emptyMap(), "name:x", "https://example.org/photo.jpg"))
    }

    @Test fun missingFileFallsBack() {
        val r = ref(ArtKind.SONG, "7", "gone", manual = true)
        File(dir, r.file).delete() // e.g. deleted by hand: shows the next choice instead of a blank
        val art = mapOf(ArtKeys.song(7) to r, ArtKeys.album("a") to ref(ArtKind.ALBUM, "a", "album-pick", manual = true))
        assertEquals(listOf("album-pick"), names(ArtResolver.song(art, 7, 0, "a")))
    }

    // ---- Page backgrounds never change the page's own picture ----

    @Test fun backgroundUsesThePagesOwnPictureByDefault() {
        val own = listOf<Any>("https://example.org/artist.jpg")
        assertEquals(own, ArtResolver.background(emptyMap(), "artist:x", "art", own))
    }

    @Test fun customBackgroundIsSeparateFromTheArtistPhoto() {
        val art = mapOf(
            ArtKeys.artist("name:x") to ref(ArtKind.ARTIST, "name:x", "photo", manual = true),
            ArtKeys.background("artist:x") to ref(ArtKind.BACKGROUND, "artist:x", "bg", manual = true),
        )
        assertEquals(listOf("bg"), names(ArtResolver.background(art, "artist:x", "custom", ArtResolver.artist(art, "name:x", null))))
        // The artist photo is still the photo.
        assertEquals(listOf("photo"), names(ArtResolver.artist(art, "name:x", null)))
    }

    @Test fun missingCustomBackgroundFallsBackToThePagePicture() {
        assertEquals(listOf<Any>("p"), ArtResolver.background(emptyMap(), "album:a", "custom", listOf("p")))
    }

    @Test fun offAndPlainShowNoPicture() {
        assertTrue(ArtResolver.background(emptyMap(), "album:a", "off", listOf("p")).isEmpty())
        assertTrue(ArtResolver.background(emptyMap(), "album:a", "plain", listOf("p")).isEmpty())
    }
}
