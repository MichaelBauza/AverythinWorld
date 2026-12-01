package com.averythin.world.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.Person
import com.averythin.world.sim.Structure
import com.averythin.world.sim.TICKS_PER_DAY
import com.averythin.world.sim.World
import com.averythin.world.sim.timeString
import com.averythin.world.sim.total

/** Time, weather and stock at a glance. */
class HudView(context: Context) : View(context) {
    private var world: World? = null
    private val bg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.PANEL }
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT; typeface = Typeface.DEFAULT_BOLD }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT_DIM }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT; typeface = Typeface.DEFAULT_BOLD }
    private val r = RectF()

    fun bind(w: World) { world = w; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dpi(50f))
    }

    override fun onDraw(c: Canvas) {
        val w = world ?: return
        val d = context.dp(1f)
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        c.drawRoundRect(r, 18 * d, 18 * d, bg)
        val cy = height / 2f
        Icons.draw(c, Icon.forWeather(w.weather, w.isNight), 24 * d, cy, 26 * d, Palette.TEXT)
        big.textSize = 16 * d
        c.drawText(timeString(w.tick), 44 * d, cy - 1 * d, big)
        small.textSize = 11 * d
        c.drawText("Day ${w.tick / TICKS_PER_DAY + 1} · ${w.season.label} · ${w.temperature.toInt()}°", 44 * d, cy + 14 * d, small)

        // Resources, right-aligned.
        num.textSize = 13 * d
        val items = ArrayList<Pair<Icon, Int>>()
        items.add(Icon.BERRY to w.berries)
        if (w.meals > 0 || w.tiles.any { it.structure == Structure.STOVE }) items.add(Icon.MEAL to w.meals)
        if (w.total(CarryKind.MEAT) > 0) items.add(Icon.MEAT to w.total(CarryKind.MEAT))
        items.add(Icon.WOOD to w.wood)
        items.add(Icon.STONE to w.stone)
        var x = width - 12 * d
        for ((icon, n) in items.asReversed()) {
            val t = n.toString()
            val tw = num.measureText(t)
            x -= tw
            num.color = if (n == 0) Palette.BAD else Palette.TEXT
            c.drawText(t, x, cy + 5 * d, num)
            x -= 21 * d
            Icons.draw(c, icon, x + 9 * d, cy, 18 * d, Palette.TEXT)
            x -= 10 * d
        }
    }
}

/** Round portraits with mood rings; tap to select. */
class PortraitStrip(context: Context, private val onPick: (Person) -> Unit) : View(context) {
    private var world: World? = null
    var selectedId = -1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val r = RectF()
    private val cell get() = context.dp(58f)

