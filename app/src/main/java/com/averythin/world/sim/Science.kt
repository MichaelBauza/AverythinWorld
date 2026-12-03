package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

// ==================================================================== science and research

/** What can be learned. [cost] is research effort: a trained scientist adds about one point a minute at the table. */
enum class Tech(val label: String, val cost: Int, val needs: List<String>, val blurb: String) {
    AGRONOMY("Agronomy", 2200, emptyList(), "Better soil and sowing: every crop grows about 15% faster."),
    METALLURGY("Metallurgy", 2800, emptyList(), "Hotter, cleaner smelting: each batch gives one more iron."),
    OPTICS("Optics", 2600, emptyList(), "Ground lenses. Lets the research table make microscopes."),
    PHARMACY("Pharmacology", 3400, listOf("AGRONOMY"), "How to steep and press plants into potent doses. Unlocks the drug station."),
    MAGNETISM("Magnetism", 3000, listOf("METALLURGY"), "Lodestones and wire. The road to electricity."),
    ELECTRICITY("Electricity", 6000, listOf("MAGNETISM", "OPTICS"), "A current you can use. Unlocks the electric lamp.");

    val prereqs: List<Tech> get() = needs.map { valueOf(it) }
}

/** What the colony has learned so far and what it is working on. */
class ResearchState : Serializable {
    val done = HashSet<String>()
    var current: String? = null
    val progress = HashMap<String, Float>()
    var idleWarned = false
    companion object { private const val serialVersionUID = 1L }
}

object Research {
    fun state(w: World): ResearchState {
        var s = w.research
        if (s == null) { s = ResearchState(); w.research = s }
        return s
    }

    fun has(w: World, t: Tech): Boolean = state(w).done.contains(t.name)
    fun current(w: World): Tech? = state(w).current?.let { n -> Tech.values().firstOrNull { it.name == n } }
    fun progressOf(w: World, t: Tech): Float = if (has(w, t)) 1f else (state(w).progress[t.name] ?: 0f) / t.cost
    fun available(w: World, t: Tech): Boolean = !has(w, t) && t.prereqs.all { has(w, it) }

    /** Player's choice of what to study next. */
    fun choose(w: World, t: Tech?): Boolean {
        val s = state(w)
        if (t == null) { s.current = null; return true }
        if (!available(w, t)) return false
        s.current = t.name
        s.idleWarned = false
        w.log("Research: the colony will study ${t.label.lowercase()} next.", LogKind.WORK)
        return true
    }

    fun active(w: World): Boolean = current(w) != null

    /** Does something need researching, and is there a table to do it at? */
    fun wanted(w: World): Boolean = current(w) != null

    fun unlocked(w: World, r: Recipe): Boolean = (r.tech == null || has(w, r.tech)) && (!r.royal || monarchy(w))

    /** True while the colony is ruled by a king or queen. */
    fun monarchy(w: World): Boolean = w.board?.gov == Government.MONARCHY

    fun allows(w: World, s: Structure): Boolean = when (s) {
        Structure.DRUG_STATION -> has(w, Tech.PHARMACY)
        Structure.LAMP -> has(w, Tech.ELECTRICITY)
        else -> true
    }

    fun requirement(s: Structure): Tech? = when (s) { Structure.DRUG_STATION -> Tech.PHARMACY; Structure.LAMP -> Tech.ELECTRICITY; else -> null }

    /** Points per minute of work: skill, a good instrument, and a clear head. */
    fun rate(w: World, p: Person): Float {
        val lvl = p.skill(Skill.SCIENCE).level
        var r = 0.7f + 0.09f * lvl
        val tool = Gear.things(w, p).filter { it.kind == ThingKind.MAGNIFIER || it.kind == ThingKind.MICROSCOPE }.maxByOrNull { it.kind.base }
        if (tool != null) r *= (if (tool.kind == ThingKind.MICROSCOPE) 1.4f else 1.18f) * (0.9f + 0.2f * tool.effective)
        if (p.skill(Skill.SCIENCE).passion == Passion.PASSIONATE) r *= 1.1f
        r *= 0.85f + 0.3f * clamp((p.mood + 50f) / 100f, 0f, 1f)
        if (Substances.intox(p) > 2f) r *= 0.6f
        return r
    }

