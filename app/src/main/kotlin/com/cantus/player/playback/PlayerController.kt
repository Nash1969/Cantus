package com.cantus.player.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.cantus.player.data.Gem
import com.cantus.player.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

enum class Repeat { OFF, ALL, ONE }

/** What the screens need to know about playback. */
data class PlayerState(
    val connected: Boolean = false,
    val currentId: Long? = null,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    /** Songs still to come, in the order they will play. */
    val upNextIds: List<Long> = emptyList(),
    /** How many songs are still to come (Up next lists the first 500). */
    val upNextCount: Int = 0,
    val queueSize: Int = 0,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val playingFrom: String = "",
    val sleepEndAt: Long = 0,
    val sleepEndOfSong: Boolean = false,
    /** Set while a gem (part of a song) is playing. */
    val gem: Gem? = null,
    /** A gem preview is playing (it pauses by itself at the end mark). */
    val previewing: Boolean = false,
)

/**
 * The screens' remote control for [PlaybackService]. All playback goes through here.
 */
class PlayerController(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()
    /**
     * The playing position, updated about 2–3 times a second while music plays. Kept apart from [state] so only
     * the seek bar, mini-player progress and lyrics redraw — not every screen that shows what is playing.
     */
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position.asStateFlow()
    private var ticker: Job? = null
    private var gemQueue: Map<String, Gem> = emptyMap()
    var lockScreenArt: Boolean = true

    fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(controller: MediaController, extras: Bundle) = refresh()
            })
            .buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = refresh()
            })
            refresh()
            ticker = scope.launch {
                while (isActive) {
                    controller?.let { if (it.isPlaying) _position.value = it.currentPosition.coerceAtLeast(0) }
                    delay(400)
                }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    fun release() {
        ticker?.cancel()
        controller?.release(); controller = null
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun refresh() {
        val c = controller ?: return
        val extras = c.sessionExtras
        val current = c.currentMediaItem
        _position.value = c.currentPosition.coerceAtLeast(0)
        _state.value = PlayerState(
            connected = true,
            currentId = current?.mediaId?.substringBefore('#')?.toLongOrNull(),
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            upNextIds = upNext(c),
            upNextCount = upNextCount(c),
            queueSize = c.mediaItemCount,
            shuffle = c.shuffleModeEnabled,
            repeat = when (c.repeatMode) { Player.REPEAT_MODE_ALL -> Repeat.ALL; Player.REPEAT_MODE_ONE -> Repeat.ONE; else -> Repeat.OFF },
            // A song from "continue with All songs" (after Recently Added) says so itself.
            playingFrom = current?.mediaMetadata?.extras?.getString(QueueCommands.EXTRA_FROM) ?: c.playlistMetadata.title?.toString().orEmpty(),
            sleepEndAt = extras.getLong(SleepTimer.EXTRA_END_AT_MS, 0),
            sleepEndOfSong = extras.getBoolean(SleepTimer.EXTRA_END_OF_SONG, false),
            gem = current?.mediaId?.let { gemQueue[it] },
            previewing = extras.getBoolean(QueueCommands.EXTRA_PREVIEWING, false),
        )
        // The preview ended (or another song started): forget where to go back to if the song changed.
        val r = previewReturn
        if (r != null && current?.mediaId != r.mediaId) previewReturn = null
    }

    private fun command(action: String, args: Bundle = Bundle.EMPTY) { controller?.sendCustomCommand(SessionCommand(action, Bundle.EMPTY), args) }

    private fun upNextCount(c: MediaController): Int {
        val tl = c.currentTimeline
        if (tl.isEmpty) return 0
        var n = 0; var i = c.currentMediaItemIndex
        val repeat = if (c.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else c.repeatMode
        while (n < tl.windowCount - 1) { i = tl.getNextWindowIndex(i, repeat, c.shuffleModeEnabled); if (i == C.INDEX_UNSET || i == c.currentMediaItemIndex) break; n++ }
        return n
    }

    /** The songs after the current one, in play order (follows shuffle). */
    private fun upNext(c: MediaController): List<Long> {
        val tl = c.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = ArrayList<Long>()
        var i = c.currentMediaItemIndex
        val repeat = if (c.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else c.repeatMode
        repeat(minOf(tl.windowCount - 1, 500)) {
            i = tl.getNextWindowIndex(i, repeat, c.shuffleModeEnabled)
            if (i == C.INDEX_UNSET || i == c.currentMediaItemIndex) return out
            tl.getWindow(i, Timeline.Window()).mediaItem.mediaId.substringBefore('#').toLongOrNull()?.let { out += it }
        }
        return out
    }

    /** A picture was changed: give the playing song its new artwork (playback carries on). */
    fun refreshArtwork() {
        val c = controller ?: return
        val item = c.currentMediaItem ?: return
        val id = item.mediaId.substringBefore('#').toLongOrNull() ?: return
        val albumId = item.mediaMetadata.extras?.getLong("albumId") ?: 0L
        val uri = if (lockScreenArt) com.cantus.player.data.ArtResolver.songUri(com.cantus.player.CantusApplication.store.artwork.value, id, albumId) else null
        if (uri == item.mediaMetadata.artworkUri) return
        val meta = item.mediaMetadata.buildUpon().setArtworkUri(uri).setArtworkData(null, null).build()
        c.replaceMediaItem(c.currentMediaItemIndex, item.buildUpon().setMediaMetadata(meta).build())
    }

    private fun item(song: Song, gem: Gem? = null, continuation: String? = null): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(song.title).setArtist(song.artist).setAlbumTitle(song.album)
            .apply { if (lockScreenArt) com.cantus.player.data.ArtResolver.songUri(com.cantus.player.CantusApplication.store.artwork.value, song.id, song.albumId)?.let { setArtworkUri(it) } }
            .setExtras(android.os.Bundle().apply {
                putLong("albumId", song.albumId)
                if (continuation != null) { putBoolean(QueueCommands.EXTRA_CONTINUATION, true); putString(QueueCommands.EXTRA_FROM, continuation) }
            })
            .build()
        val b = MediaItem.Builder()
            .setMediaId(if (gem != null) "${song.id}#gem${gem.id}" else song.id.toString())
            .setUri(song.uri)
            .setMediaMetadata(meta)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(song.uri).build())
        if (gem != null) b.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(gem.startMs).setEndPositionMs(gem.endMs).build())
        return b.build()
    }

    /**
     * Songs that play after the list when it ends (Recently Added → the rest of All songs), and what "Playing from"
     * says for them. Kept so Repeat can take them out (Repeat all = only the list) and put them back.
     */
    private var continuation: Pair<List<Song>, String>? = null

    /**
     * Plays [songs] starting at [startIndex]. [from] is shown as "Playing from …".
     * [shuffle] = an explicit Shuffle: a new random order every time, starting at a random song (or [startIndex]
     * when a song was tapped), with every song played once.
     * [then] = songs that continue after the list ends, shown as "Playing from [thenFrom]" (only while repeat is off).
     */
    fun play(songs: List<Song>, startIndex: Int = 0, from: String, shuffle: Boolean = false, then: List<Song> = emptyList(), thenFrom: String = "All songs") {
        val c = controller ?: return
        if (songs.isEmpty()) return
        dropPreview(); gemQueue = emptyMap()
        val ids = songs.mapTo(HashSet()) { it.id }
        val extra = then.filter { it.id !in ids }
        continuation = extra.takeIf { it.isNotEmpty() }?.let { it to thenFrom }
        val withExtra = c.repeatMode == Player.REPEAT_MODE_OFF && extra.isNotEmpty()
        val items = songs.map { item(it) } + (if (withExtra) extra.map { item(it, continuation = thenFrom) } else emptyList())
        val start = if (shuffle && startIndex == 0) songs.indices.random() else startIndex.coerceIn(0, songs.lastIndex)
        // Told first, done by the service once the new songs have arrived (they arrive a moment after this call).
        if (shuffle) command(QueueCommands.SHUFFLE_NEW, Bundle().apply { putBoolean(QueueCommands.ARG_AFTER_ITEMS, true) })
        c.setMediaItems(items, start, 0)
        c.playlistMetadata = MediaMetadata.Builder().setTitle(from).build()
        c.shuffleModeEnabled = shuffle
        c.prepare(); c.play()
    }

    /** Plays the gems one after another (each just its saved part). */
    fun playGems(gems: List<Pair<Gem, Song>>, startIndex: Int = 0) {
        val c = controller ?: return
        if (gems.isEmpty()) return
        stopPreview()
        dropPreview(); continuation = null
        val items = gems.map { (g, s) -> item(s, g) }
        gemQueue = items.zip(gems).associate { (i, p) -> i.mediaId to p.first }
        c.setMediaItems(items, startIndex, 0)
        c.playlistMetadata = MediaMetadata.Builder().setTitle("Gems").build()
        c.shuffleModeEnabled = false
        c.prepare(); c.play()
    }

    /** Puts [songs] right after the playing song (also while shuffled: they really play next). */
    fun playNext(songs: List<Song>) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        if (c.mediaItemCount == 0) return play(songs, 0, "Queue")
        val at = c.currentMediaItemIndex + 1
        placeAdded(at, songs.size, next = true)
        c.addMediaItems(at, songs.map { item(it) })
    }

    /** Adds [songs] at the end of the queue (before "continue with All songs", and last when shuffled). */
    fun addToQueue(songs: List<Song>) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        if (c.mediaItemCount == 0) return play(songs, 0, "Queue")
        // Your own additions come before the automatic continuation.
        var at = c.mediaItemCount
        for (i in 0 until c.mediaItemCount) if (c.getMediaItemAt(i).mediaMetadata.extras?.getBoolean(QueueCommands.EXTRA_CONTINUATION) == true) { at = i; break }
        placeAdded(at, songs.size, next = false)
        c.addMediaItems(at, songs.map { item(it) })
    }

    private fun placeAdded(from: Int, count: Int, next: Boolean) {
        if (controller?.shuffleModeEnabled != true) return
        command(QueueCommands.SHUFFLE_PLACE, Bundle().apply { putInt(QueueCommands.ARG_FROM, from); putInt(QueueCommands.ARG_COUNT, count); putBoolean(QueueCommands.ARG_NEXT, next) })
    }

    /**
     * Puts back a queue saved by [com.cantus.player.data.ResumeStore] (Home → Last Played) and seeks to where you
     * were. Songs no longer on the phone are skipped. Returns false when the song itself is gone.
     */
    fun resume(p: com.cantus.player.data.ResumePoint, library: Map<Long, Song>, play: Boolean): Boolean {
        val c = controller ?: return false
        val song = library[p.songId] ?: return false
        if (c.currentMediaItem?.mediaId == song.id.toString()) { if (play && !c.isPlaying) toggle(); return true }
        val kept = p.queue.mapNotNull { library[it] }.ifEmpty { listOf(song) }
        val index = kept.indexOfFirst { it.id == song.id }.takeIf { it >= 0 } ?: 0
        dropPreview(); gemQueue = emptyMap(); continuation = null
        // A shuffled queue was saved in its play order: shuffle stays on and keeps exactly that order.
        if (p.shuffled) command(QueueCommands.SHUFFLE_KEEP)
        c.setMediaItems(kept.map { item(it) }, index, if (p.finished) 0 else p.positionMs)
        c.playlistMetadata = MediaMetadata.Builder().setTitle(p.from.ifBlank { "Last played" }).build()
        if (p.shuffled) c.shuffleModeEnabled = true
        c.prepare()
        if (play) c.play()
        refresh()
        return true
    }

    fun toggle() { controller?.let { if (it.isPlaying) it.pause() else { if (it.playbackState == Player.STATE_IDLE) it.prepare(); it.play() } } }
    fun next() { controller?.seekToNextMediaItem() }
    fun previous() { controller?.let { if (it.currentPosition > 3_000) it.seekTo(0) else it.seekToPreviousMediaItem() } }
    fun seekTo(ms: Long) { controller?.seekTo(ms); refresh() }

    /** −10 s / +10 s buttons. */
    fun seekBy(deltaMs: Long) {
        val c = controller ?: return
        val dur = c.duration.takeIf { it != C.TIME_UNSET } ?: Long.MAX_VALUE
        c.seekTo((c.currentPosition + deltaMs).coerceIn(0, (dur - 500).coerceAtLeast(0)))
        refresh()
    }

    /** Shuffle on = a fresh random order (never the one from last time); off = back to the list order. */
    fun toggleShuffle() {
        val c = controller ?: return
        val on = !c.shuffleModeEnabled
        c.shuffleModeEnabled = on
        if (on) command(QueueCommands.SHUFFLE_NEW)
    }

    /**
     * Off → Repeat all → Repeat one → Off. Repeat all repeats only the list you chose, so the automatic
     * "continue with All songs" part is taken out; it comes back when repeat is turned off.
     */
    fun cycleRepeat() {
        val c = controller ?: return
        val mode = when (c.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
        c.repeatMode = mode
        val cont = continuation ?: return
        val marked = (0 until c.mediaItemCount).filter { c.getMediaItemAt(it).mediaMetadata.extras?.getBoolean(QueueCommands.EXTRA_CONTINUATION) == true }
        if (mode == Player.REPEAT_MODE_ALL && marked.isNotEmpty() && c.currentMediaItemIndex !in marked) {
            c.removeMediaItems(marked.first(), c.mediaItemCount)
        } else if (mode == Player.REPEAT_MODE_OFF && marked.isEmpty()) {
            val inQueue = (0 until c.mediaItemCount).mapNotNullTo(HashSet()) { c.getMediaItemAt(it).mediaId.substringBefore('#').toLongOrNull() }
            val back = cont.first.filter { it.id !in inQueue }
            if (back.isNotEmpty()) { val at = c.mediaItemCount; placeAdded(at, back.size, next = false); c.addMediaItems(back.map { item(it, continuation = cont.second) }) }
        }
    }

    /** Jumps to a song in Up next. */
    fun jumpTo(songId: Long) {
        val c = controller ?: return
        for (i in 0 until c.mediaItemCount) if (c.getMediaItemAt(i).mediaId.substringBefore('#') == songId.toString()) { c.seekTo(i, 0); c.play(); return }
    }

    /**
     * Songs deleted from the phone leave the queue. If the playing song is one of them, the player moves on to the
     * next song that is still there (or stops if none is left).
     */
    fun removeSongs(ids: Set<Long>) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) if (c.getMediaItemAt(i).mediaId.substringBefore('#').toLongOrNull() in ids) c.removeMediaItem(i)
        continuation = continuation?.let { (l, f) -> l.filter { it.id !in ids } to f }
    }

    fun removeFromQueue(songId: Long) {
        val c = controller ?: return
        for (i in 0 until c.mediaItemCount) if (i != c.currentMediaItemIndex && c.getMediaItemAt(i).mediaId.substringBefore('#') == songId.toString()) { c.removeMediaItem(i); return }
    }

    /** Moves a song in Up next from one place to another (positions counted from the next song). */
    fun moveInUpNext(from: Int, to: Int) {
        val c = controller ?: return
        if (c.shuffleModeEnabled) return
        val base = c.currentMediaItemIndex + 1
        val a = base + from; val b = base + to
        if (a in 0 until c.mediaItemCount && b in 0 until c.mediaItemCount) c.moveMediaItem(a, b)
    }

    /** Song ids in the queue, in play order including the current one (for "Save" as a playlist). */
    fun queueIds(): List<Long> = listOfNotNull(_state.value.currentId) + _state.value.upNextIds

    fun setSleepTimer(minutes: Int, endOfSong: Boolean) {
        val args = Bundle().apply { putInt(SleepTimer.ARG_MINUTES, minutes); putBoolean(SleepTimer.ARG_END_OF_SONG, endOfSong) }
        controller?.sendCustomCommand(SessionCommand(SleepTimer.ACTION, Bundle.EMPTY), args)
    }

    /** The exact playing position right now (also while paused, when [position] is not updated). */
    fun positionNow(): Long = controller?.currentPosition?.coerceAtLeast(0) ?: _position.value

    /** Where you were before a gem preview, so closing the gem screen puts the song back there. */
    private data class PreviewReturn(val mediaId: String, val positionMs: Long, val wasPlaying: Boolean)
    private var previewReturn: PreviewReturn? = null

    /**
     * Gem preview: plays just [startMs]–[endMs] of the playing song and pauses exactly at the end (the player
     * service stops it at that position). The first preview remembers where you were.
     */
    fun previewPart(startMs: Long, endMs: Long) {
        val c = controller ?: return
        val id = c.currentMediaItem?.mediaId ?: return
        if (previewReturn == null) previewReturn = PreviewReturn(id, c.currentPosition.coerceAtLeast(0), c.isPlaying)
        command(QueueCommands.PREVIEW, Bundle().apply { putLong(QueueCommands.ARG_START, startMs); putLong(QueueCommands.ARG_END, endMs) })
    }

    /** Stops a running preview (pauses). */
    fun stopPreview() = command(QueueCommands.PREVIEW_STOP, Bundle().apply { putBoolean(QueueCommands.ARG_PAUSE, true) })

    /**
     * The gem screen closed: stop any preview and go back to where the song was before the first preview, playing
     * or paused as it was. Normal playback then carries on with no stop mark.
     */
    fun endPreview() {
        val r = previewReturn ?: return stopPreview()
        previewReturn = null
        val c = controller ?: return
        command(QueueCommands.PREVIEW_STOP, Bundle().apply { putBoolean(QueueCommands.ARG_PAUSE, !r.wasPlaying) })
        if (c.currentMediaItem?.mediaId == r.mediaId) {
            c.seekTo(r.positionMs)
            if (r.wasPlaying) c.play() else c.pause()
        }
    }

    /** Something else starts playing: the preview and its way back no longer apply. */
    private fun dropPreview() {
        if (previewReturn != null || _state.value.previewing) command(QueueCommands.PREVIEW_STOP, Bundle().apply { putBoolean(QueueCommands.ARG_PAUSE, false) })
        previewReturn = null
    }
}
