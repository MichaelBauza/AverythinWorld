package com.averythin.world.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.averythin.world.sim.Biome
import com.averythin.world.sim.Festival
import com.averythin.world.sim.HType
import com.averythin.world.sim.LogKind
import com.averythin.world.sim.Realm
import com.averythin.world.sim.TICKS_PER_DAY
import com.averythin.world.sim.World
import com.averythin.world.sim.timeString

/** The world map: every region, living colonies, ruins, and home. */
class RealmMapView(context: Context, private val onPick: (Int) -> Unit) : View(context) {
    var realm: Realm? = null
    var selected = -1
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD }
    private val r = RectF()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val rm = realm
        setMeasuredDimension(w, if (rm == null) w / 2 else (w * rm.h / rm.w.toFloat()).toInt())
    }

    private fun color(b: Biome): Int = when (b) {
        Biome.SEA -> 0xFF22466B.toInt()
        Biome.COAST -> 0xFFCFBF8A.toInt()
        Biome.GRASSLAND -> 0xFF6E9E48.toInt()
        Biome.FOREST -> 0xFF2F6230.toInt()
        Biome.HILLS -> 0xFF8C8A5E.toInt()
        Biome.MOUNTAINS -> 0xFF8D8F94.toInt()
        Biome.MARSH -> 0xFF4F6B4A.toInt()
        Biome.TUNDRA -> 0xFFC7D1D4.toInt()
        Biome.DRYLANDS -> 0xFFC9A46A.toInt()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val rm = realm ?: return true
        if (e.action == MotionEvent.ACTION_UP) {
            val cw = width / rm.w.toFloat()
            val x = (e.x / cw).toInt().coerceIn(0, rm.w - 1); val y = (e.y / cw).toInt().coerceIn(0, rm.h - 1)
            selected = y * rm.w + x; onPick(selected); invalidate()
        }
        return true
    }

    override fun onDraw(c: Canvas) {
        val rm = realm ?: return
        val cw = width / rm.w.toFloat()
        for (reg in rm.regions) {
            p.color = color(reg.biome)
            c.drawRect(reg.x * cw, reg.y * cw, (reg.x + 1) * cw + 0.5f, (reg.y + 1) * cw + 0.5f, p)
        }
        txt.textSize = context.dp(9f)
        for (reg in rm.regions) {
            val cx = (reg.x + 0.5f) * cw; val cy = (reg.y + 0.5f) * cw
            for (ruin in reg.ruins) { p.color = 0xAA3A3A3A.toInt(); c.drawRect(cx - cw * 0.2f, cy - cw * 0.2f, cx + cw * 0.2f, cy + cw * 0.2f, p) }
            val col = rm.colony(reg.colony)
            if (col != null && col.alive) {
                p.color = if (col.player) Palette.ACCENT else 0xFFFFFFFF.toInt()
                c.drawCircle(cx, cy, cw * 0.33f, p)
                if (col.warWith >= 0) { p.color = Palette.BAD; c.drawCircle(cx + cw * 0.3f, cy - cw * 0.3f, cw * 0.15f, p) }
                txt.color = 0xFF000000.toInt(); c.drawText(col.name, cx + 1, cy - cw * 0.5f + 1, txt)
                txt.color = if (col.player) Palette.ACCENT else 0xFFFFFFFF.toInt(); c.drawText(col.name, cx, cy - cw * 0.5f, txt)
            }
        }
        if (selected >= 0) {
            val reg = rm.regions[selected]
            p.style = Paint.Style.STROKE; p.strokeWidth = context.dp(2f); p.color = Palette.ACCENT
            r.set(reg.x * cw, reg.y * cw, (reg.x + 1) * cw, (reg.y + 1) * cw); c.drawRect(r, p)
            p.style = Paint.Style.FILL
        }
    }
}

/** Events now, the history of the world, its places, and its map. */
class ChroniclePanel(private val ctx: Context, private val world: () -> World, private val onClose: () -> Unit, private val onNewWorld: () -> Unit) {
    enum class Page(val label: String) { NOW("Now"), HISTORY("History"), PLACES("Places"), FESTIVALS("Festivals"), MAP("Map") }

