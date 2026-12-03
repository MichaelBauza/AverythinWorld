package com.averythin.world.ui

import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.averythin.world.sim.Bonds
import com.averythin.world.sim.Government
import com.averythin.world.sim.Person
import com.averythin.world.sim.Role
import com.averythin.world.sim.Roles
import com.averythin.world.sim.TICKS_PER_DAY
import com.averythin.world.sim.TICKS_PER_HOUR
import com.averythin.world.sim.World

/** The colony's government, its posts, what the organizer says is in stock, friend circles and the law. */
class ColonyPanel(private val ctx: Context, private val world: () -> World, private val onClose: () -> Unit,
                  private val onPerson: (Person) -> Unit) {
    enum class Page(val label: String) { ROLES("Roles"), STOCK("Stock"), PEOPLE("Circles & law") }

    val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL, 18f)
        setPadding(ctx.dpi(14f), ctx.dpi(12f), ctx.dpi(14f), ctx.dpi(12f))
        isClickable = true
        visibility = View.GONE
    }
    private var page = Page.ROLES
    private val pageRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx)
    private var lastSig = ""

    init {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(ctx.label("Colony", 17f, Palette.TEXT, true), lp(0, WRAP, 1f))
        head.addView(IconButton(ctx, Icon.CLOSE, "", false, 34f).apply { setOnClickListener { onClose() } })
        root.addView(head, lp(MATCH, WRAP))
        root.addView(pageRow, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        scroll.addView(body)
        root.addView(scroll, lp(MATCH, (ctx.resources.displayMetrics.heightPixels * 0.5f).toInt()).apply { topMargin = ctx.dpi(6f) })
        rebuildPages()
    }

    fun show() { page = Page.ROLES; rebuildPages(); root.visibility = View.VISIBLE; lastSig = ""; refresh(true) }

    private fun tab(text: String, active: Boolean, onClick: () -> Unit): TextView = ctx.label(text, 13.5f, if (active) Palette.ACCENT else Palette.TEXT_DIM, active).apply {
        setPadding(ctx.dpi(10f), ctx.dpi(6f), ctx.dpi(10f), ctx.dpi(6f))
        background = if (active) ctx.rounded(0x26FFC857, 14f) else null
        setOnClickListener { onClick() }
    }

    private fun rebuildPages() {
        pageRow.removeAllViews()
        for (p in Page.values()) pageRow.addView(tab(p.label, p == page) { page = p; lastSig = ""; rebuildPages(); refresh(true) })
    }

    private fun small(text: String, color: Int = Palette.TEXT_DIM, size: Float = 12f) = ctx.label(text, size, color)
    private fun btn(text: String, active: Boolean = false, onClick: () -> Unit): TextView =
        ctx.chip(text, active) { onClick(); lastSig = ""; refresh(true) }.apply { textSize = 12f }

    private fun card(): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL_LIGHT, 12f)
        setPadding(ctx.dpi(12f), ctx.dpi(8f), ctx.dpi(12f), ctx.dpi(8f))
    }

    private fun ago(w: World, tick: Long): String {
        if (tick < 0) return "not yet"
        val h = (w.tick - tick) / TICKS_PER_HOUR
        return when {
            h < 1 -> "just now"
            h < 24 -> "$h h ago"
            else -> "${h / 24} d ago"
        }
    }

    private fun stars(r: Float): String = when {
        r >= 1.3f -> "masterful"
        r >= 1.0f -> "skilled"
        r >= 0.7f -> "capable"
        r >= 0.5f -> "learning"
        else -> "green"
    }

    fun refresh(force: Boolean) {
        if (root.visibility != View.VISIBLE) return
        val w = world()
        val b = Roles.board(w)
        val sig = when (page) {
            Page.ROLES -> "r/${b.gov}${b.autoAppoint}${b.autoHire}${b.organizerManages}" + b.holder.joinToString(",") + b.staff.values.joinToString("|") { it.joinToString(",") } + w.tick / 1200
            Page.STOCK -> "s/${b.snapTick}${b.plan}${b.snapUsed}"
            Page.PEOPLE -> "p/${w.bondState?.circles?.size}${b.cases.size}${b.cases.count { it.state == 0 }}" + w.tick / 600
        }
        if (!force && sig == lastSig) return
        lastSig = sig
        body.removeAllViews()
        when (page) {
            Page.ROLES -> roles(w)
            Page.STOCK -> stock(w)
            Page.PEOPLE -> circlesAndLaw(w)
        }
    }

    // ------------------------------------------------------------------ roles

    private fun roles(w: World) {
        val b = Roles.board(w)
        body.addView(small("How the colony is governed. The leader names the other posts; with no government, you do."))
        val govRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        val govScroll = android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(govRow) }
        for (g in Government.values()) govRow.addView(btn(g.label, b.gov == g) { Roles.setGovernment(w, g) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
        body.addView(govScroll, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        body.addView(small(b.gov.blurb, Palette.TEXT_DIM, 11.5f), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        if (b.gov == Government.DEMOCRACY && b.lastVotes.isNotEmpty()) body.addView(small("Last vote: ${b.lastVotes}", Palette.TEXT_DIM, 11.5f))
        val opts = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        opts.addView(btn(if (b.autoAppoint) "Leader appoints: on" else "Leader appoints: off", b.autoAppoint) { b.autoAppoint = !b.autoAppoint }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
        opts.addView(btn(if (b.autoHire) "Heads hire: on" else "Heads hire: off", b.autoHire) { b.autoHire = !b.autoHire })
        body.addView(opts, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        body.addView(btn(if (b.organizerManages) "Organizer plans the stores: on" else "Organizer plans the stores: off", b.organizerManages) { b.organizerManages = !b.organizerManages },
            lp(WRAP, WRAP).apply { topMargin = ctx.dpi(6f) })

        for (r in Role.values()) {
            val holder = Roles.holder(w, r)
            val c = card()
            val title = if (r == Role.LEADER) b.gov.title(holder) else r.label
            val top = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            top.addView(ctx.label(title, 14.5f, Palette.ACCENT, true), lp(0, WRAP, 1f))
            if (holder != null) top.addView(small("${stars(Roles.rating(w, holder, r))}", Palette.TEXT_DIM, 11.5f))
            c.addView(top, lp(MATCH, WRAP))
            c.addView(small(r.blurb, Palette.TEXT_DIM, 11.5f))
            val who = ctx.label(holder?.name ?: "Vacant", 14f, if (holder == null) Palette.TEXT_DIM else Palette.TEXT, true).apply {
                if (holder != null) setOnClickListener { onPerson(holder) }
            }
            c.addView(who, lp(WRAP, WRAP).apply { topMargin = ctx.dpi(4f) })
            if (holder != null) {
                val sk = r.skills.joinToString(", ") { "${it.label.lowercase()} ${holder.skill(it).level}" }
                c.addView(small("$sk · mood ${holder.mood.toInt()}", Palette.TEXT_DIM, 11.5f))
            }
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(btn(if (holder == null) "Choose" else "Change") { pick(w, r, false) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
            if (holder != null) row.addView(btn("Remove") { Roles.release(w, holder) })
            c.addView(row, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
            if (r.hires && holder != null) {
                val staff = Roles.staff(w, r)
                c.addView(small("${r.helper}s: ${if (staff.isEmpty()) "none" else staff.joinToString(", ") { it.name }}", Palette.TEXT, 12f), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
                val hrow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                hrow.addView(btn("Hire ${r.helper.lowercase()}") { pick(w, r, true) }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(6f) })
                if (staff.isNotEmpty()) hrow.addView(btn("Let one go") { dismissPick(w, r) })
                c.addView(hrow, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
            }
            body.addView(c, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        }
    }

    private fun pick(w: World, r: Role, helper: Boolean) {
        val list = Roles.candidates(w, r, helper).take(14)
        if (list.isEmpty()) { AlertDialog.Builder(ctx).setMessage("Nobody free to ask.").setPositiveButton("OK", null).show(); return }
        val items = list.map { p -> "${p.name} · age ${p.age} · ${stars(Roles.rating(w, p, r))}" }.toTypedArray()
        AlertDialog.Builder(ctx).setTitle(if (helper) "Hire a ${r.helper.lowercase()}" else "Who should be ${r.label.lowercase()}?")
            .setItems(items) { _, which ->
                val p = list[which]
                if (helper) Roles.hire(w, r, p) else Roles.assign(w, r, p, "chosen by you")
                lastSig = ""; refresh(true)
            }.setNegativeButton("Cancel", null).show()
    }

    private fun dismissPick(w: World, r: Role) {
        val list = Roles.staff(w, r)
        if (list.isEmpty()) return
        AlertDialog.Builder(ctx).setTitle("Let go of whom?")
            .setItems(list.map { it.name }.toTypedArray()) { _, which -> Roles.dismiss(w, list[which]); lastSig = ""; refresh(true) }
            .setNegativeButton("Cancel", null).show()
    }

    // ------------------------------------------------------------------ stock

    private fun stock(w: World) {
        val b = Roles.board(w)
        val org = Roles.holder(w, Role.ORGANIZER)
        if (org == null) {
            body.addView(small("No organizer. Name one under Roles and they will walk the stores, count what is there, and keep this list up to date. Until then nobody is keeping count."))
            if (b.snapTick < 0) return
            body.addView(small("Last count ${ago(w, b.snapTick)}.", Palette.TEXT_DIM, 11.5f), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
        } else {
            body.addView(small("Counted by ${org.name} · ${if (b.snapTick < 0) "not yet" else ago(w, b.snapTick)}"))
            val staff = Roles.staff(w, Role.ORGANIZER)
            if (staff.isNotEmpty()) body.addView(small("Helping: " + staff.joinToString(", ") { it.name }, Palette.TEXT_DIM, 11.5f))
        }
        if (b.locked.isNotEmpty()) {
            body.addView(small("${b.locked.size} storage plot${if (b.locked.size == 1) "" else "s"} set by you; the organizer leaves ${if (b.locked.size == 1) "it" else "them"} alone.", Palette.TEXT_DIM, 11.5f), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
            body.addView(btn("Let the organizer decide") { Roles.unlockAll(w) }, lp(WRAP, WRAP).apply { topMargin = ctx.dpi(4f) })
        }
        if (b.snapTick < 0) { body.addView(small("Nothing counted yet.", Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) }); return }
        val fill = if (b.snapCap > 0) "${b.snapUsed} of ${b.snapCap} spaces used" else ""
        if (fill.isNotEmpty()) body.addView(small(fill, Palette.TEXT_DIM, 11.5f))
        if (b.snapStep > 1) body.addView(small("Counts are rounded to the nearest ${b.snapStep}: the organizer is not very careful.", Palette.OK, 11.5f))
        if (b.plan.isNotEmpty()) {
            val c = card()
            c.addView(ctx.label("Where things are kept", 13.5f, Palette.ACCENT, true))
            c.addView(small(b.plan, Palette.TEXT_DIM, 11.5f))
            body.addView(c, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        }
        val groups = Roles.stockGroups(w)
        if (groups.isEmpty()) body.addView(small("The stores are empty.", Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        for ((g, items) in groups) {
            val c = card()
            c.addView(ctx.label(g.label, 13.5f, Palette.ACCENT, true))
            for ((name, n) in items) {
                val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
                row.addView(small(name, Palette.TEXT, 12.5f), lp(0, WRAP, 1f))
                row.addView(small((if (b.snapStep > 1) "~" else "") + n, Palette.TEXT, 12.5f))
                c.addView(row, lp(MATCH, WRAP))
            }
            body.addView(c, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
        }
    }

    // ------------------------------------------------------------------ circles and law

    private fun circlesAndLaw(w: World) {
        val bs = w.bondState
        val b = Roles.board(w)
        body.addView(ctx.label("Circles of friends", 14f, Palette.ACCENT, true))
        val circles = bs?.circles.orEmpty()
        if (circles.isEmpty()) body.addView(small("No circles yet. Three people who are all friends with each other become one.", Palette.TEXT_DIM))
        for (cr in circles) {
            val ms = cr.members.mapNotNull { w.person(it) }
            val c = card()
            c.addView(ctx.label(cr.name, 14f, Palette.TEXT, true))
            c.addView(small(ms.joinToString(", ") { it.name }, Palette.TEXT_DIM, 12f))
            val avg = if (ms.isEmpty()) 0f else ms.map { it.mood }.average().toFloat()
            c.addView(small("Together since day ${cr.formed / TICKS_PER_DAY + 1} · average mood ${avg.toInt()}", Palette.TEXT_DIM, 11.5f))
            body.addView(c, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
        }
        if ((bs?.betrayals ?: 0) > 0) body.addView(small("${bs!!.betrayals} betrayal${if (bs.betrayals == 1) "" else "s"} so far.", Palette.OK, 11.5f), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })

        val hostile = w.people.filter { !it.body.dead && Bonds.hostile(w, it) }
        val hyst = w.people.filter { !it.body.dead && Bonds.hysteric(w, it) }
        if (hostile.isNotEmpty() || hyst.isNotEmpty()) {
            body.addView(ctx.label("Troubled right now", 14f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(12f) })
            for (p in hostile) body.addView(small("${p.name}: hostile", Palette.BAD, 12.5f))
            for (p in hyst) body.addView(small("${p.name}: hysterical", Palette.BAD, 12.5f))
        }

        body.addView(ctx.label("The law", 14f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(12f) })
        val sheriff = Roles.holder(w, Role.SHERIFF)
        if (sheriff == null) body.addView(small("No sheriff. Fights and theft go unanswered.", Palette.TEXT_DIM))
        else {
            val deps = Roles.staff(w, Role.SHERIFF)
            body.addView(small("Sheriff ${sheriff.name}" + if (deps.isEmpty()) "" else ", deputies ${deps.joinToString(", ") { it.name }}", Palette.TEXT, 12.5f))
            body.addView(small("Law is felt at ${(Roles.lawLevel(w) * 100).toInt()}%: the higher it is, the more thieves and brawlers think twice.", Palette.TEXT_DIM, 11.5f))
        }
        val open = b.cases.filter { it.state == 0 && it.noticed }
        val recent = b.cases.filter { it.state != 0 || !it.noticed }.takeLast(6).reversed()
        if (open.isNotEmpty()) {
            body.addView(small("Open cases", Palette.TEXT, 12.5f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
            for (c in open) body.addView(small(caseLine(w, c), Palette.OK, 12f))
        }
        if (recent.isNotEmpty()) {
            body.addView(small("Recent", Palette.TEXT, 12.5f).apply { setTypeface(typeface, android.graphics.Typeface.BOLD) }, lp(MATCH, WRAP).apply { topMargin = ctx.dpi(6f) })
            for (c in recent) body.addView(small(caseLine(w, c), Palette.TEXT_DIM, 12f))
        }
        if (open.isEmpty() && recent.isEmpty()) body.addView(small("No trouble to report.", Palette.TEXT_DIM))
    }

    private fun caseLine(w: World, c: com.averythin.world.sim.Case): String {
        val cul = w.person(c.culprit)?.name ?: "someone"
        val vic = w.person(c.victim)?.name ?: "someone"
        val what = when (c.kind) { 1 -> "$cul took ${vic}'s ${c.what}"; 2 -> "$cul killed $vic"; else -> "$cul fought $vic" }
        val st = when (c.state) { 0 -> if (c.kind == 1 && !c.known) "unsolved so far" else "open"; 1 -> "dealt with" else -> "went cold" }
        return "$what · $st"
    }
}
