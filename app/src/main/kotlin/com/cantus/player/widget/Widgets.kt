package com.cantus.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.cantus.player.R
import com.cantus.player.playback.PlaybackService

/** What the widgets show. Set by [PlaybackService] whenever the song or play/pause changes. */
data class WidgetState(
    val title: String = "Cantus",
    val artist: String = "Tap to play music",
    val playing: Boolean = false,
    val art: Bitmap? = null,
    /** True while the player is running, so the buttons can control it directly. */
    val active: Boolean = false,
    /** How far into the song, 0 to 1 (the bar on the Player widget). */
    val progress: Float = 0f,
    /** Nothing has been played yet: show the "Tap to play music" look. */
    val empty: Boolean = true,
)

/** Large widget (4 × 2): cover, song, artist, previous / play / next. */
class LargeWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
}

/** Small widget (2 × 1): cover, song name, play / pause. */
class SmallWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) = Widgets.refresh(context)
}

/** Gets the widget buttons' taps and passes them to the player. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val service = PlaybackService.instance
        if (service != null) service.onWidgetAction(intent.action.orEmpty())
        else Widgets.update(context, WidgetState()) // Player isn't running: show "Tap to play music".
    }
}

object Widgets {
    const val PLAY_PAUSE = "com.cantus.player.widget.PLAY_PAUSE"
    const val NEXT = "com.cantus.player.widget.NEXT"
    const val PREVIOUS = "com.cantus.player.widget.PREVIOUS"
    const val EXTRA_OPEN_PLAYER = "open_player"

    @Volatile private var last = WidgetState()

    /** Draws both widgets again with the last known state. */
    fun refresh(context: Context) = update(context, if (PlaybackService.instance == null) WidgetState() else last)

    fun update(context: Context, state: WidgetState) {
        last = state
        val manager = AppWidgetManager.getInstance(context)
        val large = manager.getAppWidgetIds(ComponentName(context, LargeWidget::class.java))
        val small = manager.getAppWidgetIds(ComponentName(context, SmallWidget::class.java))
        if (large.isEmpty() && small.isEmpty()) return
        val c = WidgetColors.current(context)
        if (large.isNotEmpty()) manager.updateAppWidget(large, views(context, R.layout.widget_large, state, c, artDp = 144, radiusDp = 20, withSkip = true))
        if (small.isNotEmpty()) manager.updateAppWidget(small, views(context, R.layout.widget_small, state, c, artDp = 44, radiusDp = 14, withSkip = false))
    }

    private fun views(context: Context, layout: Int, s: WidgetState, c: WidgetColors, artDp: Int, radiusDp: Int, withSkip: Boolean): RemoteViews =
        RemoteViews(context.packageName, layout).apply {
            val px = (artDp * context.resources.displayMetrics.density).toInt()
            setInt(R.id.widget_bg, "setColorFilter", c.bg)
            setInt(R.id.widget_bg, "setImageAlpha", 0xF5)
            setTextViewText(R.id.widget_title, s.title)
            setTextColor(R.id.widget_title, c.text)
            val cover = s.art ?: placeholder(context, px, s.empty, c)
            setImageViewBitmap(R.id.widget_art, rounded(cover, px, radiusDp * context.resources.displayMetrics.density))
            setInt(R.id.widget_play_bg, "setColorFilter", c.primary)
            setInt(R.id.widget_play, "setColorFilter", c.onPrimary)
            if (withSkip) {
                setTextViewText(R.id.widget_artist, s.artist)
                setTextColor(R.id.widget_artist, c.sub)
                setInt(R.id.widget_prev, "setColorFilter", c.sub)
                setInt(R.id.widget_next, "setColorFilter", c.sub)
                if (s.empty) setViewVisibility(R.id.widget_progress, android.view.View.INVISIBLE)
                else { setViewVisibility(R.id.widget_progress, android.view.View.VISIBLE); setImageViewBitmap(R.id.widget_progress, progressBar(s.progress, c)) }
            }
            setImageViewResource(R.id.widget_play, if (s.playing) R.drawable.w_pause_on else R.drawable.w_play_on)
            val open = openApp(context)
            setOnClickPendingIntent(R.id.widget_root, open)
            setOnClickPendingIntent(R.id.widget_art, open)
            // While the player runs, the buttons control it. Otherwise they open Cantus.
            setOnClickPendingIntent(R.id.widget_play, if (s.active) action(context, PLAY_PAUSE) else open)
            if (withSkip) {
                setOnClickPendingIntent(R.id.widget_next, if (s.active) action(context, NEXT) else open)
                setOnClickPendingIntent(R.id.widget_prev, if (s.active) action(context, PREVIOUS) else open)
            }
        }

    private fun openApp(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName)?.putExtra(EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun action(context: Context, name: String): PendingIntent =
        PendingIntent.getBroadcast(
            context, name.hashCode(), Intent(name).setClass(context, WidgetActionReceiver::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    /** Cover used when a song has no album art (orange), or before anything was played (soft accent). */
    private fun placeholder(context: Context, size: Int, empty: Boolean, c: WidgetColors): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val paint = Paint()
        if (empty) paint.color = c.tonal
        else paint.shader = LinearGradient(0f, 0f, size.toFloat(), size.toFloat(), 0xFFFF8F00.toInt(), 0xFFE53935.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), paint)
        ContextCompat.getDrawable(context, R.drawable.w_note)?.mutate()?.let { d ->
            d.setTint(if (empty) c.primary else 0xFFFFFFFF.toInt())
            val pad = (size * (if (empty) 0.29f else 0.32f)).toInt()
            d.setBounds(pad, pad, size - pad, size - pad)
            d.draw(canvas)
        }
        return bmp
    }

    /** Crops the cover to a square of [size] px with rounded corners (works on every Android version). */
    private fun rounded(src: Bitmap, size: Int, radius: Float): Bitmap {
        val out = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), radius, radius, paint)
        paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
        val side = minOf(src.width, src.height)
        val from = android.graphics.Rect((src.width - side) / 2, (src.height - side) / 2, (src.width + side) / 2, (src.height + side) / 2)
        canvas.drawBitmap(src, from, android.graphics.Rect(0, 0, size, size), paint)
        return out
    }

    /** The thin bar showing how far into the song we are. */
    private fun progressBar(progress: Float, c: WidgetColors): Bitmap {
        val w = 600; val h = 12
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = c.tonal; canvas.drawRoundRect(0f, 0f, w.toFloat(), h.toFloat(), h / 2f, h / 2f, paint)
        val done = (w * progress.coerceIn(0f, 1f)).coerceAtLeast(h.toFloat())
        paint.color = c.primary; canvas.drawRoundRect(0f, 0f, done, h.toFloat(), h / 2f, h / 2f, paint)
        return out
    }
}

