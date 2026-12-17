package com.cantus.player.data

import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Links shared to Cantus (Share → Cantus). No Android here, so it is unit tested.
 *
 * Pinterest's "Share Pin link" sends TEXT (a pin.it short link or a pinterest.com/pin/… address),
 * not a picture file. That is why Cantus first has to recognise the link, then ask Pinterest's
 * public oEmbed endpoint (the official way websites embed a Pin) for the Pin's picture.
 */
object ShareLinks {
    enum class Kind { PIN, PIN_SHORT, IMAGE, PAGE }

    private val URL_RE = Regex("""https?://[^\s<>"'`]+""", RegexOption.IGNORE_CASE)
    private val IMAGE_EXT = Regex("""\.(jpe?g|png|webp|gif)$""", RegexOption.IGNORE_CASE)

    /** Every web address in shared text ("Look at this Pin! https://pin.it/abc"), without trailing punctuation. */
    fun urlsIn(text: String?): List<String> =
        URL_RE.findAll(text ?: "").map { it.value.trimEnd('.', ',', ')', ']', '!', '?', ';', ':') }.filter { it.length > 10 }.distinct().take(5).toList()

    fun host(url: String): String? = runCatching { java.net.URI(url).host?.lowercase()?.removePrefix("www.") }.getOrNull()
    private fun path(url: String): String = runCatching { java.net.URI(url).rawPath ?: "" }.getOrDefault("")

    /** pinterest.com, in.pinterest.com, pinterest.co.uk, api.pinterest.com… and the pin.it short links. */
    fun isPinterestHost(h: String?): Boolean {
        if (h == null) return false
        if (h == "pin.it") return true
        return Regex("""(^|\.)pinterest\.(com|[a-z]{2}|co\.[a-z]{2}|com\.[a-z]{2})$""").containsMatchIn(h)
    }

    fun kind(url: String): Kind {
        val h = host(url) ?: return Kind.PAGE
        return when {
            h == "pin.it" -> Kind.PIN_SHORT
            isPinterestHost(h) && pinId(url) != null -> Kind.PIN
            h == "i.pinimg.com" || IMAGE_EXT.containsMatchIn(path(url)) -> Kind.IMAGE
            else -> Kind.PAGE
        }
    }

    /** The Pin's id from …/pin/1234567890/ (or a slug id). */
    fun pinId(url: String): String? = Regex("""/pin/([A-Za-z0-9_-]{3,40})""").find(path(url))?.groupValues?.get(1)

    fun canonicalPin(id: String) = "https://www.pinterest.com/pin/$id/"

    /** oEmbed gives a small 236-px preview; the same picture is published at 736 px. Null if it is not a Pinterest picture address. */
    fun largerPinimg(url: String): String? {
        val m = Regex("""^https://i\.pinimg\.com/(\d+x|originals)(/.+)$""").find(url) ?: return null
        return if (m.groupValues[1] == "736x") null else "https://i.pinimg.com/736x" + m.groupValues[2]
    }

    /** Redirects are followed only over https and only inside Pinterest (pin.it → pinterest.com/pin/…). */
    fun redirectAllowed(to: String): Boolean = to.startsWith("https://", ignoreCase = true) && isPinterestHost(host(to))

    /** For logs and the report: no query string or fragment (they can carry tracking or tokens), path shortened. */
    fun redact(url: String?): String {
        if (url.isNullOrBlank()) return ""
        val u = runCatching { java.net.URI(url) }.getOrNull() ?: return "(not a web address)"
        val p = (u.rawPath ?: "").let { if (it.length > 60) it.take(60) + "…" else it }
        return (u.scheme ?: "https") + "://" + (u.host ?: "") + p
    }

    /** Source when the sharing app gave no name but the link is a Pinterest one. */
    const val PINTEREST_BY_LINK = "link:pinterest"

    /** "com.pinterest" → "Pinterest". */
    /** Source name for a link pasted into the picture search (Paste picture link). */
    const val PASTED = "cantus:paste"

