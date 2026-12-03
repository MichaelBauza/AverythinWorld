package com.averythin.world.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/** The game's fonts: Pixelify Sans for text, Silkscreen for small capital labels. Loaded once at start. */
object Fonts {
    var regular: Typeface = Typeface.DEFAULT
    var bold: Typeface = Typeface.DEFAULT_BOLD
    var caps: Typeface = Typeface.DEFAULT_BOLD

    fun init(ctx: Context) {
        try {
            regular = Typeface.createFromAsset(ctx.assets, "fonts/PixelifySans-Regular.ttf")
            bold = Typeface.createFromAsset(ctx.assets, "fonts/PixelifySans-Bold.ttf")
            caps = Typeface.createFromAsset(ctx.assets, "fonts/Silkscreen-Bold.ttf")
        } catch (e: Exception) { /* fall back to the system fonts */ }
    }
}

/** Stepped, notched pixel boxes: a dark outline with cut corners, a flat fill and a light edge on top. */
object Pixel {
    private val p = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }

    private fun shade(c: Int, f: Float): Int {
        val a = c ushr 24
        val r = (((c shr 16) and 255) * f).toInt().coerceIn(0, 255)
        val g = (((c shr 8) and 255) * f).toInt().coerceIn(0, 255)
        val b = ((c and 255) * f).toInt().coerceIn(0, 255)
        return (a shl 24) or (r shl 16) or (g shl 8) or b
    }

    /** Draw a box into [l]..[r] × [t]..[b]; [s] is the size of one pixel step. */
    fun box(c: Canvas, l: Float, t: Float, r: Float, b: Float, fill: Int, border: Int = Palette.BORDER, s: Float, bevel: Boolean = true) {
        if (r - l < s * 4 || b - t < s * 4) { p.color = fill; c.drawRect(l, t, r, b, p); return }
        p.color = border
        c.drawRect(l + s, t, r - s, b, p); c.drawRect(l, t + s, r, b - s, p)
        p.color = fill
        c.drawRect(l + 2 * s, t + s, r - 2 * s, b - s, p); c.drawRect(l + s, t + 2 * s, r - s, b - 2 * s, p)
        if (bevel && (fill ushr 24) > 0xD0) {
            p.color = shade(fill, 1.35f)
            c.drawRect(l + 2 * s, t + s, r - 2 * s, t + 1.7f * s, p)
            p.color = shade(fill, 0.68f)
            c.drawRect(l + 2 * s, b - 1.7f * s, r - 2 * s, b - s, p)
        }
    }

    fun box(c: Canvas, r: RectF, fill: Int, border: Int = Palette.BORDER, s: Float, bevel: Boolean = true) = box(c, r.left, r.top, r.right, r.bottom, fill, border, s, bevel)
}

class PixelFrame(private val fill: Int, private val border: Int, private val step: Float, private val bevel: Boolean = true) : Drawable() {
    override fun draw(c: Canvas) { Pixel.box(c, bounds.left.toFloat(), bounds.top.toFloat(), bounds.right.toFloat(), bounds.bottom.toFloat(), fill, border, step, bevel) }
    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(cf: ColorFilter?) {}
    @Deprecated("Deprecated in Java") override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
