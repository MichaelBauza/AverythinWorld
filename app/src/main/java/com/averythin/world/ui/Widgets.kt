package com.averythin.world.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import com.averythin.world.sim.Body
import com.averythin.world.sim.BodyPart

object Palette {
    const val PANEL = 0xFF262B44.toInt()
    const val PANEL_LIGHT = 0xFF1A1C2C.toInt()
    const val BORDER = 0xFF0F1020.toInt()
    const val EDGE = 0xFF3A4466.toInt()
    const val TEXT = 0xFFF4F4F4.toInt()
    const val TEXT_DIM = 0xFF94B0C2.toInt()
    const val ACCENT = 0xFFDCE6F5.toInt()
    const val GOOD = 0xFFA7F070.toInt()
    const val OK = 0xFFFFB454.toInt()
    const val BAD = 0xFFEF7D57.toInt()
    const val TRACK = 0xFF1A1C2C.toInt()

    fun level(v: Float): Int = when {
        v > 0.6f -> GOOD
        v > 0.3f -> OK
        else -> BAD
    }

    fun mood(m: Float): Int = when {
        m > 20f -> GOOD
        m > -15f -> OK
        else -> BAD
    }
}

fun Context.dp(v: Float): Float = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)
fun Context.dpi(v: Float): Int = dp(v).toInt()

/** A pixel-framed box. Tiny radii (dots, pips) stay plain squares. */
fun Context.rounded(color: Int, radiusDp: Float = 10f): android.graphics.drawable.Drawable =
    if (radiusDp <= 5f) GradientDrawable().apply { setColor(color); cornerRadius = 0f }
    else PixelFrame(color, if ((color ushr 24) < 0x80) 0x33FFFFFF else Palette.BORDER, dp(if (radiusDp >= 16f) 3f else 2f))

/** A pixel-framed button or tab: a coloured outline when idle, filled when active. */
fun Context.pixelButton(active: Boolean, activeColor: Int = Palette.ACCENT): android.graphics.drawable.Drawable =
    PixelFrame(if (active) activeColor else Palette.PANEL_LIGHT, if (active) activeColor else Palette.EDGE, dp(2.5f), bevel = false)

fun Context.label(text: String, sizeSp: Float = 13f, color: Int = Palette.TEXT, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = if (bold) Fonts.bold else Fonts.regular
    }

/** Small capital heading, in the pixel label face. */
fun Context.caps(text: String, sizeSp: Float = 11f, color: Int = Palette.ACCENT): TextView =
    TextView(this).apply {
        this.text = text.uppercase()
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        typeface = Fonts.caps
        letterSpacing = 0.04f
    }

fun Context.chip(text: String, active: Boolean = false, onClick: () -> Unit): TextView =
    label(text, 13f, if (active) 0xFF1B1F24.toInt() else Palette.TEXT, true).apply {
        background = pixelButton(active)
        val h = dpi(15f); val v = dpi(9f)
        setPadding(h, v, h, v)
        gravity = Gravity.CENTER
        setOnClickListener { onClick() }
    }

fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams = LinearLayout.LayoutParams(w, h, weight)
const val MATCH = LinearLayout.LayoutParams.MATCH_PARENT
const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT

/** Horizontal bar. If [centered], value is -1..1 and fills from the middle. */
class BarView(context: Context, var value: Float, var color: Int, val centered: Boolean = false) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dpi(14f))
    }

    override fun onDraw(canvas: Canvas) {
        val d = context.dp(1f)
        val w = width.toFloat(); val h = height.toFloat()
        val s = 2f * d
        Pixel.box(canvas, 0f, 0f, w, h, Palette.TRACK, Palette.BORDER, s, bevel = false)
        // Segments: blocks with a gap, filled from the left (or from the middle).
        val inL = 2.5f * s; val inR = w - 2.5f * s; val top = 1.6f * s; val bot = h - 1.6f * s
        if (inR <= inL) return
        val seg = 6f * d; val gap = 2f * d
        val n = ((inR - inL + gap) / (seg + gap)).toInt().coerceAtLeast(1)
        val segW = (inR - inL - gap * (n - 1)) / n
        paint.isAntiAlias = false
        for (k in 0 until n) {
            val x0 = inL + k * (segW + gap)
            val mid = (x0 + segW / 2f - inL) / (inR - inL)   // 0..1 position of this block
            val on = if (centered) {
                val v = value.coerceIn(-1f, 1f)
                if (v >= 0f) mid >= 0.5f && mid <= 0.5f + v / 2f + 0.5f / n else mid <= 0.5f && mid >= 0.5f + v / 2f - 0.5f / n
            } else mid <= value.coerceIn(0f, 1f) + 0.5f / n && value > 0.001f
            paint.color = if (on) color else 0x22FFFFFF
            canvas.drawRect(x0, top, x0 + segW, bot, paint)
        }
    }
}

