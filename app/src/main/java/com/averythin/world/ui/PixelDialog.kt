package com.averythin.world.ui

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.ScrollView

/**
 * The game's own pop-up: a pixel-framed card with a title, a message, optional list of choices and buttons.
 * Same call shape as the stock builder it replaces, so the old pop-ups swapped over one for one.
 */
class PixelDialog(private val ctx: Context) {
    private var title: String? = null
    private var message: String? = null
    private var items: List<String>? = null
    private var onItem: ((Int) -> Unit)? = null
    private class Btn(val text: String, val primary: Boolean, val danger: Boolean, val onClick: (() -> Unit)?)
    private val buttons = ArrayList<Btn>()

    fun title(t: String) = apply { title = t }
    fun message(m: String) = apply { message = m }
    fun items(list: List<String>, pick: (Int) -> Unit) = apply { items = list; onItem = pick }
    fun positive(text: String, danger: Boolean = false, onClick: (() -> Unit)? = null) = apply { buttons.add(Btn(text, true, danger, onClick)) }
    fun negative(text: String, onClick: (() -> Unit)? = null) = apply { buttons.add(Btn(text, false, false, onClick)) }
    fun neutral(text: String, onClick: (() -> Unit)? = null) = apply { buttons.add(Btn(text, false, false, onClick)) }

    fun show(): Dialog {
        val dlg = Dialog(ctx)
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        val card = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = ctx.rounded(Palette.PANEL, 18f)
            setPadding(ctx.dpi(20f), ctx.dpi(18f), ctx.dpi(20f), ctx.dpi(16f))
            isClickable = true
        }
        title?.let { card.addView(ctx.label(it, 17f, Palette.TEXT, true), lp(MATCH, WRAP).apply { bottomMargin = ctx.dpi(8f) }) }
        val maxH = (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()
        message?.let { m ->
            val tv = ctx.label(m, 13f, Palette.TEXT_DIM).apply { setLineSpacing(0f, 1.15f) }
            val sc = object : ScrollView(ctx) {
                override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
            }
            sc.addView(tv)
            card.addView(sc, lp(MATCH, WRAP))
        }
        items?.let { list ->
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            for ((i, s) in list.withIndex()) {
                col.addView(ctx.label(s, 14f, Palette.TEXT, true).apply {
                    background = ctx.pixelButton(false)
                    setPadding(ctx.dpi(14f), ctx.dpi(11f), ctx.dpi(14f), ctx.dpi(11f))
                    setOnClickListener { dlg.dismiss(); onItem?.invoke(i) }
                }, lp(MATCH, WRAP).apply { bottomMargin = ctx.dpi(6f) })
            }
            val sc = object : ScrollView(ctx) {
                override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, MeasureSpec.makeMeasureSpec(maxH, MeasureSpec.AT_MOST))
            }
            sc.addView(col)
            card.addView(sc, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(2f) })
        }
        if (buttons.isNotEmpty()) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
            for (b in buttons) {
                val v = ctx.chip(b.text, b.primary) { dlg.dismiss(); b.onClick?.invoke() }
                if (b.danger) { v.background = ctx.pixelButton(true, Palette.BAD) }
                row.addView(v, lp(WRAP, WRAP).apply { leftMargin = ctx.dpi(8f) })
            }
            card.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(12f) })
        }
        dlg.setContentView(card)
        dlg.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            setLayout(if (Platform.desktop) ctx.dpi(460f) else (ctx.resources.displayMetrics.widthPixels * 0.9f).toInt(), WindowManager.LayoutParams.WRAP_CONTENT)
            setDimAmount(0.6f)
        }
        dlg.show()
        return dlg
    }
}
