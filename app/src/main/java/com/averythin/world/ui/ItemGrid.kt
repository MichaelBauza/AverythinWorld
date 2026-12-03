package com.averythin.world.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.LinearLayout
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.Thing
import com.averythin.world.sim.ThingCat

/** One square of the items page: a picture, a name under it, a wear bar, and a mark when the thing is worn or wielded. */
class ItemCell(
    ctx: Context,
    private val spriteKey: String?,
    private val icon: Icon?,
    private val name: String,
    private val caption: String,
    private val wear: Float,          // 0 fresh .. 1 ruined; negative = no bar
    private val worn: Boolean,
    private val count: Int = 0,
    private val empty: Boolean = false,
) : View(ctx) {
    private val paint = Paint().apply { isAntiAlias = false }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pa = PixelArt(paint).also { it.u = ctx.dp(1f) }
    private val rect = RectF()

    init { isClickable = !empty }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(wSpec), context.dpi(84f))
    }

    override fun onDraw(c: Canvas) {
        val d = context.dp(1f)
        val w = width.toFloat(); val h = height.toFloat()
        paint.style = Paint.Style.FILL
        // frame
        paint.color = if (worn) Palette.ACCENT else if (empty) 0xFF2A2F4A.toInt() else Palette.EDGE
        c.drawRect(1f * d, 1f * d, w - 1f * d, h - 1f * d, paint)
        paint.color = if (isPressed) 0xFF343B5C.toInt() else if (empty) 0xFF141622.toInt() else Palette.PANEL_LIGHT
        c.drawRect(3f * d, 3f * d, w - 3f * d, h - 3f * d, paint)
        // picture
        val cx = w / 2f; val cy = h * 0.37f
        if (!empty) {
            if (spriteKey == null || !ThingArt.draw(c, pa, paint, spriteKey, cx, cy, 40f * d)) {
                Icons.draw(c, icon ?: Icon.ITEM, cx, cy, 30f * d, Palette.TEXT)
            }
        } else {
            paint.color = 0xFF2A2F4A.toInt()
            c.drawRect(cx - 9f * d, cy - 1f * d, cx + 9f * d, cy + 1f * d, paint)
        }
        // name
        text.typeface = Fonts.regular
        text.textSize = context.dp(10.5f)
        text.textAlign = Paint.Align.CENTER
        text.color = if (empty) 0x8894B0C2.toInt() else Palette.TEXT
        c.drawText(fit(name, w - 10f * d), cx, h - 15f * d, text)
        // wear bar
        if (!empty && wear >= 0f) {
            val bw = w - 16f * d
            paint.color = Palette.TRACK
            c.drawRect(8f * d, h - 11f * d, 8f * d + bw, h - 7f * d, paint)
            paint.color = Palette.level(1f - wear)
            c.drawRect(8f * d, h - 11f * d, 8f * d + bw * (1f - wear).coerceIn(0.05f, 1f), h - 7f * d, paint)
        }
        // worn tag
        if (worn) {
            paint.color = Palette.ACCENT
            c.drawRect(3f * d, 3f * d, 3f * d + 24f * d, 3f * d + 13f * d, paint)
            text.typeface = Fonts.bold; text.textSize = context.dp(9f); text.color = 0xFF1A1C2C.toInt()
            c.drawText(caption, 3f * d + 12f * d, 3f * d + 10.5f * d, text)
        }
        // stack size
        if (count > 1) {
            text.typeface = Fonts.bold; text.textSize = context.dp(12f); text.textAlign = Paint.Align.RIGHT; text.color = Palette.ACCENT
            c.drawText("x$count", w - 7f * d, 17f * d, text)
        }
    }

    private fun fit(s: String, maxW: Float): String {
        if (text.measureText(s) <= maxW) return s
        var t = s
        while (t.length > 3 && text.measureText("$t…") > maxW) t = t.dropLast(1)
        return "$t…"
    }

    companion object {
        fun forThing(ctx: Context, t: Thing, worn: Boolean, tag: String = "ON", showName: String? = null) =
            ItemCell(ctx, t.kind.name, iconFor(t), showName ?: t.kind.title.replaceFirstChar { it.uppercase() }, tag, t.wear, worn)

        fun forStack(ctx: Context, k: CarryKind, count: Int) =
            ItemCell(ctx, null, Icon.forCarry(k), k.label.replaceFirstChar { it.uppercase() }, "", -1f, false, count)

        fun empty(ctx: Context, label: String) = ItemCell(ctx, null, null, label, "", -1f, false, empty = true)

        private fun iconFor(t: Thing): Icon = when (t.kind.cat) {
            ThingCat.TOY -> if (t.kind.music) Icon.MUSIC else Icon.TOY
            ThingCat.WEAPON -> if (t.kind.ranged) Icon.BOW else Icon.ITEM
            else -> Icon.ITEM
        }
    }
}

/** Lay [cells] out in rows of [perRow] equal squares. */
fun Context.itemGrid(into: LinearLayout, cells: List<View>, perRow: Int = 4, top: Float = 6f) {
    var i = 0
    var first = true
    while (i < cells.size) {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (k in 0 until perRow) {
            val v = cells.getOrNull(i + k) ?: View(this)
            val p = LinearLayout.LayoutParams(0, WRAP, 1f)
            p.leftMargin = dpi(if (k == 0) 0f else 5f)
            row.addView(v, p)
        }
        val rp = lp(MATCH, WRAP); rp.topMargin = dpi(if (first) top else 5f)
        into.addView(row, rp)
        first = false
        i += perRow
    }
}
