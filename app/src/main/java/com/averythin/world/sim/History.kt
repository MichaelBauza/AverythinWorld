package com.averythin.world.sim

import java.io.Serializable
import java.util.Random
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

const val DAYS_PER_YEAR = DAYS_PER_SEASON * 4

// ==================================================================== the world map

enum class Biome(val label: String, val fertility: Float, val tempOffset: Float, val trees: Float, val rocks: Float, val wet: Float) {
    SEA("Sea", 0f, 0f, 0f, 0f, 1f),
    COAST("Coast", 0.75f, 1f, 0.6f, 0.6f, 2.5f),
    GRASSLAND("Grassland", 1f, 0f, 0.6f, 0.6f, 1f),
    FOREST("Forest", 0.8f, -1f, 1.7f, 0.6f, 1f),
    HILLS("Hills", 0.6f, -3f, 0.8f, 2.2f, 0.7f),
    MOUNTAINS("Mountains", 0.25f, -8f, 0.4f, 3.5f, 0.5f),
    MARSH("Marsh", 0.6f, 0f, 0.9f, 0.2f, 3f),
    TUNDRA("Tundra", 0.3f, -11f, 0.25f, 1.2f, 0.8f),
    DRYLANDS("Drylands", 0.35f, 6f, 0.2f, 1.3f, 0.2f);

    val land: Boolean get() = this != SEA
}

class Region(val index: Int, val x: Int, val y: Int, val biome: Biome, val elevation: Float) : Serializable {
    var name = ""
    var colony = -1                  // living colony here
    val ruins = ArrayList<Int>()     // colonies that once stood here
    var visited = false

    companion object { private const val serialVersionUID = 3L }
}

// ==================================================================== people, places and events of the past

enum class Occupation(val label: String, val skill: Skill, val second: Skill?) {
    FARMER("farmer", Skill.FARMING, Skill.FORAGING),
    FORAGER("forager", Skill.FORAGING, null),
    FISHER("fisher", Skill.FORAGING, Skill.ATHLETICS),
    HUNTER("hunter", Skill.ATHLETICS, Skill.HUNTING),
    WOODCUTTER("woodcutter", Skill.WOODCUTTING, Skill.ATHLETICS),
    MINER("miner", Skill.MINING, Skill.ATHLETICS),
    BUILDER("builder", Skill.CONSTRUCTION, Skill.CARPENTRY),
    SMITH("smith", Skill.SMITHING, Skill.MINING),
    CRAFTER("crafter", Skill.CARPENTRY, Skill.GLASSWORK),
    WEAVER("weaver", Skill.TAILORING, Skill.FARMING),
    BREWER("brewer", Skill.BREWING, Skill.FARMING),
    COOK("cook", Skill.COOKING, Skill.FORAGING),
    HEALER("healer", Skill.MEDICINE, Skill.SOCIAL),
    TRADER("trader", Skill.SOCIAL, null),
    SOLDIER("soldier", Skill.ATHLETICS, Skill.MEDICINE)
}

class HFigure(
    val id: Int,
    val first: String,
    var last: String,
    val female: Boolean,
    val born: Int,
    var colony: Int,
    val mother: Int,
    val father: Int
) : Serializable {
    var died = Int.MIN_VALUE
    var deathCause = ""
    var killer = -1
    var spouse = -1
    val children = ArrayList<Int>()
    var occupation = Occupation.FORAGER
    var kills = 0
    var personId = -1                 // set while they live in the player's colony
    val events = ArrayList<Int>()
    val alive: Boolean get() = died == Int.MIN_VALUE
    val name: String get() = "$first $last"
    fun age(year: Int) = (if (alive) year else died) - born

    companion object { private const val serialVersionUID = 3L }
}

class HColony(val id: Int, val name: String, val region: Int, val founded: Int, val parent: Int) : Serializable {
    var fell = Int.MIN_VALUE
    var fate = ""
    val members = ArrayList<Int>()
    var leader = -1
    var player = false
    var peak = 0
    val relations = HashMap<Int, Float>()
    var warWith = -1
    var warSince = 0
    val works = ArrayList<String>()
    val alive: Boolean get() = fell == Int.MIN_VALUE

    companion object { private const val serialVersionUID = 3L }
}

