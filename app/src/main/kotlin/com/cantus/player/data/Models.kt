package com.cantus.player.data

import android.net.Uri

/**
 * Audio formats, ordered from best to lowest quality.
 * The order is used for the coloured badges and to pick the best copy of a duplicate song.
 */
enum class AudioFormat(val label: String, val lossless: Boolean, val tier: Int) {
    WAV("WAV", true, 0),
    FLAC("FLAC", true, 1),
    ALAC("ALAC", true, 2),
    OPUS("OPUS", false, 3),
    M4A("M4A", false, 4),
    OGG("OGG", false, 5),
    MP3("MP3", false, 6),
    OTHER("AUDIO", false, 7);

    companion object {
        /** Works out the format from the file name (most reliable) or the MIME type. */
        fun of(fileName: String?, mime: String?): AudioFormat {
            val ext = fileName?.substringAfterLast('.', "")?.lowercase().orEmpty()
            return when (ext) {
                "wav", "wave" -> WAV
                "flac" -> FLAC
                "opus" -> OPUS
                "m4a", "aac", "mp4", "3gp" -> M4A
                "ogg", "oga" -> OGG
                "mp3" -> MP3
                else -> when {
                    mime == null -> OTHER
                    "flac" in mime -> FLAC
                    "wav" in mime -> WAV
                    "opus" in mime -> OPUS
                    "ogg" in mime -> OGG
                    "mp4" in mime || "aac" in mime -> M4A
                    "mpeg" in mime -> MP3
                    else -> OTHER
                }
            }
        }
    }
}

/** One song on the phone. Names are already cleaned by [NameCleaner]. */
data class Song(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String?,
    val albumId: Long,
    val durationMs: Long,
    val sizeBytes: Long,
    val format: AudioFormat,
    /** Full file path, e.g. /storage/emulated/0/Music/SPOTIFLAC/song.flac */
    val path: String,
    /** Folder path, e.g. /storage/emulated/0/Music/SPOTIFLAC */
    val folder: String,
    val dateAddedSec: Long,
    val track: Int,
    val year: Int,
    val bitrate: Int,
) {
    val folderName: String get() = folder.substringAfterLast('/')
    /** Folder path without the storage part: "/Music/SPOTIFLAC". */
    val shortFolder: String get() = shortPath(folder)
    val fileName: String get() = path.substringAfterLast('/')
    /** The file's year if it is believable (1900 to next year); else 0. "2047" in a tag is a typo, not a year. The tag itself is never changed. */
    val validYear: Int get() = year.takeIf { it in 1900..(java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 1) } ?: 0
}

/** "/storage/emulated/0/Music/X" → "/Music/X". */
fun shortPath(path: String): String =
    path.replace(Regex("^/storage/emulated/\\d+"), "").replace(Regex("^/storage/[^/]+"), "").ifBlank { "/" }

data class Folder(
    val path: String,
    val songs: List<Song>,
) {
    val name: String get() = path.substringAfterLast('/')
    val sizeBytes: Long get() = songs.sumOf { it.sizeBytes }
    val durationMs: Long get() = songs.sumOf { it.durationMs }
}

data class Playlist(
    val id: Long,
    val name: String,
    val songIds: List<Long>,
    val createdAt: Long,
)

/** A favourite part of a song: plays from [startMs] to [endMs]. */
data class Gem(
    val id: Long,
    val songId: Long,
    val startMs: Long,
    val endMs: Long,
    val label: String,
)

/**
 * Your own changes to a song's info, kept inside Cantus (cantus.json). The music file and its tags are never
 * changed; null fields keep what the file says.
 */
data class SongEdit(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val year: Int? = null,
    val track: Int? = null,
) {
    val isEmpty get() = title == null && artist == null && album == null && year == null && track == null
    fun applyTo(s: Song): Song = s.copy(title = title ?: s.title, artist = artist ?: s.artist, album = album ?: s.album, year = year ?: s.year, track = track ?: s.track)
}

/** What the full player shows (one at a time, never artwork and a background together). */
enum class PlayerVisual(val label: String) {
    ARTWORK("Artwork only"), BACKGROUND("Background only"), MINIMAL("Minimal");
    companion object { fun of(name: String?): PlayerVisual? = entries.firstOrNull { it.name == name } }
}

/** One time a song was listened to (used for statistics). */
data class PlayEvent(val songId: Long, val at: Long, val listenedMs: Long)

