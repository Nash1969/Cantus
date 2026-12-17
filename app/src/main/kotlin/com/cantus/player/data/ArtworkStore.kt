package com.cantus.player.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** What a saved picture belongs to. */
/** What a saved picture belongs to. BACKGROUND = a page or player background (never the song/album/artist picture itself). */
enum class ArtKind(val folder: String) { SONG("songs"), ALBUM("albums"), ARTIST("artists"), BACKGROUND("backgrounds") }

/** Where a picture is in its life. Only the short-lived ones (searching, downloading, failed) are kept in memory. */
enum class ArtState { MISSING, SEARCHING, DOWNLOADING, AVAILABLE, MANUALLY_SELECTED, FAILED }

/**
 * One picture saved for good in files/artwork/… (not the cache, so "Clear cache" and restarts keep it).
 * [manual] = you picked it yourself; automatic look-ups never replace it.
 */
data class ArtRef(
    val kind: ArtKind,
    /** Song id, album key or artist key. */
    val entity: String,
    /** Path inside the app's files folder, e.g. "artwork/albums/3f9a….jpg". */
    val file: String,
    val sourceUrl: String?,
    /** iTunes, Cover Art Archive, Wikidata, Wikipedia, Wikimedia Commons, From your phone, From the file… */
    val provider: String,
    val width: Int,
    val height: Int,
    val mime: String,
    val bytes: Long,
    /** SHA-256 of the saved file (also its name), so the same picture is stored once. */
    val hash: String,
    val manual: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    /** How this picture sits in its frame for this song / album / artist only (the file is never cropped). */
    val framing: Framing = Framing.DEFAULT,
)

object ArtKeys {
    fun song(id: Long) = "song/$id"
    fun album(albumKey: String) = "album/$albumKey"
    fun artist(artistKey: String) = "artist/$artistKey"
    fun background(page: String) = "background/$page"
    fun of(kind: ArtKind, entity: String) = when (kind) { ArtKind.SONG -> "song/$entity"; ArtKind.ALBUM -> "album/$entity"; ArtKind.ARTIST -> "artist/$entity"; ArtKind.BACKGROUND -> "background/$entity" }
}

/** Picture checks that need no Android (kept apart so they can be unit tested). */
object ImageCheck {
    /** JPEG, PNG, WebP or GIF by their first bytes; null = not a picture we accept. */
    fun mimeOf(head: ByteArray): String? = when {
        head.size >= 3 && head[0] == 0xFF.toByte() && head[1] == 0xD8.toByte() && head[2] == 0xFF.toByte() -> "image/jpeg"
        head.size >= 8 && head[0] == 0x89.toByte() && head[1] == 'P'.code.toByte() && head[2] == 'N'.code.toByte() && head[3] == 'G'.code.toByte() -> "image/png"
        head.size >= 12 && String(head, 0, 4, Charsets.US_ASCII) == "RIFF" && String(head, 8, 4, Charsets.US_ASCII) == "WEBP" -> "image/webp"
        head.size >= 6 && String(head, 0, 4, Charsets.US_ASCII) == "GIF8" -> "image/gif"
        else -> null
    }

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Pictures bigger than this (on the long side) are shrunk before saving: plenty for the full player. */
    const val MAX_SIDE = 1400

    /** Refuses tiny pictures (icons, tracking pixels) and absurd sizes. */
    fun sizeOk(w: Int, h: Int) = w >= 64 && h >= 64 && w <= 12_000 && h <= 12_000
}

/**
 * Saves song artwork, album covers and artist photos for good, so they are downloaded once and work offline.
 *
 * Rules:
 *  - [ensure] (automatic) does nothing when a picture is already saved for that song / album / artist.
 *  - [save] with manual = true is what the long-press picker uses; it replaces the old picture
 *    only after the new one has downloaded and decoded fine.
 *  - Downloads already in Coil's image cache are copied from there instead of downloaded again.
 *  - Two requests for the same picture at once share one download.
 */
class ArtworkStore(private val context: Context, private val store: Store) {
    private val root = File(context.filesDir, "artwork")
    private val inFlight = HashMap<String, CompletableDeferred<ArtRef?>>()
    private val lock = Mutex()

    private val _states = MutableStateFlow<Map<String, ArtState>>(emptyMap())
    /** Short-lived states (SEARCHING / DOWNLOADING / FAILED) by art key, for the picker. */
    val states: StateFlow<Map<String, ArtState>> = _states.asStateFlow()