class HArtifact(val id: Int, val name: String, val kind: String, val material: String, val quality: String, val maker: Int, val year: Int, val colony: Int) : Serializable {
    companion object { private const val serialVersionUID = 3L }
}

enum class HType { FOUNDED, BORN, DIED, MARRIED, MIGRATED, LEADER, FAMINE, PLAGUE, WAR, BATTLE, PEACE, CONQUERED, ABANDONED, BUILT, CRAFTED, LIVE }

/** One recorded happening. Text is rendered from these fields, so nothing is stored that didn't happen. */
class HEvent(
    val id: Int,
    val year: Int,
    val day: Int,
    val type: HType,
    val a: Int = -1,
    val b: Int = -1,
    val c: Int = -1,
    val colony: Int = -1,
    val colony2: Int = -1,
    val note: String = "",
    val importance: Int = 1
) : Serializable {
    companion object { private const val serialVersionUID = 3L }
}

// ==================================================================== the realm

class Realm(val seed: Long) : Serializable {
    companion object { private const val serialVersionUID = -8879444507911541579L }   // what saves made before this was written down carry
    val w = 36
    val h = 24
    val rng = Random(seed xor 0x5EEDL)
    val regions: Array<Region>
    val colonies = ArrayList<HColony>()
    val figures = ArrayList<HFigure>()
    val events = ArrayList<HEvent>()
    val artifacts = ArrayList<HArtifact>()
    var year = 0
    var historyYears = 0
    var playerColony = -1
    var homeRegion = -1

    init {
        val list = ArrayList<Region>()
        for (y in 0 until h) for (x in 0 until w) {
            val e = noise(1, x * 0.22f, y * 0.22f) * 0.75f + noise(7, x * 0.6f, y * 0.6f) * 0.25f
            val edge = min(min(x, w - 1 - x), min(y, h - 1 - y)).toFloat()
            val elev = e - (if (edge < 3) (3 - edge) * 0.12f else 0f)
            val m = noise(3, x * 0.3f, y * 0.3f)
            val lat = y.toFloat() / (h - 1)            // 0 = north (cold), 1 = south (warm)
            val biome = when {
                elev < 0.36f -> Biome.SEA
                elev < 0.40f -> Biome.COAST
                elev > 0.74f -> Biome.MOUNTAINS
                elev > 0.64f -> if (lat < 0.25f) Biome.TUNDRA else Biome.HILLS
                lat < 0.18f -> Biome.TUNDRA
                lat > 0.8f && m < 0.45f -> Biome.DRYLANDS
                m > 0.66f -> Biome.MARSH
                m > 0.5f -> Biome.FOREST
                else -> Biome.GRASSLAND
            }
            list.add(Region(y * w + x, x, y, biome, elev))
        }
        regions = list.toTypedArray()
        for (r in regions) if (r.biome.land) r.name = Lore.placeName(rng) + " " + Lore.biomeWord(r.biome, rng)
    }

    private fun noise(off: Int, x: Float, y: Float): Float {
        fun hash(ix: Int, iy: Int): Float {
            var hh = ix * 374761393 + iy * 668265263 + (seed.toInt() + off * 9973) * 1442695041
            hh = (hh xor (hh ushr 13)) * 1274126177
            hh = hh xor (hh ushr 16)
            return (hh and 0xffff) / 65535f
        }
        fun s(t: Float) = t * t * (3 - 2 * t)
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
        val fx = s(x - x0); val fy = s(y - y0)
        val a = hash(x0, y0); val b = hash(x0 + 1, y0); val c = hash(x0, y0 + 1); val d = hash(x0 + 1, y0 + 1)
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy
    }

    fun region(i: Int): Region? = regions.getOrNull(i)
    fun colony(i: Int): HColony? = colonies.getOrNull(i)
    fun fig(i: Int): HFigure? = figures.getOrNull(i)
    fun regionDist(a: Int, b: Int): Float = hypot((a % w - b % w).toFloat(), (a / w - b / w).toFloat())

