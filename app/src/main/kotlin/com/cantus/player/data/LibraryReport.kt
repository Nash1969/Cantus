package com.cantus.player.data

import android.content.Context
import android.os.Build
import com.cantus.player.ui.Album
import com.cantus.player.ui.Artist
import com.cantus.player.ui.LibraryBuilder
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The full library report: every sheet is built from what Cantus really stores. Anything Cantus doesn't
 * keep is written as NOT_TRACKED (never guessed). All counts come from one snapshot of the data.
 *
 * How a play is counted: a song counts as played once you listened to 30 seconds of it, or half of it if it is
 * shorter (Incognito plays are not counted). Listening time comes from the play history: each time a song
 * stops after at least 5 seconds, the time listened is saved (the latest 20 000 are kept).
 */
internal object LibraryReport {
    private val day = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val time = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    private fun d(ms: Long?) = if (ms == null || ms <= 0) "" else day.format(Date(ms))
    private fun t(ms: Long?) = if (ms == null || ms <= 0) "" else time.format(Date(ms))
    private fun mins(ms: Long) = if (ms <= 0) "0" else "%.1f".format(Locale.US, ms / 60_000.0)
    private fun dur(ms: Long) = formatDuration(ms)

    /** One processing state per song, so the states always add up to the number of songs. */
    fun status(id: Long, data: AppData): String = when {
        data.songInfo[id]?.manual == true -> "MANUALLY_MATCHED"
        id in data.songInfo -> "MATCHED"
        data.pending[id] == "KEPT_FILE" -> "KEPT_FILE_INFO"
        data.pending[id] == MetadataWork.NEEDS_REVIEW -> "NEEDS_REVIEW"
        id in data.notFound -> "NOT_FOUND"
        data.pending[id] != null -> data.pending.getValue(id)
        else -> "NOT_CHECKED"
    }

