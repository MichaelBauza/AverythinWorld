package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/** Conditions a person can be born with. [mode]: 0 dominant, 1 recessive, 2 recessive and carried on the X. */
enum class Defect(val label: String, val mode: Int, val freq: Float, val blurb: String) {
    CLUBFOOT("a clubfoot", 0, 0.006f, "A twisted foot that makes every step harder."),
    WEAK_HEART("a weak heart", 0, 0.005f, "A heart that wears out early."),
    CLEFT_LIP("a cleft lip", 1, 0.05f, "A split in the lip."),
    ALBINISM("albinism", 1, 0.04f, "No colour in skin or hair, and poor sight."),
    SMALL_LUNGS("small lungs", 1, 0.045f, "Short of breath on any effort."),
    POOR_SIGHT("poor sight", 1, 0.06f, "Born nearly half-blind."),
    HEMOPHILIA("bleeding sickness", 2, 0.012f, "Blood that will not clot. Carried by mothers, suffered by sons."),
    SLOW_LEARNER("a slow mind", 1, 0.045f, "Learns slowly, whoever teaches.")
}

/** What a person is made of, passed from their mother and father. */
class Genes : Serializable {
    var fertility = 1f              // 0.1 barely fertile .. 1.8 very fertile; the same scale for men and women
    var cycleDays = 8f              // a woman's cycle, in days
    var cycleStart = 0L
    var eyes = 0                    // index into Genetics.EYES, dark to light
    var adultHeight = 170f          // cm, once fully grown
    var generation = 0              // how many generations born in the colony
    var alleles = IntArray(Defect.values().size)   // copies of each gene: 0, 1 or 2

    companion object { private const val serialVersionUID = 1L }
}

object Genetics {
    val EYES = arrayOf("brown", "hazel", "green", "grey", "blue")

    private fun gauss(rng: java.util.Random) = rng.nextGaussian().toFloat()

    fun of(world: World, p: Person): Genes {
        p.genes?.let { return it }
        val g = founder(world.rng, p.female, p.age)
        g.cycleStart = world.tick - world.rng.nextInt((g.cycleDays * TICKS_PER_DAY).toInt())
        p.genes = g
        express(world, p, g)
        return g
    }

    private fun founder(rng: java.util.Random, female: Boolean, age: Int): Genes {
        val g = Genes()
        g.fertility = clamp(1f + 0.3f * gauss(rng), 0.2f, 1.8f)
        g.cycleDays = clamp(8f + 0.5f * gauss(rng), 6.5f, 10f)
        val r = rng.nextFloat()
        g.eyes = if (r < 0.5f) 0 else if (r < 0.7f) 1 else if (r < 0.82f) 2 else if (r < 0.9f) 3 else 4
        g.adultHeight = clamp((if (female) 163f else 176f) + 6.5f * gauss(rng), 140f, 205f)
        for (d in Defect.values()) {
            val n = (if (rng.nextFloat() < d.freq) 1 else 0) + (if (d.mode != 0 && rng.nextFloat() < d.freq) 1 else 0)
            g.alleles[d.ordinal] = n
        }
        return g
    }

    fun has(g: Genes, d: Defect, female: Boolean): Boolean {
        val n = g.alleles[d.ordinal]
        return when (d.mode) { 0 -> n >= 1; 1 -> n >= 2; else -> if (female) n >= 2 else n >= 1 }
    }
    fun carries(g: Genes, d: Defect, female: Boolean) = !has(g, d, female) && g.alleles[d.ordinal] >= 1
    fun defects(world: World, p: Person): List<Defect> { val g = of(world, p); return Defect.values().filter { has(g, it, p.female) } }