    fun record(year: Int, day: Int, type: HType, a: Int = -1, b: Int = -1, c: Int = -1, colony: Int = -1, colony2: Int = -1,
               note: String = "", importance: Int = 1, figuresInvolved: IntArray = intArrayOf()): HEvent {
        val e = HEvent(events.size, year, day, type, a, b, c, colony, colony2, note, importance)
        events.add(e)
        val who = HashSet<Int>()
        if (type != HType.FAMINE && type != HType.PLAGUE && type != HType.BATTLE) { if (a >= 0) who.add(a); if (b >= 0 && type != HType.CRAFTED) who.add(b) }
        if (type == HType.BORN) { if (b >= 0) who.add(b); if (c >= 0) who.add(c) }
        if (type == HType.BATTLE && a >= 0) who.add(a)
        if (type == HType.DIED && b >= 0) who.add(b)
        for (f in figuresInvolved) who.add(f)
        for (f in who) figures.getOrNull(f)?.events?.add(e.id)
        return e
    }

    // ---------------------------------------------------------------- objects made in play

    /** Rough skill level of a figure in their trade, from their years of practice. */
    fun skillOfFigure(f: HFigure): Int = (3 + max(0, f.age(historyYears) - 16) / 3).coerceAtMost(14)

    /** Enter a made object into the world's record: who made it, when, and how well. */
    fun makeArtifact(kind: ThingKind, th: Thing, maker: HFigure, year: Int, col: HColony?, important: Boolean = false): HArtifact {
        val body = "${th.rank.lowercase()} ${kind.title}"
        val name = (if (body.first() in "aeiou") "an " else "a ") + body
        val a = HArtifact(artifacts.size, name, kind.label, kind.material, th.rank.lowercase(), maker.id, year, col?.id ?: -1)
        artifacts.add(a)
        record(year, th.day, HType.CRAFTED, maker.id, a.id, colony = col?.id ?: -1, importance = if (important) 2 else 1)
        return a
    }

    // ---------------------------------------------------------------- kinship

    fun siblings(f: HFigure): List<Int> = figures.filter { it.id != f.id && ((f.mother >= 0 && it.mother == f.mother) || (f.father >= 0 && it.father == f.father)) }.map { it.id }

    /** How [other] is related to [me], in plain words ("mother", "brother", "grandson"…), or null. */
    fun kinWord(me: HFigure, other: HFigure): String? {
        if (me.spouse == other.id) return if (other.female) "wife" else "husband"
        if (me.mother == other.id || me.father == other.id) return if (other.female) "mother" else "father"
        if (other.mother == me.id || other.father == me.id) return if (other.female) "daughter" else "son"
        if ((me.mother >= 0 && me.mother == other.mother) || (me.father >= 0 && me.father == other.father)) return if (other.female) "sister" else "brother"
        val parents = listOfNotNull(fig(me.mother), fig(me.father))
        if (parents.any { it.mother == other.id || it.father == other.id }) return if (other.female) "grandmother" else "grandfather"
        if (figures.getOrNull(other.mother)?.let { it.mother == me.id || it.father == me.id } == true ||
            figures.getOrNull(other.father)?.let { it.mother == me.id || it.father == me.id } == true)
            return if (other.female) "granddaughter" else "grandson"
        if (parents.any { p -> (p.mother >= 0 && p.mother == other.mother) || (p.father >= 0 && p.father == other.father) } && parents.none { it.id == other.id })
            return if (other.female) "aunt" else "uncle"
        return null
    }

    fun kinIds(f: HFigure): List<Int> {
        val out = ArrayList<Int>()
        if (f.mother >= 0) out.add(f.mother)
        if (f.father >= 0) out.add(f.father)
        if (f.spouse >= 0) out.add(f.spouse)
        out.addAll(f.children)
        out.addAll(siblings(f))
        return out.distinct()
    }

    // ---------------------------------------------------------------- telling

    fun colonyName(i: Int): String = colony(i)?.name ?: "a place long gone"
    fun figName(i: Int): String = fig(i)?.name ?: "someone"
    fun when_(e: HEvent): String = "${Lore.seasonOf(e.day)} of year ${e.year}"

