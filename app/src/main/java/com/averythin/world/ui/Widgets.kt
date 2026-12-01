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
    const val PANEL = 0xE61B1F24.toInt()
    const val PANEL_LIGHT = 0xFF2A3038.toInt()
    const val TEXT = 0xFFF2F2F2.toInt()
    const val TEXT_DIM = 0xFFA8B0B8.toInt()
    const val ACCENT = 0xFFFFC857.toInt()
    const val GOOD = 0xFF6CCB5F.toInt()
    const val OK = 0xFFE8C547.toInt()
    const val BAD = 0xFFE05A4F.toInt()
    const val TRACK = 0xFF3A414A.toInt()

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

fun Context.rounded(color: Int, radiusDp: Float = 10f): GradientDrawable =
    GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp) }

fun Context.label(text: String, sizeSp: Float = 13f, color: Int = Palette.TEXT, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
    }

fun Context.chip(text: String, active: Boolean = false, onClick: () -> Unit): TextView =
    label(text, 13f, if (active) 0xFF1B1F24.toInt() else Palette.TEXT, true).apply {
        background = rounded(if (active) Palette.ACCENT else Palette.PANEL_LIGHT, 16f)
        val h = dpi(12f); val v = dpi(7f)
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
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dpi(8f))
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat(); val rad = h / 2
        paint.color = Palette.TRACK
        r.set(0f, 0f, w, h); canvas.drawRoundRect(r, rad, rad, paint)
        paint.color = color
        if (centered) {
            val mid = w / 2
            val v = value.coerceIn(-1f, 1f)
            if (v >= 0) r.set(mid, 0f, mid + v * mid, h) else r.set(mid + v * mid, 0f, mid, h)
            canvas.drawRoundRect(r, rad, rad, paint)
            paint.color = Palette.TEXT_DIM
            canvas.drawRect(mid - 1, 0f, mid + 1, h, paint)
        } else {
            r.set(0f, 0f, w * value.coerceIn(0f, 1f), h)
            canvas.drawRoundRect(r, rad, rad, paint)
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
