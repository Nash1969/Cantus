package com.cantus.player.data

import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Where a picture sits inside its frame, saved apart from the picture itself (the file is never changed).
 *
 * [x] / [y] go from 0 to 1: 0 = the left / top edge of the picture is at the frame's edge, 1 = the right / bottom
 * edge is, 0.5 = centred. (Like CSS "object-position".) [zoom] 1 = the picture just covers the frame ([fit] = false)
 * or just fits inside it ([fit] = true); 2 = twice as big. Because the numbers are fractions, the same framing
 * looks the same on any screen size.
 */
data class Framing(val x: Float = 0.5f, val y: Float = 0.5f, val zoom: Float = 1f, val fit: Boolean = false) {
    val isDefault get() = this == DEFAULT

    fun clamped() = copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f), zoom = zoom.coerceIn(MIN_ZOOM, MAX_ZOOM))

    companion object {
        val DEFAULT = Framing()
        const val MIN_ZOOM = 1f
        const val MAX_ZOOM = 5f

        /** Older backgrounds only had Top / Centre / Bottom. */
        fun fromAlign(align: String) = Framing(y = when (align) { "centre" -> 0.5f; "bottom" -> 1f; else -> 0f })
    }
}

/** A saved picture together with how it is framed for one song / album / artist. Coil loads [file]. */
data class Framed(val file: File, val framing: Framing)

/** Unwraps [Framed] for code that only needs the picture. */
fun Any.pictureOnly(): Any = if (this is Framed) file else this
fun Any.framingOrNull(): Framing? = (this as? Framed)?.framing

/** The maths behind framing, shared by the editor and every screen that shows a framed picture. */
object FramingMath {
    /** How much the picture is scaled to draw it in a [dw] × [dh] frame. */
    fun scale(sw: Float, sh: Float, dw: Float, dh: Float, f: Framing): Float {
        if (sw <= 0f || sh <= 0f) return 1f
        val base = if (f.fit) min(dw / sw, dh / sh) else max(dw / sw, dh / sh)
        return base * f.zoom
    }

    /** Top-left corner of the drawn picture, relative to the frame (usually negative = it sticks out). */
    fun offset(sw: Float, sh: Float, dw: Float, dh: Float, f: Framing): Pair<Float, Float> {
        val s = scale(sw, sh, dw, dh, f)
        return (dw - sw * s) * f.x to (dh - sh * s) * f.y
    }

    /** The framing after dragging the picture by [dx], [dy] pixels (the picture follows the finger). */
    fun drag(f: Framing, dx: Float, dy: Float, sw: Float, sh: Float, dw: Float, dh: Float): Framing {
        val s = scale(sw, sh, dw, dh, f)
        val spareX = dw - sw * s
        val spareY = dh - sh * s
        val x = if (abs(spareX) > 0.5f) f.x + dx / spareX else f.x
        val y = if (abs(spareY) > 0.5f) f.y + dy / spareY else f.y
        return f.copy(x = x.coerceIn(0f, 1f), y = y.coerceIn(0f, 1f))
    }

    /**
     * The part of the picture (in its own pixels) that shows in a frame of aspect [aspect] (width / height):
     * left, top, width, height. Used for small copies (notification) and tests.
     */
    fun visible(sw: Float, sh: Float, aspect: Float, f: Framing): FloatArray {
        val dh = 1000f
        val dw = dh * aspect
        val s = scale(sw, sh, dw, dh, f)
        val (ox, oy) = offset(sw, sh, dw, dh, f)
        val left = max(0f, -ox / s)
        val top = max(0f, -oy / s)
        val w = min(sw - left, dw / s)
        val h = min(sh - top, dh / s)
        return floatArrayOf(left, top, w, h)
    }
}