    /** A full sentence describing [e]. */
    fun describe(e: HEvent): String = when (e.type) {
        HType.FOUNDED -> "${colonyName(e.colony)} was founded in ${region(colony(e.colony)?.region ?: -1)?.name ?: "the wilds"} by ${figName(e.a)}" +
            (if (e.c > 1) " and ${e.c - 1} others" else "") + (if (e.colony2 >= 0) ", who came from ${colonyName(e.colony2)}" else "") + "."
        HType.BORN -> "${figName(e.a)} was born in ${colonyName(e.colony)}" + (if (e.b >= 0 || e.c >= 0) " to ${listOfNotNull(fig(e.b)?.name, fig(e.c)?.name).joinToString(" and ")}" else "") + "."
        HType.DIED -> "${figName(e.a)} died ${e.note}" + (if (e.b >= 0) " at the hands of ${figName(e.b)}" else "") + "."
        HType.MARRIED -> "${figName(e.a)} and ${figName(e.b)} married in ${colonyName(e.colony)}."
        HType.MIGRATED -> "${figName(e.a)} left ${colonyName(e.colony)} for ${colonyName(e.colony2)}."
        HType.LEADER -> "${figName(e.a)} became the leader of ${colonyName(e.colony)}."
        HType.FAMINE -> "Famine struck ${colonyName(e.colony)}; ${e.c} died of hunger."
        HType.PLAGUE -> "${e.note.replaceFirstChar { it.uppercase() }} swept through ${colonyName(e.colony)}, killing ${e.c}."
        HType.WAR -> "${colonyName(e.colony)} went to war with ${colonyName(e.colony2)} over ${e.note}."
        HType.BATTLE -> "The ${e.note}: ${colonyName(e.colony)} defeated ${colonyName(e.colony2)}. ${e.c} fell" +
            (if (e.a >= 0) "; ${figName(e.a)} fought bravest" else "") + "."
        HType.PEACE -> "${colonyName(e.colony)} and ${colonyName(e.colony2)} made peace."
        HType.CONQUERED -> "${colonyName(e.colony)} conquered ${colonyName(e.colony2)}, whose people were taken in."
        HType.ABANDONED -> "${colonyName(e.colony)} was abandoned ${e.note}."
        HType.BUILT -> "${figName(e.a)} built ${e.note} in ${colonyName(e.colony)}."
        HType.CRAFTED -> "${figName(e.a)} made ${artifacts.getOrNull(e.b)?.name ?: "a fine thing"}."
        HType.LIVE -> e.note
    }

    // ================================================================ history simulation

    private var day = 0
    private fun d() = rng.nextInt(DAYS_PER_YEAR).also { day = it }

    fun simulate(years: Int) {
        historyYears = years
        seedColonies()
        for (y in 1..years) { year = y; simulateYear() }
    }

    private fun freeLand(near: Int, maxDist: Float): Int? {
        val opts = regions.filter { it.biome.land && it.colony < 0 && it.biome != Biome.MOUNTAINS &&
            (near < 0 || regionDist(it.index, near) in 2f..maxDist) && colonies.none { c -> c.alive && regionDist(c.region, it.index) < 2.5f } }
        if (opts.isEmpty()) return null
        return opts.maxByOrNull { it.biome.fertility + rng.nextFloat() * 0.5f }!!.index
    }

    /** A baby born in play: given their parents, recorded as a real figure with a real birth entry. */
    fun birthFigure(first: String, female: Boolean, born: Int, colony: Int, mother: HFigure?, father: HFigure?, day: Int): HFigure {
        val f = HFigure(figures.size, first, (father ?: mother)?.last ?: Lore.surname(rng), female, born, colony, mother?.id ?: -1, father?.id ?: -1)
        figures.add(f)
        colony(colony)?.members?.add(f.id)
        mother?.children?.add(f.id); father?.children?.add(f.id)
        record(born, day, HType.BORN, f.id, mother?.id ?: -1, father?.id ?: -1, colony = colony, importance = 2)
        return f
    }

    private fun newFigure(female: Boolean, born: Int, colony: Int, mother: Int, father: Int, last: String? = null): HFigure {
        val f = HFigure(figures.size, Names.first(rng, female), last ?: Lore.surname(rng), female, born, colony, mother, father)
        figures.add(f)
        colony(colony)?.members?.add(f.id)
        return f
    }