    fun appName(pkg: String?): String = when {
        pkg.isNullOrBlank() -> "Another app"
        pkg == "com.pinterest" -> "Pinterest"
        pkg == PINTEREST_BY_LINK -> "Pinterest (from the link)"
        pkg.startsWith("com.android.chrome") -> "Chrome"
        pkg.startsWith("com.brave") -> "Brave"
        pkg == "com.google.android.apps.photos" -> "Google Photos"
        pkg.contains("gallery", true) -> "Gallery"
        pkg.contains("files", true) || pkg.contains("documentsui", true) -> "Files"
        pkg == "com.android.shell" -> "adb test"
        pkg == PASTED -> "Pasted link"
        else -> pkg
    }
}

/** A share waiting for "Import picture". Kept in cantus.json so it survives the app being closed. */
data class IncomingShare(
    val id: String,
    val at: Long,
    /** Package of the app that shared (from the referrer), e.g. com.pinterest. */
    val source: String,
    val action: String,
    val mime: String,
    /** Pictures already copied into files/incoming (relative to filesDir). */
    val files: List<String>,
    /** Web addresses found in the shared text. */
    val urls: List<String>,
    /** "image", "3 images", "link", "text without a link"… */
    val payload: String,
    /** Why some shared pictures couldn't be copied. */
    val problems: List<String> = emptyList(),
) {
    fun expired(now: Long = System.currentTimeMillis()) = now - at > MAX_AGE
    companion object { const val MAX_AGE = 24L * 60 * 60 * 1000 }
}

/**
 * Where a picture goes, remembered when you tap "Search on Pinterest" so the picture you share back
 * lands on the same song / album / artist / page — even if another song is playing by then.
 */
data class PendingImport(
    val id: String,
    val at: Long,
    /** ArtKind name: SONG, ALBUM, ARTIST, BACKGROUND. */
    val kind: String,
    /** Song id, album key, artist key, or a page id (song:123, album:…, artist:…, playlist:…, player). */
    val entity: String,
    val title: String,
    /** "Song artwork", "Album cover", "Artist photo", "Song background"… */
    val purpose: String,
    val query: String,
    /** Where you started (shown in the report). */
    val origin: String,
) {
    fun expired(now: Long = System.currentTimeMillis()) = now - at > MAX_AGE
    companion object { const val MAX_AGE = 24L * 60 * 60 * 1000 }
}

/** One step of a share, for the report (no tokens or query strings). */
data class ImportEvent(
    val at: Long,
    val source: String,
    val action: String,
    val mime: String,
    val payload: String,
    /** The pending search id, or "none". */
    val session: String,
    val target: String,
    val purpose: String,
    /** "copied from the app", "Pinterest oEmbed", "direct link", "not tried"… */
    val retrieval: String,
    /** received / applied / cancelled / failed */
    val status: String,
    val reason: String,
)

/** Crop for an imported picture: "Original", "Square" or "Tall" (9:16), placed by [pos] 0 = top/left … 1 = bottom/right. */
object CropMath {
    /** The rectangle (left, top, width, height) to keep from a [w]×[h] picture. */
    fun rect(w: Int, h: Int, crop: String, pos: Float): IntArray {
        val ratio = when (crop) { "Square" -> 1f; "Tall" -> 9f / 16f; else -> return intArrayOf(0, 0, w, h) }
        val p = pos.coerceIn(0f, 1f)
        return if (w.toFloat() / h > ratio) { // too wide: cut the sides
            val nw = (h * ratio).toInt().coerceIn(1, w); intArrayOf(((w - nw) * p).toInt(), 0, nw, h)
        } else { // too tall: cut top and bottom
            val nh = (w / ratio).toInt().coerceIn(1, h); intArrayOf(0, ((h - nh) * p).toInt(), w, nh)
        }
    }
}

/**
 * Brings shared pictures into Cantus safely:
 *  - only content:// pictures another app lends us (never file:// paths, never Cantus's own files);
 *  - copied at once, because the other app's permission to read them is temporary;
 *  - at most 25 MB, must really be a JPEG/PNG/WebP/GIF that decodes, between 64 and 12 000 px;
 *  - links: Pinterest Pins through Pinterest's oEmbed, plain https picture addresses directly.
 *    Web pages are never read or scraped.
 */
class ShareImporter(private val context: Context) {
    private val dir = File(context.filesDir, "incoming")
    private val UA = "Cantus/1.0.0 (Android music player)"

    data class Got(val file: File?, val how: String, val reason: String)

