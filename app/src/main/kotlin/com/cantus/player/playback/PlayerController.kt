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
    val queueSize: Int = 0,
    val shuffle: Boolean = false,
    val repeat: Repeat = Repeat.OFF,
    val playingFrom: String = "",
    val sleepEndAt: Long = 0,
    val sleepEndOfSong: Boolean = false,
    /** Set while a gem (part of a song) is playing. */
    val gem: Gem? = null,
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
    private var previewJob: Job? = null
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
        ticker?.cancel(); previewJob?.cancel()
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
            queueSize = c.mediaItemCount,
            shuffle = c.shuffleModeEnabled,
            repeat = when (c.repeatMode) { Player.REPEAT_MODE_ALL -> Repeat.ALL; Player.REPEAT_MODE_ONE -> Repeat.ONE; else -> Repeat.OFF },
            playingFrom = c.playlistMetadata.title?.toString().orEmpty(),
            sleepEndAt = extras.getLong(SleepTimer.EXTRA_END_AT_MS, 0),
            sleepEndOfSong = extras.getBoolean(SleepTimer.EXTRA_END_OF_SONG, false),
            gem = current?.mediaId?.let { gemQueue[it] },
        )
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

    private fun item(song: Song, gem: Gem? = null): MediaItem {
        val meta = MediaMetadata.Builder()
            .setTitle(song.title).setArtist(song.artist).setAlbumTitle(song.album)
            .apply { if (lockScreenArt) com.cantus.player.data.ArtResolver.songUri(com.cantus.player.CantusApplication.store.artwork.value, song.id, song.albumId)?.let { setArtworkUri(it) } }
            .setExtras(android.os.Bundle().apply { putLong("albumId", song.albumId) })
            .build()
        val b = MediaItem.Builder()
            .setMediaId(if (gem != null) "${song.id}#gem${gem.id}" else song.id.toString())
            .setUri(song.uri)
            .setMediaMetadata(meta)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(song.uri).build())
        if (gem != null) b.setClippingConfiguration(MediaItem.ClippingConfiguration.Builder().setStartPositionMs(gem.startMs).setEndPositionMs(gem.endMs).build())
        return b.build()
    }

    /** Plays [songs] starting at [startIndex]. [from] is shown as "Playing from …". */
    fun play(songs: List<Song>, startIndex: Int = 0, from: String, shuffle: Boolean = false) {
        val c = controller ?: return
        if (songs.isEmpty()) return
        stopPreview(); gemQueue = emptyMap()
        c.setMediaItems(songs.map { item(it) }, startIndex.coerceIn(0, songs.lastIndex), 0)
        c.playlistMetadata = MediaMetadata.Builder().setTitle(from).build()
        c.shuffleModeEnabled = shuffle
        if (shuffle && startIndex == 0) c.seekTo((songs.indices).random(), 0)
        c.prepare(); c.play()
    }

    /** Plays the gems one after another (each just its saved part). */
    fun playGems(gems: List<Pair<Gem, Song>>, startIndex: Int = 0) {
        val c = controller ?: return
        if (gems.isEmpty()) return
        stopPreview()
        val items = gems.map { (g, s) -> item(s, g) }
        gemQueue = items.zip(gems).associate { (i, p) -> i.mediaId to p.first }
        c.setMediaItems(items, startIndex, 0)
        c.playlistMetadata = MediaMetadata.Builder().setTitle("Gems").build()
        c.shuffleModeEnabled = false
        c.prepare(); c.play()
    }

    fun playNext(songs: List<Song>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(songs, 0, "Queue")
        c.addMediaItems(c.currentMediaItemIndex + 1, songs.map { item(it) })
    }

    fun addToQueue(songs: List<Song>) {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return play(songs, 0, "Queue")
        c.addMediaItems(songs.map { item(it) })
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
        stopPreview(); gemQueue = emptyMap()
        c.setMediaItems(kept.map { item(it) }, index, if (p.finished) 0 else p.positionMs)
        c.playlistMetadata = MediaMetadata.Builder().setTitle(p.from.ifBlank { "Last played" }).build()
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

    fun toggleShuffle() { controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled } }
    fun cycleRepeat() {
        controller?.let { it.repeatMode = when (it.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } }
    }

    /** Jumps to a song in Up next. */
    fun jumpTo(songId: Long) {
        val c = controller ?: return
        for (i in 0 until c.mediaItemCount) if (c.getMediaItemAt(i).mediaId.substringBefore('#') == songId.toString()) { c.seekTo(i, 0); c.play(); return }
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

    /** Plays a part of the current song over and over (the gem preview), until [stopPreview]. */
    fun previewPart(startMs: Long, endMs: Long) {
        val c = controller ?: return
        stopPreview()
        c.seekTo(startMs); c.play()
        previewJob = scope.launch {
            while (isActive) {
                if (c.currentPosition >= endMs || c.currentPosition < startMs - 1_000) c.seekTo(startMs)
                delay(100)
            }
        }
    }

    fun stopPreview() { previewJob?.cancel(); previewJob = null }
    val previewing: Boolean get() = previewJob != null
}