    private fun seedColonies() {
        val n = 5 + rng.nextInt(2)
        repeat(n) {
            val r = freeLand(-1, 99f) ?: return
            val col = HColony(colonies.size, Lore.colonyName(rng, colonies.map { it.name }), r, 0, -1)
            colonies.add(col); regions[r].colony = col.id
            val founders = 12 + rng.nextInt(14)
            var first = -1
            var i = 0
            while (i < founders) {
                val f = newFigure(rng.nextBoolean(), -(16 + rng.nextInt(30)), col.id, -1, -1)
                f.occupation = pickOccupation(col, null)
                if (first < 0) first = f.id
                // Some founders arrive as married couples.
                if (rng.nextFloat() < 0.45f && i + 1 < founders) {
                    val s = newFigure(!f.female, f.born + rng.nextInt(9) - 4, col.id, -1, -1, f.last)
                    s.occupation = pickOccupation(col, null)
                    f.spouse = s.id; s.spouse = f.id
                    i++
                }
                i++
            }
            col.leader = col.members.maxByOrNull { -figures[it].born }!!
            record(0, d(), HType.FOUNDED, first, -1, col.members.size, col.id, importance = 3, figuresInvolved = col.members.toIntArray())
            record(0, day, HType.LEADER, col.leader, colony = col.id, importance = 2)
        }
    }

    private fun pickOccupation(col: HColony, parent: HFigure?): Occupation {
        if (parent != null && rng.nextFloat() < 0.45f && parent.occupation != Occupation.SOLDIER) return parent.occupation
        val b = regions[col.region].biome
        val weights = Occupation.values().map { o ->
            o to when (o) {
                Occupation.FARMER -> 3f * b.fertility
                Occupation.FORAGER -> 1.5f
                Occupation.FISHER -> if (b == Biome.COAST || b == Biome.MARSH) 2.5f else 0.3f
                Occupation.HUNTER -> if (b == Biome.FOREST || b == Biome.TUNDRA) 2f else 0.8f
                Occupation.WOODCUTTER -> 0.5f + b.trees
                Occupation.MINER -> 0.3f + b.rocks
                Occupation.BUILDER -> 1.2f
                Occupation.SMITH -> 0.4f + b.rocks * 0.3f
                Occupation.CRAFTER -> 1f
                Occupation.WEAVER -> 0.9f
                Occupation.BREWER -> 0.5f
                Occupation.COOK -> 0.8f
                Occupation.HEALER -> 0.5f
                Occupation.TRADER -> 0.5f
                Occupation.SOLDIER -> if (col.warWith >= 0) 2f else 0.3f
            }
        }
        var r = rng.nextFloat() * weights.sumOf { it.second.toDouble() }.toFloat()
        for ((o, wgt) in weights) { r -= wgt; if (r <= 0f) return o }
        return Occupation.FORAGER
    }

    private fun kill(f: HFigure, cause: String, killer: Int = -1, importance: Int = 1) {
        if (!f.alive) return
        f.died = year; f.deathCause = cause; f.killer = killer
        colony(f.colony)?.members?.remove(f.id)
        figures.getOrNull(killer)?.let { it.kills++ }
        record(year, d(), HType.DIED, f.id, killer, colony = f.colony, note = cause, importance = importance)
    }

    private fun accidentCause(f: HFigure): String = when (f.occupation) {
        Occupation.WOODCUTTER -> listOf("when a tree fell the wrong way", "of an axe wound that went bad").random(rng)
        Occupation.MINER -> listOf("in a rockfall", "when a mine roof gave way").random(rng)
        Occupation.BUILDER -> listOf("in a fall from a roof", "when a wall collapsed").random(rng)
        Occupation.FISHER -> listOf("when their boat overturned", "drowned in a storm").random(rng)
        Occupation.HUNTER -> listOf("gored by a boar", "after a fall while hunting", "mauled by a wolf").random(rng)
        Occupation.SMITH -> "of burns from the forge"
        else -> listOf("in a fall", "of a wound that festered", "drowned crossing a river").random(rng)
    }

    private fun <T> List<T>.random(r: Random): T = this[r.nextInt(size)]

    /** Advance the rest of the world by one year while the player's colony lives on in real time. */
    fun advance(toYear: Int) {
        if (toYear <= year) return
        year = toYear
        simulateYear()
    }

