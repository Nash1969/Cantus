package com.cantus.player.data

/** Figures for Library → Storage, all from the songs Cantus found (nothing guessed). Pure so it is unit tested. */
object StorageStats {
    data class Share(val name: String, val count: Int, val bytes: Long) { fun percentOf(total: Long) = if (total <= 0) 0 else (bytes * 100 / total).toInt() }

    /** Files per format, biggest first. */
    fun formats(songs: List<Song>): List<Share> = songs.groupBy { it.format.label }.map { (f, l) -> Share(f, l.size, l.sumOf { it.sizeBytes }) }.sortedByDescending { it.bytes }

    fun isLossless(s: Song) = s.format.lossless

    /** Bitrate groups (kbps); songs whose bitrate Android didn't report are "unknown". */
    fun bitrates(songs: List<Song>): List<Share> {
        fun group(s: Song): String { val k = s.bitrate / 1000; return when { isLossless(s) -> "Lossless"; k <= 0 -> "Unknown"; k < 128 -> "Under 128 kbps"; k < 192 -> "128–191 kbps"; k < 256 -> "192–255 kbps"; k < 320 -> "256–319 kbps"; else -> "320 kbps or more" } }
        val order = listOf("Lossless", "320 kbps or more", "256–319 kbps", "192–255 kbps", "128–191 kbps", "Under 128 kbps", "Unknown")
        return songs.groupBy { group(it) }.map { (g, l) -> Share(g, l.size, l.sumOf { it.sizeBytes }) }.sortedBy { order.indexOf(it.name) }
    }

    fun totalBytes(songs: List<Song>) = songs.sumOf { it.sizeBytes }
    fun totalMs(songs: List<Song>) = songs.sumOf { it.durationMs }
}

/** Phone storage (the shared storage where music lives), from Android's StatFs. */
data class DeviceSpace(val total: Long, val free: Long)

fun deviceSpace(): DeviceSpace? = runCatching {
    val s = android.os.StatFs(android.os.Environment.getExternalStorageDirectory().path)
    DeviceSpace(s.totalBytes, s.availableBytes)
}.getOrNull()

/** What Cantus itself keeps on the phone. Each byte is counted once (the image cache is not part of "Other cache"). */
data class AppSpace(val data: Long, val songPics: Long, val albumPics: Long, val artistPics: Long, val backgrounds: Long, val imageCache: Long, val otherCache: Long) {
    val total get() = data + songPics + albumPics + artistPics + backgrounds + imageCache + otherCache
}

fun appSpace(context: android.content.Context, imageCache: Long): AppSpace {
    fun size(f: java.io.File): Long = if (!f.exists()) 0 else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    val files = context.filesDir
    val art = java.io.File(files, "artwork")
    val data = listOf("cantus.json", "library.json", "repair-log.json").sumOf { java.io.File(files, it).length() }
    val cache = size(context.cacheDir)
    return AppSpace(
        data,
        size(java.io.File(art, ArtKind.SONG.folder)), size(java.io.File(art, ArtKind.ALBUM.folder)), size(java.io.File(art, ArtKind.ARTIST.folder)),
        size(java.io.File(art, ArtKind.BACKGROUND.folder)),
        imageCache, (cache - imageCache).coerceAtLeast(0),
    )
}
