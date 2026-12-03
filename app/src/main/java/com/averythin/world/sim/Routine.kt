package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

// ==================================================================== work types, schedules, forced tasks

/** The kinds of work the player can switch on or off for each person. */
enum class WorkType(val label: String, val blurb: String, val skill: Skill?) {
    WOOD("Woodcutting", "Fells trees for firewood and building", Skill.WOODCUTTING),
    FORAGE("Foraging", "Picks berries", Skill.FORAGING),
    MINING("Mining", "Breaks boulders and digs sand", Skill.MINING),
    BUILDING("Building", "Raises and takes apart structures", Skill.CONSTRUCTION),
    COOKING("Cooking", "Turns berries and meat into meals", Skill.COOKING),
    CRAFTING("Crafting", "Works at benches, forges and looms", null),
    FARMING("Farming", "Sows and harvests fields", Skill.FARMING),
    HAULING("Hauling", "Carries goods to storage", null),
    HUNTING("Hunting", "Hunts game and butchers carcasses", Skill.HUNTING),
    MEDICINE("Medicine", "Tends the hurt and the sick", Skill.MEDICINE),
    CHILDCARE("Childcare", "Feeds and watches the little ones", null),
    CLEANING("Cleaning", "Mops dirt, wipes up blood and spills, and puts out fires", null);

    companion object {
        fun of(t: ActionType): WorkType? = when (t) {
            ActionType.CHOP -> WOOD
            ActionType.HARVEST -> FORAGE
            ActionType.MINE, ActionType.DIG, ActionType.DIG_GRAVE -> MINING
            ActionType.BUILD, ActionType.DECONSTRUCT -> BUILDING
            ActionType.COOK -> COOKING
            ActionType.CRAFT, ActionType.RESEARCH -> CRAFTING
            ActionType.SOW, ActionType.REAP -> FARMING
            ActionType.HAUL, ActionType.HAUL_CORPSE, ActionType.BURY, ActionType.TEND_GRAVE -> HAULING
            ActionType.HUNT, ActionType.BUTCHER, ActionType.HAUL_CARCASS -> HUNTING
            ActionType.TREAT -> MEDICINE
            ActionType.TEND_CHILD -> CHILDCARE
            ActionType.CLEAN -> CLEANING
            else -> null
        }
        val LEVELS = arrayOf("–", "1", "2", "3", "4")
    }
}

/** What the player wants someone doing in a given hour. */
enum class Duty(val label: String, val mark: String) {
    ANY("Anything", "·"), WORK("Work", "W"), FREE("Free time", "F"), SLEEP("Sleep", "Z")
}

/** A person's timetable, their work assignments and any task they have been forced onto. */
class Routine : Serializable {
    val slots = IntArray(24)                              // a Slot ordinal for each hour of the day
    var prio = IntArray(WorkType.values().size) { 3 }     // 0 = never, 1 = first choice ... 4 = last choice
    var forced = -1                                       // a WorkType ordinal while forced, else -1
    var forcedTick = 0L
    var forcedJobs = 0
    var changed = false                                   // the player has edited it

    fun slot(hour: Int): Duty = Duty.values()[slots[hour.coerceIn(0, 23)]]
    fun level(w: WorkType): Int = prio[w.ordinal]
    val forcedType: WorkType? get() = if (forced >= 0) WorkType.values()[forced] else null

    companion object { private const val serialVersionUID = 1L }

    /** Older saves have fewer kinds of work: everyone cleans by default. */
    private fun readObject(inp: java.io.ObjectInputStream) {
        inp.defaultReadObject()
        val n = WorkType.values().size
        if (prio.size < n) { val old = prio; prio = IntArray(n) { if (it < old.size) old[it] else 3 } }
    }
}

object Routines {
    fun setup(p: Person) {
        val r = p.routine
        for (h in 0 until 24) r.slots[h] = (if (isSleepHour(p, h)) Duty.SLEEP else Duty.ANY).ordinal
        for (w in WorkType.values()) {
            val s = w.skill
            r.prio[w.ordinal] = when {
                p.age < 13 -> 0
                s != null && p.skill(s).passion == Passion.PASSIONATE -> 2
                else -> 3
            }
        }
    }

