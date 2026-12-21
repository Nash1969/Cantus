package com.cantus.player.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * A newer Cantus on GitHub Releases (github.com/Nash1969/Cantus, a public repository: no account or token needed,
 * and none is ever put in the app).
 *
 * How versions are compared: every release is a tag like v1.2.3, and its Android versionCode is
 * 1 × 10000 + 2 × 100 + 3 = 10203 — the release workflow builds the APK with exactly that versionCode (see
 * .github/workflows/release.yml). Cantus compares that number with its own versionCode, never the names as text.
 * A release can also carry update.json (written by the workflow) with the versionCode, the APK's SHA-256 and size.
 */
data class AppRelease(
    val tag: String,
    val versionName: String,
    val versionCode: Int,
    val publishedAt: String,
    val notes: String,
    val apkUrl: String,
    val apkName: String,
    val sizeBytes: Long,
    /** Lower-case hex SHA-256 of the APK (from update.json, else GitHub's own asset digest). */
    val sha256: String?,
    val prerelease: Boolean,
    val htmlUrl: String,
)

object AppUpdates {
    const val OWNER = "Nash1969"
    const val REPO = "Cantus"
    const val REPO_URL = "https://github.com/$OWNER/$REPO"
    private const val API = "https://api.github.com/repos/$OWNER/$REPO/releases?per_page=15"
    /** Automatic checks at most this often (at start-up / coming back to Cantus). "Check for updates" always checks. */
    const val AUTO_INTERVAL_MS = 12L * 3600 * 1000

    /** "v1.2.3" or "1.2.3-beta" → 10203; null if the tag is not a version. */
    fun versionCodeOf(tag: String): Int? {
        val m = Regex("""^v?(\d{1,3})\.(\d{1,2})\.(\d{1,2})""").find(tag.trim()) ?: return null
        val (a, b, c) = m.destructured
        return a.toInt() * 10000 + b.toInt() * 100 + c.toInt()
    }

    /**
     * From GitHub's list of releases (JSON) picks the newest one that is newer than [installedCode]: not a draft,
     * not a preview unless [includePreviews], with an .apk attached. [updateJson] gives the details from a release's
     * update.json when it was downloaded (tag → JSON).
     */
    fun pick(releasesJson: String, installedCode: Int, includePreviews: Boolean, updateJson: Map<String, JSONObject> = emptyMap()): AppRelease? =
        parse(releasesJson, updateJson).filter { it.versionCode > installedCode && (includePreviews || !it.prerelease) }.maxByOrNull { it.versionCode }