    /** Reads a share intent: copies its pictures and collects its links. Runs on a background thread. */
    fun intake(intent: Intent, sourcePkg: String): IncomingShare {
        val action = intent.action ?: ""
        val mime = intent.type ?: ""
        val uris = LinkedHashSet<Uri>()
        if (action == Intent.ACTION_SEND) streamOf(intent)?.let { uris += it }
        if (action == Intent.ACTION_SEND_MULTIPLE) streamsOf(intent).forEach { uris += it }
        intent.clipData?.let { c -> for (i in 0 until minOf(c.itemCount, 10)) c.getItemAt(i).uri?.let { uris += it } }
        val text = buildString {
            intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.let { append(it) }
            intent.clipData?.let { c -> for (i in 0 until minOf(c.itemCount, 10)) c.getItemAt(i).text?.let { append(' ').append(it) } }
        }
        val files = ArrayList<String>(); val problems = ArrayList<String>()
        for (u in uris.take(10)) {
            val g = copyIn(u)
            if (g.file != null) files += g.file.relativeTo(context.filesDir).path.replace('\\', '/') else problems += g.reason
        }
        val urls = ShareLinks.urlsIn(text).filter { it.startsWith("https://", true) || it.startsWith("http://", true) }
        val payload = when {
            files.size > 1 -> "${files.size} images"
            files.size == 1 -> "image"
            uris.isNotEmpty() -> "image (unreadable)"
            urls.any { ShareLinks.kind(it) != ShareLinks.Kind.PAGE } -> "link (" + ShareLinks.kind(urls.first { u -> ShareLinks.kind(u) != ShareLinks.Kind.PAGE }).name.lowercase().replace('_', ' ') + ")"
            urls.isNotEmpty() -> "link (web page)"
            text.isNotBlank() -> "text without a link"
            else -> "nothing usable"
        }
        // The sharing app didn't give its name: a Pinterest link means it came from Pinterest (marked as a guess).
        val src = sourcePkg.ifBlank { if (urls.any { ShareLinks.isPinterestHost(ShareLinks.host(it)) }) ShareLinks.PINTEREST_BY_LINK else "" }
        return IncomingShare(java.util.UUID.randomUUID().toString(), System.currentTimeMillis(), src, action, mime, files, urls, payload, problems)
    }

