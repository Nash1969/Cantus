package com.cantus.player.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class SortBy { TITLE, ARTIST, ALBUM, DATE_ADDED, DURATION }
enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class ReplayGainMode { OFF, TRACK, ALBUM }

/** Every switch and choice in Cantus. Defaults match the design. */
data class Settings(
    val hideShortClips: Boolean = true,
    val minDurationSec: Int = 30,
    val incognito: Boolean = false,
    /** Only go online (song info, covers, lyrics) on Wi-Fi, never on mobile data. */
    val wifiOnly: Boolean = false,
    val scanOnOpen: Boolean = true,
    val cleanNames: Boolean = true,
    val songInfoEnabled: Boolean = true,
    val songInfoAsked: Boolean = true,
    val coverArt: Boolean = true,
    /** Extra song-info sources, tried when MusicBrainz finds nothing. Off until switched on. */
    val useItunes: Boolean = true,
    /** Artist photos and short descriptions from Wikidata. */
    val useWikidata: Boolean = true,
    /** 1 = songs matched to compilations / remixes were looked up again (done once). */
    val matchFix: Int = 0,
    val lockScreenArt: Boolean = true,
    val upNextInNotification: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = false,
    /** Accent colour: 0 purple, 1 blue, 2 green, 3 orange, 4 pink, 5 teal. */
    val accent: Int = 0,
    val albumArtColors: Boolean = true,
    val showBadges: Boolean = true,
    val gapless: Boolean = true,
    val crossfade: Boolean = false,
    val crossfadeSec: Int = 3,
    val speed: Float = 1f,
    val skipSilence: Boolean = false,
    val replayGain: ReplayGainMode = ReplayGainMode.OFF,
    val pauseOnUnplug: Boolean = true,
    val resumeOnConnect: Boolean = false,
    val sortBy: SortBy = SortBy.TITLE,
    val sortAscending: Boolean = true,
    val gridView: Boolean = false,
    val folderFilter: String? = null,
    /** Formats shown on Home (empty = all), e.g. ["FLAC", "MP3"]. */
    val formatFilter: Set<String> = emptySet(),
    /** Navigation: order of the four movable tabs (More is always last), hidden ones, labels 0 always / 1 selected / 2 never. */
    val tabOrder: List<String> = listOf("HOME", "PLAYLISTS", "DISCOGRAPHY", "LIBRARY"),
    val hiddenTabs: Set<String> = emptySet(),
    val tabLabels: Int = 0,
    val hideBarOnScroll: Boolean = false,
    val startTab: String = "HOME",
    /** Look for lyrics online by itself when a song has none (LRCLIB). */
    val lyricsOnline: Boolean = true,
    /** Save lyrics found online into the song file (Android asks first). */
    val lyricsIntoFile: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqPreset: String = "Flat",
    /** Band levels in millibels (100 = 1 dB), one per band. */
    val eqBands: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val lastBackupAt: Long = 0,
    /** Which one-time library repair has run (1 = Dec 2026 album/artwork repair). */
    val repairVersion: Int = 0,
    /** Show the artist photo / album cover / playlist picture behind song lists. */
    val pageBackgrounds: Boolean = true,
    /** Default dim (0 = picture fully visible, 1 = hidden), blur (0–3) and black-and-white for page backgrounds. */
    val bgDim: Float = 0.78f,
    val bgBlur: Int = 1,
    val bgGray: Boolean = false,
    /** Now Playing look: Classic, Immersive, Blurred, Gradient, Custom or Plain. */
    val playerLook: String = "Classic",
    /** Song artwork over a Custom background: 0 large, 1 small, 2 hidden. */
    val customArt: Int = 0,
    /** Discography: Artists and Albums each keep their own sort and filter (see ui.DiscoFilters). */
    val discoArtistSort: String = "NAME_AZ",
    val discoArtistShow: String = "ALL",
    val discoAlbumSort: String = "NAME_AZ",
    val discoAlbumShow: String = "ALL",
    /** When the music folders were last scanned. */
    val lastScanAt: Long = 0,
    /**
     * Full player (More → Appearance → Full player): what it shows for songs without their own choice — the song's
     * artwork, the song's own background picture, or neither. Never both at once.
     */
    val playerVisual: PlayerVisual = PlayerVisual.ARTWORK,
    /** How dark (0–1) and how blurred (0–3) a song's background is made behind the player's text. */
    val playerBgDim: Float = 0.45f,
    val playerBgBlur: Int = 0,
    /** Look for a newer Cantus on GitHub (More → About Cantus). */
    val updateChecks: Boolean = true,
    /** Also offer preview (pre-release) versions. */
    val updatePreviews: Boolean = false,
)

