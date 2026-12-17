package com.cantus.player.data

import android.net.Uri
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * Decides which picture to show. Kept apart from the screens so every place (lists, player,
 * notification, widget) uses the same order:
 *
 *  Song:   your pick for the song → the file's own art → (only if the file has none) the album cover
 *          → placeholder
 *  Album:  your pick → saved cover → (online cover, saved on first show) → the songs' own art → placeholder
 *  Artist: your pick → saved photo → (online photo, saved on first show) → initials
 *
 * Each list is tried in order; if a picture can't be loaded the next one is used.
 */
object ArtResolver {
    /** Song id → album key, filled in by the library whenever albums are rebuilt. */
    val albumOf = MutableStateFlow<Map<Long, String>>(emptyMap())

    private var filesDir: File? = null
    fun init(dir: File) { filesDir = dir }

    private fun file(ref: ArtRef?): File? = ref?.let { r -> filesDir?.let { File(it, r.file) }?.takeIf { it.isFile } }

    /** The saved file, wrapped with its framing when you moved or zoomed it (see [Framed]). */
    private fun framed(ref: ArtRef?): Any? = file(ref)?.let { f -> if (ref!!.framing.isDefault) f else Framed(f, ref.framing) }

    fun embedded(songId: Long): Uri = Uri.parse("content://media/external/audio/media/$songId/albumart")
    fun mediaStoreAlbum(albumId: Long): Uri? = if (albumId > 0) Uri.parse("content://media/external/audio/albumart/$albumId") else null

    fun song(art: Map<String, ArtRef>, songId: Long, albumId: Long, albumKey: String? = albumOf.value[songId]): List<Any> {
        val own = art[ArtKeys.song(songId)]
        val album = albumKey?.let { art[ArtKeys.album(it)] }
        // Independent: changing the album's cover never changes a song that has its own art.
        // The album cover is only a fallback for a song whose file has no picture.
        return listOfNotNull(
            framed(own),
            mediaStoreAlbum(albumId),
            framed(album),
        ).distinct()
    }

    fun album(art: Map<String, ArtRef>, albumKey: String, online: String?, songAlbumIds: List<Long>): List<Any> {
        val saved = art[ArtKeys.album(albumKey)]
        return listOfNotNull(framed(saved), online.takeIf { saved == null }) + songAlbumIds.distinct().mapNotNull { mediaStoreAlbum(it) }.take(3)
    }

    fun artist(art: Map<String, ArtRef>, artistKey: String, online: String?): List<Any> {
        val saved = art[ArtKeys.artist(artistKey)]
        return listOfNotNull(framed(saved), online.takeIf { saved == null })
    }

    /** The one picture for the notification, lock screen and widget (a file or the file's own art). */
    fun songUri(art: Map<String, ArtRef>, songId: Long, albumId: Long): Uri? =
        song(art, songId, albumId).firstOrNull()?.pictureOnly()?.let { if (it is File) Uri.fromFile(it) else it as? Uri }

    /**
     * The picture behind a page: your chosen background (source "custom"), else the page's own picture ([pagePicture]).
     * Never the other way round: choosing a background doesn't touch the artist photo or album cover.
     */
    fun background(art: Map<String, ArtRef>, page: String, source: String, pagePicture: List<Any>): List<Any> = when (source) {
        "off", "plain" -> emptyList()
        "custom" -> listOfNotNull(file(art[ArtKeys.background(page)])).ifEmpty { pagePicture }
        else -> pagePicture
    }

    /** Artist keys as Discography uses them: the MusicBrainz id, or "name:" + the cleaned name. */
    fun artistKey(mbId: String?, name: String) = mbId ?: ("name:" + NameCleaner.key(name))

}