    /** The hours people sleep unless told otherwise. */
    fun isSleepHour(p: Person, h: Int): Boolean =
        if (p.has(Quirk.NIGHT_OWL)) h in 8..15 else h >= 22 || h < 6

    fun slotNow(world: World, p: Person): Duty = p.routine.slot(world.hour)

    fun setSlot(p: Person, hour: Int, s: Duty) { p.routine.slots[hour.coerceIn(0, 23)] = s.ordinal; p.routine.changed = true }

    fun setLevel(p: Person, w: WorkType, level: Int) { p.routine.prio[w.ordinal] = level.coerceIn(0, 4); p.routine.changed = true }

    /** Force someone onto a kind of work until it is cancelled or runs out. */
    fun force(world: World, p: Person, w: WorkType?) {
        val r = p.routine
        if (w == null) {
            if (r.forced >= 0) world.log("${p.name} is released from forced work.")
            r.forced = -1
            return
        }
        r.forced = w.ordinal
        r.forcedTick = world.tick
        r.forcedJobs = 0
        world.cancelAction(p)
        p.asleep = false
        world.log("${p.name} has been ordered to do ${w.label.lowercase()} until told otherwise.", LogKind.WORK)
        p.remember(world, MemoryKind.FORCED_WORK, what = w.label.lowercase())
    }

    fun describeSlots(p: Person): String {
        val r = p.routine
        val sleep = (0 until 24).count { r.slot(it) == Duty.SLEEP }
        val work = (0 until 24).count { r.slot(it) == Duty.WORK }
        val free = (0 until 24).count { r.slot(it) == Duty.FREE }
        return "$sleep h sleep · $work h work · $free h free · ${24 - sleep - work - free} h open"
    }
}

// ==================================================================== bodies: fat, muscle, diet

/** How heavy and how strong a body is, built up from what a person eats and how they work. */
class Build : Serializable {
    var fat = 0.3f                 // 0..1 how much of the body is fat
    var muscle = 0.3f              // 0..1 how much is muscle
    var setFat = 0.3f              // the weight the body drifts back toward
    var inDay = 0f                 // energy eaten today
    var burnDay = 0f               // energy burned today
    var liftDay = 0f               // heavy work today
    var protDay = 0f               // protein eaten today
    var tickDay = 0
    var berryShare = 0.4f          // recent diet: share of energy from each kind of food
    var mealShare = 0.4f
    var meatShare = 0.2f
    var mealToday = 0f
    var meatToday = 0f
    var berryToday = 0f
    var label = ""
    var labelTick = 0L
    var lastLift = 0f
    var netWeek = 0f               // recent balance of intake over burn, smoothed

    companion object { private const val serialVersionUID = 1L }
}

object Physique {
    const val BERRY = 0
    const val MEAL = 1
    const val MEAT = 2

    private fun gauss(world: World) = world.rng.nextGaussian().toFloat()

    /** A new person's frame: set by their sex, their trade and what they ate growing up. */
    fun setup(world: World, p: Person) {
        val b = p.build
        val trade = world.realm.fig(p.figureId)?.occupation
        var fat = 0.27f + 0.07f * gauss(world) + (if (p.female) 0.06f else 0f)
        var mus = (if (p.female) 0.23f else 0.30f) + 0.05f * gauss(world)
        when (trade) {
            Occupation.WOODCUTTER, Occupation.MINER, Occupation.SMITH, Occupation.BUILDER, Occupation.SOLDIER -> mus += 0.17f
            Occupation.FARMER -> mus += 0.10f
            Occupation.HUNTER -> mus += 0.08f
            Occupation.FISHER -> mus += 0.06f
            Occupation.COOK, Occupation.BREWER -> fat += 0.09f
            Occupation.TRADER -> fat += 0.04f
            Occupation.HEALER, Occupation.WEAVER -> fat -= 0.02f
            else -> {}
        }
        if (p.age < 18) {
            val g = (p.age / 18f).coerceIn(0.2f, 1f)
            mus *= 0.5f + 0.5f * g
            fat = if (p.age < 3) 0.33f else fat * 0.8f
        }
        if (p.age > 60) mus -= 0.01f * (p.age - 60)
        b.setFat = fat.coerceIn(0.1f, 0.6f)
        b.fat = (fat + 0.03f * gauss(world)).coerceIn(0.08f, 0.9f)
        b.muscle = mus.coerceIn(0.08f, 0.9f)
        b.label = label(p)
    }