    /** Put what the genes say into the body. */
    private fun express(world: World, p: Person, g: Genes) {
        val b = p.body
        for (d in Defect.values()) {
            if (!has(g, d, p.female)) continue
            when (d) {
                Defect.CLUBFOOT -> { b.congMove = max(b.congMove, 0.22f); b.addMark(if (world.rng.nextBoolean()) BodyPart.LEFT_FOOT else BodyPart.RIGHT_FOOT, "born with a clubfoot") }
                Defect.WEAK_HEART -> b.addMark(BodyPart.HEART, "born with a weak heart")
                Defect.CLEFT_LIP -> b.addMark(BodyPart.HEAD, "born with a cleft lip")
                Defect.ALBINISM -> { p.skin = 0xFFF4E4D8.toInt(); p.hairColor = 0xFFEDE8E2.toInt(); b.congSight = max(b.congSight, 0.25f); b.addMark(BodyPart.HEAD, "born with albinism") }
                Defect.SMALL_LUNGS -> { b.congBreath = max(b.congBreath, 0.25f); b.addMark(BodyPart.TORSO, "born with small lungs") }
                Defect.POOR_SIGHT -> { b.congSight = max(b.congSight, 0.4f); b.addMark(BodyPart.LEFT_EYE, "born with poor sight") }
                Defect.HEMOPHILIA -> { b.congBleed = max(b.congBleed, 1.5f); b.addMark(BodyPart.TORSO, "born with bleeding sickness") }
                Defect.SLOW_LEARNER -> {
                    for (s in Skill.values()) { val st = p.skills[s.ordinal]; p.skills[s.ordinal] = SkillState(st.level, st.xp, max(0.5f, st.talent * 0.7f), st.passion) }
                    b.addMark(BodyPart.HEAD, "born with a slow mind")
                }
            }
        }
        b.recompute()
    }

    // ------------------------------------------------------------------ height

    /** How tall someone is now, in cm: the child grows toward the height in their genes, and the very old stoop a little. */
    fun height(world: World, p: Person): Float {
        val g = of(world, p)
        val xs = floatArrayOf(0f, 1f, 3f, 6f, 10f, 13f, 16f, 18f)
        val ys = floatArrayOf(0.29f, 0.42f, 0.55f, 0.69f, 0.80f, 0.88f, 0.97f, 1f)
        val a = p.age.toFloat() + ((world.tick - p.birthTick) % Life.TICKS_PER_YEAR) / Life.TICKS_PER_YEAR.toFloat()
        var f = 1f
        if (a < 18f) {
            for (i in 1 until xs.size) if (a <= xs[i]) { f = ys[i - 1] + (ys[i] - ys[i - 1]) * (a - xs[i - 1]) / (xs[i] - xs[i - 1]); break }
        }
        val stoop = if (p.age > 60) 0.12f * (p.age - 60) else 0f
        return g.adultHeight * f - stoop
    }
    fun heightWord(cm: Float, female: Boolean, age: Int): String {
        if (age < 18) return ""
        val m = if (female) 163f else 176f
        return when { cm < m - 12f -> "very short"; cm < m - 5f -> "short"; cm < m + 5f -> "of average height"; cm < m + 12f -> "tall"; else -> "very tall" }
    }

    // ------------------------------------------------------------------ fertility

    fun fertilityWord(f: Float): String = when { f < 0.5f -> "low"; f < 0.85f -> "below average"; f < 1.15f -> "average"; f < 1.45f -> "high"; else -> "very high" }

    private fun womanAge(age: Int) = when { age < 16 -> 0f; age < 26 -> 1f; age < 34 -> 0.85f; age < 39 -> 0.5f; age <= 44 -> 0.15f; else -> 0f }
    private fun manAge(age: Int) = when { age < 16 -> 0f; age <= 35 -> 1f; age <= 50 -> 0.85f; age <= 60 -> 0.6f; else -> 0.3f }

