package com.cantus.player.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Finds every song on the phone using Android's media database (MediaStore).
 * Names are cleaned with [NameCleaner] (if that setting is on) as they are read.
 */
object MusicScanner {

    /** Asks Android to look for new files first, so freshly copied songs show up. */
    fun requestSystemScan(context: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                context.contentResolver.call(MediaStore.AUTHORITY, "scan_volume", MediaStore.VOLUME_EXTERNAL_PRIMARY, null)
            }
        }
    }

    @Suppress("DEPRECATION") // DATA is still the simplest way to get the real file path.
    suspend fun scan(context: Context, cleanNames: Boolean, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): List<Song> =
        withContext(Dispatchers.IO) {
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            val bitrateColumn = "bitrate" // MediaStore.Audio.Media.BITRATE, Android 11+
            val projection = buildList {
                add(MediaStore.Audio.Media._ID); add(MediaStore.Audio.Media.TITLE); add(MediaStore.Audio.Media.ARTIST)
                add(MediaStore.Audio.Media.ALBUM); add(MediaStore.Audio.Media.ALBUM_ID); add(MediaStore.Audio.Media.DURATION)
                add(MediaStore.Audio.Media.SIZE); add(MediaStore.Audio.Media.MIME_TYPE); add(MediaStore.Audio.Media.DATA)
                add(MediaStore.Audio.Media.DISPLAY_NAME); add(MediaStore.Audio.Media.DATE_ADDED); add(MediaStore.Audio.Media.TRACK)
                add(MediaStore.Audio.Media.YEAR)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) add(bitrateColumn)
            }.toTypedArray()
            val songs = ArrayList<Song>()
            context.contentResolver.query(collection, projection, "${MediaStore.Audio.Media.DURATION} > 0", null, null)?.use { c ->
                val total = c.count
                val iId = c.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val iTitle = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val iArtist = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val iAlbum = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val iAlbumId = c.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
                val iDur = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val iSize = c.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
                val iMime = c.getColumnIndexOrThrow(MediaStore.Audio.Media.MIME_TYPE)
                val iData = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
                val iName = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
                val iAdded = c.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
                val iTrack = c.getColumnIndexOrThrow(MediaStore.Audio.Media.TRACK)
                val iYear = c.getColumnIndexOrThrow(MediaStore.Audio.Media.YEAR)
                val iBitrate = c.getColumnIndex(bitrateColumn)
                var done = 0
                while (c.moveToNext()) {
                    val id = c.getLong(iId)
                    val path = c.getString(iData) ?: continue
                    val fileName = c.getString(iName) ?: path.substringAfterLast('/')
                    val rawTitle = c.getString(iTitle)
                    val titleIsFileName = rawTitle == null || rawTitle == fileName.substringBeforeLast('.')
                    val rawArtist = c.getString(iArtist)
                    var title: String
                    var artist: String?
                    val album: String?
                    if (cleanNames) {
                        title = NameCleaner.cleanTitle(rawTitle ?: fileName.substringBeforeLast('.'), titleIsFileName) ?: fileName
                        artist = NameCleaner.cleanArtist(rawArtist)
                        val split = NameCleaner.splitTitleAndArtist(title, artist)
                        title = split.first; artist = split.second
                        album = NameCleaner.cleanAlbum(c.getString(iAlbum))
                    } else {
                        title = rawTitle ?: fileName
                        artist = rawArtist?.takeIf { it != "<unknown>" }
                        album = c.getString(iAlbum)
                    }
                    songs += Song(
                        id = id,
                        uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                        title = title,
                        artist = artist ?: "Unknown artist",
                        album = album,
                        albumId = c.getLong(iAlbumId),
                        durationMs = c.getLong(iDur),
                        sizeBytes = c.getLong(iSize),
                        format = AudioFormat.of(fileName, c.getString(iMime)),
                        path = path,
                        folder = path.substringBeforeLast('/'),
                        dateAddedSec = c.getLong(iAdded),
                        track = c.getInt(iTrack) % 1000,
                        year = c.getInt(iYear),
                        bitrate = if (iBitrate >= 0) c.getInt(iBitrate) else 0,
                    )
                    done++
                    if (done % 50 == 0) onProgress(done, total)
                }
                onProgress(done, total)
            }
            songs
        }
}
