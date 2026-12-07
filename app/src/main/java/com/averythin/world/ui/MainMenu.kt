package com.averythin.world.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.min

/**
 * The first screen: the title and the buttons, laid over the animated sky the game view draws behind them.
 * On a PC (or any wide window) the column sits on the left and can be driven with the keyboard; on a phone held upright the
 * title is on top and the buttons sit low, under the thumb.
 */
class MainMenu(private val ctx: Context, private val desktop: Boolean, private val actions: Actions) : FrameLayout(ctx) {
    interface Actions {
        fun onContinue()
        fun onNewGame()
        fun onLoad()
        fun onExit()
        fun onUpdate()
    }

    private class Entry(val key: String, val text: String, val run: () -> Unit)

    private var hasSave = false
    private var saveInfo: String? = null
    private var version = 0
    private var updateText: String? = null
    private var updateReady = false
    private var sel = 0
    private var side = desktop
    private var built = false
    private var widthDp = 400f
    private var heightDp = 700f
    private val entries = ArrayList<Entry>()

    /** Fill the menu in for what is on the disk and in the updater right now. */
    fun refresh(hasSave: Boolean, saveInfo: String?, version: Int, updateText: String?, updateReady: Boolean, keepSelection: Boolean = false) {
        this.hasSave = hasSave; this.saveInfo = saveInfo; this.version = version; this.updateText = updateText; this.updateReady = updateReady
        if (!keepSelection) sel = 0
        render()
    }

    fun move(d: Int) { if (entries.isEmpty()) return; sel = (sel + d + entries.size) % entries.size; render() }
    fun activate() { entries.getOrNull(sel)?.run?.invoke() }
    /** A keyboard shortcut: runs the entry with this key if there is one. */
    fun press(key: String) { entries.firstOrNull { it.key == key }?.run?.invoke() }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec); val h = MeasureSpec.getSize(heightMeasureSpec)
        val wantSide = desktop || w > h * 1.15f
        val wDp = w / ctx.dp(1f); val hDp = h / ctx.dp(1f)
        if (!built || wantSide != side || abs(wDp - widthDp) > 8f || abs(hDp - heightDp) > 8f) { side = wantSide; widthDp = wDp; heightDp = hDp; render() }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun shadowed(text: String, sizeSp: Float, color: Int, spacing: Float): View {
        val box = FrameLayout(ctx)
        val shadow = ctx.caps(text, sizeSp, 0xFF0F1020.toInt()).apply { letterSpacing = spacing }
        val main = ctx.caps(text, sizeSp, color).apply { letterSpacing = spacing }
        val d = ctx.dpi(if (desktop) 4f else 3f)
        box.addView(shadow, FrameLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = d; topMargin = d })
        box.addView(main, FrameLayout.LayoutParams(WRAP, WRAP))
        return box
    }

    private fun pill(text: String, size: Float, color: Int = Palette.TEXT): TextView =
        ctx.label(text, size, color).apply { background = ctx.rounded(0x99101828.toInt(), 6f); setPadding(ctx.dpi(8f), ctx.dpi(3f), ctx.dpi(8f), ctx.dpi(3f)) }

    private fun render() {
        built = true
        removeAllViews()
        entries.clear()
        if (hasSave) entries.add(Entry("c", "Continue", actions::onContinue))
        entries.add(Entry("n", "New game", actions::onNewGame))
        entries.add(Entry("l", "Load game", actions::onLoad))
        entries.add(Entry("x", "Exit", actions::onExit))
        sel = sel.coerceIn(0, entries.size - 1)

        // ---- title
        // "AVERYTHIN" is nine wide letters: shrink it on narrow screens so it always fits on one line.
        val room = if (side) widthDp - (if (desktop) 96f else 44f) - 24f else widthDp - 40f
        val titleSize = min(min(if (desktop) 54f else if (side) 34f else 44f, room * (if (desktop) 0.085f else 0.098f)), if (side) heightDp * (if (desktop) 0.08f else 0.1f) else 99f)
        val subSize = titleSize * 0.62f
        val title = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = if (side) Gravity.START else Gravity.CENTER_HORIZONTAL }
        title.addView(shadowed("Averythin", titleSize, 0xFFF4F4F4.toInt(), 0.02f), lp(WRAP, WRAP))
        title.addView(shadowed("World", subSize, 0xFFBFD6F5.toInt(), 0.3f), lp(WRAP, WRAP).apply { topMargin = ctx.dpi(2f) })

        // ---- buttons
        val buttons = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val gap = ctx.dpi(if (desktop) 12f else 10f)
        for ((i, e) in entries.withIndex()) {
            val b = ctx.chip(e.text, i == sel) { sel = i; e.run() }.apply {
                textSize = if (desktop) 17f else 16f
                val h = ctx.dpi(18f); val v = ctx.dpi(if (desktop) 11f else 12f)
                setPadding(h, v, h, v)
            }
            buttons.addView(b, lp(MATCH, WRAP).apply { if (i > 0) topMargin = gap })
            if (e.key == "c" && saveInfo != null) buttons.addView(pill(saveInfo!!, 11.5f, 0xFFD6E4F5.toInt()), lp(WRAP, WRAP).apply { topMargin = ctx.dpi(5f); gravity = if (side) Gravity.START else Gravity.CENTER_HORIZONTAL })
        }
        if (desktop) buttons.addView(pill("Up and Down to choose, Enter to select", 11f, 0xFFD6E4F5.toInt()), lp(WRAP, WRAP).apply { topMargin = ctx.dpi(16f) })

        // ---- footer: version, and the update shortcut when the game can update itself
        val footer = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (version > 0) footer.addView(pill("Version $version", 11f, 0xFFD6E4F5.toInt()), lp(WRAP, WRAP))
        updateText?.let { t ->
            footer.addView(ctx.chip(t, updateReady) { actions.onUpdate() }.apply {
                textSize = 11.5f; val h = ctx.dpi(10f); val v = ctx.dpi(5f); setPadding(h, v, h, v)
            }, lp(WRAP, WRAP).apply { leftMargin = ctx.dpi(8f) })
        }

        if (side) {
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(title, lp(WRAP, WRAP))
            col.addView(buttons, lp(ctx.dpi(min(if (desktop) 340f else 270f, widthDp - (if (desktop) 120f else 70f))), WRAP).apply { topMargin = ctx.dpi(if (desktop) 32f else 16f) })
            addView(col, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = ctx.dpi(if (desktop) 96f else 44f) })
            addView(footer, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.START or Gravity.BOTTOM).apply { leftMargin = ctx.dpi(20f); bottomMargin = ctx.dpi(16f) })
        } else {
            addView(title, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = ctx.dpi(72f) })
            addView(buttons, FrameLayout.LayoutParams(ctx.dpi(min(290f, widthDp - 48f)), WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ctx.dpi(84f) })
            addView(footer, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = ctx.dpi(24f) })
        }
    }
}
