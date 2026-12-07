package com.averythin.world.ui

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView
import com.averythin.world.sim.Bonds
import com.averythin.world.sim.Body
import com.averythin.world.sim.Care
import com.averythin.world.sim.Zones
import com.averythin.world.sim.Composure
import com.averythin.world.sim.Substances
import com.averythin.world.sim.Roles
import com.averythin.world.sim.Emotion
import com.averythin.world.sim.BodyPart
import com.averythin.world.sim.Gear
import com.averythin.world.sim.Inventory
import com.averythin.world.sim.Life
import com.averythin.world.sim.Slot
import com.averythin.world.sim.Duty
import com.averythin.world.sim.Physique
import com.averythin.world.sim.Routines
import com.averythin.world.sim.WorkType
import com.averythin.world.sim.ThingCat
import com.averythin.world.sim.InjuryType
import com.averythin.world.sim.Medicine
import com.averythin.world.sim.Need
import com.averythin.world.sim.Passion
import com.averythin.world.sim.Person
import com.averythin.world.sim.Procedure
import com.averythin.world.sim.Skill
import com.averythin.world.sim.World
import com.averythin.world.sim.bedOf
import com.averythin.world.sim.dropNear
import com.averythin.world.sim.dropThingNear
import com.averythin.world.sim.roomAt
import com.averythin.world.sim.describeTrait
import com.averythin.world.sim.signed
import kotlin.math.abs

enum class Tab(val label: String) {
    OVERVIEW("Overview"), WORK("Work"), HEALTH("Health"), MIND("Mind"), SKILLS("Skills"), ITEMS("Items"),
    PEOPLE("People"), PAST("Past"), MEMORIES("Memories"), DESIRES("Desires")
}