    /** Where in her cycle a woman is, 0..1. */
    fun phase(world: World, p: Person): Float {
        val g = of(world, p)
        val cyc = (g.cycleDays * TICKS_PER_DAY).toLong().coerceAtLeast(1L)
        return (((world.tick - g.cycleStart) % cyc + cyc) % cyc).toFloat() / cyc.toFloat()
    }
    /** She can conceive only for a day or two in each cycle. */
    fun ovulating(world: World, p: Person): Boolean =
        p.female && p.age >= 13 && p.age <= 44 && p.pregnancy == null && phase(world, p).let { it >= 0.40f && it < 0.60f }
    fun daysToFertile(world: World, p: Person): Int {
        val g = of(world, p)
        val ph = phase(world, p)
        val left = if (ph < 0.40f) 0.40f - ph else 1.40f - ph
        return (left * g.cycleDays).toInt()
    }

    /** Every night, couples may be together; a woman who is ovulating may conceive. */
    fun nightly(world: World) {
        val rng = world.rng
        val ppl = world.people
        val lean = world.food < ppl.size * 5 || world.wood < 10
        for (m in ArrayList(ppl)) {
            if (m.body.dead || m.age < 16) continue
            val partner = world.person(m.partnerId()) ?: continue
            if (partner.id < m.id || partner.body.dead || partner.age < 16) continue
            if (Social.dist(m, partner) > 12f || m.body.downed || partner.body.downed) continue
            if ((m.illness?.severity ?: 0f) > 0.5f || (partner.illness?.severity ?: 0f) > 0.5f) continue
            if (m.need(Need.HUNGER) < 0.2f || partner.need(Need.HUNGER) < 0.2f) continue
            val rel = max(m.relations[partner.id]?.opinion ?: 0f, 0f)
            if (rel < 15f) continue
            var chance = 0.35f + min(rel, 100f) / 400f + 0.1f * max(0f, m.mood + partner.mood) / 100f
            for (q in listOf(m, partner)) if ((q.pregnancy?.progress(world) ?: 0f) > 0.75f) chance *= 0.3f
            if (rng.nextFloat() >= chance) continue
            m.lastNight = world.tick; partner.lastNight = world.tick
            m.remember(world, MemoryKind.INTIMATE, partner.id, scale = 0.8f)
            partner.remember(world, MemoryKind.INTIMATE, m.id, scale = 0.8f)
            if (m.female == partner.female) continue
            conceive(world, if (m.female) m else partner, if (m.female) partner else m, lean)
        }
    }

    private fun conceive(world: World, w: Person, man: Person, lean: Boolean) {
        val rng = world.rng
        if (w.pregnancy != null || w.age < 16 || w.age > 44 || world.tick - w.lastBirthTick < 55L * TICKS_PER_DAY) return
        if (!ovulating(world, w) || w.illness != null || w.need(Need.HUNGER) < 0.25f) return
        val wg = of(world, w); val mg = of(world, man)
        var c = 0.42f * wg.fertility * mg.fertility * womanAge(w.age) * manAge(man.age)
        if (lean) c *= 0.4f
        if (rng.nextFloat() >= min(c, 0.9f)) return
        val twins = rng.nextFloat() < 0.02f + 0.03f * max(0f, wg.fertility - 1f)
        w.pregnancy = Pregnancy(world.tick, man.id, twins)
    }

    // ------------------------------------------------------------------ passing it on

