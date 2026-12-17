package com.cantus.player.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.Virtualizer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.cantus.player.CantusApplication
import com.cantus.player.data.PlayEvent
import com.cantus.player.data.ReplayGainMode
import com.cantus.player.data.Settings
import com.cantus.player.data.Song
import com.cantus.player.data.SongTagReader
import com.cantus.player.widget.WidgetState
import com.cantus.player.widget.Widgets
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.math.pow

/**
 * The background player. Keeps music playing when the app is closed and gives the media
 * notification, lock-screen controls and headphone buttons. It also:
 *  - runs the sleep timer, the equalizer, crossfade and ReplayGain,
 *  - counts plays (for Most / Least played and statistics), unless Incognito mode is on.
 * The screens never touch this directly; they go through [PlayerController].
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val store get() = CantusApplication.store
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var virtualizer: Virtualizer? = null

    // Sleep timer
    private var sleepEndOfSong = false
    private val sleepNow = Runnable { player.pause(); setSleepTimer(0, false) }

    // Play counting + volume (ReplayGain × crossfade)
    private var listenedMs = 0L
    private var counted = false
    private var currentId: Long? = null
    private var gainVolume = 1f
    private val tick = object : Runnable {
        override fun run() {
            onTick()
            tickWidget()
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val sessionId = Util.generateAudioSessionIdV21(this)
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                /* handleAudioFocus = */ true,
            )
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.audioSessionId = sessionId
        setUpEffects(sessionId)

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                finishPlay()
                currentId = mediaItem?.mediaId?.substringBefore('#')?.toLongOrNull()
                listenedMs = 0; counted = false
                loadReplayGain()
                saveResume()
            }

            override fun onEvents(player: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED)) pushWidget()
                // Paused, seeked or the queue changed: remember it for Home's Last Played card.
                if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_POSITION_DISCONTINUITY, Player.EVENT_TIMELINE_CHANGED)) saveResume()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (sleepEndOfSong && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
                    setSleepTimer(0, false, keepEndPause = true)
                } else if (playWhenReady && !sleepEndOfSong) {
                    player.pauseAtEndOfMediaItems = false
                }
            }
        })

        // Apply settings now and whenever they change.
        store.data.map { it.settings }.distinctUntilChanged().onEach { applySettings(it) }.launchIn(scope)

        val open = PendingIntent.getActivity(
            this, 0, packageManager.getLaunchIntentForPackage(packageName),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(Callback()).build()
        handler.post(tick)
        watchHeadphones()
        instance = this
        pushWidget()
    }

    // ---------------- Home-screen widgets ----------------

    private var widgetArtFor: String? = null
    private var widgetArt: android.graphics.Bitmap? = null
    private var lastWidgetPush = 0L

    /** While playing, moves the widget's progress bar every 5 seconds. */
    private fun tickWidget() {
        if (player.isPlaying && android.os.SystemClock.elapsedRealtime() - lastWidgetPush > 5_000) pushWidget()
    }

    /** Sends the current song and play/pause state to the widgets (loads the cover once per song). */
    private fun pushWidget() {
        val item = player.currentMediaItem
        val meta = player.mediaMetadata
        val state = WidgetState(
            title = meta.title?.toString() ?: "Cantus",
            artist = meta.artist?.toString() ?: if (item == null) "Tap to play music" else "",
            playing = player.isPlaying,
            art = if (widgetArtFor == item?.mediaId) widgetArt else null,
            active = true,
            progress = if (player.duration > 0) player.currentPosition.toFloat() / player.duration else 0f,
            empty = item == null,
        )
        lastWidgetPush = android.os.SystemClock.elapsedRealtime()
        Widgets.update(this, state)
        // Keyed by song and picture, so a newly chosen picture reaches the widget too.
        val id = (item?.mediaId ?: return) + "|" + (meta.artworkUri ?: item.mediaMetadata.artworkUri)
        if (widgetArtFor == id) return
        widgetArtFor = id; widgetArt = null
        val uri = meta.artworkUri ?: player.currentMediaItem?.mediaMetadata?.artworkUri
        val songId = item.mediaId.substringBefore('#').toLongOrNull()
        scope.launch {
            val art = loadArt(uri, songId)
            if (widgetArtFor == id) { widgetArt = art; Widgets.update(this@PlaybackService, state.copy(art = art, playing = player.isPlaying)) }
        }
    }

    private suspend fun loadArt(uri: android.net.Uri?, songId: Long?): android.graphics.Bitmap? {
        val loader = coil.Coil.imageLoader(this)
        val sources = listOfNotNull(uri, songId?.let { android.net.Uri.parse("content://media/external/audio/media/$it/albumart") })
        for (s in sources) {
            val r = loader.execute(coil.request.ImageRequest.Builder(this).data(s).size(300).allowHardware(false).build())
            val bmp = ((r as? coil.request.SuccessResult)?.drawable as? android.graphics.drawable.BitmapDrawable)?.bitmap
            if (bmp != null) return bmp
        }
        return null
    }

    /** Taps on the widget buttons. */
    fun onWidgetAction(action: String) {
        when (action) {
            Widgets.PLAY_PAUSE -> if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() }
            Widgets.NEXT -> player.seekToNextMediaItem()
            Widgets.PREVIOUS -> if (player.currentPosition > 3_000) player.seekTo(0) else player.seekToPreviousMediaItem()
        }
    }

    /** "Resume when headphones connect": plays again when wired or Bluetooth headphones are connected. */
    private fun watchHeadphones() {
        val am = getSystemService(android.media.AudioManager::class.java) ?: return
        var first = true // Android reports the devices already connected straight away; ignore that first report.
        am.registerAudioDeviceCallback(object : android.media.AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out android.media.AudioDeviceInfo>) {
                if (first) { first = false; return }
                val headphones = addedDevices.any {
                    it.isSink && it.type in setOf(
                        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
                        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
                    )
                }
                if (headphones && store.data.value.settings.resumeOnConnect && player.mediaItemCount > 0 && !player.isPlaying) player.play()
            }
        }, handler)
    }

    private fun setUpEffects(sessionId: Int) {
        equalizer = runCatching { Equalizer(0, sessionId) }.getOrNull()
        bassBoost = runCatching { BassBoost(0, sessionId) }.getOrNull()
        virtualizer = runCatching { Virtualizer(0, sessionId) }.getOrNull()
    }

    private fun applySettings(s: Settings) {
        if (instance != null) pushWidget() // theme or accent may have changed
        player.setHandleAudioBecomingNoisy(s.pauseOnUnplug)
        player.skipSilenceEnabled = s.skipSilence
        player.playbackParameters = PlaybackParameters(s.speed)
        applyEqualizer(s)
        loadReplayGain()
    }

    private fun applyEqualizer(s: Settings) {
        equalizer?.let { eq ->
            runCatching {
                eq.enabled = s.eqEnabled
                val range = eq.bandLevelRange
                for (b in 0 until eq.numberOfBands) {
                    // Our 5 sliders are 60 Hz, 230 Hz, 910 Hz, 3.6 kHz, 14 kHz: use the nearest one for each band.
                    val center = eq.getCenterFreq(b.toShort()) / 1000
                    val idx = EQ_FREQS.indices.minByOrNull { kotlin.math.abs(EQ_FREQS[it] - center) } ?: 0
                    val level = (s.eqBands.getOrElse(idx) { 0 }).coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(b.toShort(), level.toShort())
                }
            }
        }
        bassBoost?.let { runCatching { it.enabled = s.eqEnabled && s.bassBoost > 0; if (it.strengthSupported) it.setStrength((s.bassBoost * 10).toShort()) } }
        virtualizer?.let { runCatching { it.enabled = s.eqEnabled && s.virtualizer > 0; if (it.strengthSupported) it.setStrength((s.virtualizer * 10).toShort()) } }
    }

    /** ReplayGain: makes quiet and loud songs play at a similar volume, using the gain saved in the file. */
    private fun loadReplayGain() {
        val mode = store.data.value.settings.replayGain
        val id = currentId
        if (mode == ReplayGainMode.OFF || id == null) { gainVolume = 1f; return }
        val item = player.currentMediaItem ?: return
        val uri = item.localConfiguration?.uri ?: return
        scope.launch {
            val fake = Song(id, uri, "", "", null, 0, 0, 0, com.cantus.player.data.AudioFormat.OTHER, "", "", 0, 0, 0, 0)
            val tags = SongTagReader.read(this@PlaybackService, fake)
            val key = if (mode == ReplayGainMode.ALBUM) "REPLAYGAIN_ALBUM_GAIN" else "REPLAYGAIN_TRACK_GAIN"
            val db = (tags?.first(key) ?: tags?.first("REPLAYGAIN_TRACK_GAIN"))
                ?.replace("dB", "", ignoreCase = true)?.trim()?.toFloatOrNull()
            if (currentId == id) gainVolume = if (db == null) 1f else 10f.pow(db / 20f).coerceIn(0.05f, 1f)
        }
    }

    /** Runs 5 times a second: counts listening time and fades the volume for crossfade. */
    private fun onTick() {
        val s = store.data.value.settings
        if (player.isPlaying && ++resumeTicks % 25 == 0) saveResume() // every 5 seconds
        if (player.isPlaying) {
            listenedMs += (TICK_MS * player.playbackParameters.speed).toLong()
            val dur = player.duration
            if (!counted && currentId != null && dur > 0 && listenedMs >= minOf(30_000L, dur / 2)) {
                counted = true
                if (!s.incognito) currentId?.let { id ->
                    store.update { d -> d.copy(playCounts = d.playCounts + (id to (d.playCounts[id] ?: 0) + 1), lastPlayed = d.lastPlayed + (id to System.currentTimeMillis())) }
                }
            }
        }
        var fade = 1f
        if (s.crossfade && s.crossfadeSec > 0 && player.duration > 0) {
            val window = s.crossfadeSec * 1000f
            val pos = player.currentPosition.toFloat()
            val left = (player.duration - pos)
            fade = minOf(1f, (pos / window).coerceAtLeast(0.05f), if (player.hasNextMediaItem()) (left / window).coerceAtLeast(0f) else 1f)
        }
        player.volume = gainVolume * fade
    }

    private var resumeTicks = 0
    private val resume by lazy { com.cantus.player.data.ResumeStore.get(this) }

    /**
     * Remembers the song, the position and the queue around it (Home → Last Played). Not in Incognito mode, and
     * not for gems (parts of songs). Saved in a small separate file, so this is cheap.
     */
    private fun saveResume() {
        if (player.mediaItemCount == 0 || store.data.value.settings.incognito) return
        val item = player.currentMediaItem ?: return
        if (item.mediaId.contains('#')) return
        val id = item.mediaId.toLongOrNull() ?: return
        val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.substringBefore('#').toLongOrNull() }
        val (queue, index) = com.cantus.player.data.ResumeStore.window(ids, player.currentMediaItemIndex)
        resume.save(com.cantus.player.data.ResumePoint(id, player.currentPosition.coerceAtLeast(0), player.duration.takeIf { it != C.TIME_UNSET } ?: 0,
            player.playlistMetadata.title?.toString().orEmpty(), queue, index, System.currentTimeMillis()))
    }

    /** Saves how long the last song was listened to (for statistics). */
    private fun finishPlay() {
        val id = currentId ?: return
        if (listenedMs < 5_000 || store.data.value.settings.incognito) return
        val ev = PlayEvent(id, System.currentTimeMillis(), listenedMs)
        store.update { d -> d.copy(history = (d.history + ev).takeLast(20_000)) }
    }

    private fun setSleepTimer(minutes: Int, endOfSong: Boolean, keepEndPause: Boolean = false) {
        handler.removeCallbacks(sleepNow)
        sleepEndOfSong = endOfSong
        if (!keepEndPause) player.pauseAtEndOfMediaItems = endOfSong
        val endAt = if (minutes > 0) System.currentTimeMillis() + minutes * 60_000L else 0L
        if (minutes > 0) handler.postDelayed(sleepNow, minutes * 60_000L)
        session?.setSessionExtras(Bundle().apply {
            putLong(SleepTimer.EXTRA_END_AT_MS, endAt)
            putBoolean(SleepTimer.EXTRA_END_OF_SONG, endOfSong)
        })
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        saveResume()
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0 || p.playbackState == Player.STATE_ENDED) stopSelf()
    }

    override fun onDestroy() {
        saveResume()
        finishPlay()
        instance = null
        Widgets.update(this, WidgetState())
        handler.removeCallbacksAndMessages(null)
        scope.cancel()
        runCatching { equalizer?.release(); bassBoost?.release(); virtualizer?.release() }
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }

    private inner class Callback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult {
            val commands = MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                .add(SessionCommand(SleepTimer.ACTION, Bundle.EMPTY)).build()
            return MediaSession.ConnectionResult.AcceptedResultBuilder(session).setAvailableSessionCommands(commands).build()
        }

        override fun onCustomCommand(session: MediaSession, controller: MediaSession.ControllerInfo, customCommand: SessionCommand, args: Bundle): ListenableFuture<SessionResult> {
            if (customCommand.customAction == SleepTimer.ACTION) {
                setSleepTimer(args.getInt(SleepTimer.ARG_MINUTES, 0), args.getBoolean(SleepTimer.ARG_END_OF_SONG, false))
                return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
            }
            return super.onCustomCommand(session, controller, customCommand, args)
        }

        /** Restores each song's file address when the screens hand songs to the player. */
        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
            Futures.immediateFuture(mediaItems.map { item ->
                val uri = item.requestMetadata.mediaUri ?: item.localConfiguration?.uri
                if (uri != null) item.buildUpon().setUri(uri).build() else item
            }.toMutableList())
    }

    companion object {
        /** The running player service, if any (the widget buttons use it). */
        @Volatile var instance: PlaybackService? = null
            private set
        private const val TICK_MS = 200L
        val EQ_FREQS = intArrayOf(60, 230, 910, 3600, 14000)
    }
}

/** Names shared by the service and the controller for the sleep timer. */
object SleepTimer {
    const val ACTION = "cantus.SLEEP_TIMER"
    const val ARG_MINUTES = "minutes"
    const val ARG_END_OF_SONG = "endOfSong"
    const val EXTRA_END_AT_MS = "sleepEndAt"
    const val EXTRA_END_OF_SONG = "sleepEndOfSong"
}