    fun bind(w: World) {
        val changed = world?.people?.size != w.people.size
        world = w
        if (changed) requestLayout()
        invalidate()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val n = world?.people?.size ?: 0
        setMeasuredDimension((n * cell + context.dp(8f)).toInt(), context.dpi(66f))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            val i = ((e.x - context.dp(4f)) / cell).toInt()
            world?.people?.getOrNull(i)?.let { onPick(it) }
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val w = world ?: return
        val d = context.dp(1f)
        for ((i, person) in w.people.withIndex()) {
            val cx = 4 * d + i * cell + cell / 2f
            val cy = 25 * d
            val rad = 20 * d
            val sel = person.id == selectedId
            p.style = Paint.Style.FILL; p.color = 0xE0222830.toInt()
            c.drawCircle(cx, cy, rad + 3 * d, p)
            // Avatar
            c.save()
            val clip = android.graphics.Path(); clip.addCircle(cx, cy, rad, android.graphics.Path.Direction.CW); c.clipPath(clip)
            p.color = 0xFF2E3640.toInt(); c.drawCircle(cx, cy, rad, p)
            p.color = person.color; r.set(cx - rad * 0.8f, cy + rad * 0.25f, cx + rad * 0.8f, cy + rad * 1.6f); c.drawOval(r, p)
            p.color = person.skin; c.drawCircle(cx, cy - rad * 0.12f, rad * 0.42f, p)
            if (person.hair > 0.8f) {
                p.color = com.averythin.world.sim.Life.hairShade(person)
                r.set(cx - rad * 0.46f, cy - rad * 0.12f - rad * 0.46f, cx + rad * 0.46f, cy - rad * 0.12f + rad * 0.46f)
                c.drawArc(r, 175f, 190f, true, p)
            }
            c.restore()
            // Mood ring: colour by mood, length by how good it is.
            p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.strokeCap = Paint.Cap.ROUND
            r.set(cx - rad - 2 * d, cy - rad - 2 * d, cx + rad + 2 * d, cy + rad + 2 * d)
            p.color = 0x33FFFFFF; c.drawArc(r, 0f, 360f, false, p)
            p.color = Palette.mood(person.mood)
            c.drawArc(r, -90f, 360f * ((person.mood + 100f) / 200f).coerceIn(0.05f, 1f), false, p)
            if (sel) { p.color = Palette.ACCENT; p.strokeWidth = 2 * d; c.drawCircle(cx, cy, rad + 6 * d, p) }
            p.style = Paint.Style.FILL
            // Status badge
            val badge = when {
                person.body.downed -> Icon.CROSS
                person.body.bleedingPerHour() > 0.003f -> Icon.CROSS
                person.illness != null -> Icon.CROSS
                person.pregnancy != null -> Icon.HEART
                person.sulking -> Icon.CLOUD
                else -> null
            }
            if (badge != null) {
                val hurt = person.body.downed || person.body.bleedingPerHour() > 0.003f
                p.color = if (badge == Icon.CROSS) (if (hurt) Palette.BAD else 0xFF9BD05C.toInt()) else if (badge == Icon.HEART) 0xFFE88AB4.toInt() else 0xFF6F7C8A.toInt()
                c.drawCircle(cx + rad * 0.78f, cy - rad * 0.78f, 7.5f * d, p)
                Icons.draw(c, badge, cx + rad * 0.78f, cy - rad * 0.78f, 10 * d, 0xFFFFFFFF.toInt())
            }
            if (person.asleep) { txt.textSize = 11 * d; txt.color = 0xFFB8C7FF.toInt(); txt.typeface = Typeface.DEFAULT_BOLD; c.drawText("z", cx - rad * 0.8f, cy - rad * 0.6f, txt) }
            txt.typeface = if (sel) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            txt.textSize = 10.5f * d; txt.color = if (sel) Palette.ACCENT else Palette.TEXT
            c.drawText(person.name, cx, 62 * d, txt)
        }
    }
}

/** Pause / 1x / 2x / 4x segmented control. */
class SpeedControl(context: Context, private val onPick: (Int) -> Unit) : View(context) {
    var speed = 1
    private val speeds = intArrayOf(0, 1, 2, 4)
    private val icons = arrayOf(Icon.PAUSE, Icon.PLAY, Icon.FF, Icon.FFF)
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dpi(152f), context.dpi(36f))
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_UP) {
            val i = (e.x / (width / 4f)).toInt().coerceIn(0, 3)
            speed = speeds[i]; onPick(speed); invalidate()
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val d = context.dp(1f)
        p.color = Palette.PANEL
        r.set(0f, 0f, width.toFloat(), height.toFloat()); c.drawRoundRect(r, 18 * d, 18 * d, p)
        val seg = width / 4f
        for (i in 0 until 4) {
            val active = speeds[i] == speed
            if (active) {
                p.color = if (i == 0) Palette.BAD else Palette.ACCENT
                r.set(i * seg + 3 * d, 3 * d, (i + 1) * seg - 3 * d, height - 3 * d)
                c.drawRoundRect(r, 15 * d, 15 * d, p)
            }
            Icons.draw(c, icons[i], i * seg + seg / 2f, height / 2f, 18 * d, if (active) 0xFF15181C.toInt() else Palette.TEXT)
        }
    }
}