    private fun simulateYear() {
        val alive = colonies.filter { it.alive && !it.player }
        for (col in alive) {
            val members = col.members.mapNotNull { fig(it) }.filter { it.alive }
            val pop = members.size
            col.peak = max(col.peak, pop)
            val region = regions[col.region]
            val capacity = 18f + 45f * region.biome.fertility
            var harvest = 0.65f + rng.nextFloat() * 0.6f
            if (rng.nextFloat() < 0.07f) harvest *= 0.45f
            val foodRatio = harvest * capacity / max(1, pop)

            if (foodRatio < 0.6f && pop > 4) {
                val weak = members.filter { it.age(year) < 6 || it.age(year) > 55 }.shuffled(rng)
                val toll = min(weak.size, (pop * (0.6f - foodRatio) * 0.5f).toInt() + 1)
                if (toll > 0) {
                    record(year, d(), HType.FAMINE, colony = col.id, c = toll, importance = 2)
                    for (f in weak.take(toll)) kill(f, "of hunger in the famine of year $year")
                }
            }
            if (rng.nextFloat() < 0.012f && pop > 6) {
                val sick = members.filter { it.alive }.shuffled(rng)
                val toll = (sick.size * (0.1f + rng.nextFloat() * 0.25f)).toInt().coerceAtLeast(1)
                val name = Lore.plagueName(rng)
                record(year, d(), HType.PLAGUE, colony = col.id, c = toll, note = name, importance = 2)
                for (f in sick.take(toll)) kill(f, "of $name")
            }

            for (f in members) {
                if (!f.alive) continue
                val age = f.age(year)
                var mort = when {
                    age < 5 -> 0.025f
                    age < 16 -> 0.004f
                    age < 50 -> 0.006f
                    age < 65 -> 0.02f
                    else -> 0.05f + (age - 65) * 0.012f
                }
                if (foodRatio < 0.8f) mort *= 1.5f
                if (rng.nextFloat() < mort) {
                    val r = rng.nextFloat()
                    val cause = when {
                        age >= 62 && r < 0.75f -> "of old age, aged $age"
                        age < 12 -> listOf("of a fever as a child", "of a coughing sickness, aged $age").random(rng)
                        r < 0.35f -> accidentCause(f)
                        r < 0.42f && pop > 5 -> {
                            val other = members.filter { it.alive && it.id != f.id && it.age(year) in 16..60 }.randomOrNull(rng)
                            if (other != null) { kill(f, "in a quarrel that turned violent", other.id, 2); continue }
                            "of a sudden illness"
                        }
                        else -> listOf("of a winter fever", "of a wasting sickness", "of a sudden illness", "of a bad wound").random(rng)
                    }
                    kill(f, cause)
                    continue
                }
                if (age == 16) f.occupation = pickOccupation(col, fig(if (rng.nextBoolean()) f.father else f.mother))
                // Marriage
                if (f.spouse < 0 && age in 18..45 && rng.nextFloat() < 0.18f) {
                    val wantOpposite = rng.nextFloat() < 0.9f
                    val pool = members.filter { it.alive && it.id != f.id && it.spouse < 0 && it.age(year) in 18..50 &&
                        abs(it.age(year) - age) < 12 && (it.female != f.female || !wantOpposite) && kinWord(f, it) == null }
                    val match = (pool.filter { it.last != f.last }.ifEmpty { pool }).randomOrNull(rng)
                    if (match != null) {
                        f.spouse = match.id; match.spouse = f.id
                        record(year, d(), HType.MARRIED, f.id, match.id, colony = col.id)
                    }
                }
                // Births
                val lastChild = f.children.lastOrNull()?.let { fig(it)?.born } ?: -99
                if (f.female && f.spouse >= 0 && age in 18..42 && f.children.size < 6 && year - lastChild >= 2) {
                    val sp = fig(f.spouse)
                    if (sp != null && sp.alive && !sp.female && rng.nextFloat() < 0.3f * min(1.2f, foodRatio)) {
                        val child = newFigure(rng.nextBoolean(), year, col.id, f.id, sp.id, sp.last)
                        f.children.add(child.id); sp.children.add(child.id)
                        record(year, d(), HType.BORN, child.id, f.id, sp.id, colony = col.id)
                        if (rng.nextFloat() < 0.015f) kill(f, "giving birth to ${child.first}")
                    }
                }
                // Notable works by the skilled
                if (age > 28 && rng.nextFloat() < 0.012f) {
                    when (f.occupation) {
                        Occupation.BUILDER -> {
                            val what = Lore.building(rng)
                            col.works.add(what)
                            record(year, d(), HType.BUILT, f.id, colony = col.id, note = what, importance = 2)
                        }
                        Occupation.CRAFTER, Occupation.SMITH, Occupation.COOK, Occupation.HUNTER, Occupation.WEAVER, Occupation.BREWER -> {
                            val art = Lore.artifact(rng, artifacts.size, f, year, col, regions[col.region].biome)
                            artifacts.add(art)
                            record(year, d(), HType.CRAFTED, f.id, art.id, colony = col.id, importance = 2)
                        }
                        else -> {}
                    }
                }
            }

            // Leadership
            if (fig(col.leader)?.alive != true || fig(col.leader)?.colony != col.id) {
                val next = col.members.mapNotNull { fig(it) }.filter { it.alive && it.age(year) >= 25 }.maxByOrNull { it.age(year) + it.kills * 5 + it.children.size }
                if (next != null) { col.leader = next.id; record(year, d(), HType.LEADER, next.id, colony = col.id, importance = 2) }
            }

            // Migration to found new settlements
            val living = col.members.mapNotNull { fig(it) }.filter { it.alive }
            if (living.size > capacity * 1.2f && colonies.count { it.alive } < 14 && rng.nextFloat() < 0.35f) {
                val r = freeLand(col.region, 7f)
                if (r != null) {
                    val young = living.filter { it.age(year) in 17..35 && it.id != col.leader }.shuffled(rng).take(4 + rng.nextInt(6))
                    if (young.size >= 4) {
                        val group = LinkedHashSet<HFigure>()
                        for (y0 in young) {
                            group.add(y0)
                            fig(y0.spouse)?.takeIf { it.alive }?.let { group.add(it) }
                            y0.children.mapNotNull { fig(it) }.filter { it.alive && it.age(year) < 16 }.forEach { group.add(it) }
                        }
                        val nc = HColony(colonies.size, Lore.colonyName(rng, colonies.map { it.name }), r, year, col.id)
                        colonies.add(nc); regions[r].colony = nc.id
                        for (g in group) { col.members.remove(g.id); g.colony = nc.id; nc.members.add(g.id) }
                        nc.leader = young.first().id
                        nc.relations[col.id] = 40f; col.relations[nc.id] = 40f
                        record(year, d(), HType.FOUNDED, young.first().id, -1, group.size, nc.id, col.id, importance = 3, figuresInvolved = group.map { it.id }.toIntArray())
                    }
                }
            }
            if (col.members.count { fig(it)?.alive == true } < 3) abandon(col, "after its people dwindled away")
        }
        relationsAndWars()
    }