/** Everything Cantus remembers, kept in one file on the phone (files/cantus.json). */
data class AppData(
    val settings: Settings = Settings(),
    val favorites: List<Long> = emptyList(),
    val playCounts: Map<Long, Int> = emptyMap(),
    val lastPlayed: Map<Long, Long> = emptyMap(),
    val history: List<PlayEvent> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val gems: List<Gem> = emptyList(),
    val hiddenFolders: Set<String> = emptySet(),
    val excludedFolders: Set<String> = emptySet(),
    val songInfo: Map<Long, SongInfo> = emptyMap(),
    /** Songs MusicBrainz didn't find (or you chose "None of these"). */
    val notFound: Set<Long> = emptySet(),
    val releases: Map<String, ReleaseInfo> = emptyMap(),
    val artists: Map<String, ArtistInfo> = emptyMap(),
    /** Lyrics found online (LRCLIB), by song id. Shown when the file has none. */
    val lyrics: Map<Long, String> = emptyMap(),
    /** Album key → "About the movie" from Wikipedia. */
    val movies: Map<String, MovieAbout> = emptyMap(),
    /** Saved pictures (files/artwork/…) by ArtKeys key: song/123, album/…, artist/…. */
    val artwork: Map<String, ArtRef> = emptyMap(),
    /** When each not-found song was last tried, so it is tried again after a while. */
    val notFoundAt: Map<Long, Long> = emptyMap(),
    /** What the last automatic look-up tried for each song (for the report). */
    val matchLog: Map<Long, MatchAttempt> = emptyMap(),
    /** Album key → soundtrack release found by an album search ("none" = searched, nothing verified). */
    val albumReleases: Map<String, String> = emptyMap(),
    /** Song id → the album you put it in: "name\u0001album key to join" (Merge / Move songs). */
    val albumMoves: Map<Long, String> = emptyMap(),
    /** Artist name key → the name of the person it really is (Same person as…). */
    val artistSame: Map<String, String> = emptyMap(),
    /** Artist name keys that must never be joined with another name (Separate names). */
    val artistApart: Set<String> = emptySet(),
    /** Page → its own background choice ("artist:<key>", "album:<key>", "playlist:<id>"). Missing = the default. */
    val backgrounds: Map<String, PageBg> = emptyMap(),
    /** Your corrections, newest first. */
    val corrections: List<Correction> = emptyList(),
    /** Song id → why it is waiting (PAUSED_WIFI_ONLY, NETWORK_ERROR, RATE_LIMITED…), cleared when it is checked. */
    val pending: Map<Long, String> = emptyMap(),
    /** A picture or link shared to Cantus, waiting on the Import picture screen. */
    val incoming: IncomingShare? = null,
    /** Where the next shared picture goes (set by "Search on Pinterest"). */
    val pendingImport: PendingImport? = null,
    /** Shares received, newest first (latest 50), for the report. */
    val imports: List<ImportEvent> = emptyList(),
    /**
     * Song ids Cantus has already seen (null = no list yet: the first scan only records them and marks nothing new),
     * and songs that are new: id → when they were first found. A song stops being new when it is played, marked as
     * seen, or after 7 days. Song info arriving never makes a song new again.
     */
    val knownIds: Set<Long>? = null,
    val newSongs: Map<Long, Long> = emptyMap(),
    /** A song's own full-player choice (missing = follow More → Appearance → Full player). */
    val songVisual: Map<Long, PlayerVisual> = emptyMap(),
    /** Your edits to song info (kept in Cantus; files are never changed). */
    val songEdits: Map<Long, SongEdit> = emptyMap(),
)

