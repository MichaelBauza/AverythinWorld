package com.averythin.world.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.averythin.world.sim.Caravan
import com.averythin.world.sim.Caravans
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.CState
import com.averythin.world.sim.Skill
import com.averythin.world.sim.World
import com.averythin.world.sim.ix
import com.averythin.world.sim.iy
import com.averythin.world.sim.total

/** Plan a caravan at its cart: where it goes, who goes, and what rides along. Also follows it on the road. */
class CaravanPanel(private val ctx: Context, private val world: () -> World, private val onClose: () -> Unit,
                   private val onLook: (Int) -> Unit, private val toast: (String) -> Unit) {
    val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL, 18f)
        setPadding(ctx.dpi(20f), ctx.dpi(18f), ctx.dpi(20f), ctx.dpi(18f))
        isClickable = true
        visibility = View.GONE
    }
    private val title = ctx.label("Caravan", 17f, Palette.TEXT, true)
    private val tabs = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx)
    private val map = RealmMapView(ctx) { reg -> pickRegion(reg) }
    private var current = -1             // caravan id
    private var lastSig = ""
    private var showMap = false

    init {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(IconButton(ctx, Icon.CART, "", false, 34f))
        head.addView(title.apply { setPadding(ctx.dpi(6f), 0, 0, 0) }, lp(0, WRAP, 1f))
        head.addView(IconButton(ctx, Icon.CLOSE, "", false, 34f).apply { setOnClickListener { onClose() } })
        root.addView(head, lp(MATCH, WRAP))
        root.addView(tabs, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        scroll.addView(body)
        root.addView(scroll, lp(MATCH, (ctx.resources.displayMetrics.heightPixels * 0.52f).toInt()).apply { topMargin = ctx.dpi(6f) })
    }

    /** Open the planner for the cart on [tile], or for the first caravan if there is no tile. */
    fun show(tile: Int = -1) {
        val w = world()
        val c = (if (tile >= 0) Caravans.at(w, tile) else null) ?: Caravans.all(w).firstOrNull { Caravans.isAway(it) } ?: Caravans.all(w).firstOrNull()
        current = c?.id ?: -1
        root.visibility = View.VISIBLE
        showMap = false
        refresh(true)
        c?.let { if (it.cartTile >= 0) onLook(it.cartTile) }
    }

    private fun caravan(): Caravan? = world().caravans?.firstOrNull { it.id == current }

    private fun sig(w: World, c: Caravan?): String {
        if (c == null) return "none"
        return "${c.id}/${c.state}/${c.loaded}/${c.dest}/${c.members.size}/${c.wish.size}/${c.journal.size}/${c.hours / 6}/${w.people.size}/${showMap}"
    }

    fun refresh(force: Boolean) {
        if (root.visibility != View.VISIBLE) return
        val w = world()
        val c = caravan()
        val s = sig(w, c)
        if (!force && s == lastSig) return
        lastSig = s
        val keep = scroll.scrollY
        rebuildTabs(w)
        body.removeAllViews()
        if (c == null) {
            title.text = "Caravan"
            body.addView(ctx.label("No caravan yet. Build a caravan cart from the Build menu (it costs wood). Once it is finished, tap it to plan a trip.", 13f, Palette.TEXT_DIM))
            return
        }
        title.text = c.name + " · " + c.state.label
        when (c.state) {
            CState.PLANNING -> planning(w, c)
            CState.GATHERING -> away(w, c, "The travellers are walking to the cart. It leaves when they are all there.")
            else -> away(w, c, null)
        }
        scroll.post { scroll.scrollTo(0, keep) }
    }

    private fun rebuildTabs(w: World) {
        tabs.removeAllViews()
        val list = Caravans.all(w)
        if (list.size < 2) return
        for (c in list) tabs.addView(ctx.chip(c.name, c.id == current) { current = c.id; showMap = false; refresh(true) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
    }

    private fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
        setPadding(ctx.dpi(12f), ctx.dpi(8f), ctx.dpi(12f), ctx.dpi(8f))
    }

    private fun heading(text: String) = body.addView(ctx.label(text, 14f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(12f) })

    // ----------------------------------------------------------------- planning

    private fun planning(w: World, c: Caravan) {
        // Destination
        heading("Where to")
        val dests = Caravans.destinations(w)
        if (dests.isEmpty()) body.addView(ctx.label("No other settlement can be reached overland.", 13f, Palette.TEXT_DIM))
        for (d in dests) {
            val r = Caravans.route(w, d.region) ?: continue
            val days = Caravans.days(r)
            val row = card().apply {
                if (d.id == c.dest) background = ctx.rounded(0x33FFC857, 12f)
                setOnClickListener { Caravans.setDestination(w, c, d.id); map.selected = d.region; refresh(true) }
            }
            row.addView(ctx.label(d.name + (if (d.id == c.dest) "  ✓" else ""), 14.5f, if (d.id == c.dest) Palette.ACCENT else Palette.TEXT, true))
            val biome = w.realm.region(d.region)?.biome?.label ?: ""
            row.addView(ctx.label("$days days each way · ${Caravans.riskWord(Caravans.routeRisk(w, r))} · $biome · ${d.members.size} people" +
                (if (d.warWith >= 0) " · at war" else ""), 12f, Palette.TEXT_DIM))
            body.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
        }
        body.addView(ctx.chip(if (showMap) "Hide world map" else "Show world map") { showMap = !showMap; refresh(true) }, lp(WRAP, WRAP).apply { topMargin = ctx.dpi(8f) })
        if (showMap) {
            map.realm = w.realm
            if (map.selected < 0) map.selected = w.realm.homeRegion
            (map.parent as? android.view.ViewGroup)?.removeView(map)
            body.addView(map, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
            body.addView(ctx.label("Tap a settlement on the map to choose it.", 11f, Palette.TEXT_DIM))
        }
        val col = w.realm.colony(c.dest)
        if (col != null) {
            val m = Caravans.market(w, col)
            val box = card()
            box.addView(ctx.label("${col.name}: what they trade", 13.5f, Palette.TEXT, true))
            box.addView(ctx.label("Sells cheaply: " + (if (m.sells.isEmpty()) "little" else m.sells.keys.joinToString(", ") { it.label }), 12.5f, Palette.TEXT))
            box.addView(ctx.label("Pays well for: " + (if (m.wants.isEmpty()) "nothing in particular" else m.wants.joinToString(", ") { it.label }), 12.5f, Palette.GOOD))
            if (m.note.isNotEmpty()) box.addView(ctx.label("Right now: ${m.note}.", 12f, Palette.TEXT_DIM))
            body.addView(box, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })

            heading("What to bring back")
            body.addView(ctx.label("Pick up to three things to buy. Leave it empty and the caravan buys what the colony is shortest of.", 11.5f, Palette.TEXT_DIM))
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            val flow = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false }
            for (k in m.sells.keys) {
                val on = k in c.wish
                row.addView(ctx.chip(k.label, on) {
                    if (on) c.wish.remove(k) else if (c.wish.size < 3) c.wish.add(k) else toast("Three at most.")
                    refresh(true)
                }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
            }
            flow.addView(row)
            body.addView(flow, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        }

        // Travellers
        heading("Who goes (${c.members.size})")
        val eligible = w.people.filter { Caravans.canGo(w, it) }
        if (eligible.isEmpty()) body.addView(ctx.label("Nobody is free to travel.", 13f, Palette.TEXT_DIM))
        for (p in eligible) {
            val on = p in c.members
            val row = card().apply {
                if (on) background = ctx.rounded(0x33FFC857, 12f)
                setOnClickListener {
                    if (on) c.members.remove(p) else if (w.people.size - c.members.size > 1) c.members.add(p) else toast("Someone has to stay.")
                    refresh(true)
                }
            }
            row.addView(ctx.label((if (on) "✓ " else "") + p.name, 14f, if (on) Palette.ACCENT else Palette.TEXT, true))
            val hurt = if (p.body.injuries.isNotEmpty()) " · hurt" else ""
            row.addView(ctx.label("Age ${p.age} · Social ${p.skill(Skill.SOCIAL).level} · Athletics ${p.skill(Skill.ATHLETICS).level} · Foraging ${p.skill(Skill.FORAGING).level}$hurt", 11.5f, Palette.TEXT_DIM))
            body.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        }
        body.addView(ctx.label("The best talker sets the prices. Fighters keep bandits off. Foragers find food.", 11f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })

        // Cart
        heading("On the cart  ${c.loaded} / ${Caravans.CAPACITY}")
        val days = if (c.route.isEmpty()) 0 else Caravans.days(c.route)
        val units = Caravans.foodUnits(c)
        val need = c.members.size * days
        body.addView(ctx.label("Food aboard: about ${units.toInt()} person-days." + (if (days > 0 && c.members.isNotEmpty()) " One way needs ${need}; there and back ${need * 2}." else ""),
            12.5f, if (days > 0 && units < need) Palette.BAD else Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(2f) })
        val tools = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        tools.addView(ctx.chip("Pack food for the trip") { packFood(w, c) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
        tools.addView(ctx.chip("Unload all") { for (k in CarryKind.values()) if (c.count(k) > 0) Caravans.unload(w, c, k, c.count(k)); refresh(true) })
        body.addView(tools, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        val kinds = Caravans.tradable.filter { w.total(it) > 0 || c.count(it) > 0 }
        if (kinds.isEmpty()) body.addView(ctx.label("The colony has nothing to load.", 13f, Palette.TEXT_DIM))
        for (k in kinds) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val txt = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            txt.addView(ctx.label(k.label.replaceFirstChar { it.uppercase() }, 13.5f, Palette.TEXT, true))
            txt.addView(ctx.label("store ${w.total(k)} · cart ${c.count(k)}", 11.5f, if (c.count(k) > 0) Palette.ACCENT else Palette.TEXT_DIM))
            row.addView(txt, lp(0, WRAP, 1f))
            for ((label, delta) in listOf("−10" to -10, "−1" to -1, "+1" to 1, "+10" to 10)) {
                row.addView(ctx.chip(label) {
                    if (delta > 0) { if (Caravans.load(w, c, k, delta) == 0) toast(if (c.loaded >= Caravans.CAPACITY) "The cart is full." else "None to load.") }
                    else Caravans.unload(w, c, k, -delta)
                    refresh(true)
                }, lp(WRAP, WRAP).apply { leftMargin = ctx.dpi(4f) })
            }
            body.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        }

        // Go
        val problem = Caravans.problem(w, c)
        if (problem != null) body.addView(ctx.label(problem, 12.5f, Palette.BAD), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(14f) })
        body.addView(ctx.chip("Send the caravan", problem == null) {
            val err = Caravans.depart(w, c)
            if (err != null) toast(err) else { toast("${c.name} is getting ready."); }
            refresh(true)
        }, lp(WRAP, WRAP).apply { topMargin = ctx.dpi(8f) })
        if (c.journal.isNotEmpty()) {
            heading("Last trip")
            for (line in c.journal.takeLast(8).asReversed()) body.addView(ctx.label(line, 12f, Palette.TEXT), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(2f) })
        }
    }

    private fun packFood(w: World, c: Caravan) {
        val days = if (c.route.isEmpty()) 4 else Caravans.days(c.route)
        var want = (maxOf(1, c.members.size) * days * 2 * 1.1f) - Caravans.foodUnits(c)
        for ((k, v) in listOf(CarryKind.MEAL to 1.5f, CarryKind.MEAT to 0.9f, CarryKind.FOOD to 0.6f, CarryKind.GRAIN to 0.5f)) {
            if (want <= 0f) break
            val n = minOf(Math.ceil((want / v).toDouble()).toInt(), w.total(k))
            if (n > 0) { val got = Caravans.load(w, c, k, n); want -= got * v }
        }
        if (want > 0f) toast("The colony does not have enough food for a round trip.")
        refresh(true)
    }

    private fun pickRegion(reg: Int) {
        val w = world(); val c = caravan() ?: return
        if (c.state != CState.PLANNING) return
        val col = w.realm.colony(w.realm.region(reg)?.colony ?: -1)
        if (col != null && col.alive && !col.player && Caravans.route(w, col.region) != null) { Caravans.setDestination(w, c, col.id); refresh(true) }
        else toast("No settlement there that the caravan can reach on foot.")
    }

    // ----------------------------------------------------------------- on the road

    private fun away(w: World, c: Caravan, extra: String?) {
        val col = w.realm.colony(c.dest)
        if (extra != null) body.addView(ctx.label(extra, 13f, Palette.TEXT_DIM))
        val days = if (c.route.isEmpty()) 0 else Caravans.days(c.route)
        val done = if (c.state == CState.OUT || c.state == CState.BACK) (c.hours / 24) else 0
        val where = when (c.state) {
            CState.OUT -> "On the road to ${col?.name ?: "a far place"}: day ${done + 1} of about ${c.legHours / 24}."
            CState.TRADING -> "Trading in ${col?.name ?: "a far place"}."
            CState.BACK -> "Coming home from ${col?.name ?: "a far place"}: day ${done + 1} of about ${c.legHours / 24}."
            else -> "Getting ready for ${col?.name ?: "a far place"} (${c.ready.size} of ${c.members.size} at the cart)."
        }
        body.addView(ctx.label(where, 14f, Palette.TEXT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        heading("Travellers")
        for (p in c.members) {
            val row = card()
            row.addView(ctx.label(p.name + (if (p.body.dead) " (dead)" else ""), 14f, Palette.TEXT, true))
            val hungry = (c.starved[p.id] ?: 0) > 0
            val hurt = if (p.body.injuries.isNotEmpty()) "hurt" else "well"
            row.addView(ctx.label("$hurt${if (hungry) " · hungry" else ""} · blood ${(p.body.blood * 100).toInt()}%", 11.5f, if (p.body.injuries.isNotEmpty() || hungry) Palette.BAD else Palette.TEXT_DIM))
            body.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        }
        heading("On the cart  ${c.loaded}")
        val goods = CarryKind.values().filter { c.count(it) > 0 }
        body.addView(ctx.label(if (goods.isEmpty()) "Empty." else goods.joinToString(" · ") { "${c.count(it)} ${it.label}" }, 12.5f, Palette.TEXT_DIM))
        body.addView(ctx.label("Food aboard: about ${Caravans.foodUnits(c).toInt()} person-days.", 12f, Palette.TEXT_DIM))
        heading("Journal")
        for (line in c.journal.takeLast(14).asReversed()) body.addView(ctx.label(line, 12f, Palette.TEXT), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(2f) })
    }
}