    private fun <T> List<T>.randomOrNull(r: Random): T? = if (isEmpty()) null else this[r.nextInt(size)]

    private fun abandon(col: HColony, why: String) {
        if (!col.alive) return
        col.fell = year; col.fate = "abandoned $why"
        regions[col.region].colony = -1; regions[col.region].ruins.add(col.id)
        record(year, d(), HType.ABANDONED, colony = col.id, note = why, importance = 3)
        val dest = colonies.filter { it.alive && it.id != col.id }.minByOrNull { regionDist(it.region, col.region) }
        for (m in col.members.toList()) {
            val f = fig(m) ?: continue
            if (!f.alive) continue
            if (dest != null) { f.colony = dest.id; dest.members.add(f.id); record(year, day, HType.MIGRATED, f.id, colony = col.id, colony2 = dest.id) }
            else kill(f, "alone in the wilds after ${col.name} was abandoned")
        }
        col.members.clear()
    }

    private fun relationsAndWars() {
        val alive = colonies.filter { it.alive && !it.player }
        for (a in alive) for (b in alive) {
            if (a.id >= b.id) continue
            val dist = regionDist(a.region, b.region)
            if (dist > 9f) continue
            var rel = a.relations[b.id] ?: (rng.nextFloat() * 30f - 5f)
            rel += rng.nextGaussian().toFloat() * 6f - (if (dist < 4f) 2.5f else 0.5f)
            rel = rel.coerceIn(-100f, 100f)
            a.relations[b.id] = rel; b.relations[a.id] = rel
            if (rel < -45f && a.warWith < 0 && b.warWith < 0) {
                a.warWith = b.id; b.warWith = a.id; a.warSince = year; b.warSince = year
                record(year, d(), HType.WAR, colony = a.id, colony2 = b.id, note = Lore.warReason(rng), importance = 3)
            }
        }
        for (a in alive) {
            if (a.warWith < 0 || a.id > a.warWith) continue
            val b = colony(a.warWith) ?: continue
            if (!b.alive) { a.warWith = -1; continue }
            if (rng.nextFloat() < 0.7f) battle(a, b)
            if (!a.alive || !b.alive) continue
            val popA = a.members.size; val popB = b.members.size
            if (year - a.warSince >= 1 + rng.nextInt(4)) {
                if (popA > popB * 2.2f || popB > popA * 2.2f) {
                    val (win, lose) = if (popA > popB) a to b else b to a
                    lose.fell = year; lose.fate = "conquered by ${win.name}"
                    regions[lose.region].colony = -1; regions[lose.region].ruins.add(lose.id)
                    record(year, d(), HType.CONQUERED, colony = win.id, colony2 = lose.id, importance = 3)
                    for (m in lose.members.toList()) { fig(m)?.let { it.colony = win.id; win.members.add(it.id) } }
                    lose.members.clear()
                } else record(year, d(), HType.PEACE, colony = a.id, colony2 = b.id, importance = 2)
                a.warWith = -1; b.warWith = -1
                a.relations[b.id] = 0f; b.relations[a.id] = 0f
            }
        }
    }