    private fun blend(a: Int, b: Int, w: Float, rng: java.util.Random, noise: Int): Int {
        fun ch(sh: Int): Int {
            val x = ((a shr sh) and 255) * w + ((b shr sh) and 255) * (1f - w)
            return (x.toInt() + (if (noise > 0) rng.nextInt(noise * 2 + 1) - noise else 0)).coerceIn(30, 252)
        }
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    /** Make a newborn from their parents: some of each, a little new, and any conditions the parents carry. */
    fun child(world: World, baby: Person, mother: Person, father: Person?) {
        val rng = world.rng
        val mg = of(world, mother)
        val fg = father?.let { of(world, it) }
        val g = Genes()
        g.generation = max(mg.generation, fg?.generation ?: 0) + 1
        val fFert = fg?.fertility ?: mg.fertility
        g.fertility = clamp((mg.fertility + fFert) / 2f * (0.9f + 0.2f * rng.nextFloat()) + 0.1f * gauss(rng), 0.1f, 1.8f)
        g.cycleDays = clamp(mg.cycleDays + 0.4f * gauss(rng), 6.5f, 10f)
        g.cycleStart = world.tick - rng.nextInt((g.cycleDays * TICKS_PER_DAY).toInt())
        // Eyes: dark tends to win over light.
        val e1 = mg.eyes; val e2 = fg?.eyes ?: mg.eyes
        g.eyes = if (e1 == e2) (if (rng.nextFloat() < 0.1f) (e1 + (if (rng.nextBoolean()) 1 else -1)).coerceIn(0, 4) else e1)
        else if (rng.nextFloat() < 0.65f) min(e1, e2) else max(e1, e2)
        // Height: the middle of both parents, a son a little taller and a daughter a little shorter, with luck on top.
        val mh = mg.adultHeight; val fh = fg?.adultHeight ?: (mh + 13f)
        val mid = if (baby.female) (mh + fh - 13f) / 2f else (mh + fh + 13f) / 2f
        g.adultHeight = clamp(mid * 0.85f + (if (baby.female) 163f else 176f) * 0.15f + 4.5f * gauss(rng), 135f, 210f)
        // Conditions: one copy from each parent, and now and then something wholly new.
        for (d in Defect.values()) {
            val m = mg.alleles[d.ordinal]; val f = fg?.alleles?.get(d.ordinal) ?: 0
            var n = if (d.mode == 2) {
                (if (rng.nextFloat() < m / 2f) 1 else 0) + (if (baby.female && f >= 1) 1 else 0)
            } else (if (rng.nextFloat() < m / 2f) 1 else 0) + (if (rng.nextFloat() < f / 2f) 1 else 0)
            if (rng.nextFloat() < 0.0025f) n++
            g.alleles[d.ordinal] = n.coerceIn(0, if (d.mode == 2 && !baby.female) 1 else 2)
        }
        baby.genes = g
        // Looks: hair and skin from one parent or the other, or a mix.
        val mc = mother.hairColor; val fc = father?.hairColor ?: mc
        baby.hairColor = if (rng.nextFloat() < 0.03f) Life.anyHair(rng) else if (mc == fc) mc else {
            val r = rng.nextFloat(); if (r < 0.4f) mc else if (r < 0.8f) fc else blend(mc, fc, 0.5f, rng, 6)
        }
        val ms = mother.skin; val fs = father?.skin ?: ms
        baby.skin = blend(ms, fs, 0.3f + 0.4f * rng.nextFloat(), rng, 5)
        // Mind: each trait a mix of the two, and a quirk or two that run in the family.
        val a = mother.personality; val b = father?.personality ?: a
        fun mix(x: Float, y: Float): Float { val w = 0.3f + 0.4f * rng.nextFloat(); return clamp(x * w + y * (1f - w) + 0.25f * gauss(rng), -1f, 1f) }
        val q = ArrayList<Quirk>()
        for (src in listOfNotNull(mother, father)) for (x in src.personality.quirks)
            if (q.size < 3 && rng.nextFloat() < 0.35f && x !in q && q.none { Quirk.clash(it, x) }) q.add(x)
        for (x in baby.personality.quirks) if (q.size < 2 && x !in q && q.none { Quirk.clash(it, x) }) q.add(x)
        baby.personality = Personality(mix(a.openness, b.openness), mix(a.conscientiousness, b.conscientiousness), mix(a.extraversion, b.extraversion),
            mix(a.agreeableness, b.agreeableness), mix(a.neuroticism, b.neuroticism), q)
        // Gifts: talents from both sides; a passion may run in the family.
        for (s in Skill.values()) {
            val ms2 = mother.skill(s); val fs2 = father?.skill(s) ?: ms2
            val w = 0.3f + 0.4f * rng.nextFloat()
            val talent = clamp(ms2.talent * w + fs2.talent * (1f - w) + 0.12f * gauss(rng), 0.5f, 1.6f)
            val inherited = listOf(ms2.passion, fs2.passion).filter { it != Passion.NONE }
            val passion = if (inherited.isNotEmpty() && rng.nextFloat() < 0.45f) inherited[rng.nextInt(inherited.size)] else baby.skill(s).passion
            baby.skills[s.ordinal] = SkillState(0, 0f, talent, passion)
        }
        express(world, baby, g)
    }

    /** Tell the parents and the record if the child was born with something. */
    fun announce(world: World, baby: Person, mother: Person, father: Person?) {
        val ds = defects(world, baby)
        if (ds.isEmpty()) return
        val what = ds.joinToString(" and ") { it.label }
        mother.remember(world, MemoryKind.BORN_DEFECT, what = what)
        father?.remember(world, MemoryKind.BORN_DEFECT, mother.id, what = what)
        world.log("${baby.name} was born with $what.", LogKind.BODY)
        val inherited = ds.filter { d -> listOfNotNull(mother, father).any { has(of(world, it), d, it.female) } }
        val kin = if (inherited.isNotEmpty()) " It ran in the family." else " Neither parent showed it; it had been carried quietly."
        world.chronicle("${baby.fullName} was born with $what.$kin", 2, listOfNotNull(baby, mother, father), 6f)
    }

    /** Lines for the inspector. */
    fun summary(world: World, p: Person): List<Pair<String, Boolean>> {
        val g = of(world, p)
        val out = ArrayList<Pair<String, Boolean>>()
        val h = height(world, p)
        val hw = heightWord(h, p.female, p.age)
        out.add("Height ${h.toInt()} cm" + (if (hw.isNotEmpty()) " · $hw" else "") + " · ${EYES[g.eyes]} eyes" to false)
        if (p.age >= 16) {
            var s = "Fertility ${fertilityWord(g.fertility)}"
            if (p.female && p.age <= 44) {
                s += if (p.pregnancy != null) " · expecting"
                else if (ovulating(world, p)) " · fertile now"
                else " · next fertile in about ${daysToFertile(world, p)} days"
            }
            out.add(s to false)
        }
        val ds = defects(world, p)
        if (ds.isNotEmpty()) out.add("Born with " + ds.joinToString(" and ") { it.label } to true)
        val parents = listOfNotNull(world.person(p.motherId), world.person(p.fatherId))
        for (d in ds) { val from = parents.filter { has(of(world, it), d, it.female) }; if (from.isNotEmpty()) out.add("   ${d.label} also in ${from.joinToString(" and ") { it.name }}" to false) }
        return out
    }
}

/** Cribs: a baby with one sleeps safer and is better looked after. */
object Cribs {
    fun of(world: World, p: Person): Thing? {
        if (p.cribId <= 0) return null
        val t = world.thing(p.cribId - 1) ?: return null
        return if (t.kind.crib && t.placed && t.tile >= 0 && t.owner < 0) t else null
    }

    fun hour(world: World, p: Person) {
        if (p.age >= 3) { p.cribId = 0; return }
        var c = of(world, p)
        if (c == null) {
            p.cribId = 0
            val mum = world.person(p.motherId)
            val from = mum?.tile ?: p.tile
            val free = world.things.values.filter { it.kind.crib && it.placed && it.tile >= 0 && it.owner < 0 && world.people.none { o -> o !== p && o.cribId == it.id + 1 } }
            c = free.minByOrNull { world.dist(from, it.tile) }
            if (c != null) {
                p.cribId = c.id + 1
                mum?.remember(world, MemoryKind.CRIB_BABY, scale = 1f)
                world.person(p.fatherId)?.remember(world, MemoryKind.CRIB_BABY, scale = 0.8f)
                world.log("${p.name} has a crib to sleep in.", LogKind.SOCIAL)
            }
        }
        if (c != null && p.asleep && p.tile != c.tile) {
            p.x = ix(c.tile) + 0.5f; p.y = iy(c.tile) + 0.5f; p.z = iz(c.tile)
            p.path = null
        }
    }
}