    @Suppress("DEPRECATION")
    private fun streamOf(i: Intent): Uri? =
        if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM)

    @Suppress("DEPRECATION")
    private fun streamsOf(i: Intent): List<Uri> =
        (if (android.os.Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra(Intent.EXTRA_STREAM)) ?: emptyList()

    /** Copies a picture another app lends us into files/incoming. */
    fun copyIn(uri: Uri): Got {
        if (uri.scheme != "content") return Got(null, "copied", "only pictures shared by another app are accepted (not file paths)")
        if (uri.authority?.startsWith(context.packageName) == true) return Got(null, "copied", "that is one of Cantus's own files")
        val raw = runCatching { context.contentResolver.openInputStream(uri)?.use { readCapped(it) } }.getOrElse { return Got(null, "copied", "the picture couldn't be opened (${it.javaClass.simpleName})") }
            ?: return Got(null, "copied", "the picture couldn't be opened")
        return keep(raw, "copied from the app")
    }

    /** A shared web address → a picture file, or why not. */
    suspend fun fromLink(url: String): Got = withContext(Dispatchers.IO) {
        if (!Net.allowed()) return@withContext Got(null, "not tried", "Wi-Fi only is on and you are on mobile data")
        when (ShareLinks.kind(url)) {
            ShareLinks.Kind.PIN_SHORT -> {
                val pin = resolveShort(url) ?: return@withContext Got(null, "pin.it redirect", "the short Pinterest link didn't lead to a Pin")
                fromPin(pin)
            }
            ShareLinks.Kind.PIN -> fromPin(url)
            ShareLinks.Kind.IMAGE -> if (!url.startsWith("https://", true)) Got(null, "direct link", "only secure (https) picture addresses are downloaded")
                else download(url)?.let { keep(it, "direct link") } ?: Got(null, "direct link", lastWhy)
            ShareLinks.Kind.PAGE -> Got(null, "not tried", "this link is a web page, not a picture. Cantus doesn't read web pages")
        }
    }

    private fun fromPin(pinUrl: String): Got {
        val id = ShareLinks.pinId(pinUrl) ?: return Got(null, "Pinterest oEmbed", "not a Pin address")
        val api = "https://www.pinterest.com/oembed.json?url=" + URLEncoder.encode(ShareLinks.canonicalPin(id), "UTF-8")
        val body = get(api, 64_000) ?: return Got(null, "Pinterest oEmbed", "Pinterest didn't answer for this Pin ($lastWhy) — it may be private or removed")
        val thumb = runCatching { JSONObject(String(body)).optString("thumbnail_url") }.getOrNull()
        if (thumb.isNullOrBlank() || !thumb.startsWith("https://i.pinimg.com/")) return Got(null, "Pinterest oEmbed", "Pinterest gave no picture for this Pin")
        for (u in listOfNotNull(ShareLinks.largerPinimg(thumb), thumb)) {
            val raw = download(u) ?: continue
            val g = keep(raw, "Pinterest oEmbed")
            if (g.file != null) return g
        }
        return Got(null, "Pinterest oEmbed", "the Pin's picture couldn't be downloaded ($lastWhy)")
    }

    /** pin.it/abc → api.pinterest.com/url_shortener/…/redirect → www.pinterest.com/pin/123/. Reads headers only. */
    private fun resolveShort(url: String): String? {
        var u = url
        repeat(5) {
            if (ShareLinks.kind(u) == ShareLinks.Kind.PIN) return u
            val c = (URL(u).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false; connectTimeout = 10_000; readTimeout = 10_000; setRequestProperty("User-Agent", UA)
            }
            val next = try { if (c.responseCode in 300..399) c.getHeaderField("Location") else null } catch (e: Exception) { lastWhy = e.javaClass.simpleName; null } finally { c.disconnect() }
            val abs = next?.let { runCatching { URL(URL(u), it).toString() }.getOrNull() } ?: return null
            if (!ShareLinks.redirectAllowed(abs)) return null
            u = abs
        }
        return u.takeIf { ShareLinks.kind(it) == ShareLinks.Kind.PIN }
    }

    private var lastWhy = ""

    private fun get(url: String, cap: Int): ByteArray? = runCatching {
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000; readTimeout = 20_000; instanceFollowRedirects = true; setRequestProperty("User-Agent", UA)
        }
        try {
            if (c.responseCode !in 200..299) { lastWhy = "HTTP ${c.responseCode}"; null }
            else c.inputStream.use { readCapped(it, cap) }.also { if (it == null) lastWhy = "too big" }
        } finally { c.disconnect() }
    }.onFailure { lastWhy = "couldn't connect (${it.javaClass.simpleName})" }.getOrNull()

    private fun download(url: String): ByteArray? = get(url, MAX_BYTES)

    private fun readCapped(input: java.io.InputStream, cap: Int = MAX_BYTES): ByteArray? {
        val out = java.io.ByteArrayOutputStream(); val buf = ByteArray(64 * 1024); var total = 0
        while (true) { val n = input.read(buf); if (n < 0) break; total += n; if (total > cap) return null; out.write(buf, 0, n) }
        return out.toByteArray()
    }

    /** Checks the bytes really are a picture of a sensible size, then keeps them (one file per content hash). */
    private fun keep(raw: ByteArray?, how: String): Got {
        if (raw == null) return Got(null, how, "picture too big (over 25 MB)")
        val mime = ImageCheck.mimeOf(raw.copyOf(minOf(raw.size, 16))) ?: return Got(null, how, "not a picture Cantus can use (JPEG, PNG, WebP or GIF)")
        val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, b)
        if (!ImageCheck.sizeOk(b.outWidth, b.outHeight)) return Got(null, how, "picture too small or unreadable (${b.outWidth}×${b.outHeight})")
        dir.mkdirs()
        val f = File(dir, ImageCheck.sha256(raw) + "." + mime.substringAfter('/'))
        if (!f.exists()) { val t = File(dir, f.name + ".tmp"); t.writeBytes(raw); if (!t.renameTo(f)) { t.delete(); return Got(null, how, "couldn't save the copy") } }
        return Got(f, how, "")
    }

    /** Deletes copies nothing is waiting for any more. */
    fun cleanUp(keep: Collection<String>) {
        val k = keep.map { File(context.filesDir, it).canonicalPath }.toSet()
        dir.listFiles()?.forEach { if (it.canonicalPath !in k) it.delete() }
    }

    companion object { const val MAX_BYTES = 25_000_000 }
}
