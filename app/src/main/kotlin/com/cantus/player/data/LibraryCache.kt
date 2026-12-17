package com.cantus.player.data

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

/**
 * Remembers the last list of songs (files/library.json), so Cantus shows your music
 * straight away when it opens, and refreshes the list quietly in the background.
 */
object LibraryCache {
    private fun file(context: Context) = File(context.filesDir, "library.json")

    suspend fun load(context: Context): List<Song>? = withContext(Dispatchers.IO) {
        runCatching {
            val f = file(context); if (!f.exists()) return@runCatching null
            val a = JSONArray(f.readText())
            List(a.length()) { i ->
                val o = a.getJSONArray(i)
                val id = o.getLong(0)
                Song(
                    id = id, uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id),
                    title = o.getString(1), artist = o.getString(2), album = o.optString(3).ifEmpty { null }, albumId = o.getLong(4),
                    durationMs = o.getLong(5), sizeBytes = o.getLong(6), format = runCatching { AudioFormat.valueOf(o.getString(7)) }.getOrDefault(AudioFormat.OTHER),
                    path = o.getString(8), folder = o.getString(8).substringBeforeLast('/'), dateAddedSec = o.getLong(9),
                    track = o.getInt(10), year = o.getInt(11), bitrate = o.getInt(12),
                )
            }
        }.getOrNull()
    }

    suspend fun save(context: Context, songs: List<Song>) = withContext(Dispatchers.IO) {
        runCatching {
            val a = JSONArray()
            for (s in songs) a.put(JSONArray(listOf(s.id, s.title, s.artist, s.album ?: "", s.albumId, s.durationMs, s.sizeBytes, s.format.name, s.path, s.dateAddedSec, s.track, s.year, s.bitrate)))
            val tmp = File(context.filesDir, "library.json.tmp")
            tmp.writeText(a.toString())
            tmp.renameTo(file(context))
        }
    }
}