    /** One minute of study. Returns true when the technology was finished. */
    fun work(w: World, p: Person): Boolean {
        val s = state(w)
        val t = current(w) ?: return false
        val v = (s.progress[t.name] ?: 0f) + rate(w, p)
        s.progress[t.name] = v
        p.gainXp(w, Skill.SCIENCE, 1.1f)
        if (v < t.cost) return false
        s.done.add(t.name)
        s.progress.remove(t.name)
        s.current = null
        s.idleWarned = false
        p.madeCount++
        w.log("${p.name} has finished the research: ${t.label}! ${t.blurb}", LogKind.WORK)
        w.chronicle("${p.fullName} completed the colony's research into ${t.label.lowercase()}.", 1, listOf(p), 4f)
        p.remember(w, MemoryKind.BUILT_SOMETHING, what = "a breakthrough in ${t.label.lowercase()}")
        return true
    }

    /** Called daily: nudge the player when the table has nothing to do. */
    fun daily(w: World) {
        val s = state(w)
        if (s.current == null && !s.idleWarned && Craft.benchCount(w, Structure.RESEARCH_TABLE) > 0 && Tech.values().any { available(w, it) }) {
            s.idleWarned = true
            w.log("The research table is idle. Open it to choose what to study next.", LogKind.WORK)
        }
    }
}

/** Fraction done (0..1) of whatever a person is working on, or null when they are not at a timed job. */
object Progress {
    fun of(w: World, p: Person): Float? {
        val a = p.action ?: return null
        return when (a.type) {
            ActionType.CHOP, ActionType.MINE, ActionType.HARVEST, ActionType.DECONSTRUCT, ActionType.SOW, ActionType.REAP,
            ActionType.DIG, ActionType.BUTCHER, ActionType.TREAT, ActionType.CLEAN, ActionType.DIG_GRAVE ->
                if (a.stage == 1 && a.duration > 0) (a.timer.toFloat() / a.duration).coerceIn(0f, 1f) else null
            ActionType.COOK, ActionType.CRAFT -> if (a.stage == 3 && a.duration > 0) (a.timer.toFloat() / a.duration).coerceIn(0f, 1f) else null
            ActionType.BUILD -> if (a.stage == 3 && a.target >= 0 && a.target < w.tiles.size) w.tiles[a.target].buildProgress.coerceIn(0f, 1f) else null
            ActionType.RESEARCH -> if (a.stage == 1) Research.current(w)?.let { Research.progressOf(w, it) } else null
            else -> null
        }
    }
}


/** Progress left on a job when someone is pulled away: chopping, mining, digging, crafting and the like pick up where they left off. */
class SavedWork(val f: Float, val tick: Long, val tile: Int, val type: ActionType) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

object Resume {
    private val kinds = setOf(
        ActionType.CHOP, ActionType.MINE, ActionType.DECONSTRUCT, ActionType.DIG, ActionType.BUTCHER, ActionType.HARVEST,
        ActionType.SOW, ActionType.REAP, ActionType.CLEAN, ActionType.COOK, ActionType.CRAFT, ActionType.DIG_GRAVE
    )
    private const val KEEP = 2L * TICKS_PER_DAY

    private fun key(a: Action): Long =
        (a.type.ordinal.toLong() shl 40) or ((a.recipe.hashCode().toLong() and 0xFFFFL) shl 20) or a.target.toLong()

    private fun working(a: Action): Boolean =
        a.duration > 0 && a.target >= 0 && (if (a.type == ActionType.COOK || a.type == ActionType.CRAFT) a.stage == 3 else a.stage == 1)

    /** Call after a person's action has run this tick. */
    fun after(w: World, p: Person, a: Action) {
        if (a.type !in kinds || a.target < 0) return
        var m = w.workSaved
        val k = key(a)
        if (p.action === a && working(a)) {
            if (m == null) { m = HashMap(); w.workSaved = m }
            if (!a.resumed) {
                a.resumed = true
                val s = m[k]
                if (s != null && w.tick - s.tick < KEEP) {
                    val t = (s.f * a.duration).toInt()
                    if (t > a.timer && t < a.duration) a.timer = t
                }
            }
            m[k] = SavedWork((a.timer.toFloat() / a.duration).coerceIn(0f, 1f), w.tick, a.target, a.type)
        } else if (m != null && a.resumed && a.duration > 0 && a.timer >= a.duration) {
            m.remove(k)
        }
        if (m != null && w.tick % 600L == 0L && m.size > 50) m.values.removeAll { w.tick - it.tick >= KEEP }
    }
}