    fun setState(key: String, s: ArtState?) = _states.update { if (s == null) it - key else it + (key to s) }

    fun stateOf(key: String): ArtState {
        _states.value[key]?.let { return it }
        val ref = store.data.value.artwork[key] ?: return ArtState.MISSING
        return if (ref.manual) ArtState.MANUALLY_SELECTED else ArtState.AVAILABLE
    }

    /** The saved picture file for [key], if it is really there. */
    fun fileFor(key: String): File? = store.data.value.artwork[key]?.let { fileOf(it) }

    fun fileOf(ref: ArtRef): File? = File(context.filesDir, ref.file).takeIf { it.isFile && it.length() > 0 }

    /** Automatic: saves [url] for [entity] only when nothing is saved yet (manual picks are never touched). */
    suspend fun ensure(kind: ArtKind, entity: String, url: String?, provider: String): ArtRef? {
        val key = ArtKeys.of(kind, entity)
        store.data.value.artwork[key]?.let { ref -> if (fileOf(ref) != null) return ref }
        if (url.isNullOrBlank()) return null
        return save(kind, entity, Source.Web(url), provider, manual = false)
    }

    sealed interface Source {
        data class Web(val url: String) : Source
        /** A picture chosen from the phone (content://…) or the song file's own art. */
        data class Local(val uri: Uri) : Source
    }

    /**
     * Downloads (or copies), checks and saves a picture, then points [entity] at it.
     * Returns null and leaves the old picture in place if anything goes wrong.
     */
    suspend fun save(kind: ArtKind, entity: String, src: Source, provider: String, manual: Boolean): ArtRef? {
        val key = ArtKeys.of(kind, entity)
        // An automatic save never replaces a manual pick, even if it started earlier.
        if (!manual && store.data.value.artwork[key]?.manual == true) return store.data.value.artwork[key]
        val (mine, waiter) = lock.withLock {
            val running = inFlight[key]
            if (running != null && !manual) false to running
            else CompletableDeferred<ArtRef?>().also { inFlight[key] = it }.let { true to it }
        }
        if (!mine) return waiter.await()
        setState(key, ArtState.DOWNLOADING)
        val ref = runCatching { withContext(Dispatchers.IO) { fetchAndStore(kind, entity, src, provider, manual) } }.getOrNull()
        if (ref != null) {
            store.update { d ->
                val old = d.artwork[key]
                if (!manual && old?.manual == true) d // a manual pick arrived meanwhile: keep it
                else d.copy(artwork = d.artwork + (key to ref.copy(createdAt = old?.createdAt ?: ref.createdAt)))
            }
            setState(key, null)
        } else {
            if (why == WAITING) setState(key, null) // only waiting for Wi-Fi: not a failure
            else { setState(key, ArtState.FAILED); if (src is Source.Web) SourceLog.add(provider, "Couldn't save a picture: $why") }
        }
        lock.withLock { if (inFlight[key] === waiter) inFlight.remove(key) }
        waiter.complete(ref)
        return ref
    }

    /** Why the last save failed, in plain words (for the log and report). */
     private var why = ""
    private val WAITING = "waiting for Wi-Fi (Wi-Fi only is on)"