    private fun battle(a: HColony, b: HColony) {
        fun fighters(c: HColony) = c.members.mapNotNull { fig(it) }.filter { it.alive && it.age(year) in 17..55 }
            .sortedByDescending { (if (it.occupation == Occupation.SOLDIER) 2 else 0) + (if (it.occupation == Occupation.HUNTER) 1 else 0) }
            .let { it.take(max(2, (it.size * 0.6f).toInt())) }
        val fa = fighters(a); val fb = fighters(b)
        if (fa.isEmpty() || fb.isEmpty()) return
        val strengthA = fa.size * (1f + fa.count { it.occupation == Occupation.SOLDIER } * 0.15f) * (0.7f + rng.nextFloat() * 0.6f)
        val strengthB = fb.size * (1f + fb.count { it.occupation == Occupation.SOLDIER } * 0.15f) * (0.7f + rng.nextFloat() * 0.6f)
        val (win, lose, fw, fl) = if (strengthA >= strengthB) Quad(a, b, fa, fb) else Quad(b, a, fb, fa)
        val battleName = "Battle of " + Lore.battlePlace(rng, regions[if (rng.nextBoolean()) a.region else b.region])
        val deadLose = (fl.size * (0.15f + rng.nextFloat() * 0.25f)).toInt().coerceAtLeast(1)
        val deadWin = (fw.size * (0.05f + rng.nextFloat() * 0.15f)).toInt()
        val killed = ArrayList<Pair<HFigure, HFigure>>()
        for (v in fl.shuffled(rng).take(deadLose)) killed.add(v to fw.randomOrNull(rng)!!)
        for (v in fw.shuffled(rng).take(deadWin)) killed.add(v to fl.randomOrNull(rng)!!)
        val before = (fw + fl).associate { it.id to it.kills }
        for ((victim, by) in killed) kill(victim, "in the $battleName", by.id, 2)
        val hero = (fw + fl).filter { it.alive }.maxByOrNull { it.kills - (before[it.id] ?: 0) }
            ?.takeIf { it.kills - (before[it.id] ?: 0) > 0 }
        val ev = record(year, day, HType.BATTLE, hero?.id ?: -1, -1, killed.size, win.id, lose.id, battleName, 3)
        win.relations[lose.id] = (win.relations[lose.id] ?: 0f) - 5f
        for (f in fw + fl) if (!f.events.contains(ev.id)) f.events.add(ev.id)
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)
}