    val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL, 18f)
        setPadding(ctx.dpi(14f), ctx.dpi(12f), ctx.dpi(14f), ctx.dpi(12f))
        isClickable = true
        visibility = View.GONE
    }
    private var page = Page.NOW
    private var filter: LogKind? = null
    private var colonyFilter = -1
    private val pageRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val filterRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx)
    private val map = RealmMapView(ctx) { showRegion(it) }
    private val regionInfo = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    init {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ctx.label("Chronicle", 17f, Palette.TEXT, true), lp(0, WRAP, 1f))
        head.addView(ctx.chip("New world") { onNewWorld() }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
        head.addView(IconButton(ctx, Icon.CLOSE, "", false, 34f).apply { setOnClickListener { onClose() } })
        root.addView(head, lp(MATCH, WRAP))
        root.addView(pageRow, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        val fs = HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
        fs.addView(filterRow)
        root.addView(fs, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        scroll.addView(body)
        root.addView(scroll, lp(MATCH, (ctx.resources.displayMetrics.heightPixels * 0.5f).toInt()).apply { topMargin = ctx.dpi(6f) })
        rebuildPages()
    }

    private fun tab(text: String, active: Boolean, onClick: () -> Unit): TextView = ctx.label(text, 13.5f, if (active) Palette.ACCENT else Palette.TEXT_DIM, active).apply {
        setPadding(ctx.dpi(10f), ctx.dpi(6f), ctx.dpi(10f), ctx.dpi(6f))
        background = if (active) ctx.rounded(0x26FFC857, 14f) else null
        setOnClickListener { onClick() }
    }

    private fun rebuildPages() {
        pageRow.removeAllViews()
        for (p in Page.values()) pageRow.addView(tab(p.label, p == page) { page = p; colonyFilter = -1; rebuildPages(); refresh(true) })
        filterRow.removeAllViews()
        if (page == Page.NOW) {
            val opts = listOf<Pair<String, LogKind?>>("All" to null, "Fights" to LogKind.COMBAT, "Talk" to LogKind.TALK, "Body" to LogKind.BODY,
                "People" to LogKind.SOCIAL, "Work" to LogKind.WORK, "World" to LogKind.WORLD)
            for ((n, k) in opts) filterRow.addView(tab(n, filter == k) { filter = k; rebuildPages(); refresh(true) })
        }
    }

    fun show() { root.visibility = View.VISIBLE; refresh(true) }

    private var lastSig = ""

    fun refresh(force: Boolean) {
        if (root.visibility != View.VISIBLE) return
        val w = world()
        when (page) {
            Page.NOW -> {
                val sig = "${w.logCount}/$filter"
                if (!force && sig == lastSig) return
                lastSig = sig
                body.removeAllViews()
                val entries = w.logEntries.asReversed().filter { filter == null || it.kind == filter }.take(120)
                if (entries.isEmpty()) body.addView(ctx.label("Nothing yet.", 13f, Palette.TEXT_DIM))
                for (e in entries) {
                    val color = when (e.kind) { LogKind.COMBAT -> 0xFFFF9C8F.toInt(); LogKind.BODY -> 0xFFFFB38A.toInt(); LogKind.TALK -> 0xFFB9D7FF.toInt(); LogKind.SOCIAL -> 0xFFA8E6A1.toInt(); LogKind.WORLD -> Palette.ACCENT; else -> Palette.TEXT }
                    body.addView(ctx.label("Day ${e.tick / TICKS_PER_DAY + 1} ${timeString(e.tick)}", 10.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
                    body.addView(ctx.label(e.text, 13f, color), lp(MATCH, WRAP))
                }
            }
            Page.HISTORY -> {
                if (!force) return
                body.removeAllViews()
                val rm = w.realm
                val list = if (colonyFilter >= 0) rm.events.filter { it.colony == colonyFilter || it.colony2 == colonyFilter }.asReversed().take(200)
                    else rm.events.filter { it.importance >= 2 }.asReversed().take(200)
                if (colonyFilter >= 0) body.addView(ctx.label("History of ${rm.colonyName(colonyFilter)}", 15f, Palette.TEXT, true))
                else body.addView(ctx.label("${rm.events.size} events recorded over ${w.year} years. Showing the most notable, newest first.", 12f, Palette.TEXT_DIM))
                var lastYear = Int.MIN_VALUE
                for (e in list) {
                    if (e.year != lastYear) {
                        lastYear = e.year
                        body.addView(ctx.label("Year ${e.year}", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(10f) })
                    }
                    val col = when (e.type) { HType.WAR, HType.BATTLE, HType.CONQUERED -> 0xFFFF9C8F.toInt(); HType.FOUNDED -> Palette.GOOD; HType.LIVE -> 0xFFB9D7FF.toInt(); else -> Palette.TEXT }
                    body.addView(ctx.label(rm.describe(e), 13f, col), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(3f) })
                }
            }
            Page.PLACES -> {
                if (!force) return
                body.removeAllViews()
                val rm = w.realm
                body.addView(ctx.label("Tap a place for its history.", 12f, Palette.TEXT_DIM))
                for (c in rm.colonies.sortedWith(compareBy({ !it.player }, { !it.alive }, { -it.members.size }))) {
                    val reg = rm.region(c.region)
                    val status = if (c.alive) "${c.members.size} people · led by ${rm.figName(c.leader)}" + (if (c.warWith >= 0) " · at war with ${rm.colonyName(c.warWith)}" else "")
                        else "Fell in year ${c.fell}: ${c.fate}"
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
                        setPadding(ctx.dpi(12f), ctx.dpi(8f), ctx.dpi(12f), ctx.dpi(8f))
                        setOnClickListener { colonyFilter = c.id; page = Page.HISTORY; rebuildPages(); colonyFilter = c.id; refresh(true) }
                    }
                    card.addView(ctx.label(c.name + (if (c.player) "  (your colony)" else ""), 15f, if (c.player) Palette.ACCENT else if (c.alive) Palette.TEXT else Palette.TEXT_DIM, true))
                    card.addView(ctx.label("Founded year ${c.founded} in ${reg?.name ?: "?"} (${reg?.biome?.label ?: ""})", 12f, Palette.TEXT_DIM))
                    card.addView(ctx.label(status, 12f, if (c.alive) Palette.TEXT else Palette.TEXT_DIM))
                    if (c.works.isNotEmpty()) card.addView(ctx.label("Built: " + c.works.distinct().take(4).joinToString(", "), 12f, Palette.TEXT_DIM))
                    body.addView(card, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
                }
            }
            Page.FESTIVALS -> {
                if (!force) return
                body.removeAllViews()
                val hist = Festival.history(w)
                val now = w.festival
                body.addView(ctx.label(if (w.festivalsOff) "Festivals are switched off in the menu." else "A fair is held each season, and now and then an evening gathering. A feast comes out of the stores; music, dancing and company lift spirits.", 12f, Palette.TEXT_DIM))
                if (now != null) body.addView(ctx.label("Now: ${now.name} — ${now.attendees.size} here, ${now.fed} fed" + (if (now.musicianName.isNotEmpty()) ", ${now.musicianName} playing" else ""), 13.5f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
                if (hist.isEmpty()) body.addView(ctx.label("None held yet.", 13f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
                for (r in hist.asReversed()) {
                    val card = LinearLayout(ctx).apply {
                        orientation = LinearLayout.VERTICAL
                        background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
                        setPadding(ctx.dpi(12f), ctx.dpi(8f), ctx.dpi(12f), ctx.dpi(8f))
                    }
                    card.addView(ctx.label(r.name, 15f, Palette.TEXT, true))
                    card.addView(ctx.label("Year ${r.year}, day ${r.day + 1}", 11.5f, Palette.TEXT_DIM))
                    card.addView(ctx.label("${r.attended} of ${r.invited} came · ${r.fed} fed · ${r.dancers} danced · ${r.talks} conversations", 12.5f, Palette.TEXT))
                    if (r.musician.isNotEmpty()) card.addView(ctx.label("Music by ${r.musician}", 12.5f, Palette.TEXT))
                    card.addView(ctx.label("Spirits " + (if (r.moodGain >= 0) "up " else "down ") + Math.abs(r.moodGain).toInt() + "%", 12.5f, if (r.moodGain >= 0) Palette.GOOD else Palette.TEXT_DIM))
                    body.addView(card, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
                }
            }
            Page.MAP -> {
                if (!force) return
                body.removeAllViews()
                map.realm = w.realm
                if (map.selected < 0) map.selected = w.realm.homeRegion
                body.addView(map, lp(MATCH, WRAP))
                body.addView(ctx.label("Gold: your colony · white: other colonies · dark squares: ruins · red dot: at war. Tap a region.", 11f, Palette.TEXT_DIM),
                    lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
                body.addView(regionInfo, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
                showRegion(map.selected)
            }
        }
    }

    private fun showRegion(i: Int) {
        val w = world(); val rm = w.realm
        val reg = rm.region(i) ?: return
        regionInfo.removeAllViews()
        regionInfo.addView(ctx.label(if (reg.biome.land) reg.name else "Open sea", 15f, Palette.TEXT, true))
        regionInfo.addView(ctx.label(reg.biome.label + (if (i == rm.homeRegion) " · home" else ""), 12f, Palette.TEXT_DIM))
        rm.colony(reg.colony)?.let { c -> regionInfo.addView(ctx.label("${c.name}: ${c.members.size} people, founded year ${c.founded}.", 13f)) }
        for (ruin in reg.ruins) rm.colony(ruin)?.let { c -> regionInfo.addView(ctx.label("Ruins of ${c.name} (year ${c.founded}–${c.fell}), ${c.fate}.", 13f, Palette.TEXT_DIM)) }
        val here = (listOf(reg.colony) + reg.ruins).filter { it >= 0 }.toSet()
        rm.events.filter { (it.colony in here || it.colony2 in here) && it.importance >= 2 }.takeLast(6).asReversed().forEach {
            regionInfo.addView(ctx.label("Year ${it.year}: ${rm.describe(it)}", 12f, Palette.TEXT), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(2f) })
        }
    }
}
