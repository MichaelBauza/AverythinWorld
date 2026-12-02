package com.averythin.world.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.averythin.world.sim.Bill
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.Craft
import com.averythin.world.sim.Recipe
import com.averythin.world.sim.Recipes
import com.averythin.world.sim.Structure
import com.averythin.world.sim.Thing
import com.averythin.world.sim.World
import com.averythin.world.sim.total

/** Workshop: standing orders, what can be made, and every made thing in the colony with its maker and worth. */
class CraftPanel(private val ctx: Context, private val world: () -> World, private val onClose: () -> Unit,
                 private val onLook: (Int) -> Unit) {
    enum class Page(val label: String) { ORDERS("Orders"), NEW("Make"), GOODS("Goods") }

    val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL, 18f)
        setPadding(ctx.dpi(14f), ctx.dpi(12f), ctx.dpi(14f), ctx.dpi(12f))
        isClickable = true
        visibility = View.GONE
    }
    private var page = Page.ORDERS
    /** When set, the panel is the menu of one workshop: only what can be made there. */
    private var bench: Structure? = null
    private val title = ctx.label("Workshop", 17f, Palette.TEXT, true)
    private val pageRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val stockRow = TextView(ctx)
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx)
    private var lastSig = ""

    init {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(title, lp(0, WRAP, 1f))
        head.addView(IconButton(ctx, Icon.CLOSE, "", false, 34f).apply { setOnClickListener { onClose() } })
        root.addView(head, lp(MATCH, WRAP))
        root.addView(pageRow, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        stockRow.apply { textSize = 11.5f; setTextColor(Palette.TEXT_DIM) }
        root.addView(stockRow, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        scroll.addView(body)
        root.addView(scroll, lp(MATCH, (ctx.resources.displayMetrics.heightPixels * 0.46f).toInt()).apply { topMargin = ctx.dpi(6f) })
        rebuildPages()
    }

    fun show() { bench = null; title.text = "Workshop"; page = Page.ORDERS; rebuildPages(); root.visibility = View.VISIBLE; lastSig = ""; refresh(true) }

    /** Open the menu of a single crafting table, forge, kiln and so on. */
    fun showBench(s: Structure) {
        bench = s; title.text = s.label; page = Page.NEW; rebuildPages()
        root.visibility = View.VISIBLE; lastSig = ""; refresh(true)
    }

    private fun tab(text: String, active: Boolean, onClick: () -> Unit): TextView = ctx.label(text, 13.5f, if (active) Palette.ACCENT else Palette.TEXT_DIM, active).apply {
        setPadding(ctx.dpi(10f), ctx.dpi(6f), ctx.dpi(10f), ctx.dpi(6f))
        background = if (active) ctx.rounded(0x26FFC857, 14f) else null
        setOnClickListener { onClick() }
    }

    private fun rebuildPages() {
        pageRow.removeAllViews()
        for (p in Page.values()) {
            if (bench != null && p == Page.GOODS) continue
            val text = if (bench != null) (if (p == Page.NEW) "Make" else "Queued") else p.label
            pageRow.addView(tab(text, p == page) { page = p; lastSig = ""; rebuildPages(); refresh(true) })
        }
    }

    private fun small(text: String, color: Int = Palette.TEXT_DIM, size: Float = 12f) = ctx.label(text, size, color)

    private fun btn(text: String, active: Boolean = false, onClick: () -> Unit): TextView = ctx.chip(text, active) { onClick(); lastSig = ""; refresh(true) }.apply { textSize = 12f }

    private fun benchLine(w: World): String {
        val parts = ArrayList<String>()
        for (s in Structure.values()) if (s.isBench) { val n = Craft.benchCount(w, s); if (n > 0) parts.add("$n ${s.label.lowercase()}") }
        return if (parts.isEmpty()) "No workshops yet. Build a crafting table, forge, kiln, loom, brewery or curing rack." else "Workshops: " + parts.joinToString(", ")
    }

    fun refresh(force: Boolean) {
        if (root.visibility != View.VISIBLE) return
        val w = world()
        val stocks = listOf(CarryKind.ORE, CarryKind.IRON, CarryKind.SAND, CarryKind.GLASS, CarryKind.FIBRE, CarryKind.CLOTH,
            CarryKind.GRAIN, CarryKind.ALE, CarryKind.LEAF, CarryKind.CIGAR, CarryKind.CIGARETTE)
        val stockText = "In storage: " + stocks.mapNotNull { k -> w.total(k).takeIf { it > 0 }?.let { "$it ${k.label}" } }.joinToString(" · ").ifEmpty { "no crafting materials yet" }
        stockRow.text = stockText
        val sig = bench?.name.orEmpty() + when (page) {
            Page.ORDERS -> "o/" + w.bills.joinToString(",") { "${it.recipe}${it.count}${it.made}${it.paused}${it.keep}${Craft.stockOf(w, Recipes.get(it.recipe)!!)}" } + w.tick / 600
            Page.NEW -> "n/" + Structure.values().filter { it.isBench }.joinToString("") { Craft.benchCount(w, it).toString() } + stockText
            Page.GOODS -> "g/${w.things.size}/${w.tick / 600}"
        }
        if (!force && sig == lastSig) return
        lastSig = sig
        body.removeAllViews()
        when (page) {
            Page.ORDERS -> orders(w)
            Page.NEW -> recipes(w)
            Page.GOODS -> goods(w)
        }
    }

    private fun orders(w: World) {
        val only = bench
        if (only != null) body.addView(small("Orders waiting for the ${only.label.lowercase()}. Someone skilled picks each one up when the materials are in storage."))
        else body.addView(small(benchLine(w)))
        if (only != null && w.bills.none { Recipes.get(it.recipe)?.bench == only }) {
            body.addView(small("Nothing queued here yet. Open Make to choose something.", Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
        } else if (only == null && w.bills.isEmpty()) body.addView(small("No standing orders. Orders marked auto are placed by the colony itself for clothes, tools, and daily needs; add your own under Make.", Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
        for (b in w.bills.toList()) {
            val r = Recipes.get(b.recipe) ?: continue
            if (only != null && r.bench != only) continue
            val have = Craft.stockOf(w, r)
            val built = Craft.benchCount(w, r.bench) > 0
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
                setPadding(ctx.dpi(12f), ctx.dpi(8f), ctx.dpi(12f), ctx.dpi(8f))
            }
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(IconButton(ctx, iconFor(r), "", false, 30f))
            val names = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(6f), 0, 0, 0) }
            names.addView(ctx.label(r.label + if (b.auto) "  · auto" else "", 14.5f, if (b.paused) Palette.TEXT_DIM else Palette.TEXT, true))
            val status = when {
                b.paused -> "Paused"
                !built -> "Needs a ${r.bench.label.lowercase()}"
                b.keep -> "Keep ${b.count} in stock · have $have"
                else -> "Made ${b.made} of ${b.count}"
            }
            names.addView(small(status, if (!built) Palette.BAD else Palette.TEXT_DIM, 11.5f))
            top.addView(names, lp(0, WRAP, 1f))
            card.addView(top, lp(MATCH, WRAP))
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(btn("−") { if (b.count > 1) b.count-- }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
            row.addView(btn("+") { b.count++ }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
            row.addView(btn(if (b.paused) "Resume" else "Pause") { b.paused = !b.paused }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
            row.addView(btn(if (b.keep) "Keep" else "Make") { b.keep = !b.keep; b.auto = false }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
            row.addView(btn("Delete") { w.bills.remove(b) })
            card.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
            body.addView(card, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        }
    }

    private fun iconFor(r: Recipe): Icon = when (r.bench) {
        Structure.FORGE -> if (r.isThing) Icon.HAMMER else Icon.IRON
        Structure.KILN -> Icon.GLASS
        Structure.LOOM -> Icon.CLOTH
        Structure.BREWERY -> Icon.ALE
        Structure.CURING_RACK -> if (r.outKind == CarryKind.CIGAR) Icon.CIGAR else Icon.CIGARETTE
        Structure.TANNING_RACK -> if (r.isThing) Icon.HIDE else Icon.LEATHER
        else -> {
            val t = r.thing
            if (t != null && t.cat == com.averythin.world.sim.ThingCat.TOY) { if (t.music) Icon.MUSIC else if (t.players >= 2 && t.minAge >= 8) Icon.GAME else Icon.TOY } else Icon.WORKBENCH
        }
    }

    private fun recipes(w: World) {
        val only = bench
        body.addView(small(if (only != null) "Choose what to make at the ${only.label.lowercase()}. It is done by someone skilled once they are free and the materials are in storage. Quality comes from their skill, talent and mood."
            else "Pick what to make. Work happens when someone skilled is free and the materials are in storage. Quality comes from the maker's skill, talent and mood."))
        for (s in Structure.values()) {
            if (!s.isBench || (only != null && s != only)) continue
            val list = Recipes.forBench(s)
            if (list.isEmpty()) continue
            val built = Craft.benchCount(w, s) > 0
            val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            head.addView(IconButton(ctx, Icon.forStructure(s), "", false, 30f))
            head.addView(ctx.label(s.label + if (built) "" else "  · not built yet", 14f, if (built) Palette.ACCENT else Palette.TEXT_DIM, true).apply { setPadding(ctx.dpi(6f), 0, 0, 0) })
            body.addView(head, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(12f) })
            for (r in list) {
                val ok = Craft.materialsAvailable(w, r)
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
                    setPadding(ctx.dpi(12f), ctx.dpi(7f), ctx.dpi(12f), ctx.dpi(7f))
                }
                row.addView(ctx.label(r.label, 14f, if (built) Palette.TEXT else Palette.TEXT_DIM, true))
                if (r.blurb.isNotEmpty()) row.addView(small(r.blurb, Palette.TEXT_DIM, 11.5f))
                row.addView(small("${r.inputText()}  →  ${r.outputText()}", Palette.TEXT_DIM, 11.5f))
                if (only != null) {
                    val queued = w.bills.filter { it.recipe == r.id }.sumOf { if (it.keep) 0 else maxOf(0, it.count - it.made) }
                    val maker = w.people.filter { it.age >= 13 }.maxByOrNull { it.skill(r.skill).level }
                    val bits = ArrayList<String>()
                    bits.add("In stock: ${Craft.stockOf(w, r)}")
                    if (queued > 0) bits.add("queued: $queued")
                    if (maker != null) bits.add("best maker: ${maker.name} (${r.skill.label.lowercase()} ${maker.skill(r.skill).level})")
                    row.addView(small(bits.joinToString(" · "), Palette.TEXT_DIM, 11.5f))
                }
                val sk = "${r.skill.label}" + if (r.minLevel > 0) " ${r.minLevel}+" else ""
                row.addView(small("$sk · " + (if (ok) "materials in storage" else "missing materials"), if (ok) Palette.GOOD else Palette.OK, 11.5f))
                val btns = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                btns.addView(btn("Make 1") { add(w, r, 1, false) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
                btns.addView(btn("Make 5") { add(w, r, 5, false) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
                btns.addView(btn("Keep 5") { add(w, r, 5, true) })
                row.addView(btns, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
                body.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
            }
        }
    }

    private fun add(w: World, r: Recipe, n: Int, keep: Boolean) {
        val ex = w.bills.firstOrNull { it.recipe == r.id && it.keep == keep && !it.auto }
        if (ex != null) { ex.count += if (keep) 0 else n; if (keep) ex.count = n; ex.paused = false }
        else w.bills.add(Bill(r.id, n, keep))
        if (bench == null) { page = Page.ORDERS; rebuildPages() }
    }

    private fun goods(w: World) {
        val list = w.things.values.filter { it.tile >= 0 || it.owner >= 0 }.sortedWith(compareByDescending<Thing> { it.value })
        val total = list.sumOf { it.value }
        body.addView(small("${list.size} made things · worth ${total} altogether. Everything here has a maker and a history."))
        for (th in list.take(80)) {
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
                setPadding(ctx.dpi(12f), ctx.dpi(7f), ctx.dpi(12f), ctx.dpi(7f))
                if (th.tile >= 0) setOnClickListener { onLook(th.tile) }
            }
            card.addView(ctx.label(th.describe().replaceFirstChar { it.uppercase() } + "  ·  ${th.value}", 14f, Palette.TEXT, true))
            val where = when {
                th.owner >= 0 -> w.person(th.owner)?.let { "held by ${it.name}" } ?: "held"
                th.placed -> "on display"
                else -> "in storage or lying about"
            }
            card.addView(small("by ${th.makerName}, year ${th.year} · ${th.condition} · $where", Palette.TEXT_DIM, 11.5f))
            body.addView(card, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
        }
    }
}