    fun parse(releasesJson: String, updateJson: Map<String, JSONObject> = emptyMap()): List<AppRelease> {
        val arr = runCatching { JSONArray(releasesJson) }.getOrNull() ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val r = arr.optJSONObject(i) ?: return@mapNotNull null
            if (r.optBoolean("draft")) return@mapNotNull null
            val tag = r.optString("tag_name")
            val assets = r.optJSONArray("assets") ?: JSONArray()
            val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name").endsWith(".apk", true) } ?: return@mapNotNull null
            val u = updateJson[tag]
            val code = u?.optInt("versionCode")?.takeIf { it > 0 } ?: versionCodeOf(tag) ?: return@mapNotNull null
            AppRelease(
                tag = tag, versionName = u?.optString("versionName")?.ifBlank { null } ?: tag.removePrefix("v"), versionCode = code,
                publishedAt = r.optString("published_at"), notes = r.optString("body").trim(),
                apkUrl = apk.optString("browser_download_url"), apkName = apk.optString("name"), sizeBytes = apk.optLong("size"),
                sha256 = (u?.optString("sha256")?.ifBlank { null } ?: apk.optString("digest").removePrefix("sha256:").ifBlank { null })?.lowercase(),
                prerelease = r.optBoolean("prerelease"), htmlUrl = r.optString("html_url"),
            )
        }
    }

    // ---------------- Checking (cached; GitHub allows 60 unsigned requests an hour, an unchanged list costs none) ----

    private fun prefs(c: Context) = c.getSharedPreferences("updates", Context.MODE_PRIVATE)
    fun lastCheckAt(c: Context) = prefs(c).getLong("checkedAt", 0)
    fun skipped(c: Context) = prefs(c).getInt("skipped", 0)
    fun skip(c: Context, code: Int) = prefs(c).edit().putInt("skipped", code).apply()
    /** "Later": not asked again for this version until a day has passed. */
    fun later(c: Context, code: Int) = prefs(c).edit().putInt("laterCode", code).putLong("laterAt", System.currentTimeMillis()).apply()
    fun askedRecently(c: Context, code: Int) = prefs(c).getInt("laterCode", 0) == code && System.currentTimeMillis() - prefs(c).getLong("laterAt", 0) < 24L * 3600 * 1000

    fun installedCode(c: Context): Int = c.packageManager.getPackageInfo(c.packageName, 0).let {
        if (Build.VERSION.SDK_INT >= 28) it.longVersionCode.toInt() else @Suppress("DEPRECATION") it.versionCode
    }
    fun installedName(c: Context): String = c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "?"

    sealed interface Check {
        data class Available(val release: AppRelease) : Check
        data object UpToDate : Check
        data class Failed(val reason: String) : Check
    }

    /** Asks GitHub for the releases (or uses the saved answer when nothing changed). */
    suspend fun check(c: Context, includePreviews: Boolean): Check = withContext(Dispatchers.IO) {
        val p = prefs(c)
        val body = runCatching {
            val con = (URL(API).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000; readTimeout = 15_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Cantus-Android-updater")
                p.getString("etag", null)?.let { setRequestProperty("If-None-Match", it) }
            }
            when (con.responseCode) {
                304 -> p.getString("body", null)
                200 -> con.inputStream.bufferedReader().readText().also { p.edit().putString("body", it).putString("etag", con.getHeaderField("ETag")).apply() }
                403, 429 -> return@withContext Check.Failed("GitHub is busy right now (too many checks). Try again later.")
                else -> return@withContext Check.Failed("GitHub answered ${con.responseCode}")
            }
        }.getOrElse { return@withContext Check.Failed("Can't reach GitHub. Check your internet.") } ?: return@withContext Check.Failed("No answer from GitHub")
        p.edit().putLong("checkedAt", System.currentTimeMillis()).apply()
        // Details (versionCode, SHA-256) from the newest candidates' update.json, when they have one.
        val details = HashMap<String, JSONObject>()
        runCatching {
            val arr = JSONArray(body)
            for (i in 0 until minOf(arr.length(), 3)) {
                val r = arr.getJSONObject(i); val assets = r.optJSONArray("assets") ?: continue
                val u = (0 until assets.length()).map { assets.getJSONObject(it) }.firstOrNull { it.optString("name") == "update.json" } ?: continue
                runCatching { details[r.getString("tag_name")] = JSONObject(fetchText(u.getString("browser_download_url"))) }
            }
        }
        val best = pick(body, installedCode(c), includePreviews, details)
        if (best == null) Check.UpToDate else Check.Available(best)
    }

    private fun fetchText(url: String): String = (URL(url).openConnection() as HttpURLConnection).run {
        connectTimeout = 10_000; readTimeout = 15_000; instanceFollowRedirects = true
        setRequestProperty("User-Agent", "Cantus-Android-updater")
        inputStream.bufferedReader().readText()
    }

    // ---------------- Downloading, checking and installing ----------------

    fun apkFile(c: Context, r: AppRelease) = File(File(c.cacheDir, "updates").apply { mkdirs() }, "cantus-${r.versionCode}.apk")

    /**
     * Downloads the APK (carries on where an interrupted download stopped). [progress] gets 0–1. Cancelling the
     * coroutine stops it; the part already downloaded is kept for next time.
     */
    suspend fun download(c: Context, r: AppRelease, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val out = apkFile(c, r)
        val part = File(out.path + ".part")
        if (out.exists() && (r.sizeBytes <= 0 || out.length() == r.sizeBytes)) return@withContext out
        var have = if (part.exists()) part.length() else 0L
        val con = (URL(r.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000; readTimeout = 30_000; instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Cantus-Android-updater")
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
        if (con.responseCode == 200) have = 0 // the server sent the whole file again
        else if (con.responseCode != 206) error("Download failed (${con.responseCode})")
        val total = if (r.sizeBytes > 0) r.sizeBytes else have + con.contentLengthLong
        java.io.FileOutputStream(part, have > 0).use { o ->
            con.inputStream.use { i ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    ensureActive()
                    val n = i.read(buf); if (n < 0) break
                    o.write(buf, 0, n); have += n
                    if (total > 0) progress((have.toFloat() / total).coerceIn(0f, 1f))
                }
            }
        }
        if (!part.renameTo(out)) error("Couldn't save the download")
        out
    }

    fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").let { md ->
        f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
        md.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Null when the APK is safe to hand to Android's installer: the download is complete and its SHA-256 matches,
     * it is Cantus (same package name), newer than what is installed, and signed with the same key (otherwise
     * Android could not install it over this app and your data). Else the reason.
     */
    fun verify(c: Context, f: File, r: AppRelease): String? {
        if (r.sha256 != null && sha256(f) != r.sha256) return "The download is damaged (checksum doesn't match). It was deleted; try again."
        val pm = c.packageManager
        @Suppress("DEPRECATION")
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val apk = pm.getPackageArchiveInfo(f.path, flags) ?: return "That file is not an app Android can read."
        if (apk.packageName != c.packageName) return "That file is not Cantus."
        val code = if (Build.VERSION.SDK_INT >= 28) apk.longVersionCode.toInt() else @Suppress("DEPRECATION") apk.versionCode
        if (code <= installedCode(c)) return "That version isn't newer than the one you have."
        val mine = pm.getPackageInfo(c.packageName, flags)
        if (signers(apk) != signers(mine) || signers(mine).isEmpty()) return "It is signed with a different key, so it can't update this Cantus without removing it (and your data)."
        return null
    }

    @Suppress("DEPRECATION")
    private fun signers(p: android.content.pm.PackageInfo): Set<String> {
        val sigs = if (Build.VERSION.SDK_INT >= 28) p.signingInfo?.let { if (it.hasMultipleSigners()) it.apkContentsSigners else it.signingCertificateHistory } else p.signatures
        return sigs.orEmpty().map { s -> MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) } }.toSet()
    }

    /** True if Android lets Cantus open the installer (Settings → Install unknown apps → Cantus). */
    fun canInstall(c: Context) = Build.VERSION.SDK_INT < 26 || c.packageManager.canRequestPackageInstalls()

    fun unknownSourcesSettings(c: Context) = Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:${c.packageName}"))

    /** Android's own installer screen (you confirm there). Cantus never installs anything silently. */
    fun installIntent(c: Context, f: File): Intent {
        val uri = androidx.core.content.FileProvider.getUriForFile(c, "${c.packageName}.files", f)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** Old downloads (already installed or replaced) are removed. */
    fun cleanUp(c: Context) {
        val installed = installedCode(c)
        File(c.cacheDir, "updates").listFiles()?.forEach { f ->
            val code = f.name.removePrefix("cantus-").substringBefore('.').toIntOrNull()
            if (code == null || code <= installed) f.delete()
        }
    }
}