/** Fills [into] with the content of one inspector tab. */
class Inspector(
    private val ctx: Context,
    private val onRefresh: () -> Unit = {},
    private val onExile: (Person) -> Unit = {},
    private val onPlan: (Person, Procedure, com.averythin.world.sim.BodyPart?) -> Unit
) {
    private var brush = Duty.WORK


    private fun LinearLayout.add(v: android.view.View, top: Float = 0f) {
        val p = lp(MATCH, WRAP)
        p.topMargin = ctx.dpi(top)
        addView(v, p)
    }

    private fun header(into: LinearLayout, t: String) = into.add(ctx.caps(t, 11f), 14f)

    private fun barRow(into: LinearLayout, name: String, value: Float, color: Int, right: String = "", centered: Boolean = false) {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(ctx.label(name, 13f), lp(ctx.dpi(if (Platform.desktop) 112f else 92f), WRAP))
        row.addView(BarView(ctx, value, color, centered), lp(0, WRAP, 1f))
        row.addView(ctx.label(right, 12f, Palette.TEXT_DIM).apply { gravity = Gravity.END }, lp(ctx.dpi(if (Platform.desktop) 84f else 48f), WRAP))
        into.add(row, 5f)
    }

    private fun line(into: LinearLayout, t: String, color: Int = Palette.TEXT, size: Float = 13f, top: Float = 3f): TextView {
        val v = ctx.label(t, size, color)
        into.add(v, top)
        return v
    }

    fun build(into: LinearLayout, world: World, p: Person, tab: Tab) {
        into.removeAllViews()
        when (tab) {
            Tab.OVERVIEW -> overview(into, world, p)
            Tab.WORK -> work(into, world, p)
            Tab.HEALTH -> health(into, world, p)
            Tab.MIND -> mind(into, p)
            Tab.SKILLS -> skills(into, p)
            Tab.ITEMS -> items(into, world, p)
            Tab.PEOPLE -> people(into, world, p)
            Tab.PAST -> past(into, world, p)
            Tab.MEMORIES -> memories(into, world, p)
            Tab.DESIRES -> desires(into, world, p)
        }
    }

    private fun overview(into: LinearLayout, world: World, p: Person) {
        line(into, "“${p.thought}”", Palette.TEXT, 14f)
        val doing = p.action?.type?.label ?: if (p.asleep) "Sleeping" else "Thinking"
        val carry = if (p.carryAmount > 0) " · carrying ${p.carryAmount} ${p.carry.label}" else ""
        line(into, "$doing$carry", Palette.TEXT_DIM, 12f)
        world.realm.fig(p.figureId)?.let { f ->
            line(into, "${f.name} · once a ${f.occupation.label} of ${world.realm.colonyName(world.realm.events.firstOrNull { it.type == com.averythin.world.sim.HType.FOUNDED && it.colony == world.realm.playerColony }?.colony2 ?: -1)}", Palette.TEXT_DIM, 12f, 1f)
        }
        Roles.titleOf(world, p)?.let { t ->
            val (r, helper) = Roles.roleOf(world, p)!!
            line(into, "Post: $t" + if (helper) " under the ${r.label.lowercase()}" else "", Palette.ACCENT, 12.5f, 1f)
        }
        Bonds.circleOf(world, p)?.let { cr -> line(into, "Circle: ${cr.name} (${cr.members.size})", Palette.TEXT_DIM, 12f, 1f) }
        if (Bonds.hostile(world, p)) line(into, "Hostile: ready to lash out", Palette.BAD, 12f, 1f)
        if (Bonds.hysteric(world, p)) line(into, "Hysterical: has lost control", Palette.BAD, 12f, 1f)
        if (Roles.isDetained(world, p)) line(into, "Being held by the law", Palette.OK, 12f, 1f)
        val bed = world.bedOf(p)
        val room = if (bed >= 0) world.roomAt(bed) else null
        line(into, when {
            room != null -> "Sleeps in: ${room.role.lowercase()} (${room.quality.lowercase()})"
            bed >= 0 -> "Sleeps in: a bed under the open sky"
            else -> "Sleeps in: no bed yet"
        }, Palette.TEXT_DIM, 12f, 1f)
        barRow(into, "Mood", p.mood / 100f, Palette.mood(p.mood), signed(p.mood), centered = true)
        Composure.init(p)
        barRow(into, "State of mind", p.composure / 100f, when { p.composure < 15f -> Palette.BAD; p.composure < 40f -> Palette.OK; else -> Palette.GOOD }, Composure.label(p))
        substanceLines(into, world, p)
        header(into, "NEEDS")
        for (n in Need.values()) barRow(into, n.label, p.need(n), Palette.level(p.need(n)), "${(p.need(n) * 100).toInt()}%")
        if (p.age >= 3) barRow(into, "Water", p.hydration, Palette.level(p.hydration), "${(p.hydration * 100).toInt()}%")
        lifeLines(into, world, p)
        header(into, "FEELINGS")
        for (e in Emotion.values()) {
            val v = p.emotions[e.ordinal]
            val c = when (e) { Emotion.JOY -> Palette.GOOD; Emotion.SADNESS -> 0xFF6FA8DC.toInt(); Emotion.ANGER -> Palette.BAD; Emotion.FEAR -> 0xFFB48EDB.toInt(); Emotion.STRESS -> Palette.OK }
            barRow(into, e.label, v / 40f, c, v.toInt().toString())
        }
        val b = p.body
        if (b.injuries.isNotEmpty() || b.missing.isNotEmpty()) {
            header(into, "BODY")
            line(into, "Pain ${(b.pain * 100).toInt()}% · Blood ${(b.blood * 100).toInt()}% · see Health tab", if (b.pain > 0.3f || b.blood < 0.7f) Palette.BAD else Palette.TEXT_DIM, 12f)
        }
        if (p.age < 13) into.add(ctx.chip("Choose a godparent", false) { askGodparent(world, p) }, 18f)
        into.add(ctx.chip("Exile from the colony", false) { onExile(p) }.apply { background = ctx.pixelButton(true, Palette.BAD) }, 18f)
    }

    private fun substanceLines(into: LinearLayout, world: World, p: Person) {
        Substances.state(p)?.let { line(into, it, Palette.OK, 12.5f, 2f) }
        val bits = ArrayList<String>()
        if (p.alcoholHabit >= 0.55f) bits.add("dependent on drink") else if (p.alcoholHabit >= 0.25f) bits.add("drinks regularly")
        if (p.opioidHabit >= 0.3f) bits.add("addicted to laudanum") else if (p.opioidHabit >= 0.08f) bits.add("has taken to laudanum")
        if (p.stimHabit >= 0.3f) bits.add("addicted to cocaine") else if (p.stimHabit >= 0.08f) bits.add("has taken to coca")
        if (p.calmHabit >= 0.5f) bits.add("smokes hemp daily") else if (p.calmHabit >= 0.15f) bits.add("smokes hemp")
        if (p.tobaccoHabit >= 0.5f) bits.add("a heavy smoker") else if (p.tobaccoHabit >= 0.2f) bits.add("smokes")
        if (bits.isNotEmpty()) line(into, bits.joinToString(" · ").replaceFirstChar { it.uppercase() }, Palette.TEXT_DIM, 12f, 1f)
        if (p.hystMode == 2 && Bonds.hysteric(world, p)) line(into, "In a murderous rage", Palette.BAD, 12f, 1f)
        else if (p.hystMode == 1 && Bonds.hysteric(world, p)) line(into, "On a binge", Palette.BAD, 12f, 1f)
        val liver = p.body.damageOn(BodyPart.LIVER)
        val lungs = p.body.damageOn(BodyPart.LEFT_LUNG) + p.body.damageOn(BodyPart.RIGHT_LUNG)
        if (liver > 1f) line(into, if (liver > 8f) "Liver failing from drink" else if (liver > 3f) "Liver badly damaged by drink" else "Liver strained by drink", Palette.OK, 12f, 1f)
        if (lungs > 1f) line(into, if (lungs > 10f) "Lungs badly scarred by smoke" else "Smoker's cough", Palette.OK, 12f, 1f)
        if (p.cancerKnown) line(into, "Has lung cancer", Palette.BAD, 12f, 1f)
        if (p.stim > 0.5f) line(into, if (p.stim > 4f) "Wired and shaking, heart racing" else "Buzzing with energy", Palette.OK, 12f, 1f)
        if (p.calm > 0.5f) line(into, "Calm and easy", Palette.TEXT_DIM, 12f, 1f)
        if (p.body.damageOn(BodyPart.HEART) > 1f) line(into, "Heart weakened by drugs", Palette.OK, 12f, 1f)
    }

    private fun chipRows(into: LinearLayout, chips: List<android.view.View>, perRow: Int) {
        var row: LinearLayout? = null
        for ((i, c) in chips.withIndex()) {
            if (i % perRow == 0) { row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }; into.add(row!!, 6f) }
            row!!.addView(c, lp(0, WRAP, 1f).apply { rightMargin = ctx.dpi(6f) })
        }
    }

    private fun work(into: LinearLayout, world: World, p: Person) {
        if (p.age < 13) {
            line(into, "${p.name} is too young to be given work.", Palette.TEXT_DIM, 13f)
            return
        }
        val r = p.routine
        val now = r.forcedType
        header(into, "DO NOW")
        if (now != null) {
            line(into, "Ordered to do ${now.label.lowercase()} — nothing else until released (unless starving or collapsing).", Palette.OK, 12f)
            into.add(ctx.chip("Release ${p.name}") { Routines.force(world, p, null); onRefresh() }, 6f)
        } else {
            line(into, "Tap a job to force ${p.name} onto it, whatever the schedule or priorities say.", Palette.TEXT_DIM, 12f)
        }
        chipRows(into, WorkType.values().map { w ->
            ctx.chip(w.label, now == w) { Routines.force(world, p, w); onRefresh() }.apply { textSize = 11.5f; setPadding(ctx.dpi(4f), ctx.dpi(7f), ctx.dpi(4f), ctx.dpi(7f)) }
        }, 3)

        header(into, "PRIORITY  (1 first … 4 last, – never)")
        for (w in WorkType.values()) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
            col.addView(ctx.label(w.label, 13.5f))
            col.addView(ctx.label(w.blurb, 11f, Palette.TEXT_DIM))
            row.addView(col, lp(0, WRAP, 1f))
            val lv = r.level(w)
            val sk = w.skill?.let { p.skill(it) }
            if (sk != null && sk.passion == Passion.PASSIONATE) row.addView(ctx.label("★ ", 12f, Palette.ACCENT), lp(WRAP, WRAP))
            val chip = ctx.chip(WorkType.LEVELS[lv], lv in 1..2) {
                Routines.setLevel(p, w, (r.level(w) + 1) % 5); onRefresh()
            }.apply { minWidth = ctx.dpi(44f) }
            row.addView(chip, lp(WRAP, WRAP))
            into.add(row, 7f)
        }
        line(into, "Tap a number to change it. ★ marks a passion.", Palette.TEXT_DIM, 11f, 6f)

        header(into, "SCHEDULE")
        line(into, Routines.describeSlots(p), Palette.TEXT_DIM, 12f)
        val brushes = Duty.values().map { d ->
            ctx.chip(d.label, brush == d) { brush = d; onRefresh() }.apply { textSize = 11.5f; setPadding(ctx.dpi(4f), ctx.dpi(7f), ctx.dpi(4f), ctx.dpi(7f)) }
        }
        chipRows(into, brushes, 4)
        line(into, "Pick a brush, then tap hours to paint them.", Palette.TEXT_DIM, 11f, 6f)
        for (rowStart in 0 until 24 step 6) {
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (h in rowStart until rowStart + 6) {
                val d = r.slot(h)
                val bg = when (d) { Duty.WORK -> 0xFF8A6A1E.toInt(); Duty.FREE -> 0xFF2E6B4F.toInt(); Duty.SLEEP -> 0xFF30406E.toInt(); else -> Palette.PANEL_LIGHT }
                val cell = ctx.label("${if (h % 12 == 0) 12 else h % 12}${if (h < 12) "a" else "p"}\n${d.mark}", 11.5f, if (h == world.hour) Palette.ACCENT else Palette.TEXT, true).apply {
                    gravity = Gravity.CENTER
                    background = ctx.rounded(bg, 8f)
                    setPadding(0, ctx.dpi(6f), 0, ctx.dpi(6f))
                    setOnClickListener { Routines.setSlot(p, h, brush); onRefresh() }
                }
                row.addView(cell, lp(0, WRAP, 1f).apply { rightMargin = ctx.dpi(4f) })
            }
            into.add(row, 4f)
        }
        line(into, "Anything = the usual free choice · Work = jobs only · Free = rest and play · Sleep = in bed. The current hour is in gold.", Palette.TEXT_DIM, 11f, 6f)
    }

    private fun feelWord(f: Float) = when {
        f < -5f -> "freezing"; f < 5f -> "cold"; f < 14f -> "cool"; f < 26f -> "comfortable"; f < 32f -> "warm"; else -> "hot"
    }

    private fun lifeLines(into: LinearLayout, world: World, p: Person) {
        header(into, "LIFE")
        if (p.age >= 3) line(into, Physique.summary(p), Palette.TEXT_DIM, 12f, 1f)
        line(into, "${p.stage.label}, ${p.age} year${if (p.age == 1) "" else "s"} old", Palette.TEXT, 13f)
        if (p.age >= 1) {
            val beard = Life.beardWords(p)
            line(into, "Hair ${Life.hairWords(p)}" + (beard?.let { ", $it" } ?: ""), Palette.TEXT_DIM, 12f, 1f)
        }
        val bits = ArrayList<String>()
        bits.add("feels ${feelWord(p.felt)}")
        if (p.sweat > 0.45f) bits.add("sweating")
        if (p.wet > 0.4f) bits.add("clothes soaked")
        if (p.hydration < 0.25f && p.age >= 3) bits.add("parched")
        line(into, bits.joinToString(" · ").replaceFirstChar { it.uppercase() }, if (p.felt < 0f || p.felt > 34f || p.hydration < 0.25f) Palette.BAD else Palette.TEXT_DIM, 12f, 1f)
        p.illness?.let { line(into, "Ill with ${it.kind.label}", Palette.BAD, 12f, 1f) }
        p.pregnancy?.let { g ->
            val left = ((g.dueTick - world.tick) / com.averythin.world.sim.TICKS_PER_DAY).toInt().coerceAtLeast(0)
            line(into, "Expecting a baby · month ${g.month(world)} of 9 · due in ${if (left == 0) "hours" else "$left days"}", 0xFFE88AB4.toInt(), 12f, 1f)
        }
        val mum = world.person(p.motherId); val dad = world.person(p.fatherId)
        if (p.age < 18 && (mum != null || dad != null))
            line(into, "Child of " + listOfNotNull(mum?.name, dad?.name).joinToString(" and "), Palette.TEXT_DIM, 12f, 1f)
        val kids = world.people.filter { it.motherId == p.id || it.fatherId == p.id || it.guardian == p.id + 1 }
        if (kids.isNotEmpty()) line(into, "Children here: " + kids.joinToString { "${it.name} (${it.age})" }, Palette.TEXT_DIM, 12f, 1f)
        familyLines(into, world, p)
        for ((txt, bad) in com.averythin.world.sim.Genetics.summary(world, p)) line(into, txt, if (bad) Palette.BAD else Palette.TEXT_DIM, 12f, 1f)
        if (p.age < 3) line(into, if (com.averythin.world.sim.Cribs.of(world, p) != null) "Sleeps in a crib" else "No crib yet — sleeps on the ground", Palette.TEXT_DIM, 12f, 1f)
    }

    private fun familyLines(into: LinearLayout, world: World, p: Person) {
        val fam = com.averythin.world.sim.Family
        fam.spouse(world, p)?.let { line(into, "Married to ${it.name}", 0xFFE88AB4.toInt(), 12f, 1f) }
            ?: fam.fiance(world, p)?.let { line(into, "Engaged to ${it.name}", 0xFFE88AB4.toInt(), 12f, 1f) }
        fam.guardianOf(world, p)?.let { line(into, "Taken in by ${it.name}", Palette.TEXT_DIM, 12f, 1f) }
        val gods = p.godparents?.mapNotNull { world.person(it)?.name }.orEmpty()
        if (gods.isNotEmpty()) line(into, "Godparent${if (gods.size > 1) "s" else ""}: ${gods.joinToString(" and ")}", Palette.TEXT_DIM, 12f, 1f)
        val godKids = world.people.filter { it.godparents?.contains(p.id) == true }
        if (godKids.isNotEmpty()) line(into, "Godparent to ${godKids.joinToString { it.name }}", Palette.TEXT_DIM, 12f, 1f)
    }

    private fun askGodparent(world: World, child: Person) {
        val cands = com.averythin.world.sim.Family.candidates(world, child).sortedBy { it.name }
        if (cands.isEmpty()) return
        PixelDialog(ctx).title("Godparent for ${child.name}")
            .message("Who should watch over ${child.name}?")
            .items(cands.map { it.name }) { which -> com.averythin.world.sim.Family.appoint(world, child, cands[which]); onRefresh() }
            .negative("Cancel").show()
    }

    /** One line per body part: its condition, anything wrong with it, and what has been lost for good. */
    private fun limb(into: LinearLayout, b: Body, part: BodyPart, name: String, fingers: Int = 0, toes: Int = 0) {
        if (b.isMissing(part)) {
            val what = when (part) { BodyPart.LEFT_EYE, BodyPart.RIGHT_EYE -> "lost"; BodyPart.NOSE, BodyPart.LEFT_EAR, BodyPart.RIGHT_EAR, BodyPart.PRIVATES -> "lost"; BodyPart.HEAD -> "gone"; else -> "gone" }
            line(into, "$name — $what", Palette.BAD, 13f, 2f)
            return
        }
        val inj = b.injuries.filter { it.part == part && it.type != InjuryType.STUMP }
        val e = b.efficiency(part)
        val lostDigits = if (fingers > 0) "$fingers of 5 fingers lost" else if (toes > 0) "$toes of 5 toes lost" else null
        if (inj.isEmpty() && lostDigits == null) { line(into, "$name — sound", Palette.TEXT_DIM, 12f, 1f); return }
        val col = when { e > 0.9f -> Palette.OK; e > 0.6f -> Palette.OK; else -> Palette.BAD }
        line(into, "$name — ${when { e > 0.9f -> "hurt"; e > 0.6f -> "damaged"; e > 0.3f -> "badly damaged"; else -> "crippled" }}${if (lostDigits != null) " · $lostDigits" else ""}", col, 13f, 2f)
        for (i in inj.sortedByDescending { it.severity }) {
            val tags = ArrayList<String>()
            if (i.bleedsNow) tags.add("bleeding")
            if (i.stitched) tags.add("stitched") else if (i.tended) tags.add("bandaged")
            if (i.type == InjuryType.CUT && i.deep && !i.stitched) tags.add("needs stitches")
            if (i.type == InjuryType.FRACTURE) tags.add(if (i.boneSet) "set" else "not set")
            val sev = when { i.severity > 12 -> "severe"; i.severity > 5 -> "moderate"; else -> "minor" }
            val kind = when (i.type) { InjuryType.CUT -> if (i.deep) "Deep cut" else "Minor cut"; InjuryType.BRUISE -> "Bruise"; InjuryType.STAB -> "Stab wound"; InjuryType.FRACTURE -> "Broken bone"; else -> i.type.label }
            line(into, "    $kind — $sev${if (tags.isEmpty()) "" else " (" + tags.joinToString() + ")"}", if (i.bleedsNow || i.severity > 12) Palette.BAD else Palette.TEXT, 12f, 0f)
        }
    }

    private fun health(into: LinearLayout, world: World, p: Person) {
        val b = p.body
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(BodyView(ctx, b), lp(WRAP, WRAP))
        val caps = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; setPadding(ctx.dpi(10f), 0, 0, 0) }
        fun cap(name: String, v: Float) {
            caps.addView(ctx.label("$name ${(v * 100).toInt()}%", 12f, Palette.TEXT), lp(MATCH, WRAP))
            caps.addView(BarView(ctx, v, Palette.level(v)), lp(MATCH, WRAP).apply { bottomMargin = ctx.dpi(6f) })
        }
        cap("Consciousness", b.consciousness)
        cap("Moving", b.moving)
        cap("Hands", b.manipulation)
        cap("Sight", b.sight)
        cap("Breathing", b.breathing)
        cap("Blood", b.blood)
        if (b.airLack > 0.05f) caps.addView(ctx.label("Starved of air ${(b.airLack * 100).toInt()}%", 12f, if (b.airLack > 0.4f) Palette.BAD else Palette.TEXT), lp(MATCH, WRAP))
        if (p.co > 0.1f) caps.addView(ctx.label("Smoke in the blood ${(p.co * 100).toInt()}%", 12f, if (p.co > 0.4f) Palette.BAD else Palette.TEXT), lp(MATCH, WRAP))
        caps.addView(ctx.label("Pain ${(b.pain * 100).toInt()}%", 12f, if (b.pain > 0.3f) Palette.BAD else Palette.TEXT), lp(MATCH, WRAP))
        val bleed = b.bleedingPerHour()
        if (bleed > 0.001f) caps.addView(ctx.label("Bleeding ${"%.1f".format(bleed * 100)}% blood / hour", 12f, Palette.BAD), lp(MATCH, WRAP))
        row.addView(caps, lp(0, WRAP, 1f))
        into.add(row)

        // Blood, in litres, for managing blood loss.
        header(into, "BLOOD")
        val per = b.bleedingPerHour() * 5f
        line(into, "${"%.1f".format(b.litres)} L of about 5 L — ${b.bloodState()}", if (b.blood < 0.65f) Palette.BAD else if (b.blood < 0.92f) Palette.OK else Palette.GOOD, 13f)
        barRow(into, "Blood", b.blood.coerceIn(0f, 1f), Palette.level(b.blood), "${(b.blood * 100).toInt()}%")
        if (per > 0.001f) line(into, "Losing ${"%.2f".format(per)} L an hour" + (if (b.blood > 0.05f) " — about ${"%.1f".format(((b.blood - 0.3f).coerceAtLeast(0f) * 5f) / per)} hours until critical" else ""), Palette.BAD, 12f)
        else line(into, "Not bleeding.", Palette.TEXT_DIM, 12f)
        if (Care.severe(p)) line(into, if (Zones.freeMedicalBed(world, p) >= 0) "Badly hurt: needs a medical bed." else "Badly hurt: needs a bed to rest in (no free medical bed).", Palette.BAD, 12f)

        header(into, "LIMBS AND ORGANS")
        limb(into, b, BodyPart.HEAD, "Head"); limb(into, b, BodyPart.LEFT_EYE, "Left eye"); limb(into, b, BodyPart.RIGHT_EYE, "Right eye")
        limb(into, b, BodyPart.NOSE, "Nose"); limb(into, b, BodyPart.LEFT_EAR, "Left ear"); limb(into, b, BodyPart.RIGHT_EAR, "Right ear")
        limb(into, b, BodyPart.NECK, "Neck"); limb(into, b, BodyPart.TORSO, "Torso"); limb(into, b, BodyPart.PRIVATES, "Privates")
        limb(into, b, BodyPart.LEFT_ARM, "Left arm"); limb(into, b, BodyPart.LEFT_HAND, "Left hand", fingers = b.fingersL)
        limb(into, b, BodyPart.RIGHT_ARM, "Right arm"); limb(into, b, BodyPart.RIGHT_HAND, "Right hand", fingers = b.fingersR)
        limb(into, b, BodyPart.LEFT_LEG, "Left leg"); limb(into, b, BodyPart.LEFT_FOOT, "Left foot", toes = b.toesL)
        limb(into, b, BodyPart.RIGHT_LEG, "Right leg"); limb(into, b, BodyPart.RIGHT_FOOT, "Right foot", toes = b.toesR)
        val organs = listOf(BodyPart.BRAIN, BodyPart.HEART, BodyPart.LEFT_LUNG, BodyPart.RIGHT_LUNG, BodyPart.LIVER, BodyPart.STOMACH)
        if (organs.any { b.isMissing(it) || b.damageOn(it) > 0.1f }) {
            header(into, "ORGANS")
            for (o in organs) if (b.isMissing(o) || b.damageOn(o) > 0.1f) limb(into, b, o, o.label.replaceFirstChar { it.uppercase() })
        }
        if (b.marks.isNotEmpty() || b.scars.isNotEmpty()) {
            header(into, "SCARS AND MARKS")
            for (m in b.marks) line(into, "• ${m.text.replaceFirstChar { it.uppercase() }} (${m.part.label})", Palette.TEXT_DIM, 12.5f, 1f)
            if (b.marks.isEmpty()) line(into, b.scars.joinToString(" · "), Palette.TEXT_DIM, 12f)
        }

        p.illness?.let { ill ->
            header(into, "ILLNESS")
            val sev = when { ill.severity > 0.75f -> "grave"; ill.severity > 0.45f -> "serious"; ill.severity > 0.2f -> "moderate"; else -> "mild" }
            line(into, "• ${ill.kind.label.replaceFirstChar { it.uppercase() }} — $sev", if (ill.severity > 0.45f) Palette.BAD else Palette.TEXT, 13f)
            if (ill.cause.isNotEmpty()) line(into, "   " + ill.cause, Palette.TEXT_DIM, 11f, 0f)
            val care = Life.care(world, p)
            line(into, "Looked after: " + (if (care > 0.8f) "well" else if (care > 0.55f) "adequately" else "poorly — rest, warmth, food and water help"), Palette.TEXT_DIM, 12f)
        }
        p.pregnancy?.let { g ->
            header(into, "PREGNANCY")
            line(into, "Month ${g.month(world)} of 9", Palette.TEXT, 13f)
            val h = g.health()
            line(into, "Nourishment: " + (if (h > 0.85f) "eating well" else if (h > 0.6f) "so-so" else "poor — hunger and thirst endanger the baby"), if (h < 0.6f) Palette.BAD else Palette.TEXT_DIM, 12f)
            if (g.harm > 0.5f) line(into, "Drink and smoke while expecting raise the risks of the birth.", Palette.BAD, 12f)
        }
        if (p.age < 3) {
            header(into, "CARE")
            line(into, "Needs feeding and changing every few hours; someone has to do it.", Palette.TEXT_DIM, 12f)
            line(into, "Last looked after ${((world.tick - p.tendedTick) / com.averythin.world.sim.TICKS_PER_HOUR).toInt()} hours ago", Palette.TEXT_DIM, 12f, 1f)
            line(into, "Born at ${"%.1f".format(p.birthWeight)} kg", Palette.TEXT_DIM, 12f, 1f)
        }

        header(into, "TREATMENT")
        val healers = world.people.filter { it !== p && it.skill(Skill.MEDICINE).level > 0 }.sortedByDescending { it.skill(Skill.MEDICINE).level }
        line(into, if (healers.isEmpty()) "No one here has medical skill." else
            "Healers: " + healers.take(3).joinToString { "${it.name} (${it.skill(Skill.MEDICINE).level})" }, Palette.TEXT_DIM, 12f)
        val planned = world.procedures.filter { it.patient == p.id }
        for (pl in planned) line(into, "Planned: ${pl.procedure.label}${pl.part?.let { " — ${it.label}" } ?: ""}" +
            (world.person(pl.doctor)?.let { " (${it.name} is on it)" } ?: " (waiting for a healer)"), Palette.ACCENT, 12f)
        val opts = Medicine.options(p).filter { o -> planned.none { it.procedure == o.first && it.part == o.second } }
        if (opts.isEmpty() && planned.isEmpty()) line(into, "Nothing needs doing.", Palette.TEXT_DIM, 12f)
        for ((proc, part) in opts) {
            val best = world.people.filter { it !== p && it.skill(Skill.MEDICINE).level >= proc.minSkill }.maxByOrNull { it.skill(Skill.MEDICINE).level }
            val label = "${proc.label}${part?.let { " — ${it.label}" } ?: ""}"
            val sub = if (best == null) "needs Medicine ${proc.minSkill}+" else "best: ${best.name}"
            val btn = ctx.chip("$label  ·  $sub") { onPlan(p, proc, part) }
            btn.gravity = Gravity.START or Gravity.CENTER_VERTICAL
            into.add(btn, 6f)
        }
        line(into, "Healers bandage, stitch and set bones on their own. Surgery and amputation wait for your go-ahead.", Palette.TEXT_DIM, 11f, 8f)
    }

    private fun mind(into: LinearLayout, p: Person) {
        val per = p.personality
        line(into, "${p.age} years old · ${p.stage.label.lowercase()} · ${if (p.female) (if (p.age < 18) "girl" else "woman") else (if (p.age < 18) "boy" else "man")}", Palette.TEXT_DIM, 12f)
        header(into, "PERSONALITY")
        barRow(into, "Curious", per.openness, 0xFF8EC5FF.toInt(), describeTrait(per.openness, "cautious", "curious").take(12), true)
        barRow(into, "Diligent", per.conscientiousness, 0xFF8EC5FF.toInt(), describeTrait(per.conscientiousness, "careless", "diligent").take(12), true)
        barRow(into, "Outgoing", per.extraversion, 0xFF8EC5FF.toInt(), describeTrait(per.extraversion, "reserved", "outgoing").take(12), true)
        barRow(into, "Warm", per.agreeableness, 0xFF8EC5FF.toInt(), describeTrait(per.agreeableness, "cold", "warm").take(12), true)
        barRow(into, "Nervous", per.neuroticism, 0xFF8EC5FF.toInt(), describeTrait(per.neuroticism, "steady", "nervous").take(12), true)
        header(into, "QUIRKS")
        for (q in per.quirks) {
            line(into, q.label, Palette.TEXT, 14f).typeface = Fonts.bold
            line(into, q.desc, Palette.TEXT_DIM, 12f, 0f)
        }
        if (p.sulking) { header(into, "STATE"); line(into, "Sulking: their mood is at rock bottom. They still work, but slowly, and keep to themselves.", Palette.BAD) }
    }

    private fun skills(into: LinearLayout, p: Person) {
        for (s in Skill.values()) {
            val st = p.skill(s)
            val tag = buildString {
                if (st.passion != Passion.NONE) append(if (st.passion == Passion.PASSIONATE) " ♥♥" else " ♥")
                if (st.talent > 1.25f) append(" · natural talent")
            }
            line(into, "${s.label}  ${st.level}$tag", Palette.TEXT, 14f, 8f)
            into.add(BarView(ctx, st.progress(), if (st.passion == Passion.PASSIONATE) Palette.ACCENT else 0xFF8EC5FF.toInt()), 3f)
        }
        line(into, "♥ interested · ♥♥ passionate. People learn by doing, by watching someone better nearby, and from tips in conversation.", Palette.TEXT_DIM, 11f, 10f)
    }

    private fun items(into: LinearLayout, world: World, p: Person) {
        header(into, "Wearing and wielding")
        val cells = ArrayList<android.view.View>()
        val core = setOf(Slot.HEAD, Slot.BODY, Slot.LEGS, Slot.FEET)
        for (slot in Slot.values()) {
            val t = Gear.worn(world, p, slot)
            if (t != null) cells.add(ItemCell.forThing(ctx, t, true, "ON").also { c -> c.setOnClickListener { thingMenu(world, p, t) } })
            else if (slot in core) cells.add(ItemCell.empty(ctx, slot.label))
        }
        val weapon = Gear.weapon(world, p)
        if (weapon != null) cells.add(ItemCell.forThing(ctx, weapon, true, "HELD").also { c -> c.setOnClickListener { thingMenu(world, p, weapon) } })
        else cells.add(ItemCell.empty(ctx, "Hands free"))
        Gear.bow(world, p)?.let { bow -> cells.add(ItemCell.forThing(ctx, bow, true, "HELD").also { c -> c.setOnClickListener { thingMenu(world, p, bow) } }) }
        ctx.itemGrid(into, cells)
        for (slot in listOf(Slot.BODY, Slot.LEGS, Slot.FEET)) if (Gear.worn(world, p, slot) == null) line(into, "Nothing on the ${slot.label.lowercase()}.", Palette.BAD, 12f, 4f)
        line(into, "Warmth from clothes: ${(Gear.insulation(world, p) * 100).toInt()}%", Palette.TEXT_DIM, 12f, 8f)
        line(into, "Protection from blows: body ${(Gear.protection(world, p, BodyPart.TORSO) * 100).toInt()}% · head ${(Gear.protection(world, p, BodyPart.HEAD) * 100).toInt()}% · legs ${(Gear.protection(world, p, BodyPart.LEFT_LEG) * 100).toInt()}%", Palette.TEXT_DIM, 12f, 2f)
        // The pack: six slots, not counting anything worn or wielded.
        val packThings = Inventory.things(world, p)
        val stacks = Inventory.pack(p)
        header(into, "Pack  ${Inventory.used(world, p)} of ${Inventory.SLOTS} slots")
        val pack = ArrayList<android.view.View>()
        for (t in packThings) pack.add(ItemCell.forThing(ctx, t, false).also { c -> c.setOnClickListener { thingMenu(world, p, t) } })
        for (s in stacks.toList()) pack.add(ItemCell.forStack(ctx, s.kind, s.count).also { c -> c.setOnClickListener { stackMenu(world, p, s) } })
        while (pack.size < Inventory.SLOTS) pack.add(ItemCell.empty(ctx, "Empty"))
        ctx.itemGrid(into, pack, 3)
        line(into, "Worn and wielded things do not take a slot. A tool, a toy, food or a gift does. Tap anything for its menu.", Palette.TEXT_DIM, 11f, 6f)
        header(into, "Habits")
        fun level(v: Float) = when { v < 0.05f -> "none"; v < 0.25f -> "occasional"; v < 0.55f -> "regular"; v < 0.8f -> "heavy"; else -> "dependent" }
        line(into, "Drink: ${level(p.alcoholHabit)}" + if (p.tipsy(world)) " · tipsy now" else "", Palette.TEXT, 13.5f, 4f)
        line(into, "Tobacco: ${level(p.tobaccoHabit)}", Palette.TEXT, 13.5f, 2f)
        val made = world.things.values.filter { it.makerId == p.id }
        header(into, "Made by ${p.name}")
        if (made.isEmpty()) line(into, "Nothing yet.", Palette.TEXT_DIM, 12.5f)
        for (t in made.sortedByDescending { it.value }.take(12)) line(into, "${t.describe().replaceFirstChar { it.uppercase() }} · worth ${t.value} · ${t.condition}", Palette.TEXT, 13f, 4f)
    }

    private fun thingMenu(world: World, p: Person, t: com.averythin.world.sim.Thing) {
        val inUse = Gear.inUse(world, p, t)
        val acts = ArrayList<Pair<String, () -> Unit>>()
        acts.add("See details" to { showThing(world, p, t) })
        if (Gear.wearable(t)) {
            val verb = if (t.kind.slot != null) "Wear it" else "Wield it"
            if (inUse) acts.add((if (t.kind.slot != null) "Take it off" else "Lower it") to {
                if (!Gear.unequip(world, p, t)) notice("The pack is full", "There is no room to stow ${t.describe()}. Put something down first.")
                onRefresh()
            })
            else acts.add(verb to { Gear.equip(world, p, t); onRefresh() })
        }
        acts.add("Put it down" to { p.gear.remove(t.id); p.stowed?.remove(t.id); world.dropThingNear(t, p.tile); onRefresh() })
        PixelDialog(ctx).title(t.describe().replaceFirstChar { it.uppercase() })
            .message((if (inUse) "In use · " else "") + "${t.condition} · worth ${t.value}")
            .items(acts.map { it.first }) { which -> acts[which].second() }
            .negative("Cancel").show()
    }

    private fun stackMenu(world: World, p: Person, s: com.averythin.world.sim.PackStack) {
        val acts = listOf<Pair<String, () -> Unit>>(
            "See details" to { notice("${s.count} ${s.kind.label}", "Quality ${(s.quality * 100).toInt()}%. Eaten when the stores are far, shared with the hungry, or offered to animals.") },
            "Put it down" to { Inventory.pack(p).remove(s); world.dropNear(p.tile, s.kind, s.count, s.quality); onRefresh() }
        )
        PixelDialog(ctx).title("${s.count} ${s.kind.label}".replaceFirstChar { it.uppercase() })
            .items(acts.map { it.first }) { which -> acts[which].second() }
            .negative("Cancel").show()
    }

    private fun showThing(world: World, p: Person, t: com.averythin.world.sim.Thing) {
        val lines = ArrayList(thingLines(world, t))
        if (Gear.inUse(world, p, t)) lines.add("${p.name} has it on or in hand now.")
        else if (Gear.isStowed(p, t.id)) lines.add("Put away by hand; it rides in the pack.")
        notice(t.describe().replaceFirstChar { it.uppercase() }, lines.joinToString("\n"))
    }

    private fun notice(title: String, msg: String) {
        PixelDialog(ctx).title(title).message(msg).positive("Close").show()
    }

    private fun people(into: LinearLayout, world: World, p: Person) {
        val rels = p.relations.values.sortedByDescending { it.opinion + if (it.partner) 200 else 0 }
        if (rels.isEmpty()) line(into, "No one else is here.", Palette.TEXT_DIM)
        for (r in rels) {
            val other = world.person(r.other) ?: continue
            val back = other.relations[p.id]
            line(into, "${other.name} — ${r.label()}", Palette.TEXT, 14f, 8f).typeface = Fonts.bold
            barRow(into, "Opinion", r.opinion / 100f, Palette.mood(r.opinion), signed(r.opinion), centered = true)
            barRow(into, "Knows", r.familiarity, 0xFF8EC5FF.toInt(), "${(r.familiarity * 100).toInt()}%")
            if (back != null) line(into, "${other.name} thinks of ${p.name}: ${back.label().lowercase()} (${signed(back.opinion)})", Palette.TEXT_DIM, 11f, 2f)
        }
    }

    private fun past(into: LinearLayout, world: World, p: Person) {
        val rm = world.realm
        val f = rm.fig(p.figureId)
        if (f == null) { line(into, "Nothing is known of ${p.name}'s past.", Palette.TEXT_DIM); return }
        line(into, f.name, Palette.TEXT, 16f).typeface = Fonts.bold
        val born = rm.events.firstOrNull { it.type == com.averythin.world.sim.HType.BORN && it.a == f.id }
        line(into, if (born != null) "Born in year ${f.born}, ${rm.colonyName(born.colony)}." else "Born around year ${f.born}, before records began.", Palette.TEXT_DIM, 12f)
        if (p.age >= 18 && p.motherId < 0) line(into, "Worked as a ${f.occupation.label} before coming here.", Palette.TEXT_DIM, 12f, 1f)
        else if (p.motherId >= 0) line(into, "Born in the new colony.", Palette.TEXT_DIM, 12f, 1f)
        line(into, "Knows ${p.knows.size} stories of the world and its people.", Palette.TEXT_DIM, 12f, 1f)

        header(into, "FAMILY")
        val kin = rm.kinIds(f).mapNotNull { rm.fig(it) } +
            listOfNotNull(rm.fig(f.mother), rm.fig(f.father)).flatMap { par -> listOfNotNull(rm.fig(par.mother), rm.fig(par.father)) }
        if (kin.isEmpty()) line(into, "No family on record.", Palette.TEXT_DIM)
        for (k in kin.distinctBy { it.id }) {
            val word = rm.kinWord(f, k) ?: continue
            val here = world.people.any { it.figureId == k.id }
            val status = when {
                here -> "here with ${if (p.female) "her" else "him"}"
                k.alive -> "alive, aged ${k.age(world.year)}, in ${rm.colonyName(k.colony)}"
                else -> "died in year ${k.died} ${k.deathCause}" + (rm.fig(k.killer)?.let { " at the hands of ${it.name}" } ?: "")
            }
            line(into, "${word.replaceFirstChar { it.uppercase() }}: ${k.name} — $status", if (k.alive) Palette.TEXT else Palette.TEXT_DIM, 13f, 4f)
        }

        header(into, "LIFE")
        val events = f.events.map { rm.events[it] }.sortedWith(compareBy({ it.year }, { it.day }))
        for (e in events.takeLast(40)) {
            line(into, "Year ${e.year}", Palette.ACCENT, 11f, 6f)
            line(into, rm.describe(e), Palette.TEXT, 13f, 0f)
        }
        if (p.talks.isNotEmpty()) {
            header(into, "RECENT CONVERSATIONS")
            for (t in p.talks.asReversed().take(12)) line(into, t, 0xFFB9D7FF.toInt(), 12.5f, 4f)
        }
    }

    private fun memories(into: LinearLayout, world: World, p: Person) {
        val ms = p.memories.sortedByDescending { abs(it.current(world.tick)) }
        if (ms.isEmpty()) line(into, "Nothing on their mind.", Palette.TEXT_DIM)
        for (m in ms.take(40)) {
            val v = m.current(world.tick)
            val ago = (world.tick - m.tick) / 60
            val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.addView(ctx.label(p.memoryText(world, m), 13f), lp(0, WRAP, 1f))
            row.addView(ctx.label(signed(v), 13f, if (v >= 0) Palette.GOOD else Palette.BAD, true).apply { gravity = Gravity.END }, lp(ctx.dpi(40f), WRAP))
            into.add(row, 6f)
            line(into, if (ago < 1) "just now" else if (ago < 48) "${ago}h ago" else "${ago / 24} days ago", Palette.TEXT_DIM, 11f, 0f)
        }
    }

    private fun desires(into: LinearLayout, world: World, p: Person) {
        header(into, "RIGHT NOW")
        val wants = p.wants(world)
        if (wants.isEmpty()) line(into, "Content for now.", Palette.TEXT_DIM)
        for (w in wants.take(6)) line(into, "• $w")
        header(into, "LIFE GOALS")
        for (a in p.ambitions.sortedBy { it.done }) {
            line(into, (if (a.done) "✓ " else "") + a.describe(), if (a.done) Palette.GOOD else Palette.TEXT, 14f, 8f)
            if (!a.done) barRow(into, a.kind.label, a.progress, Palette.ACCENT, "${(a.progress * 100).toInt()}%")
        }
        if (p.ambitions.isEmpty()) line(into, "Still figuring out what they want from life.", Palette.TEXT_DIM)
    }
}
