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
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT; typeface = Fonts.bold }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT_DIM }
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Palette.TEXT; typeface = Fonts.bold }
    private val r = RectF()
    private val p0 = Paint()

    fun bind(w: World) { world = w; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dpi(88f))
    }

    private fun dateLine(w: World) = "Day ${w.tick / TICKS_PER_DAY + 1} · ${w.season.label} · ${w.temperature.toInt()}°"

    private fun stock(w: World): List<Pair<Icon, Int>> {
        val items = ArrayList<Pair<Icon, Int>>()
        items.add(Icon.BERRY to w.berries)
        if (w.meals > 0 || w.tiles.any { it.structure == Structure.STOVE }) items.add(Icon.MEAL to w.meals)
        if (w.total(CarryKind.MEAT) > 0) items.add(Icon.MEAT to w.total(CarryKind.MEAT))
        items.add(Icon.WOOD to w.wood)
        items.add(Icon.STONE to w.stone)
        return items
    }

    /** The width that puts the stock right beside the date, with nothing spare between them (PC). */
    fun snugWidth(): Int {
        val w = world ?: return context.dpi(290f)
        val d = context.dp(1f)
        big.textSize = 16 * d; small.textSize = 11 * d; num.textSize = 13 * d
        val left = 48 * d + maxOf(big.measureText(timeString(w.tick)), small.measureText(dateLine(w)))
        var right = 16 * d
        for ((_, n) in stock(w)) right += num.measureText(n.toString()) + 31 * d
        return (left + 4 * d + right).toInt()     // each item already carries a 10-unit space before it
    }

    override fun onDraw(c: Canvas) {
        val w = world ?: return
        val d = context.dp(1f)
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        Pixel.box(c, r, Palette.PANEL, Palette.BORDER, 3 * d)
        val cy = 30 * d
        Icons.draw(c, Icon.forWeather(w.weather, w.isNight), 28 * d, cy, 26 * d, Palette.TEXT)
        big.textSize = 16 * d
        c.drawText(timeString(w.tick), 48 * d, cy - 2 * d, big)
        small.textSize = 11 * d
        c.drawText(dateLine(w), 48 * d, cy + 15 * d, small)

        // Resources, right-aligned.
        num.textSize = 13 * d
        var x = width - 16 * d
        for ((icon, n) in stock(w).asReversed()) {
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
        setMeasuredDimension((n * cell + context.dp(8f)).toInt(), context.dpi(70f))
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
            val cy = 27 * d
            val rad = 20 * d
            val sel = person.id == selectedId
            p.style = Paint.Style.FILL; p.color = 0xFF0F1020.toInt()
            c.drawCircle(cx, cy, rad + 4 * d, p)
            // Avatar, round
            c.save()
            val clip = android.graphics.Path(); clip.addCircle(cx, cy, rad, android.graphics.Path.Direction.CW); c.clipPath(clip)
            p.color = 0xFF1A1C2C.toInt(); c.drawCircle(cx, cy, rad, p)
            Figure.drawBust(c, person, p, cx, cy, rad)
            c.restore()
            // Mood ring: colour by mood, length by how good it is.
            p.style = Paint.Style.STROKE; p.strokeWidth = 3 * d; p.strokeCap = Paint.Cap.BUTT
            r.set(cx - rad - 2 * d, cy - rad - 2 * d, cx + rad + 2 * d, cy + rad + 2 * d)
            p.color = 0x33FFFFFF; c.drawArc(r, 0f, 360f, false, p)
            p.color = Palette.mood(person.mood)
            c.drawArc(r, -90f, 360f * ((person.mood + 100f) / 200f).coerceIn(0.05f, 1f), false, p)
            if (sel) { p.color = Palette.ACCENT; p.strokeWidth = 2.5f * d; c.drawCircle(cx, cy, rad + 6 * d, p) }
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
            if (person.asleep) { txt.textSize = 11 * d; txt.color = 0xFFB8C7FF.toInt(); txt.typeface = Fonts.bold; c.drawText("z", cx - rad * 0.8f, cy - rad * 0.6f, txt) }
            txt.typeface = if (sel) Fonts.bold else Fonts.regular
            txt.textSize = 10.5f * d; txt.color = if (sel) Palette.ACCENT else Palette.TEXT
            c.drawText(person.name, cx, 64 * d, txt)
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
        setMeasuredDimension(context.dpi(116f), context.dpi(28f))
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
        r.set(0f, 0f, width.toFloat(), height.toFloat()); Pixel.box(c, r, 0x99262B44.toInt(), 0x660F1020, 2 * d, bevel = false)
        val seg = width / 4f
        for (i in 0 until 4) {
            val active = speeds[i] == speed
            if (active) {
                r.set(i * seg + 4 * d, 4 * d, (i + 1) * seg - 4 * d, height - 4 * d)
                Pixel.box(c, r, 0xCC3A4466.toInt(), 0xCC3A4466.toInt(), 1.5f * d, bevel = false)
            }
            Icons.draw(c, icons[i], i * seg + seg / 2f, height / 2f, 14 * d, if (active) (if (i == 0) Palette.BAD else Palette.ACCENT) else 0xAA94B0C2.toInt())
        }
    }
}