/** Song info from MusicBrainz, saved on the phone after the first lookup. */
data class SongInfo(
    val recordingId: String,
    val title: String,
    val artists: List<String>,
    val artistIds: List<String>,
    val releaseId: String?,
    val releaseTitle: String?,
    val releaseGroupType: String?,
    val releaseDate: String?,
    val label: String?,
    val trackNumber: Int?,
    val trackCount: Int?,
    val isrc: String?,
    val language: String?,
    val composers: List<String>,
    val lyricists: List<String>,
    val score: Int,
    val checkedAt: Long,
    /** True when you picked this match yourself in "Find the right match". */
    val manual: Boolean = false,
    /** Where the info came from: MusicBrainz or iTunes. */
    val source: String = "MusicBrainz",
    /** Album cover from iTunes (MusicBrainz covers come from Cover Art Archive). */
    val coverUrl: String? = null,
)

/** One track of a MusicBrainz release (album). */
data class ReleaseTrack(val number: Int, val title: String, val lengthMs: Long, val recordingId: String)

data class ReleaseInfo(
    val id: String,
    val title: String,
    val artist: String,
    val date: String?,
    val label: String?,
    val type: String?,
    val tracks: List<ReleaseTrack>,
    val hasCover: Boolean,
    val coverUrl: String? = null,
    val source: String = "MusicBrainz",
)

data class ArtistInfo(
    val id: String, val name: String, val disambiguation: String?, val area: String?, val type: String?,
    /** From Wikidata (only when "Artist photos from Wikidata" is on). */
    val description: String? = null,
    val imageUrl: String? = null,
    val wikidataId: String? = null,
    /** A few sentences from Wikipedia. */
    val about: String? = null,
)

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** "1 h 06 min", "48 min", "3 min 21 s". */
fun formatLongDuration(ms: Long): String {
    val totalMin = ms / 60_000
    val h = totalMin / 60
    val m = totalMin % 60
    return when {
        h > 0 -> "$h h %02d min".format(m)
        totalMin > 0 -> "$m min"
        else -> "${ms / 1000} s"
    }
}

fun formatSize(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%d KB".format(bytes / (1L shl 10))
    else -> "$bytes B"
}

/** "4:39 • 30.7 MB" — the line under every song name. */
fun Song.infoLine(): String = formatDuration(durationMs) + " • " + formatSize(sizeBytes)

/** "1 song", "12 songs". */
fun songCount(n: Int): String = if (n == 1) "1 song" else "$n songs"

/** "About the movie" for an album: Wikipedia article name, its first sentences and short description. about = null: no article found. */
data class MovieAbout(val title: String, val about: String?, val description: String?, val checkedAt: Long)

/** What one automatic song-info look-up tried (kept for the report and for "why wasn't it found?"). */
data class MatchAttempt(
    val at: Long,
    /** The searches sent, e.g. "iTunes: Vena Vena Vaseegara". */
    val queries: List<String>,
    val providers: List<String>,
    /** Best result seen: "Title — Album — Artists (iTunes)". */
    val best: String?,
    val bestScore: Int,
    /** Plain-words reason when nothing was good enough. */
    val reason: String,
    val matched: Boolean,
)

/**
 * A correction you made to how the library is grouped (merge albums, move songs, same person, separate names).
 * Kept so it can be listed and undone in More → Source health and song info → Song info → Your corrections. Your music files never change.
 */
data class Correction(
    val id: Long,
    val at: Long,
    /** MERGE_ALBUM, MOVE_SONGS, SAME_ARTIST or SEPARATE_ARTIST. */
    val kind: String,
    val title: String,
    val detail: String,
    /** Songs whose album changed, with the album choice they had before (null = automatic). */
    val before: Map<Long, String?> = emptyMap(),
    /** Artist name keys this correction touched. */
    val names: List<String> = emptyList(),
)

/**
 * A page's background (artist, album or playlist page). [source]: "art" (the page's own picture), "custom"
 * (a picture you chose, saved as a BACKGROUND picture), "plain" (theme colours) or "off".
 * The page's own picture (artist photo, album cover) is never changed by this.
 */
/**
 * One page's background: which picture ([source] art / custom / plain / off), its look (dim, blur, black-and-white,
 * [saturation] 0–1.5, [gradient] = how much darker towards the bottom, 0–1.5) and where it sits ([frame];
 * null = the old Top / Centre / Bottom [align]).
 */
data class PageBg(
    val source: String = "art", val dim: Float = 0.78f, val blur: Int = 1, val gray: Boolean = false, val align: String = "top",
    val frame: Framing? = null, val saturation: Float = 1f, val gradient: Float = 1f,
) {
    /** Where the picture sits: your own framing, else the old Top / Centre / Bottom choice. */
    val framing: Framing get() = frame ?: Framing.fromAlign(align)
}