    // ---------------------------------------------------------------- what goes in and out

    private fun density(kind: Int, quality: Float): Float = when (kind) {
        BERRY -> 1.05f
        MEAL -> 1.25f * (0.92f + 0.16f * quality)
        else -> 1.4f
    }

    private fun protein(kind: Int): Float = when (kind) { BERRY -> 0.08f; MEAL -> 0.35f; else -> 1.0f }

    /** A person has just eaten [restored] worth of hunger. */
    fun ate(p: Person, kind: Int, restored: Float, quality: Float = 0.5f) {
        val b = p.build
        val e = restored * density(kind, quality)
        b.inDay += e
        b.protDay += restored * protein(kind)
        when (kind) { BERRY -> b.berryToday += e; MEAL -> b.mealToday += e; else -> b.meatToday += e }
    }

    /** Ale and the like add a little energy of their own. */
    fun drank(p: Person) { p.build.inDay += 0.06f; p.build.berryToday += 0.0f }

    private fun activity(t: ActionType?): Float = when (t) {
        ActionType.CHOP -> 1.7f
        ActionType.MINE -> 1.8f
        ActionType.DIG -> 1.6f
        ActionType.BUILD -> 1.45f
        ActionType.DECONSTRUCT -> 1.4f
        ActionType.HAUL, ActionType.DELIVER -> 1.4f
        ActionType.SOW, ActionType.REAP -> 1.4f
        ActionType.HARVEST -> 1.15f
        ActionType.HUNT -> 1.5f
        ActionType.BUTCHER -> 1.3f
        ActionType.CRAFT -> 1.15f
        ActionType.COOK -> 1.05f
        ActionType.FIGHT, ActionType.FIGHT_BEAST -> 2.0f
        ActionType.EXPLORE, ActionType.WANDER, ActionType.GO_TO -> 1.2f
        else -> 1.0f
    }

    private fun lifting(t: ActionType?): Float = when (t) {
        ActionType.CHOP, ActionType.MINE, ActionType.FIGHT, ActionType.FIGHT_BEAST -> 1f
        ActionType.DIG, ActionType.BUILD -> 0.8f
        ActionType.HAUL, ActionType.DELIVER, ActionType.DECONSTRUCT -> 0.7f
        ActionType.SOW, ActionType.REAP -> 0.6f
        ActionType.HUNT, ActionType.BUTCHER -> 0.5f
        else -> 0f
    }

    /** Every tick: the energy burned, [hungerDrain] being the baseline for that tick. */
    fun tick(p: Person, hungerDrain: Float) {
        val b = p.build
        val t = p.action?.type
        // A bigger, stronger body burns more.
        val frame = 0.76f + 0.45f * b.fat + 0.36f * b.muscle
        b.burnDay += hungerDrain * activity(t) * frame
        b.liftDay += lifting(t)
        b.tickDay++
    }

    // ---------------------------------------------------------------- every day

