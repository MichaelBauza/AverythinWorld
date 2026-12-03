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

    fun bind(w: World) { world = w; invalidate() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), context.dpi(56f))
    }

    override fun onDraw(c: Canvas) {
        val w = world ?: return
        val d = context.dp(1f)
        r.set(0f, 0f, width.toFloat(), height.toFloat())
        Pixel.box(c, r, Palette.PANEL, Palette.BORDER, 3 * d)
        val cy = height / 2f
        Icons.draw(c, Icon.forWeather(w.weather, w.isNight), 28 * d, cy, 26 * d, Palette.TEXT)
        big.textSize = 16 * d
        c.drawText(timeString(w.tick), 48 * d, cy - 2 * d, big)
        small.textSize = 11 * d
        c.drawText("Day ${w.tick / TICKS_PER_DAY + 1} · ${w.season.label} · ${w.temperature.toInt()}°", 48 * d, cy + 15 * d, small)

        // Resources, right-aligned.
        num.textSize = 13 * d
        val items = ArrayList<Pair<Icon, Int>>()
        items.add(Icon.BERRY to w.berries)
        if (w.meals > 0 || w.tiles.any { it.structure == Structure.STOVE }) items.add(Icon.MEAL to w.meals)
        if (w.total(CarryKind.MEAT) > 0) items.add(Icon.MEAT to w.total(CarryKind.MEAT))
        items.add(Icon.WOOD to w.wood)
        items.add(Icon.STONE to w.stone)
        var x = width - 16 * d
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
        setMeasuredDimension((n * cell + context.dp(8f)).toInt(), context.dpi(72f))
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
            val rad = 18 * d
            val sel = person.id == selectedId
            val ringCol = if (sel) Palette.ACCENT else Palette.mood(person.mood)
            r.set(cx - rad - 3 * d, cy - rad - 3 * d, cx + rad + 3 * d, cy + rad + 3 * d)
            Pixel.box(c, r, ringCol, Palette.BORDER, 3 * d, bevel = false)
            // Avatar, clipped to the square inside the frame
            c.save()
            c.clipRect(cx - rad + 1 * d, cy - rad + 1 * d, cx + rad - 1 * d, cy + rad - 1 * d)
            p.style = Paint.Style.FILL; p.color = 0xFF1A1C2C.toInt(); c.drawRect(cx - rad, cy - rad, cx + rad, cy + rad, p)
            Figure.drawBust(c, person, p, cx, cy, rad)
            c.restore()
            // Mood: a short bar under the frame
            val mw = (rad + 3 * d) * 2f
            p.color = 0xFF0F1020.toInt(); c.drawRect(cx - mw / 2f, cy + rad + 5 * d, cx + mw / 2f, cy + rad + 8 * d, p)
            p.color = Palette.mood(person.mood); c.drawRect(cx - mw / 2f, cy + rad + 5 * d, cx - mw / 2f + mw * ((person.mood + 100f) / 200f).coerceIn(0.05f, 1f), cy + rad + 8 * d, p)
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
                c.drawRect(cx + rad * 0.78f - 7 * d, cy - rad * 0.78f - 7 * d, cx + rad * 0.78f + 7 * d, cy - rad * 0.78f + 7 * d, p)
                Icons.draw(c, badge, cx + rad * 0.78f, cy - rad * 0.78f, 10 * d, 0xFFFFFFFF.toInt())
            }
            if (person.asleep) { txt.textSize = 11 * d; txt.color = 0xFFB8C7FF.toInt(); txt.typeface = Fonts.bold; c.drawText("z", cx - rad * 0.8f, cy - rad * 0.6f, txt) }
            txt.typeface = if (sel) Fonts.bold else Fonts.regular
            txt.textSize = 10.5f * d; txt.color = if (sel) Palette.ACCENT else Palette.TEXT
            c.drawText(person.name, cx, 66 * d, txt)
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
        r.set(0f, 0f, width.toFloat(), height.toFloat()); Pixel.box(c, r, Palette.PANEL, Palette.BORDER, 3 * d)
        val seg = width / 4f
        for (i in 0 until 4) {
            val active = speeds[i] == speed
            if (active) {
                r.set(i * seg + 5 * d, 5 * d, (i + 1) * seg - 5 * d, height - 5 * d)
                Pixel.box(c, r, if (i == 0) Palette.BAD else Palette.ACCENT, if (i == 0) Palette.BAD else Palette.ACCENT, 2 * d, bevel = false)
            }
            Icons.draw(c, icons[i], i * seg + seg / 2f, height / 2f, 18 * d, if (active) 0xFF1A1C2C.toInt() else Palette.TEXT)
        }
    }
}
