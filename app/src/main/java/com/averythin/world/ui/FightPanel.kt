package com.averythin.world.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.averythin.world.sim.Care
import com.averythin.world.sim.Combat
import com.averythin.world.sim.Fight
import com.averythin.world.sim.Gear
import com.averythin.world.sim.Person
import com.averythin.world.sim.Slot
import com.averythin.world.sim.World

/**
 * A window onto one fight: both fighters, what they carry and wear, their wounds so far, and a blow-by-blow log
 * written by the simulation as it happens. Works for a fight still going and for one that has ended.
 */
class FightPanel(private val ctx: Context, private val world: () -> World, private val onClose: () -> Unit,
                 private val onGo: (Int) -> Unit) {
    val root = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        background = ctx.rounded(Palette.PANEL, 18f)
        setPadding(ctx.dpi(20f), ctx.dpi(18f), ctx.dpi(20f), ctx.dpi(18f))
        isClickable = true
        visibility = View.GONE
    }
    private val title = ctx.label("Fight", 17f, Palette.TEXT, true)
    private val body = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(ctx)
    private var fightId = -1
    private var sig = ""
    private var stick = true

    init {
        val head = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(title, lp(0, WRAP, 1f))
        head.addView(ctx.chip("Go there", true) { find()?.let { f -> locate(f)?.let { onGo(it) } } }, lp(WRAP, WRAP).apply { rightMargin = ctx.dpi(8f) })
        head.addView(IconButton(ctx, Icon.CLOSE, "", false, 34f).apply { setOnClickListener { hide(); onClose() } })
        root.addView(head, lp(MATCH, WRAP))
        scroll.addView(body)
        root.addView(scroll, lp(MATCH, (ctx.resources.displayMetrics.heightPixels * 0.55f).toInt()).apply { topMargin = ctx.dpi(6f) })
    }

    fun show(id: Int) { fightId = id; sig = ""; stick = true; root.visibility = View.VISIBLE; refresh() }
    fun hide() { root.visibility = View.GONE; fightId = -1 }
    val open: Boolean get() = root.visibility == View.VISIBLE

    private fun find(): Fight? {
        val w = world()
        return w.fights.firstOrNull { it.id == fightId } ?: w.pastFights?.lastOrNull { it.id == fightId }
    }

    private fun live(f: Fight) = world().fights.any { it === f }

    private fun who(w: World, id: Int): Person? = Care.anyPerson(w, id)

    private fun locate(f: Fight): Int? {
        val w = world()
        val p = who(w, f.a) ?: who(w, f.b) ?: return null
        return p.tile
    }

    fun refresh() {
        if (!open) return
        val w = world()
        val f = find()
        if (f == null) { hide(); onClose(); return }
        val a = who(w, f.a); val b = who(w, f.b)
        val s = "${f.lines.size}|${f.round}|${f.verdict}|${a?.body?.blood}|${b?.body?.blood}|${a?.body?.injuries?.size}|${b?.body?.injuries?.size}"
        if (s == sig) return
        sig = s
        stick = scroll.scrollY + scroll.height >= body.height - ctx.dpi(30f)
        title.text = (if (live(f)) "Fight: " else "Ended: ") + "${f.nameA} and ${f.nameB}"
        body.removeAllViews()
        val cols = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        cols.addView(fighter(w, f, a, f.nameA, f.droppedA), lp(0, WRAP, 1f).apply { rightMargin = ctx.dpi(6f) })
        cols.addView(fighter(w, f, b, f.nameB, f.droppedB), lp(0, WRAP, 1f).apply { leftMargin = ctx.dpi(6f) })
        body.addView(cols, lp(MATCH, WRAP))
        val state = if (live(f)) "Round ${f.round}${if (f.engaged) " · both are skilled: a long fight" else ""}" else f.verdict.ifEmpty { "It is over." }
        body.addView(ctx.label(state, 12.5f, if (live(f)) Palette.OK else Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
        if (f.wounds.isNotEmpty()) {
            body.addView(ctx.label("WORST WOUNDS", 11.5f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
            for (x in f.wounds.takeLast(8)) body.addView(ctx.label("• $x", 12f, Palette.BAD), lp(MATCH, WRAP))
        }
        body.addView(ctx.label("BLOW BY BLOW", 11.5f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(8f) })
        for (l in f.lines.takeLast(40)) {
            val col = when {
                l.contains("killed") || l.contains("falls and does not") || l.contains("decapitat") || l.contains("clean off") -> Palette.BAD
                l.contains("(deep)") || l.contains("breaks!") || l.contains("is lost") || l.contains("sliced") || l.contains("takes") -> Palette.BAD
                l.contains("Miss") || l.contains("blocks") || l.contains("parries") -> Palette.TEXT_DIM
                else -> Palette.TEXT
            }
            body.addView(ctx.label(l, 12.5f, col), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(3f) })
        }
        if (f.lines.isEmpty()) body.addView(ctx.label("Nothing has happened yet.", 12f, Palette.TEXT_DIM), lp(MATCH, WRAP))
        if (stick) scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun fighter(w: World, f: Fight, p: Person?, name: String, dropped: Boolean): LinearLayout {
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; background = ctx.rounded(0x14FFFFFF, 12f); setPadding(ctx.dpi(8f), ctx.dpi(8f), ctx.dpi(8f), ctx.dpi(8f)) }
        col.addView(ctx.label(name, 14.5f, Palette.TEXT, true), lp(MATCH, WRAP))
        if (p == null) { col.addView(ctx.label("Gone.", 12f, Palette.TEXT_DIM), lp(MATCH, WRAP)); return col }
        val b = p.body
        col.addView(ctx.label(when { b.dead -> "Dead"; b.downed -> "Down"; else -> "Fighting skill ${Combat.skill(p)}" }, 12f, if (b.dead || b.downed) Palette.BAD else Palette.TEXT_DIM), lp(MATCH, WRAP))
        fun bar(n: String, v: Float, c: Int) {
            col.addView(ctx.label("$n ${(v.coerceIn(0f, 1f) * 100).toInt()}%", 11.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(4f) })
            col.addView(BarView(ctx, v.coerceIn(0f, 1f), c), lp(MATCH, WRAP))
        }
        bar("Awake", b.consciousness, Palette.level(b.consciousness))
        bar("Blood ${"%.1f".format(b.litres)} L", b.blood, Palette.level(b.blood))
        bar("Pain", 1f - b.pain.coerceIn(0f, 1f), Palette.level(1f - b.pain))
        val wep = Combat.wielded(w, f, p)
        col.addView(ctx.label(when {
            wep != null -> "Wields: ${wep.kind.label} (${((1f - wep.wear) * 100).toInt()}% sound)"
            dropped -> "Weapon knocked away"
            else -> "Bare hands"
        }, 12f, if (wep == null && dropped) Palette.BAD else Palette.TEXT), lp(MATCH, WRAP).apply { topMargin = ctx.dpi(5f) })
        val worn = listOf(Slot.HELM to "Helm", Slot.ARMOUR to "Armour").mapNotNull { (s, n) -> Gear.worn(w, p, s)?.let { "$n ${((1f - it.wear) * 100).toInt()}%" } }
        col.addView(ctx.label(if (worn.isEmpty()) "No armour" else worn.joinToString(" · "), 12f, Palette.TEXT_DIM), lp(MATCH, WRAP))
        val hurt = b.injuries.sortedByDescending { it.severity }.take(6)
        for (i in hurt) col.addView(ctx.label("• ${i.describe()}", 11.5f, if (i.bleedsNow) Palette.BAD else Palette.TEXT_DIM), lp(MATCH, WRAP))
        if (b.missing.isNotEmpty()) col.addView(ctx.label("Lost: " + b.missing.joinToString { it.label }, 11.5f, Palette.BAD), lp(MATCH, WRAP))
        return col
    }
}