    private suspend fun fetchAndStore(kind: ArtKind, entity: String, src: Source, provider: String, manual: Boolean): ArtRef? {
        why = "unknown"
        val raw: ByteArray = when (src) {
            is Source.Local -> context.contentResolver.openInputStream(src.uri)?.use { it.readBytes() }.also { if (it == null) why = "the picture couldn't be opened" }
            is Source.Web -> fromCoilCache(src.url) ?: if (!Net.allowed()) { why = WAITING; null } else download(src.url)
        } ?: return null
        if (raw.size > 25_000_000) { why = "picture too big (over 25 MB)"; return null }
        ImageCheck.mimeOf(raw.copyOf(minOf(raw.size, 16))) ?: run { why = "not a picture (the address returned something else)"; return null }
        // Really decodable? Read the size first, then shrink very large pictures.
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, bounds)
        if (!ImageCheck.sizeOk(bounds.outWidth, bounds.outHeight)) { why = "picture too small or unreadable (${bounds.outWidth}×${bounds.outHeight})"; return null }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= ImageCheck.MAX_SIDE) sample *= 2
        val bmp = BitmapFactory.decodeByteArray(raw, 0, raw.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val out: ByteArray
        val mime: String
        val keepAsIs = sample == 1 && ImageCheck.mimeOf(raw.copyOf(16)) == "image/jpeg" && maxOf(bmp.width, bmp.height) <= ImageCheck.MAX_SIDE
        if (keepAsIs) { out = raw; mime = "image/jpeg" } else {
            val scaled = shrink(bmp)
            out = java.io.ByteArrayOutputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 90, it); it.toByteArray() }
            mime = "image/jpeg"
        }
        val w = if (keepAsIs) bmp.width else shrinkSize(bmp.width, bmp.height).first
        val h = if (keepAsIs) bmp.height else shrinkSize(bmp.width, bmp.height).second
        val hash = ImageCheck.sha256(out)
        val dir = File(root, kind.folder).apply { mkdirs() }
        val file = File(dir, "$hash.jpg")
        if (!file.exists()) {
            val tmp = File(dir, "$hash.tmp")
            tmp.writeBytes(out)
            if (!tmp.renameTo(file)) { tmp.delete(); return null }
        }
        val now = System.currentTimeMillis()
        return ArtRef(kind, entity, "artwork/${kind.folder}/${file.name}", (src as? Source.Web)?.url, provider, w, h, mime, out.size.toLong(), hash, manual, now, now)
    }

    private fun shrinkSize(w: Int, h: Int): Pair<Int, Int> {
        val long = maxOf(w, h)
        if (long <= ImageCheck.MAX_SIDE) return w to h
        val f = ImageCheck.MAX_SIDE.toFloat() / long
        return (w * f).toInt() to (h * f).toInt()
    }

    private fun shrink(b: Bitmap): Bitmap {
        val (w, h) = shrinkSize(b.width, b.height)
        return if (w == b.width && h == b.height) b else Bitmap.createScaledBitmap(b, w, h, true)
    }

    /** Pictures Cantus already showed are in Coil's disk cache: copy them rather than download again. */
    private fun fromCoilCache(url: String): ByteArray? = runCatching {
        coil.Coil.imageLoader(context).diskCache?.openSnapshot(url)?.use { it.data.toFile().readBytes() }
    }.getOrNull()

    private suspend fun download(url: String): ByteArray? {
        if (!Net.allowed()) return null
        var wait = 1_000L
        repeat(3) { attempt ->
            val r = runCatching {
                val c = URL(url).openConnection() as HttpURLConnection
                c.setRequestProperty("User-Agent", "Cantus/1.0.0 (Android music player)")
                c.connectTimeout = 10_000; c.readTimeout = 20_000; c.instanceFollowRedirects = true
                try {
                    when (c.responseCode) {
                        in 200..299 -> c.inputStream.use { it.readBytes() }
                        429, 500, 502, 503, 504 -> { why = "the server was busy (HTTP ${c.responseCode})"; null } // busy: try again
                        else -> { why = "the server refused it (HTTP ${c.responseCode})"; return null } // 404 and friends: no point retrying
                    }
                } finally { c.disconnect() }
            }.onFailure { why = "couldn't connect (${it.javaClass.simpleName})" }.getOrNull()
            if (r != null) return r
            if (attempt < 2) { kotlinx.coroutines.delay(wait); wait *= 2 }
        }
        return null
    }

    /** Forget the saved picture for [entity] (back to automatic). The file goes in the next clean-up. */
    fun reset(kind: ArtKind, entity: String) {
        val key = ArtKeys.of(kind, entity)
        store.update { it.copy(artwork = it.artwork - key) }
        setState(key, null)
    }

    /** Deletes picture files no song, album or artist points at any more. Returns how many. */
    suspend fun cleanUpOrphans(): Int = withContext(Dispatchers.IO) {
        val used = store.data.value.artwork.values.map { File(context.filesDir, it.file).canonicalPath }.toSet()
        var n = 0
        ArtKind.entries.forEach { k ->
            File(root, k.folder).listFiles()?.forEach { f ->
                // Leave files younger than a minute alone: a save may be about to point at them.
                if (f.canonicalPath !in used && System.currentTimeMillis() - f.lastModified() > 60_000 && f.delete()) n++
            }
        }
        n
    }

    fun totalBytes(): Long = root.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    companion object {
        @Volatile private var instance: ArtworkStore? = null
        fun get(context: Context, store: Store): ArtworkStore =
            instance ?: synchronized(this) { instance ?: ArtworkStore(context.applicationContext, store).also { instance = it } }
    }
}