class Store(private val context: Context) {
    private val file = File(context.filesDir, "cantus.json")
    private val _data = MutableStateFlow(load())
    val data: StateFlow<AppData> = _data.asStateFlow()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Only the saved pictures, so lists redraw when a picture changes and not on every play count. */
    val artwork: StateFlow<Map<String, ArtRef>> = _data.map { it.artwork }.distinctUntilChanged()
        .stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, _data.value.artwork)

    init {
        @OptIn(FlowPreview::class)
        _data.drop(1).debounce(400).onEach { save(it) }.launchIn(scope)
    }

    fun update(change: (AppData) -> AppData) = _data.update(change)

    /** Writes to disk now (used before handing over to another screen, so nothing is lost if Android closes the app). */
    fun flush() = save(_data.value)
    fun settings(change: (Settings) -> Settings) = _data.update { it.copy(settings = change(it.settings)) }

    val fileSize: Long get() = file.length()

    private fun load(): AppData = runCatching { if (file.exists()) fromJson(JSONObject(file.readText())) else AppData() }.getOrDefault(AppData())

    @Synchronized
    private fun save(d: AppData) {
        runCatching {
            val tmp = File(file.parentFile, "cantus.json.tmp")
            tmp.writeText(toJson(d, includeCache = true).toString())
            tmp.renameTo(file)
        }
    }

    /** The backup file: your data without the MusicBrainz download cache. */
    fun exportJson(): String = toJson(_data.value, includeCache = false).toString(2)

    fun importJson(text: String): Boolean = runCatching {
        val imported = fromJson(JSONObject(text))
        _data.update { imported.copy(releases = it.releases, artists = it.artists, artwork = it.artwork, matchLog = it.matchLog) }
        true
    }.getOrDefault(false)

    fun clearCache() = _data.update { it.copy(releases = emptyMap(), artists = emptyMap()) }

    // ---------------- JSON ----------------

    private fun toJson(d: AppData, includeCache: Boolean): JSONObject = JSONObject().apply {
        put("version", 1)
        put("settings", settingsJson(d.settings))
        put("favorites", JSONArray(d.favorites))
        put("playCounts", JSONObject().apply { d.playCounts.forEach { (k, v) -> put(k.toString(), v) } })
        put("lastPlayed", JSONObject().apply { d.lastPlayed.forEach { (k, v) -> put(k.toString(), v) } })
        put("history", JSONArray().apply { d.history.forEach { put(JSONArray(listOf(it.songId, it.at, it.listenedMs))) } })
        put("playlists", JSONArray().apply {
            d.playlists.forEach { put(JSONObject().put("id", it.id).put("name", it.name).put("songs", JSONArray(it.songIds)).put("created", it.createdAt)) }
        })
        put("gems", JSONArray().apply {
            d.gems.forEach { put(JSONObject().put("id", it.id).put("song", it.songId).put("start", it.startMs).put("end", it.endMs).put("label", it.label)) }
        })
        put("hiddenFolders", JSONArray(d.hiddenFolders.toList()))
        put("excludedFolders", JSONArray(d.excludedFolders.toList()))
        put("songInfo", JSONObject().apply { d.songInfo.forEach { (k, v) -> put(k.toString(), infoJson(v)) } })
        put("notFound", JSONArray(d.notFound.toList()))
        put("lyrics", JSONObject().apply { d.lyrics.forEach { (k, v) -> put(k.toString(), v) } })
        put("movies", JSONObject().apply { d.movies.forEach { (k, v) -> put(k, JSONObject().put("t", v.title).putOpt("a", v.about).putOpt("d", v.description).put("at", v.checkedAt)) } })
        put("notFoundAt", JSONObject().apply { d.notFoundAt.forEach { (k, v) -> put(k.toString(), v) } })
        put("albumReleases", JSONObject().apply { d.albumReleases.forEach { (k, v) -> put(k, v) } })
        put("albumMoves", JSONObject().apply { d.albumMoves.forEach { (k, v) -> put(k.toString(), v) } })
        put("artistSame", JSONObject().apply { d.artistSame.forEach { (k, v) -> put(k, v) } })
        put("artistApart", JSONArray(d.artistApart.toList()))
        put("backgrounds", JSONObject().apply { d.backgrounds.forEach { (k, v) -> put(k, JSONObject().put("src", v.source).put("dim", v.dim.toDouble()).put("blur", v.blur).put("gray", v.gray).put("align", v.align)
            .put("sat", v.saturation.toDouble()).put("grad", v.gradient.toDouble()).apply { v.frame?.let { put("fr", framingJson(it)) } }) } })
        put("corrections", JSONArray().apply { d.corrections.forEach { c -> put(JSONObject().put("id", c.id).put("at", c.at).put("k", c.kind).put("t", c.title).put("d", c.detail)
            .put("b", JSONObject().apply { c.before.forEach { (k, v) -> put(k.toString(), v ?: JSONObject.NULL) } }).put("n", JSONArray(c.names))) } })
        put("pending", JSONObject().apply { d.pending.forEach { (k, v) -> put(k.toString(), v) } })
        d.incoming?.let { i -> put("incoming", JSONObject().put("id", i.id).put("at", i.at).put("src", i.source).put("act", i.action).put("mime", i.mime)
            .put("files", JSONArray(i.files)).put("urls", JSONArray(i.urls)).put("payload", i.payload).put("problems", JSONArray(i.problems))) }
        d.pendingImport?.let { p -> put("pendingImport", JSONObject().put("id", p.id).put("at", p.at).put("k", p.kind).put("e", p.entity).put("t", p.title).put("p", p.purpose).put("q", p.query).put("o", p.origin)) }
        put("imports", JSONArray().apply { d.imports.forEach { e -> put(JSONObject().put("at", e.at).put("src", e.source).put("act", e.action).put("mime", e.mime).put("pay", e.payload)
            .put("s", e.session).put("t", e.target).put("p", e.purpose).put("r", e.retrieval).put("st", e.status).put("why", e.reason)) } })
        put("artwork", JSONObject().apply { d.artwork.forEach { (k, v) -> put(k, artJson(v)) } })
        d.knownIds?.let { put("knownIds", JSONArray(it.toList())) }
        put("newSongs", JSONObject().apply { d.newSongs.forEach { (k, v) -> put(k.toString(), v) } })
        put("songVisual", JSONObject().apply { d.songVisual.forEach { (k, v) -> put(k.toString(), v.name) } })
        put("songEdits", JSONObject().apply { d.songEdits.forEach { (k, e) -> put(k.toString(), JSONObject().putOpt("t", e.title).putOpt("a", e.artist).putOpt("al", e.album).putOpt("y", e.year).putOpt("n", e.track)) } })
        if (includeCache) put("matchLog", JSONObject().apply { d.matchLog.forEach { (k, v) -> put(k.toString(), attemptJson(v)) } })
        if (includeCache) {
            put("releases", JSONObject().apply { d.releases.forEach { (k, v) -> put(k, releaseJson(v)) } })
            put("artists", JSONObject().apply {
                d.artists.forEach { (k, v) -> put(k, JSONObject().put("id", v.id).put("name", v.name).putOpt("dis", v.disambiguation).putOpt("area", v.area).putOpt("type", v.type).putOpt("desc", v.description).putOpt("img", v.imageUrl).putOpt("wd", v.wikidataId).putOpt("about", v.about)) }
            })
        }
    }

    private fun fromJson(o: JSONObject): AppData = AppData(
        settings = o.optJSONObject("settings")?.let { settingsFrom(it) } ?: Settings(),
        favorites = o.optJSONArray("favorites").longs(),
        playCounts = o.optJSONObject("playCounts").map { k, v -> k.toLong() to (v as Number).toInt() },
        lastPlayed = o.optJSONObject("lastPlayed").map { k, v -> k.toLong() to (v as Number).toLong() },
        history = o.optJSONArray("history").objects { a -> (a as JSONArray).let { PlayEvent(it.getLong(0), it.getLong(1), it.getLong(2)) } },
        playlists = o.optJSONArray("playlists").objects { p ->
            p as JSONObject; Playlist(p.getLong("id"), p.getString("name"), p.optJSONArray("songs").longs(), p.optLong("created"))
        },
        gems = o.optJSONArray("gems").objects { g ->
            g as JSONObject; Gem(g.getLong("id"), g.getLong("song"), g.getLong("start"), g.getLong("end"), g.optString("label", "Gem"))
        },
        hiddenFolders = o.optJSONArray("hiddenFolders").strings().toSet(),
        excludedFolders = o.optJSONArray("excludedFolders").strings().toSet(),
        songInfo = o.optJSONObject("songInfo").map { k, v -> k.toLong() to infoFrom(v as JSONObject) },
        notFound = o.optJSONArray("notFound").longs().toSet(),
        lyrics = o.optJSONObject("lyrics").map { k, v -> k.toLong() to (v as String) },
        movies = o.optJSONObject("movies").map { k, v -> v as JSONObject; k to MovieAbout(v.optString("t"), v.optStr("a"), v.optStr("d"), v.optLong("at")) },
        notFoundAt = o.optJSONObject("notFoundAt").map { k, v -> k.toLong() to (v as Number).toLong() },
        albumReleases = o.optJSONObject("albumReleases").map { k, v -> k to (v as String) },
        albumMoves = o.optJSONObject("albumMoves").map { k, v -> k.toLong() to (v as String) },
        artistSame = o.optJSONObject("artistSame").map { k, v -> k to (v as String) },
        artistApart = o.optJSONArray("artistApart").strings().toSet(),
        backgrounds = o.optJSONObject("backgrounds").map { k, v -> v as JSONObject; k to PageBg(v.optString("src", "art"), v.optDouble("dim", 0.78).toFloat(), v.optInt("blur", 1), v.optBoolean("gray"), v.optString("align", "top"),
            framingFrom(v.optJSONObject("fr")), v.optDouble("sat", 1.0).toFloat(), v.optDouble("grad", 1.0).toFloat()) },
        corrections = o.optJSONArray("corrections").objects { x -> x as JSONObject; Correction(x.getLong("id"), x.getLong("at"), x.getString("k"), x.optString("t"), x.optString("d"),
            x.optJSONObject("b").map { k, v -> k.toLong() to (if (v == JSONObject.NULL) null else v as String) }, x.optJSONArray("n").strings()) },
        pending = o.optJSONObject("pending").map { k, v -> k.toLong() to (v as String) },
        incoming = o.optJSONObject("incoming")?.let { i -> runCatching { IncomingShare(i.getString("id"), i.getLong("at"), i.optString("src"), i.optString("act"), i.optString("mime"),
            i.optJSONArray("files").strings(), i.optJSONArray("urls").strings(), i.optString("payload"), i.optJSONArray("problems").strings()) }.getOrNull() },
        pendingImport = o.optJSONObject("pendingImport")?.let { p -> runCatching { PendingImport(p.getString("id"), p.getLong("at"), p.getString("k"), p.getString("e"), p.optString("t"), p.optString("p"), p.optString("q"), p.optString("o")) }.getOrNull() },
        imports = o.optJSONArray("imports").objects { x -> x as JSONObject; ImportEvent(x.optLong("at"), x.optString("src"), x.optString("act"), x.optString("mime"), x.optString("pay"),
            x.optString("s"), x.optString("t"), x.optString("p"), x.optString("r"), x.optString("st"), x.optString("why")) },
        artwork = o.optJSONObject("artwork").map { k, v -> k to artFrom(v as JSONObject) },
        knownIds = o.optJSONArray("knownIds")?.longs()?.toSet(),
        newSongs = o.optJSONObject("newSongs").map { k, v -> k.toLong() to (v as Number).toLong() },
        songVisual = o.optJSONObject("songVisual").map { k, v -> k.toLong() to (PlayerVisual.of(v as String) ?: error("unknown")) },
        songEdits = o.optJSONObject("songEdits").map { k, v -> v as JSONObject; k.toLong() to SongEdit(v.optStr("t"), v.optStr("a"), v.optStr("al"), if (v.has("y")) v.getInt("y") else null, if (v.has("n")) v.getInt("n") else null) },
        matchLog = o.optJSONObject("matchLog").map { k, v -> k.toLong() to attemptFrom(v as JSONObject) },
        releases = o.optJSONObject("releases").map { k, v -> k to releaseFrom(v as JSONObject) },
        artists = o.optJSONObject("artists").map { k, v ->
            v as JSONObject; k to ArtistInfo(v.getString("id"), v.getString("name"), v.optStr("dis"), v.optStr("area"), v.optStr("type"), v.optStr("desc"), v.optStr("img"), v.optStr("wd"), v.optStr("about"))
        },
    )

    private fun settingsJson(s: Settings) = JSONObject().apply {
        put("hideShortClips", s.hideShortClips); put("minDurationSec", s.minDurationSec); put("incognito", s.incognito); put("wifiOnly", s.wifiOnly)
        put("scanOnOpen", s.scanOnOpen); put("cleanNames", s.cleanNames); put("songInfoEnabled", s.songInfoEnabled)
        put("songInfoAsked", s.songInfoAsked); put("coverArt", s.coverArt); put("useItunes", s.useItunes); put("useWikidata", s.useWikidata); put("matchFix", s.matchFix); put("lockScreenArt", s.lockScreenArt)
        put("upNextInNotification", s.upNextInNotification); put("themeMode", s.themeMode.name); put("dynamicColor", s.dynamicColor); put("accent", s.accent)
        put("albumArtColors", s.albumArtColors); put("showBadges", s.showBadges); put("gapless", s.gapless)
        put("crossfade", s.crossfade); put("crossfadeSec", s.crossfadeSec); put("speed", s.speed.toDouble())
        put("skipSilence", s.skipSilence); put("replayGain", s.replayGain.name); put("pauseOnUnplug", s.pauseOnUnplug)
        put("resumeOnConnect", s.resumeOnConnect); put("sortBy", s.sortBy.name); put("sortAscending", s.sortAscending)
        put("gridView", s.gridView); putOpt("folderFilter", s.folderFilter); put("eqEnabled", s.eqEnabled)
        put("formatFilter", JSONArray(s.formatFilter.toList())); put("tabOrder", JSONArray(s.tabOrder)); put("hiddenTabs", JSONArray(s.hiddenTabs.toList())); put("tabLabels", s.tabLabels); put("hideBarOnScroll", s.hideBarOnScroll); put("startTab", s.startTab); put("lyricsOnline", s.lyricsOnline); put("lyricsIntoFile", s.lyricsIntoFile)
        put("eqPreset", s.eqPreset); put("eqBands", JSONArray(s.eqBands)); put("bassBoost", s.bassBoost)
        put("virtualizer", s.virtualizer); put("lastBackupAt", s.lastBackupAt); put("repairVersion", s.repairVersion); put("pageBackgrounds", s.pageBackgrounds); put("bgDim", s.bgDim.toDouble()); put("bgBlur", s.bgBlur); put("bgGray", s.bgGray); put("playerLook", s.playerLook); put("customArt", s.customArt); put("dArS", s.discoArtistSort); put("dArF", s.discoArtistShow); put("dAlS", s.discoAlbumSort); put("dAlF", s.discoAlbumShow); put("lastScanAt", s.lastScanAt)
        put("pVis", s.playerVisual.name); put("pDim", s.playerBgDim.toDouble()); put("pBlur", s.playerBgBlur); put("updChk", s.updateChecks); put("updPre", s.updatePreviews)
    }

    private fun settingsFrom(o: JSONObject): Settings {
        val d = Settings()
        return Settings(
            hideShortClips = o.optBoolean("hideShortClips", d.hideShortClips),
            minDurationSec = o.optInt("minDurationSec", d.minDurationSec),
            incognito = o.optBoolean("incognito", d.incognito),
            wifiOnly = o.optBoolean("wifiOnly", d.wifiOnly),
            scanOnOpen = o.optBoolean("scanOnOpen", d.scanOnOpen),
            cleanNames = o.optBoolean("cleanNames", d.cleanNames),
            songInfoEnabled = true, // Dec 2026: song info is built in (no switch)
            songInfoAsked = true,
            coverArt = o.optBoolean("coverArt", d.coverArt),
            useItunes = true, useWikidata = true, matchFix = o.optInt("matchFix", 0),
            lockScreenArt = o.optBoolean("lockScreenArt", d.lockScreenArt),
            upNextInNotification = o.optBoolean("upNextInNotification", d.upNextInNotification),
            themeMode = runCatching { ThemeMode.valueOf(o.getString("themeMode")) }.getOrDefault(d.themeMode),
            dynamicColor = o.optBoolean("dynamicColor", d.dynamicColor),
            accent = o.optInt("accent", 0),
            albumArtColors = o.optBoolean("albumArtColors", d.albumArtColors),
            showBadges = o.optBoolean("showBadges", d.showBadges),
            gapless = o.optBoolean("gapless", d.gapless),
            crossfade = o.optBoolean("crossfade", d.crossfade),
            crossfadeSec = o.optInt("crossfadeSec", d.crossfadeSec),
            speed = o.optDouble("speed", 1.0).toFloat(),
            skipSilence = o.optBoolean("skipSilence", d.skipSilence),
            replayGain = runCatching { ReplayGainMode.valueOf(o.getString("replayGain")) }.getOrDefault(d.replayGain),
            pauseOnUnplug = o.optBoolean("pauseOnUnplug", d.pauseOnUnplug),
            resumeOnConnect = o.optBoolean("resumeOnConnect", d.resumeOnConnect),
            sortBy = runCatching { SortBy.valueOf(o.getString("sortBy")) }.getOrDefault(d.sortBy),
            sortAscending = o.optBoolean("sortAscending", d.sortAscending),
            gridView = o.optBoolean("gridView", d.gridView),
            folderFilter = o.optStr("folderFilter"),
            formatFilter = o.optJSONArray("formatFilter").strings().toSet(),
            tabOrder = o.optJSONArray("tabOrder").strings().ifEmpty { d.tabOrder }, hiddenTabs = o.optJSONArray("hiddenTabs").strings().toSet(),
            tabLabels = o.optInt("tabLabels", 0), hideBarOnScroll = o.optBoolean("hideBarOnScroll", false), startTab = o.optStr("startTab") ?: "HOME",
            lyricsOnline = true, // lyrics are looked up automatically
            lyricsIntoFile = false, // Cantus never writes into music files
            eqEnabled = o.optBoolean("eqEnabled", d.eqEnabled),
            eqPreset = o.optString("eqPreset", d.eqPreset),
            eqBands = o.optJSONArray("eqBands")?.let { a -> List(a.length()) { a.getInt(it) } } ?: d.eqBands,
            bassBoost = o.optInt("bassBoost", 0),
            virtualizer = o.optInt("virtualizer", 0),
            lastBackupAt = o.optLong("lastBackupAt", 0),
            repairVersion = o.optInt("repairVersion", 0),
            pageBackgrounds = o.optBoolean("pageBackgrounds", true), bgDim = o.optDouble("bgDim", 0.78).toFloat(), bgBlur = o.optInt("bgBlur", 1), bgGray = o.optBoolean("bgGray", false),
            // Before Dec 21 the look list also had Custom (your background, with the artwork on top) and Plain.
            // They became full-player modes: Custom → Background only, Plain → Minimal; the look goes back to Classic.
            playerLook = o.optString("playerLook", "Classic").let { if (it == "Custom" || it == "Plain") "Classic" else it }, customArt = o.optInt("customArt", 0),
            playerVisual = PlayerVisual.of(o.optStr("pVis")) ?: when (o.optString("playerLook")) { "Custom" -> PlayerVisual.BACKGROUND; "Plain" -> PlayerVisual.MINIMAL; else -> PlayerVisual.ARTWORK },
            playerBgDim = o.optDouble("pDim", 0.45).toFloat(), playerBgBlur = o.optInt("pBlur", 0), updateChecks = o.optBoolean("updChk", true), updatePreviews = o.optBoolean("updPre", false),
            discoArtistSort = o.optString("dArS", "NAME_AZ"), discoArtistShow = o.optString("dArF", "ALL"), discoAlbumSort = o.optString("dAlS", "NAME_AZ"), discoAlbumShow = o.optString("dAlF", "ALL"), lastScanAt = o.optLong("lastScanAt", 0),
        )
    }

    private fun infoJson(i: SongInfo) = JSONObject().apply {
        put("rec", i.recordingId); put("title", i.title); put("artists", JSONArray(i.artists)); put("artistIds", JSONArray(i.artistIds))
        putOpt("rel", i.releaseId); putOpt("relTitle", i.releaseTitle); putOpt("type", i.releaseGroupType); putOpt("date", i.releaseDate)
        putOpt("label", i.label); putOpt("track", i.trackNumber); putOpt("tracks", i.trackCount); putOpt("isrc", i.isrc)
        putOpt("lang", i.language); put("composers", JSONArray(i.composers)); put("lyricists", JSONArray(i.lyricists))
        put("score", i.score); put("checked", i.checkedAt); put("manual", i.manual); put("src", i.source); putOpt("coverUrl", i.coverUrl)
    }

    private fun infoFrom(o: JSONObject) = SongInfo(
        recordingId = o.getString("rec"), title = o.optString("title"), artists = o.optJSONArray("artists").strings(),
        artistIds = o.optJSONArray("artistIds").strings(), releaseId = o.optStr("rel"), releaseTitle = o.optStr("relTitle"),
        releaseGroupType = o.optStr("type"), releaseDate = o.optStr("date"), label = o.optStr("label"),
        trackNumber = if (o.has("track")) o.getInt("track") else null, trackCount = if (o.has("tracks")) o.getInt("tracks") else null,
        isrc = o.optStr("isrc"), language = o.optStr("lang"), composers = o.optJSONArray("composers").strings(),
        lyricists = o.optJSONArray("lyricists").strings(), score = o.optInt("score"), checkedAt = o.optLong("checked"),
        manual = o.optBoolean("manual"), source = o.optStr("src") ?: "MusicBrainz", coverUrl = o.optStr("coverUrl"),
    )

    private fun artJson(a: ArtRef) = JSONObject().apply {
        put("kind", a.kind.name); put("entity", a.entity); put("file", a.file); putOpt("url", a.sourceUrl); put("provider", a.provider)
        put("w", a.width); put("h", a.height); put("mime", a.mime); put("bytes", a.bytes); put("hash", a.hash); put("manual", a.manual)
        put("created", a.createdAt); put("updated", a.updatedAt)
        if (!a.framing.isDefault) put("fr", framingJson(a.framing))
    }

    private fun framingJson(f: Framing) = JSONObject().put("x", f.x.toDouble()).put("y", f.y.toDouble()).put("z", f.zoom.toDouble()).put("fit", f.fit)
    private fun framingFrom(o: JSONObject?) = o?.let { Framing(it.optDouble("x", 0.5).toFloat(), it.optDouble("y", 0.5).toFloat(), it.optDouble("z", 1.0).toFloat(), it.optBoolean("fit")).clamped() }

    private fun artFrom(o: JSONObject) = ArtRef(
        ArtKind.valueOf(o.getString("kind")), o.getString("entity"), o.getString("file"), o.optStr("url"), o.optString("provider"),
        o.optInt("w"), o.optInt("h"), o.optString("mime", "image/jpeg"), o.optLong("bytes"), o.optString("hash"), o.optBoolean("manual"),
        o.optLong("created"), o.optLong("updated"), framingFrom(o.optJSONObject("fr")) ?: Framing.DEFAULT,
    )

    private fun attemptJson(a: MatchAttempt) = JSONObject().apply {
        put("at", a.at); put("q", JSONArray(a.queries)); put("p", JSONArray(a.providers)); putOpt("best", a.best); put("score", a.bestScore)
        put("reason", a.reason); put("found", a.matched)
    }

    private fun attemptFrom(o: JSONObject) = MatchAttempt(
        o.optLong("at"), o.optJSONArray("q").strings(), o.optJSONArray("p").strings(), o.optStr("best"), o.optInt("score"), o.optString("reason"), o.optBoolean("found"),
    )

    private fun releaseJson(r: ReleaseInfo) = JSONObject().apply {
        put("id", r.id); put("title", r.title); put("artist", r.artist); putOpt("date", r.date); putOpt("label", r.label); putOpt("type", r.type)
        put("cover", r.hasCover); putOpt("coverUrl", r.coverUrl); put("src", r.source)
        put("tracks", JSONArray().apply { r.tracks.forEach { put(JSONObject().put("n", it.number).put("t", it.title).put("l", it.lengthMs).put("r", it.recordingId)) } })
    }

    private fun releaseFrom(o: JSONObject) = ReleaseInfo(
        id = o.getString("id"), title = o.getString("title"), artist = o.optString("artist"), date = o.optStr("date"),
        label = o.optStr("label"), type = o.optStr("type"), hasCover = o.optBoolean("cover"), coverUrl = o.optStr("coverUrl"), source = o.optStr("src") ?: "MusicBrainz",
        tracks = o.optJSONArray("tracks").objects { t -> t as JSONObject; ReleaseTrack(t.getInt("n"), t.getString("t"), t.optLong("l"), t.optString("r")) },
    )
}

// ---- small JSON helpers ----
internal fun JSONObject.optStr(key: String): String? = if (has(key) && !isNull(key)) optString(key).ifBlank { null } else null
internal fun JSONArray?.longs(): List<Long> = if (this == null) emptyList() else List(length()) { getLong(it) }
internal fun JSONArray?.strings(): List<String> = if (this == null) emptyList() else List(length()) { getString(it) }
internal fun <T> JSONArray?.objects(f: (Any) -> T): List<T> =
    if (this == null) emptyList() else (0 until length()).mapNotNull { runCatching { f(get(it)) }.getOrNull() }
internal fun <K, V> JSONObject?.map(f: (String, Any) -> Pair<K, V>): Map<K, V> =
    if (this == null) emptyMap() else keys().asSequence().mapNotNull { k -> runCatching { f(k, get(k)) }.getOrNull() }.toMap()
