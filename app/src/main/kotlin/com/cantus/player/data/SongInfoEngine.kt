package com.cantus.player.data

import com.cantus.player.CantusApplication

/**
 * Finding song info for one song, used by the background worker ([MetadataWorker]) and by "Find the right match".
 * Kept apart from the screens so it can run without the app open.
 *
 * Order (Dec 2026, the owner's provider order): Apple iTunes (India store) first — it knows far more Indian film
 * songs — then MusicBrainz. MusicBrainz is skipped for a while when it keeps answering "busy" (a circuit breaker),
 * so one busy server never holds up the rest.
 */
object SongInfoEngine {
    /** What happened to one song. */
    enum class Outcome { MATCHED, NEEDS_REVIEW, NOT_FOUND, WAITING_FOR_RETRY }

    data class Result(val best: Candidate?, val outcome: Outcome, val attempt: MatchAttempt)

    /** A close result that is worth a look, but not certain enough to use without asking. */
    const val REVIEW = 55

    private val store get() = CantusApplication.store

    suspend fun bestMatch(song: Song): Result {
        val queries = ArrayList<String>(); val providers = ArrayList<String>()
        val movie = song.album?.takeIf { !ReleaseKind.isCompilation(it) }
        // Same or next year helps a little, far apart hurts (only when both years are known).
        fun withYear(l: List<Candidate>?) = l?.map { c -> c.copy(match = (c.match + Matching.yearAdjust(song.validYear, c.year?.toIntOrNull())).coerceIn(0, 100)) }?.sortedByDescending { it.match }
        fun attempt(best: Candidate?, reason: String) = MatchAttempt(
            System.currentTimeMillis(), queries, providers, best?.let { "${it.title} — ${it.releaseTitle ?: "?"} — ${it.artists} (${it.source})" }, best?.match ?: 0, reason, false,
        )
        var best: Candidate? = null
        var anyReached = false
        var anyDown = false

        // 1 · Apple iTunes (India).
        providers += "Apple iTunes"
        if (movie != null) {
            queries += "iTunes: \"${song.title} $movie\""
            ITunes.shortForms(song.title).forEach { queries += "iTunes: \"$it $movie\"" }
            queries += "iTunes: soundtrack \"$movie\" track list"
        }
        queries += "iTunes: \"${song.title} ${song.artist}\""; queries += "iTunes: \"${song.title}\""
        val it = withYear(ITunes.candidates(song.title, song.artist, song.durationMs, album = song.album))
        if (it == null) anyDown = true else {
            anyReached = true
            it.firstOrNull()?.takeIf { c -> c.match >= Matching.ACCEPT }?.let { c -> return Result(c, Outcome.MATCHED, attempt(c, "Matched on iTunes")) }
            best = it.firstOrNull()
        }

        // 2 · MusicBrainz (unless it has been busy a lot in the last minutes).
        if (MusicBrainz.resting()) {
            anyDown = true
            queries += "MusicBrainz: skipped (busy, resting until ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date(MusicBrainz.restUntil))})"
        } else {
            providers += "MusicBrainz"
            queries += "MusicBrainz: \"${song.title}\" + artist \"${song.artist}\""
            queries += "MusicBrainz: \"${song.title}\" (title only)"
            if (movie != null) queries += "MusicBrainz: \"${song.title}\" + release \"$movie\""
            val mb = withYear(MusicBrainz.candidates(song.title, song.artist, song.durationMs, album = song.album))
            if (mb == null) anyDown = true else {
                anyReached = true
                mb.firstOrNull()?.takeIf { c -> c.match >= Matching.ACCEPT }?.let { c -> return Result(c, Outcome.MATCHED, attempt(c, "Matched on MusicBrainz")) }
                if ((mb.firstOrNull()?.match ?: 0) > (best?.match ?: -1)) best = mb.firstOrNull()
            }
        }

        val reason = whyNot(song, best, anyReached)
        return when {
            // Nothing answered, or a source was down and the others found nothing usable: try again later,
            // never a permanent "not found".
            !anyReached || (anyDown && (best?.match ?: 0) < REVIEW) -> Result(best, Outcome.WAITING_FOR_RETRY, attempt(best, if (!anyReached) "No source could be reached" else "$reason (a source was busy, will try again)"))
            best != null && best.match >= REVIEW && Matching.titleScore(song.title, best.title) >= Matching.MIN_TITLE -> Result(best, Outcome.NEEDS_REVIEW, attempt(best, "Close, but not sure enough (${best.match}, needs ${Matching.ACCEPT}): check it in Find the right match"))
            else -> Result(null, Outcome.NOT_FOUND, attempt(best, reason))
        }
    }