    fun tables(context: Context, songs: List<Song>, data: AppData, albums: List<Album>, artists: List<Artist>, folders: List<Folder>, parts: ReportParts): List<Table> {
        val out = ArrayList<Table>()
        val plays = data.playCounts
        val listened = data.history.groupBy { it.songId }.mapValues { (_, l) -> l.sumOf { it.listenedMs } }
        val albumOf = albums.flatMap { a -> a.songs.map { it.id to a } }.toMap()
        val byId = songs.associateBy { it.id }
        val file = { s: Song -> if (parts.filePaths) s.path else s.path.substringAfterLast('/') }
        val statuses = songs.groupingBy { status(it.id, data) }.eachCount()

        // ---- 1. Overview ----
        val art = data.artwork
        val dupAlbums = duplicateAlbumCandidates(albums)
        val dupArtists = duplicateArtistCandidates(artists)
        out += Table("Overview", listOf("Item", "Value", "Note"), listOfNotNull(
            listOf("App", "Cantus " + runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull().orEmpty(), ""),
            listOf("Android", "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})", ""),
            listOf("Report made", t(System.currentTimeMillis()), ""),
            listOf("Data format", "cantus.json (no database)", "Cantus keeps everything in one file, not a Room database"),
            listOf("Songs", songs.size.toString(), "Shown in the app (hidden folders and short clips not included)"),
        ) + (listOf("MATCHED", "MANUALLY_MATCHED", "NEEDS_REVIEW", "NOT_FOUND", "KEPT_FILE_INFO", "QUEUED", "WAITING_FOR_NETWORK", "WAITING_FOR_RETRY", "FAILED", "NOT_CHECKED") +
            statuses.keys.filter { it !in setOf("MATCHED", "MANUALLY_MATCHED", "NEEDS_REVIEW", "NOT_FOUND", "KEPT_FILE_INFO", "QUEUED", "WAITING_FOR_NETWORK", "WAITING_FOR_RETRY", "FAILED", "NOT_CHECKED") }).map {
            listOf("  Songs $it", (statuses[it] ?: 0).toString(), when (it) {
                "NOT_CHECKED" -> "Not looked up yet (not the same as not found)"
                "NEEDS_REVIEW" -> "A close result was found but not sure enough; check in Find the right match"
                "WAITING_FOR_RETRY" -> "A source was busy or unreachable: tried again later, never counted as not found"
                "KEPT_FILE_INFO" -> "You chose \"None of these\": the file's own info is kept"
                "FAILED" -> "Still unreachable after 5 tries; tried again when new songs arrive or you retry"
                else -> ""
            })
        } + listOf(
            listOf("Song info job", MetadataWork.state.value, "Background job (WorkManager \"song-info\"). Runs only while songs are waiting, then stops"),
            listOf("  Last run", if (MetadataWork.lastRun > 0) t(MetadataWork.lastRun) + " • ${MetadataWork.lastProcessed} songs in ${MetadataWork.lastDurationMs / 1000} s" else "Not in this app session", "Counts restart when Cantus restarts"),
            listOf("  Queue (songs waiting)", songs.count { s -> s.id !in data.songInfo && s.id !in data.notFound && data.pending[s.id] != MetadataWork.NEEDS_REVIEW }.toString(), ""),
            listOf("  MusicBrainz resting (busy)", if (MusicBrainz.resting()) "Yes, until " + t(MusicBrainz.restUntil) else "No", "After 3 busy answers in 2 minutes it is left alone for 10 minutes"),
            listOf("Invalid file years ignored", songs.count { it.year > 0 && it.validYear == 0 }.toString(), "Years like 2047 in a file tag are not shown or used; the tag is unchanged"),
        ) + listOf(
            listOf("  Check: states add up", if (statuses.values.sum() == songs.size) "Yes (${statuses.values.sum()})" else "NO (${statuses.values.sum()})", ""),
            listOf("Albums", albums.size.toString(), ""),
            listOf("  with a verified track list", albums.count { it.verified }.toString(), "From a release checked to be this album"),
            listOf("Artists", artists.size.toString(), ""),
            listOf("Playlists", data.playlists.size.toString(), "Your own playlists"),
            listOf("Folders", folders.size.toString(), ""),
            listOf("Favourites", data.favorites.size.toString(), ""),
            listOf("Gems (favourite parts)", data.gems.size.toString(), ""),
            listOf("Plays counted", plays.values.sum().toString(), "30 s or half the song"),
            listOf("Listening time (minutes)", mins(data.history.sumOf { it.listenedMs }), "From the last ${data.history.size} plays kept"),
            listOf("Song info completion", pct(songs.count { it.id in data.songInfo }, songs.size), ""),
            listOf("Saved pictures", art.size.toString(), "Songs ${art.values.count { it.kind == ArtKind.SONG }} • albums ${art.values.count { it.kind == ArtKind.ALBUM }} • artists ${art.values.count { it.kind == ArtKind.ARTIST }}"),
            listOf("Possible duplicate albums", dupAlbums.size.toString(), "Kept apart because the evidence disagrees; see Duplicate check"),
            listOf("Possible duplicate artists", dupArtists.size.toString(), "Shared first name without evidence; see Duplicate check"),
            listOf("Genres", "NOT_TRACKED", "Cantus doesn't read genres"),
        ))
        if (parts.library) {
            // ---- 2. Songs ----
            out += Table("Songs", listOf("ID", "Title", "Artist (file)", "Album (file)", "Album in Cantus", "Year (file tag)", "Year (shown)", "Track", "Format", "Size MB", "Length", "Bitrate kbps",
                "Date added", "Status", "Matched title", "Matched artists", "Source", "Own picture", "Online lyrics", "Favourite", "Plays", "Minutes listened", "Last played", "File"),
                songs.sortedBy { it.title.lowercase() }.map { s ->
                    val i = data.songInfo[s.id]
                    listOf(s.id.toString(), s.title, s.artist, s.album.orEmpty(), albumOf[s.id]?.title.orEmpty(), s.year.takeIf { it > 0 }?.toString().orEmpty(), (i?.releaseDate?.take(4) ?: s.validYear.takeIf { it > 0 }?.toString()).orEmpty(), s.track.takeIf { it > 0 }?.toString().orEmpty(),
                        s.format.name, "%.1f".format(Locale.US, s.sizeBytes / 1_048_576.0), dur(s.durationMs), (s.bitrate / 1000).takeIf { it > 0 }?.toString().orEmpty(),
                        d(s.dateAddedSec * 1000), status(s.id, data), i?.title.orEmpty(), i?.artists?.joinToString(", ").orEmpty(), i?.source.orEmpty(),
                        art[ArtKeys.song(s.id)]?.let { if (it.manual) "Your pick" else it.provider } ?: "No (file art or album cover)",
                        if (s.id in data.lyrics) "Yes" else "No", if (s.id in data.favorites) "Yes" else "", (plays[s.id] ?: 0).toString(), mins(listened[s.id] ?: 0),
                        d(data.lastPlayed[s.id]), file(s))
                })
            // ---- 3. Unresolved ----
            out += Table("Unresolved songs", listOf("ID", "Title", "Artist", "Album", "Status", "Why", "Best result", "Score", "Searches tried", "Sources", "Last attempt", "Next try", "What to do"),
                songs.filter { it.id !in data.songInfo }.sortedBy { status(it.id, data) }.map { s ->
                    val a = data.matchLog[s.id]; val st = status(s.id, data)
                    listOf(s.id.toString(), s.title, s.artist, s.album.orEmpty(), st,
                        a?.reason ?: when (st) { "PAUSED_WIFI_ONLY" -> "Waiting for Wi-Fi (Wi-Fi only is on)"; "NETWORK_ERROR" -> "Sources couldn't be reached"; "RATE_LIMITED" -> "Source busy (HTTP 429/503)"; else -> "Not looked up yet" },
                        a?.best.orEmpty(), a?.bestScore?.toString().orEmpty(), a?.queries?.joinToString("; ").orEmpty(), a?.providers?.joinToString(", ").orEmpty(), t(a?.at),
                        if (st == "NOT_FOUND") d((data.notFoundAt[s.id] ?: 0) + 30L * 24 * 3600_000) else "Next sync",
                        if (st == "NOT_FOUND") "Song details → Find, or More → Source health and song info → Song info → Try not-found songs again" else "Nothing: it will be looked up")
                })
            // ---- 4. Albums ----
            out += Table("Albums", listOf("Album ID", "Name", "Other names", "Type", "Artist", "Year", "Label", "Verified track list", "Release ID", "Source", "Tracks in release", "On your phone", "Missing", "Cover", "Cover source", "Movie text", "Plays", "Minutes listened"),
                albums.map { a ->
                    val r = a.releaseId?.let { data.releases[it] }
                    val ref = art[ArtKeys.album(a.key)]
                    val m = data.movies[a.key]
                    listOf(a.key, a.title, a.names.filter { it != a.title }.joinToString(" / "), r?.type ?: "NOT_VERIFIED", a.artist, a.year.orEmpty(), r?.label.orEmpty(),
                        if (a.verified) "Yes" else "No", a.releaseId.orEmpty(), r?.source.orEmpty(), r?.tracks?.size?.toString() ?: "NOT_VERIFIED", a.songs.size.toString(),
                        r?.let { rel -> rel.tracks.count { tr -> a.songs.none { Matching.titleScore(it.title, tr.title) >= 80 } }.toString() } ?: "NOT_VERIFIED",
                        when { ref?.manual == true -> "Your pick"; ref != null -> "Saved"; a.coverUrl != null -> "Online (saved on first view)"; else -> "Songs' own art" },
                        ref?.provider ?: a.coverUrl?.let { if ("mzstatic" in it) "iTunes" else "Cover Art Archive" }.orEmpty(),
                        when { m == null -> "Not looked up"; m.about == null -> "No matching article"; else -> "Wikipedia: ${m.title}" },
                        a.songs.sumOf { plays[it.id] ?: 0 }.toString(), mins(a.songs.sumOf { listened[it.id] ?: 0 }))
                })
            // ---- 5. Track lists ----
            val trackRows = ArrayList<List<String>>(); val missingRows = ArrayList<List<String>>()
            for (a in albums) {
                val r = a.releaseId?.let { data.releases[it] } ?: continue
                for (tr in r.tracks) {
                    val local = a.songs.firstOrNull { data.songInfo[it.id]?.recordingId == tr.recordingId } ?: a.songs.firstOrNull { Matching.titleScore(it.title, tr.title) >= 80 }
                    trackRows += listOf(a.key, a.title, r.id, tr.number.toString(), tr.title, dur(tr.lengthMs), local?.id?.toString().orEmpty(), if (local != null) "Yes" else "No", local?.let { file(it) }.orEmpty(), r.source, if (a.verified) "Verified" else "NOT_VERIFIED")
                    if (local == null) missingRows += listOf(a.title, tr.number.toString(), tr.title, r.artist, dur(tr.lengthMs), r.title, r.source, "Not on your phone (verified release)")
                }
                for (s in a.songs) if (r.tracks.none { tr -> data.songInfo[s.id]?.recordingId == tr.recordingId || Matching.titleScore(s.title, tr.title) >= 80 })
                    trackRows += listOf(a.key, a.title, r.id, "", s.title, dur(s.durationMs), s.id.toString(), "Yes", file(s), "Your file", "Not in the release's list (extra or other version)")
            }
            out += Table("Album track lists", listOf("Album ID", "Album", "Release ID", "No.", "Track", "Length", "Song ID", "On your phone", "File", "Source", "Check"), trackRows)
            out += Table("Missing album tracks", listOf("Album", "No.", "Track", "Artist", "Length", "Release", "Source", "Status"), missingRows)
            // ---- 6. Artists ----
            out += Table("Artists", listOf("Artist ID", "Name", "Role", "Songs", "Albums", "MusicBrainz ID", "Description", "About text", "Photo", "Photo source", "Plays", "Minutes listened"),
                artists.map { a ->
                    val i = a.mbId?.let { data.artists[it] } ?: data.artists["name:" + NameCleaner.key(a.name)]
                    val ref = art[ArtKeys.artist(ArtResolver.artistKey(a.mbId, a.name))]
                    listOf(a.key, a.name, a.role.ifBlank { "Singer / artist" }, a.songs.size.toString(), albums.count { al -> al.songs.any { s -> a.songs.any { it.id == s.id } } }.toString(),
                        a.mbId.orEmpty(), i?.description.orEmpty(), if (i?.about != null) "Yes (Wikipedia)" else "No", when { ref?.manual == true -> "Your pick"; ref != null -> "Saved"; i?.imageUrl != null -> "Online"; else -> "None" },
                        ref?.provider ?: i?.imageUrl?.let { "Wikidata / Wikipedia" }.orEmpty(), a.songs.sumOf { plays[it.id] ?: 0 }.toString(), mins(a.songs.sumOf { listened[it.id] ?: 0 }))
                })
            out += Table("Artist songs", listOf("Artist", "Song ID", "Song", "Album", "Credit from"),
                artists.flatMap { a -> a.songs.map { s -> listOf(a.name, s.id.toString(), s.title, albumOf[s.id]?.title.orEmpty(), if (data.songInfo[s.id] != null) "Song info (${data.songInfo.getValue(s.id).source})" else "File tag") } })
            out += Table("Duplicate check", listOf("Kind", "Name A", "Name B", "Evidence", "Decision"),
                dupAlbums.map { listOf("Album", it.first, it.second, it.third, "Kept apart (needs your review)") } + dupArtists.map { listOf("Artist", it.first, it.second, it.third, "Kept apart (needs your review)") })
            // ---- 7. Playlists, favourites, gems, lyrics, folders ----
            out += Table("Playlists", listOf("ID", "Name", "Created", "Songs", "Length", "Missing songs"), data.playlists.map { p ->
                listOf(p.id.toString(), p.name, d(p.createdAt), p.songIds.size.toString(), dur(p.songIds.mapNotNull { byId[it] }.sumOf { it.durationMs }), p.songIds.count { it !in byId }.toString())
            })
            out += Table("Playlist songs", listOf("Playlist", "Position", "Song ID", "Song", "Artist", "Available"), data.playlists.flatMap { p ->
                p.songIds.mapIndexed { n, id -> listOf(p.name, (n + 1).toString(), id.toString(), byId[id]?.title ?: "(not on the phone)", byId[id]?.artist.orEmpty(), if (id in byId) "Yes" else "No") }
            })
            out += Table("Favourites", listOf("Song ID", "Song", "Artist", "Album", "Plays"), data.favorites.map { id -> listOf(id.toString(), byId[id]?.title ?: "(not on the phone)", byId[id]?.artist.orEmpty(), albumOf[id]?.title.orEmpty(), (plays[id] ?: 0).toString()) })
            out += Table("Gems", listOf("Gem ID", "Song ID", "Song", "Artist", "Start", "End", "Length", "Label"), data.gems.map { g ->
                listOf(g.id.toString(), g.songId.toString(), byId[g.songId]?.title ?: "(not on the phone)", byId[g.songId]?.artist.orEmpty(), dur(g.startMs), dur(g.endMs), dur(g.endMs - g.startMs), g.label)
            })
            out += Table("Lyrics", listOf("Song ID", "Song", "Online lyrics saved", "Synced (timed)", "Source", "Lyrics in the file"), songs.map { s ->
                val l = data.lyrics[s.id]
                listOf(s.id.toString(), s.title, if (l != null) "Yes" else "No", if (l != null && Regex("""\[\d{1,2}:\d{2}""").containsMatchIn(l)) "Yes" else if (l != null) "No" else "", if (l != null) "LRCLIB" else "", "NOT_TRACKED (read when played)")
            })
            out += Table("Folders", listOf("Folder", "Songs", "Size MB", "Length", "Hidden", "Not scanned"), folders.map { f ->
                listOf(if (parts.filePaths) f.path else f.name, f.songs.size.toString(), "%.1f".format(Locale.US, f.sizeBytes / 1_048_576.0), dur(f.durationMs), if (f.path in data.hiddenFolders) "Yes" else "", if (f.path in data.excludedFolders) "Yes" else "")
            })
        }
        if (parts.artwork) {
            val byHash = art.values.groupingBy { it.hash }.eachCount()
            fun name(r: ArtRef) = when (r.kind) {
                ArtKind.SONG -> r.entity.toLongOrNull()?.let { byId[it]?.title }.orEmpty()
                ArtKind.ALBUM -> albums.firstOrNull { it.key == r.entity }?.title.orEmpty()
                ArtKind.ARTIST -> artists.firstOrNull { ArtResolver.artistKey(it.mbId, it.name) == r.entity }?.name.orEmpty()
                ArtKind.BACKGROUND -> "Background: " + r.entity
            }
            out += Table("Artwork", listOf("Kind", "Entity", "Name", "Chosen by", "Source", "Address", "File", "File exists", "Width", "Height", "Type", "KB", "Hash", "Shared by", "Saved", "Changed", "Position x", "Position y", "Zoom", "Fit"),
                art.values.sortedBy { it.kind.name }.map { r ->
                    val f = File(context.filesDir, r.file)
                    listOf(r.kind.name, r.entity, name(r), if (r.manual) "You" else "Automatic", r.provider, r.sourceUrl.orEmpty(), r.file, if (f.isFile) "Yes" else "MISSING",
                        r.width.toString(), r.height.toString(), r.mime, (r.bytes / 1024).toString(), r.hash.take(16), (byHash[r.hash] ?: 1).toString(), t(r.createdAt), t(r.updatedAt),
                        "%.2f".format(Locale.US, r.framing.x), "%.2f".format(Locale.US, r.framing.y), "%.2f".format(Locale.US, r.framing.zoom), if (r.framing.fit) "Yes" else "No")
                })
            out += Table("Missing artwork", listOf("Kind", "Name", "Status"),
                albums.filter { ArtKeys.album(it.key) !in art && it.coverUrl == null }.map { listOf("Album", it.title, "No saved or verified cover (shows its songs' own art)") } +
                    artists.filter { a -> ArtKeys.artist(ArtResolver.artistKey(a.mbId, a.name)) !in art }.map { listOf("Artist", it.name, "No photo saved") } +
                    art.values.filter { !File(context.filesDir, it.file).isFile }.map { listOf(it.kind.name, name(it), "Picture file missing (broken reference)") })
        }
        if (parts.listening) {
            out += Table("Listening", listOf("Rank", "Song ID", "Song", "Artist", "Album", "Plays", "Minutes listened", "Average min per play", "First played", "Last played", "Favourite"),
                songs.sortedWith(compareByDescending<Song> { plays[it.id] ?: 0 }.thenByDescending { listened[it.id] ?: 0L }).mapIndexed { n, s ->
                    val h = data.history.filter { it.songId == s.id }
                    listOf((n + 1).toString(), s.id.toString(), s.title, s.artist, albumOf[s.id]?.title.orEmpty(), (plays[s.id] ?: 0).toString(), mins(listened[s.id] ?: 0),
                        if (h.isEmpty()) "" else mins(h.sumOf { it.listenedMs } / h.size), d(h.minOfOrNull { it.at }), d(data.lastPlayed[s.id]), if (s.id in data.favorites) "Yes" else "")
                })
            out += Table("Artist listening", listOf("Artist", "Songs played", "Plays", "Minutes listened", "Most played song", "Last played"), artists.map { a ->
                val top = a.songs.maxByOrNull { plays[it.id] ?: 0 }?.takeIf { (plays[it.id] ?: 0) > 0 }
                listOf(a.name, a.songs.count { (plays[it.id] ?: 0) > 0 }.toString(), a.songs.sumOf { plays[it.id] ?: 0 }.toString(), mins(a.songs.sumOf { listened[it.id] ?: 0 }), top?.title.orEmpty(), d(a.songs.mapNotNull { data.lastPlayed[it.id] }.maxOrNull()))
            }.sortedByDescending { it[2].toInt() } + listOf(listOf("Note: a song by several artists counts fully for each of them", "", "", "", "", "")))
            out += Table("Album listening", listOf("Album", "Songs on phone", "Songs played", "Plays", "Minutes listened", "Most played song", "Last played"), albums.map { a ->
                val top = a.songs.maxByOrNull { plays[it.id] ?: 0 }?.takeIf { (plays[it.id] ?: 0) > 0 }
                listOf(a.title, a.songs.size.toString(), a.songs.count { (plays[it.id] ?: 0) > 0 }.toString(), a.songs.sumOf { plays[it.id] ?: 0 }.toString(), mins(a.songs.sumOf { listened[it.id] ?: 0 }), top?.title.orEmpty(), d(a.songs.mapNotNull { data.lastPlayed[it.id] }.maxOrNull()))
            }.sortedByDescending { it[3].toInt() })
        }
        if (parts.history) out += Table("Play history", listOf("When", "Song ID", "Song", "Artist", "Album", "Minutes listened", "Counted as a play"),
            data.history.sortedByDescending { it.at }.map { e -> val s = byId[e.songId]; listOf(t(e.at), e.songId.toString(), s?.title ?: "(not on the phone)", s?.artist.orEmpty(), albumOf[e.songId]?.title.orEmpty(), mins(e.listenedMs), if (e.listenedMs >= minOf(30_000L, (s?.durationMs ?: 60_000) / 2)) "Yes" else "No") })
        if (parts.library) {
            // ---- 8. Diagnostics ----
            val st = data.settings
            out += Table("Settings", listOf("Setting", "Value"), listOf(
                "Theme" to st.themeMode.name, "Accent" to st.accent.toString(), "Song info" to st.songInfoEnabled.toString(), "Apple iTunes" to st.useItunes.toString(),
                "Wikidata / Wikipedia" to st.useWikidata.toString(), "Album covers online" to st.coverArt.toString(), "Find lyrics online" to st.lyricsOnline.toString(),
                "Wi-Fi only" to st.wifiOnly.toString(), "Incognito" to st.incognito.toString(), "Clean names" to st.cleanNames.toString(), "Sort" to "${st.sortBy} ${if (st.sortAscending) "A→Z" else "Z→A"}",
                "Gapless" to st.gapless.toString(), "Crossfade" to if (st.crossfade) "${st.crossfadeSec} s" else "Off", "Speed" to st.speed.toString(), "ReplayGain" to st.replayGain.name,
                "Equalizer" to if (st.eqEnabled) st.eqPreset else "Off", "Skip silence" to st.skipSilence.toString(), "Lock screen art" to st.lockScreenArt.toString(),
                "Start tab" to st.startTab, "Hidden tabs" to st.hiddenTabs.joinToString(", "), "Matching rules version" to st.matchFix.toString(), "Library repair version" to st.repairVersion.toString(),
            ).map { listOf(it.first, it.second) })
            val dirSize = { f: File -> if (f.exists()) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else 0L }
            val root = File(context.filesDir, "artwork")
            out += Table("Storage", listOf("Item", "KB"), listOf(
                "cantus.json (all your data)" to File(context.filesDir, "cantus.json").length(), "Saved artwork (all)" to dirSize(root),
                "  songs" to dirSize(File(root, "songs")), "  albums" to dirSize(File(root, "albums")), "  artists" to dirSize(File(root, "artists")), "  backgrounds" to dirSize(File(root, "backgrounds")),
                "Image cache (safe to clear)" to dirSize(File(context.cacheDir, "image_cache")), "Library list cache" to File(context.filesDir, "library.json").length(),
                "Online lyrics saved (count)" to data.lyrics.size.toLong() * 1024,
            ).map { listOf(it.first, (it.second / 1024).toString()) } + listOf(listOf("Orphan picture files", runCatching { root.walkTopDown().filter { it.isFile }.count { f -> data.artwork.values.none { File(context.filesDir, it.file).canonicalPath == f.canonicalPath } } }.getOrDefault(0).toString())))
            // Phone storage and music formats (real figures only).
            deviceSpace()?.let { sp ->
                out += Table("Phone storage", listOf("Item", "MB"), listOf(
                    "Phone total" to sp.total, "Free" to sp.free, "Music shown in Cantus" to StorageStats.totalBytes(songs),
                ).map { listOf(it.first, (it.second / 1_048_576).toString()) } +
                    StorageStats.formats(songs).map { listOf("Format ${it.name} (${it.count} songs)", (it.bytes / 1_048_576).toString()) } +
                    StorageStats.bitrates(songs).map { listOf("Quality: ${it.name}", "${it.count} songs") })
            }
            // Picture sources: what each one is, whether it is used, and the Pinterest decision.
            val s = data.settings
            out += Table("Artwork sources", listOf("Source", "Status", "Used for", "Notes"), listOf(
                listOf("Song file", "Always on", "Song pictures", "The picture stored inside the music file; read only, never changed"),
                listOf("Apple iTunes", if (s.songInfoEnabled) "On" else "Off (Song info off)", "Song and album pictures", "Public search API, no account"),
                listOf("Cover Art Archive", if (s.songInfoEnabled && s.coverArt) "On" else "Off", "Album covers", "Only for the verified MusicBrainz release"),
                listOf("Wikipedia / Wikimedia Commons", if (s.useWikidata) "On" else "Off", "Artist photos, movie posters", "Only the artist's or movie's own page; Commons is a wider search"),
                listOf("Openverse", if (s.songInfoEnabled || s.useWikidata) "On (picker only)" else "Off", "Picker search", "Openly licensed images; creator and licence shown on each picture"),
                listOf("From your phone", "Always on", "Any picture", "Android photo picker; only the picture you choose is read"),
                listOf("Shared to Cantus", "Always on", "Any picture", "Share → Cantus from another app, then \"Use this picture for…\""),
                listOf("Pinterest", "Search: not integrated • Share: yes", "-", "Pinterest's API has no public picture search for apps (only your own pins, or a partner-only beta). \"Search on Pinterest\" opens Pinterest; Share → Cantus brings a picture back. A shared Pin link is turned into its picture with Pinterest's public oEmbed (no login, no page reading)"),
                listOf("Deezer", "Removed", "-", "Hides its results in India"),
            ))
            val runs = ArtSearchLog.all()
            out += Table("Picture searches", listOf("Time", "For", "Mode", "Search words", "Source", "Query", "Status", "Shown as relevant", "Other results", "Chosen"),
                runs.flatMap { r -> r.runs.ifEmpty { listOf(ProviderRun("-", "", "offline or nothing to search", 0, 0, 0)) }.map { p ->
                    listOf(SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(r.at)), "${r.kind}: ${r.entity}", r.mode, r.fields.joinToString("; "), p.provider, p.query, p.status, p.accepted.toString(), p.rejected.toString(), r.selected.orEmpty())
                } }.ifEmpty { listOf(listOf("", "No picture searches since Cantus started", "", "", "", "", "", "", "", "")) })
            out += Table("Shared pictures", listOf("Time", "From app", "Intent action", "Type", "What was shared", "Pinterest search", "For", "Picture", "How it was fetched", "Result", "Reason"),
                (data.imports.map { e -> listOf(SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(e.at)), e.source, e.action, e.mime, e.payload, if (e.session == "none") "No" else "Yes (" + e.session.take(8) + ")", e.target, e.purpose, e.retrieval, e.status, e.reason) } +
                    listOfNotNull(data.pendingImport?.let { p -> listOf(SimpleDateFormat("d MMM HH:mm", Locale.US).format(Date(p.at)), "", "", "", "", "Waiting (" + p.id.take(8) + ")" + if (p.expired()) " • expired" else "", p.title, p.purpose, "", "waiting", "search words: " + p.query) }))
                        .ifEmpty { listOf(listOf("", "Nothing shared to Cantus yet", "", "", "", "", "", "", "", "", "")) })
            out += Table("Backgrounds", listOf("Page", "Picture", "Dim %", "Blur", "Black and white", "Position"),
                listOf(listOf("Default (Appearance)", if (s.pageBackgrounds) "Page's own picture" else "Off", (s.bgDim * 100).toInt().toString(), s.bgBlur.toString(), if (s.bgGray) "Yes" else "No", "Top")) +
                    data.backgrounds.map { (k, b) -> listOf(k, when (b.source) { "custom" -> "Your picture" + if (data.artwork.containsKey(ArtKeys.background(k))) "" else " (missing)"; "art" -> "Page's own picture"; "plain" -> "Theme colour"; else -> "Off" }, (b.dim * 100).toInt().toString(), b.blur.toString(), if (b.gray) "Yes" else "No", b.align) } +
                    listOf(listOf("Now Playing", "Look: ${s.playerLook}" + if (data.artwork.containsKey(ArtKeys.background("player"))) " • your background saved" else "", "", "", "", "")))
            val log = SourceLog.load().value
            out += Table("Sources detail", listOf("Source", "Events in log", "Busy (503) since app start", "Rate limited (429) since app start", "Couldn't connect", "Pictures failed", "Matched songs"), listOf(
                listOf("MusicBrainz", log.count { it.source == "MusicBrainz" }.toString(), SourceHealth.busyCount.toString(), SourceHealth.rateLimitCount.toString(),
                    log.count { it.source == "MusicBrainz" && "reached" in it.text }.toString(), "", data.songInfo.values.count { it.source == "MusicBrainz" }.toString()),
                listOf("Apple iTunes", log.count { it.source == "Apple iTunes" || it.source == "iTunes" }.toString(), "", "", "", log.count { it.source == "iTunes" && "picture" in it.text }.toString(), data.songInfo.values.count { it.source == "iTunes" }.toString()),
                listOf("Cover Art Archive", log.count { it.source == "Cover Art Archive" }.toString(), "", "", "", log.count { it.source == "Cover Art Archive" && "picture" in it.text }.toString(), ""),
                listOf("Wikidata / Wikipedia", log.count { it.source.startsWith("Wiki") }.toString(), "", "", "", log.count { it.source.startsWith("Wiki") && "picture" in it.text }.toString(), ""),
                listOf("Note", "The log keeps the latest ${SourceLog.MAX} events. Busy/limit counts restart when Cantus restarts.", "", "", "", "", ""),
            ))
            out += Table("Repair history", listOf("When", "Kind", "ID", "Before", "After", "Why", "Automatic"), RepairLog.all().map { listOf(t(it.at), it.entity, it.entityId, it.before, it.after, it.reason, if (it.automatic) "Yes" else "No") })
            out += Table("Issues", listOf("Issue", "How many", "Why", "What to do"), listOfNotNull(
                (statuses["NOT_FOUND"] ?: 0).takeIf { it > 0 }?.let { listOf("Songs not found", "$it", "No source has a matching recording (see Unresolved songs)", "Find the right match (song details, or More → Source health and song info), or wait for the 30-day retry") },
                (statuses["NEEDS_REVIEW"] ?: 0).takeIf { it > 0 }?.let { listOf("Songs that need your review", "$it", "A close result was found but not certain", "Open Find the right match and pick it, or None of these") },
                songs.count { status(it.id, data) in setOf("NOT_CHECKED", "PAUSED_WIFI_ONLY", "NETWORK_ERROR", "RATE_LIMITED") }.takeIf { it > 0 }?.let { listOf("Songs not checked yet", "$it", "Waiting for Wi-Fi, a busy source or the next sync", "Connect to Wi-Fi with Cantus open") },
                albums.count { !it.verified }.takeIf { it > 0 }?.let { listOf("Albums without a verified track list", "$it", "Only compilations or nothing matched; Cantus shows just your songs instead of a wrong list", "Open the album (Cantus looks for its soundtrack) or pick a match by hand") },
                dupAlbums.size.takeIf { it > 0 }?.let { listOf("Possible duplicate albums", "$it", "Similar names but different years", "Review in Duplicate check") },
                dupArtists.size.takeIf { it > 0 }?.let { listOf("Possible duplicate artists", "$it", "Same first name, no evidence they are one person", "Review in Duplicate check") },
                art.values.count { !File(context.filesDir, it.file).isFile }.takeIf { it > 0 }?.let { listOf("Broken picture references", "$it", "Picture file missing", "Pick the picture again") },
            ))
            out += Table("Navigation", listOf("Page", "Opened from", "Back goes to"), listOf(
                listOf("Tabs (Home, Playlists, Discography, Library, More)", "Bottom bar", "Start tab, then leaves Cantus (music keeps playing)"),
                listOf("Album / Artist / Folder / Playlist / Song details / Search / settings pages", "Any tab, search, song options, Now Playing", "The page you came from (Now Playing if opened from it)"),
                listOf("Now Playing", "Mini player, widget, notification", "The page behind it"),
                listOf("Artwork picker", "Long-press cover / photo; Change artwork in menus", "The page or player behind it (preview first)"),
                listOf("Sheets and dialogs", "Menus, buttons", "Close only themselves"),
                listOf("How this was checked", "Automatic navigation unit tests (AppNavTest) pass in this build; the rows above describe the designed behaviour, not a test run on this phone", ""),
            ))
        }
        return out
    }

    private fun pct(a: Int, b: Int) = if (b == 0) "0%" else "${a * 100 / b}%"

    /** Albums with nearly the same name kept apart (different years) — shown for your review, never merged silently. */
    fun duplicateAlbumCandidates(albums: List<Album>): List<Triple<String, String, String>> {
        val out = ArrayList<Triple<String, String, String>>()
        val keys = albums.map { LibraryBuilder.albumKey(it.title) }
        for (i in albums.indices) for (j in i + 1 until albums.size) {
            val a = keys[i]; val b = keys[j]
            if (a.length >= 4 && (a == b || (a.length >= 5 && a[0] == b.getOrNull(0) && Matching.osaDistance(a, b) <= 1)))
                out += Triple("${albums[i].title} (${albums[i].year ?: "?"})", "${albums[j].title} (${albums[j].year ?: "?"})", "Names match, years differ")
        }
        return out
    }

    /** "Karthik" and "Karthik Raja": same first name, no evidence they are one person. */
    fun duplicateArtistCandidates(artists: List<Artist>): List<Triple<String, String, String>> {
        val singles = artists.filter { ' ' !in it.name.trim() && it.name.length >= 4 }
        return singles.flatMap { s ->
            artists.filter { it !== s && it.name.substringBefore(' ').equals(s.name, true) && ' ' in it.name }.map { Triple(s.name, it.name, "Same first name, no shared song or album") }
        }
    }
}