/** A simple front-on body diagram coloured by the health of each part. */
class BodyView(context: Context, private val body: Body) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val r = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dpi(110f), context.dpi(200f))
    }

    private fun colorFor(p: BodyPart): Int {
        if (body.isMissing(p)) return 0xFF2B2B2B.toInt()
        val e = body.efficiency(p)
        return when {
            e > 0.9f -> 0xFF7FBF6A.toInt()
            e > 0.6f -> 0xFFD8C34A.toInt()
            e > 0.3f -> 0xFFE08A3C.toInt()
            else -> 0xFFD2463C.toInt()
        }
    }

    private fun bleeding(p: BodyPart) = body.injuries.any { it.part == p && it.bleedsNow }

    override fun onDraw(canvas: Canvas) {
        val s = width / 100f
        stroke.strokeWidth = 1.5f * s
        fun part(p: BodyPart, l: Float, t: Float, rr: Float, b: Float, oval: Boolean = false) {
            r.set(l * s, t * s, rr * s, b * s)
            fill.color = colorFor(p)
            if (oval) canvas.drawOval(r, fill) else canvas.drawRoundRect(r, 4 * s, 4 * s, fill)
            stroke.color = if (bleeding(p)) 0xFFFF2020.toInt() else 0x66000000
            if (body.isMissing(p)) stroke.color = 0xFF777777.toInt()
            if (oval) canvas.drawOval(r, stroke) else canvas.drawRoundRect(r, 4 * s, 4 * s, stroke)
        }
        part(BodyPart.HEAD, 36f, 2f, 64f, 32f, true)
        part(BodyPart.NECK, 45f, 30f, 55f, 38f)
        part(BodyPart.TORSO, 30f, 38f, 70f, 100f)
        part(BodyPart.LEFT_ARM, 70f, 40f, 81f, 96f)
        part(BodyPart.RIGHT_ARM, 19f, 40f, 30f, 96f)
        part(BodyPart.LEFT_HAND, 70f, 97f, 82f, 110f, true)
        part(BodyPart.RIGHT_HAND, 18f, 97f, 30f, 110f, true)
        part(BodyPart.LEFT_LEG, 51f, 101f, 66f, 170f)
        part(BodyPart.RIGHT_LEG, 34f, 101f, 49f, 170f)
        part(BodyPart.LEFT_FOOT, 51f, 171f, 70f, 182f, true)
        part(BodyPart.RIGHT_FOOT, 30f, 171f, 49f, 182f, true)
        // Organs, drawn small inside head and torso.
        part(BodyPart.BRAIN, 42f, 6f, 58f, 16f, true)
        part(BodyPart.LEFT_EYE, 52f, 17f, 58f, 22f, true)
        part(BodyPart.RIGHT_EYE, 42f, 17f, 48f, 22f, true)
        part(BodyPart.RIGHT_LUNG, 34f, 44f, 48f, 66f, true)
        part(BodyPart.LEFT_LUNG, 52f, 44f, 66f, 66f, true)
        part(BodyPart.HEART, 47f, 56f, 57f, 66f, true)
        part(BodyPart.LIVER, 34f, 72f, 50f, 84f, true)
        part(BodyPart.STOMACH, 52f, 72f, 64f, 86f, true)
    }
}

/** A LinearLayout that remembers when it was last touched, so we don't rebuild it under the user's finger. */
class TouchAwareLayout(context: Context) : LinearLayout(context) {
    var lastTouch = 0L
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        lastTouch = SystemClock.uptimeMillis()
        return super.dispatchTouchEvent(ev)
    }
}

@Suppress("unused")
val transparent = Color.TRANSPARENT