    /** Plain-words reason for the report when no result was good enough. */
    fun whyNot(song: Song, best: Candidate?, reached: Boolean): String {
        val m = Matching
        return when {
            !reached -> "No source could be reached"
            best == null -> if (song.artist == "Unknown artist" && song.album.isNullOrBlank()) "Nothing found: the file has no artist or album, only a name from the file name" else "No source has this song (searched by title, singers, movie and its soundtrack)"
            m.titleScore(song.title, best.title) < m.MIN_TITLE -> "Only different songs were found (closest: \"${best.title}\")"
            ReleaseKind.wrongVersion(song.title, best.title, best.releaseTitle) -> "Only another version was found (remix, slowed, reprise…)"
            song.durationMs > 0 && best.lengthMs > 0 && kotlin.math.abs(song.durationMs - best.lengthMs) > 20_000 -> "Same name, but the length is ${kotlin.math.abs(song.durationMs - best.lengthMs) / 1000} s different — likely another recording"
            ReleaseKind.isCompilation(best.releaseTitle, m.splitArtists(best.artists)) -> "Only found on a compilation, and the details didn't agree enough"
            else -> "Closest result scored ${best.match} (needs ${m.ACCEPT}): singers or movie differ"
        }
    }

    /**
     * Saves a match for one song. [manual] = you chose it: it is never replaced by an automatic look-up.
     * An automatic result never replaces a manual one, even if it was found at the same moment.
     * Returns false (and changes nothing) when the source couldn't be reached.
     */
    suspend fun applyMatch(songId: Long, c: Candidate, manual: Boolean): Boolean {
        val result = when {
            c.recordingId.startsWith("it:") -> ITunes.songInfo(c, manual) to null
            else -> MusicBrainz.songInfo(c, manual, store.data.value.releases)
        } ?: return false
        val (info, release) = result
        if (info.source != "MusicBrainz") SourceLog.add(if (info.source == "iTunes") "Apple iTunes" else info.source, "Matched \"${info.title}\"")
        var saved = false
        store.update { d ->
            if (!manual && d.songInfo[songId]?.manual == true) return@update d
            saved = true
            d.copy(
                songInfo = d.songInfo + (songId to info),
                notFound = d.notFound - songId,
                pending = d.pending - songId,
                releases = if (release != null) d.releases + (release.id to release) else d.releases,
            )
        }
        if (manual) store.flush() // your choice is written to the phone at once
        return saved || manual
    }

    /** Saves a downloaded track list. A release that turns out to be a compilation is unlinked from its songs. */
    fun saveRelease(id: String, r: ReleaseInfo) {
        val comp = r.type == "Compilation" || ReleaseKind.isCompilationRelease(r.title, r.artist, r.tracks.map { it.title })
        store.update { d ->
            val info = if (!comp) d.songInfo else d.songInfo.mapValues { (_, i) ->
                if (i.releaseId != id || i.manual) i else i.copy(releaseId = null, releaseGroupType = "Compilation", releaseTitle = ReleaseKind.movieFrom(i.title) ?: i.releaseTitle, trackNumber = null, trackCount = null, coverUrl = null)
            }
            d.copy(releases = d.releases + (id to (if (comp) r.copy(type = "Compilation") else r)), songInfo = info)
        }
    }
}