    fun daily(world: World, p: Person) {
        if (p.body.dead) return
        val b = p.build
        val burn = max(0.25f, b.burnDay)
        val net = ((b.inDay - b.burnDay) / burn).coerceIn(-0.6f, 0.6f)
        b.netWeek += (net - b.netWeek) * 0.25f

        // Fat follows the surplus; the body also drifts back toward its natural weight.
        val grow = if (p.age < 18) 0.4f else 1f
        b.fat += net * 0.09f * grow
        b.fat += (b.setFat - b.fat) * 0.003f
        b.fat = b.fat.coerceIn(0.05f, 0.95f)

        // Muscle follows heavy work and protein.
        val ticks = max(1, b.tickDay)
        val liftFrac = b.liftDay / ticks
        val protShare = if (b.inDay > 0.05f) b.protDay / b.inDay else 0f
        val ageF = when {
            p.age < 18 -> 0.5f + 0.5f * (p.age / 18f)
            p.age > 60 -> max(0.5f, 1f - 0.012f * (p.age - 60))
            else -> 1f
        }
        val sexF = if (p.female) 0.82f else 1f
        val train = (liftFrac * 7f).coerceIn(0f, 1f)
        b.lastLift = liftFrac
        val fed = (0.7f + 0.3f * (protShare * 1.6f).coerceIn(0f, 1f))
        val target = (0.2f + 0.65f * train * fed) * sexF * ageF
        b.muscle += (target - b.muscle) * 0.035f
        if (net < -0.25f) b.muscle -= 0.01f
        b.muscle = b.muscle.coerceIn(0.05f, 0.95f)

        // Remember what they have been eating.
        if (b.inDay > 0.05f) {
            val tot = b.inDay
            b.berryShare += (b.berryToday / tot - b.berryShare) * 0.25f
            b.mealShare += (b.mealToday / tot - b.mealShare) * 0.25f
            b.meatShare += (b.meatToday / tot - b.meatShare) * 0.25f
        }
        b.inDay = 0f; b.burnDay = 0f; b.liftDay = 0f; b.protDay = 0f; b.tickDay = 0
        b.berryToday = 0f; b.mealToday = 0f; b.meatToday = 0f

        // Changes of build are real events: they go in the log and the chronicle.
        val now = label(p)
        if (b.label.isEmpty()) b.label = now
        else if (now != b.label && p.age >= 13 && world.tick - b.labelTick > 4L * TICKS_PER_DAY) {
            val old = b.label
            b.label = now
            b.labelTick = world.tick
            val story = when (now) {
                "Fat" -> "put on a lot of weight"
                "Skinny" -> "grew thin"
                "Muscular" -> "built up real muscle"
                "Stocky" -> "filled out into a stocky build"
                else -> "went back to an average build"
            }
            world.log("${p.name} $story (was ${old.lowercase()}; ${dietWords(p)}).", LogKind.BODY)
            if (now == "Fat" || now == "Skinny" || now == "Muscular")
                world.chronicle("${p.name} $story.", 1, listOf(p), 3f)
        }
    }

    // ---------------------------------------------------------------- words and effects

    fun label(p: Person): String {
        val b = p.build
        val f = b.fat; val m = b.muscle
        return when {
            f >= 0.46f && m < 0.46f -> "Fat"
            m >= 0.46f && f < 0.42f -> "Muscular"
            (f >= 0.36f && m >= 0.34f) || m >= 0.46f -> "Stocky"
            f <= 0.19f && m < 0.36f -> "Skinny"
            f >= 0.4f -> "Fat"
            else -> "Average"
        }
    }

    fun dietWords(p: Person): String {
        val b = p.build
        return when {
            b.meatShare > 0.5f -> "eats mostly meat"
            b.mealShare > 0.55f -> "eats mostly cooked meals"
            b.berryShare > 0.6f -> "lives mostly on berries"
            else -> "eats a mixed diet"
        }
    }

    /** How the body's strength changes heavy work, 0.85..1.3. */
    fun strength(p: Person): Float {
        val b = p.build
        return (0.88f + 0.5f * b.muscle - 0.3f * max(0f, b.fat - 0.5f)).coerceIn(0.8f, 1.3f)
    }

    /** Walking speed from build: muscle helps a little, heavy fat and gauntness slow people. */
    fun pace(p: Person): Float {
        val b = p.build
        var s = 1f + 0.08f * (b.muscle - 0.3f) - 0.3f * max(0f, b.fat - 0.5f)
        if (b.fat < 0.12f) s -= 0.08f
        return s.coerceIn(0.8f, 1.08f)
    }

    /** Degrees of felt temperature: fat keeps heat in, and keeps it on a hot day too. */
    fun warmth(p: Person): Float = 6f * (p.build.fat - 0.3f)

    /** How hard they hit. */
    fun punch(p: Person): Float = (0.85f + 0.5f * p.build.muscle).coerceIn(0.8f, 1.2f)

    /** One line for the inspector. */
    fun summary(p: Person): String {
        val b = p.build
        val lab = if (p.age < 13) "Growing" else label(p)
        return "$lab · fat ${(b.fat * 100).toInt()}% · muscle ${(b.muscle * 100).toInt()}% · ${dietWords(p)}"
    }
}

@Suppress("unused")
private fun keepImports(a: Int) = min(a, 1)