/** Widget colours: follow Cantus's own Light / Dark setting and accent colour (More → Appearance). */
data class WidgetColors(val bg: Int, val text: Int, val sub: Int, val primary: Int, val onPrimary: Int, val tonal: Int) {
    companion object {
        private val ACCENTS = intArrayOf(0xFF5B48B5.toInt(), 0xFF1565C0.toInt(), 0xFF2E7D32.toInt(), 0xFFE65100.toInt(), 0xFFC2185B.toInt(), 0xFF00838F.toInt())

        private fun mix(a: Int, b: Int, t: Float): Int {
            fun ch(shift: Int) = ((a shr shift and 0xFF) + ((b shr shift and 0xFF) - (a shr shift and 0xFF)) * t).toInt()
            return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
        }

        fun current(context: Context): WidgetColors {
            val s = runCatching { com.cantus.player.CantusApplication.store.data.value.settings }.getOrNull()
            val systemDark = (context.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES
            val dark = when (s?.themeMode) { com.cantus.player.data.ThemeMode.DARK -> true; com.cantus.player.data.ThemeMode.LIGHT -> false; else -> systemDark }
            val accent = s?.accent?.takeIf { it in 1 until ACCENTS.size }
            val white = 0xFFFFFFFF.toInt(); val black = 0xFF000000.toInt()
            return if (dark) {
                val c = accent?.let { ACCENTS[it] }
                WidgetColors(
                    bg = 0xFF1D1B20.toInt(), text = 0xFFE6E0E9.toInt(), sub = 0xFFCAC4D0.toInt(),
                    primary = c?.let { mix(it, white, 0.55f) } ?: 0xFFD0BCFF.toInt(),
                    onPrimary = c?.let { mix(it, black, 0.7f) } ?: 0xFF381E72.toInt(),
                    tonal = c?.let { mix(it, 0xFF1D1B20.toInt(), 0.7f) } ?: 0xFF4A4458.toInt(),
                )
            } else {
                val c = accent?.let { ACCENTS[it] }
                WidgetColors(
                    bg = 0xFFFFFBFE.toInt(), text = 0xFF1D1B20.toInt(), sub = 0xFF49454F.toInt(),
                    primary = c ?: 0xFF5B48B5.toInt(), onPrimary = white,
                    tonal = c?.let { mix(it, white, 0.82f) } ?: 0xFFE8DEF8.toInt(),
                )
            }
        }
    }
}
