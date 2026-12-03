package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/** Something a workshop can make from materials on hand. */
class Recipe(
    val id: String,
    val label: String,
    val bench: Structure,
    val inputs: List<Pair<CarryKind, Int>>,
    val skill: Skill,
    val minLevel: Int,
    val work: Int,
    val outKind: CarryKind? = null,
    val outN: Int = 0,
    val thing: ThingKind? = null,
    val blurb: String = "",
    val tech: Tech? = null,
    val royal: Boolean = false          // only worth making under a monarchy
) {
    val isThing: Boolean get() = thing != null
    fun inputText(): String = inputs.joinToString(" + ") { "${it.second} ${it.first.label}" }
    fun outputText(): String = if (thing != null) thing.title else "$outN ${outKind!!.label}"
}

object Recipes {
    val all: List<Recipe> = listOf(
        Recipe("smelt", "Smelt iron", Structure.FORGE, listOf(CarryKind.ORE to 3, CarryKind.WOOD to 1), Skill.SMITHING, 0, 130, CarryKind.IRON, 2,
            blurb = "Roast ore with wood fuel until iron runs out."),
        Recipe("glass", "Melt glass", Structure.KILN, listOf(CarryKind.SAND to 3, CarryKind.WOOD to 1), Skill.GLASSWORK, 0, 110, CarryKind.GLASS, 2,
            blurb = "Fire sand hot enough to turn to glass."),
        Recipe("cloth", "Weave cloth", Structure.LOOM, listOf(CarryKind.FIBRE to 3), Skill.TAILORING, 0, 90, CarryKind.CLOTH, 2,
            blurb = "Spin and weave flax into linen."),
        Recipe("ale", "Brew ale", Structure.BREWERY, listOf(CarryKind.GRAIN to 4), Skill.BREWING, 0, 150, CarryKind.ALE, 4,
            blurb = "Mash and ferment grain."),
        Recipe("laudanum", "Steep laudanum", Structure.DRUG_STATION, listOf(CarryKind.POPPY to 3, CarryKind.ALE to 1), Skill.MEDICINE, 2, 140, CarryKind.LAUDANUM, 2,
            blurb = "Opium steeped in strong drink: about two and a half times a raw pod's dose. Kills pain and cheers the heart, but it hooks people and too much stops the breath."),
        Recipe("cocaine", "Refine cocaine", Structure.DRUG_STATION, listOf(CarryKind.COCA to 4), Skill.MEDICINE, 3, 150, CarryKind.COCAINE, 2,
            blurb = "Coca leaf extracted to a powder: far stronger than chewing the leaf. A fierce lift that hooks hard and strains the heart."),
        Recipe("hashish", "Press hashish", Structure.DRUG_STATION, listOf(CarryKind.HEMP to 4), Skill.MEDICINE, 1, 110, CarryKind.HASHISH, 2,
            blurb = "Hemp resin pressed into cakes: much stronger than the raw buds. Calms the nerves; heavy use dulls the drive."),
        Recipe("magnifier", "Grind a magnifying glass", Structure.RESEARCH_TABLE, listOf(CarryKind.GLASS to 1, CarryKind.IRON to 1), Skill.SCIENCE, 0, 120, thing = ThingKind.MAGNIFIER,
            blurb = "A lens in an iron frame. A scientist who holds one researches about 18% faster."),
        Recipe("microscope", "Build a microscope", Structure.RESEARCH_TABLE, listOf(CarryKind.GLASS to 3, CarryKind.IRON to 2), Skill.SCIENCE, 3, 260, thing = ThingKind.MICROSCOPE, tech = Tech.OPTICS,
            blurb = "Lenses in a brass tube. Researches about 40% faster than bare eyes."),
        Recipe("cigar", "Roll cigars", Structure.CURING_RACK, listOf(CarryKind.LEAF to 2), Skill.BREWING, 3, 120, CarryKind.CIGAR, 2,
            blurb = "Cure and roll whole leaf. Needs a practised hand."),
        Recipe("cigarette", "Roll cigarettes", Structure.CURING_RACK, listOf(CarryKind.LEAF to 2), Skill.BREWING, 0, 70, CarryKind.CIGARETTE, 6,
            blurb = "Chopped leaf rolled thin."),

        Recipe("tombstone", "Carve a tombstone", Structure.MASON_BENCH, listOf(CarryKind.STONE to 4), Skill.CONSTRUCTION, 0, 140, CarryKind.TOMBSTONE, 1,
            blurb = "A stone marker for a grave. Tap it later to read the name and dates."),
        Recipe("stoneborder", "Cut a stone grave border", Structure.MASON_BENCH, listOf(CarryKind.STONE to 3), Skill.CONSTRUCTION, 0, 100, CarryKind.BORDER_STONE, 1,
            blurb = "Edging stones to ring a grave."),
        Recipe("cross", "Make a wooden cross", Structure.WORKBENCH, listOf(CarryKind.WOOD to 2), Skill.CARPENTRY, 0, 70, CarryKind.CROSS, 1,
            blurb = "A plain wooden grave marker."),
        Recipe("woodborder", "Make a wooden grave border", Structure.WORKBENCH, listOf(CarryKind.WOOD to 2), Skill.CARPENTRY, 0, 60, CarryKind.BORDER_WOOD, 1,
            blurb = "A little wooden fence to ring a grave."),
        Recipe("axe", "Forge an axe", Structure.FORGE, listOf(CarryKind.IRON to 1, CarryKind.WOOD to 1), Skill.SMITHING, 1, 160, thing = ThingKind.AXE),
        Recipe("pickaxe", "Forge a pickaxe", Structure.FORGE, listOf(CarryKind.IRON to 2, CarryKind.WOOD to 1), Skill.SMITHING, 1, 190, thing = ThingKind.PICKAXE),
        Recipe("hammer", "Forge a hammer", Structure.FORGE, listOf(CarryKind.IRON to 1, CarryKind.WOOD to 1), Skill.SMITHING, 1, 130, thing = ThingKind.HAMMER),
        Recipe("sickle", "Forge a sickle", Structure.FORGE, listOf(CarryKind.IRON to 1, CarryKind.WOOD to 1), Skill.SMITHING, 1, 120, thing = ThingKind.SICKLE),
        Recipe("knife", "Forge a kitchen knife", Structure.FORGE, listOf(CarryKind.IRON to 1, CarryKind.WOOD to 1), Skill.SMITHING, 1, 120, thing = ThingKind.KNIFE),
        Recipe("scissors", "Forge scissors", Structure.FORGE, listOf(CarryKind.IRON to 1), Skill.SMITHING, 1, 110, thing = ThingKind.SCISSORS),
        Recipe("scalpel", "Forge a scalpel", Structure.FORGE, listOf(CarryKind.IRON to 1), Skill.SMITHING, 3, 150, thing = ThingKind.SCALPEL),
        Recipe("mop", "Make a mop", Structure.WORKBENCH, listOf(CarryKind.WOOD to 2), Skill.CARPENTRY, 0, 70, thing = ThingKind.MOP,
            blurb = "A pole with a rag head. Cleaners need one to mop floors."),
        Recipe("club", "Carve a club", Structure.WORKBENCH, listOf(CarryKind.WOOD to 3), Skill.CARPENTRY, 0, 90, thing = ThingKind.CLUB),
        Recipe("dagger", "Forge a dagger", Structure.FORGE, listOf(CarryKind.IRON to 1, CarryKind.WOOD to 1), Skill.SMITHING, 2, 150, thing = ThingKind.DAGGER),
        Recipe("spear", "Make a spear", Structure.FORGE, listOf(CarryKind.IRON to 1, CarryKind.WOOD to 2), Skill.SMITHING, 2, 170, thing = ThingKind.SPEAR),
        Recipe("sword", "Forge a sword", Structure.FORGE, listOf(CarryKind.IRON to 3, CarryKind.WOOD to 1), Skill.SMITHING, 5, 260, thing = ThingKind.SWORD),

        Recipe("shirt", "Sew a shirt", Structure.LOOM, listOf(CarryKind.CLOTH to 2), Skill.TAILORING, 0, 100, thing = ThingKind.SHIRT),
        Recipe("trousers", "Sew trousers", Structure.LOOM, listOf(CarryKind.CLOTH to 2), Skill.TAILORING, 0, 100, thing = ThingKind.TROUSERS),
        Recipe("shoes", "Make shoes", Structure.LOOM, listOf(CarryKind.CLOTH to 2, CarryKind.WOOD to 1), Skill.TAILORING, 1, 110, thing = ThingKind.SHOES),
        Recipe("hat", "Sew a hat", Structure.LOOM, listOf(CarryKind.CLOTH to 1), Skill.TAILORING, 0, 60, thing = ThingKind.HAT),
        Recipe("coat", "Sew a coat", Structure.LOOM, listOf(CarryKind.CLOTH to 4), Skill.TAILORING, 3, 170, thing = ThingKind.COAT),

        Recipe("necklace", "Thread a necklace", Structure.WORKBENCH, listOf(CarryKind.GLASS to 1, CarryKind.FIBRE to 1), Skill.GLASSWORK, 1, 110, thing = ThingKind.BEAD_NECKLACE,
            blurb = "Glass beads on flax cord. Worn at the neck."),
        Recipe("pendant", "Cut a gem pendant", Structure.WORKBENCH, listOf(CarryKind.GEM to 1, CarryKind.FIBRE to 1), Skill.GLASSWORK, 3, 180, thing = ThingKind.GEM_PENDANT,
            blurb = "A cut gem on a cord: the finest thing to wear."),
        Recipe("earrings", "Forge earrings", Structure.FORGE, listOf(CarryKind.IRON to 1), Skill.SMITHING, 1, 100, thing = ThingKind.EARRINGS,
            blurb = "A pair of small iron rings for the ears."),
        Recipe("bracelet", "Weave a bracelet", Structure.LOOM, listOf(CarryKind.CLOTH to 1), Skill.TAILORING, 0, 60, thing = ThingKind.BRACELET,
            blurb = "A woven band for the wrist."),
        Recipe("vase", "Blow a glass vase", Structure.KILN, listOf(CarryKind.GLASS to 2), Skill.GLASSWORK, 2, 150, thing = ThingKind.GLASS_VASE),
        Recipe("goblet", "Blow a goblet", Structure.KILN, listOf(CarryKind.GLASS to 1), Skill.GLASSWORK, 1, 100, thing = ThingKind.GOBLET),
        Recipe("statuette", "Carve a statuette", Structure.WORKBENCH, listOf(CarryKind.STONE to 3), Skill.CARPENTRY, 3, 170, thing = ThingKind.STATUETTE),

        Recipe("bow", "Carve a bow", Structure.WORKBENCH, listOf(CarryKind.WOOD to 2, CarryKind.FIBRE to 1), Skill.CARPENTRY, 1, 130, thing = ThingKind.BOW),
        Recipe("ball", "Stitch a ball", Structure.WORKBENCH, listOf(CarryKind.FIBRE to 2), Skill.CARPENTRY, 0, 70, thing = ThingKind.BALL,
            blurb = "Stuffed and stitched for kicking about. Best with company."),
        Recipe("toy_horse", "Carve a toy horse", Structure.WORKBENCH, listOf(CarryKind.WOOD to 2), Skill.CARPENTRY, 0, 80, thing = ThingKind.TOY_HORSE,
            blurb = "A little wooden horse. Children love it."),
        Recipe("dice", "Carve dice", Structure.WORKBENCH, listOf(CarryKind.WOOD to 1), Skill.CARPENTRY, 0, 50, thing = ThingKind.DICE,
            blurb = "Bones, a cup and a bet of pride. Livelier with friends."),
        Recipe("game_board", "Make a game board", Structure.WORKBENCH, listOf(CarryKind.WOOD to 3, CarryKind.STONE to 2), Skill.CARPENTRY, 1, 140, thing = ThingKind.GAME_BOARD,
            blurb = "Board and stone pieces for a game of strategy."),
        Recipe("flute", "Carve a flute", Structure.WORKBENCH, listOf(CarryKind.WOOD to 1), Skill.CARPENTRY, 1, 100, thing = ThingKind.FLUTE,
            blurb = "A reed-thin pipe. Everyone nearby hears the tune."),
        Recipe("drum", "Make a drum", Structure.WORKBENCH, listOf(CarryKind.WOOD to 3, CarryKind.HIDE to 1), Skill.CARPENTRY, 1, 130, thing = ThingKind.DRUM,
            blurb = "A hide stretched over a hollow log. Loud, and good for a gathering."),
        Recipe("lute", "Craft a lute", Structure.WORKBENCH, listOf(CarryKind.WOOD to 4, CarryKind.FIBRE to 2), Skill.CARPENTRY, 3, 220, thing = ThingKind.LUTE,
            blurb = "Strung with twisted flax. Needs a practised hand."),
        Recipe("chair_wood", "Carve an oak chair", Structure.WORKBENCH, listOf(CarryKind.WOOD to 3), Skill.CARPENTRY, 0, 90, thing = ThingKind.CHAIR_WOOD,
            blurb = "A plain, comfortable wooden chair."),
        Recipe("chair_stone", "Chisel a stone chair", Structure.WORKBENCH, listOf(CarryKind.STONE to 4), Skill.CARPENTRY, 2, 150, thing = ThingKind.CHAIR_STONE,
            blurb = "Heavy and handsome, but hard to sit on."),
        Recipe("chair_iron", "Forge an iron chair", Structure.FORGE, listOf(CarryKind.IRON to 2), Skill.SMITHING, 2, 160, thing = ThingKind.CHAIR_IRON,
            blurb = "A sturdy chair of wrought iron."),
        Recipe("crib", "Build a crib", Structure.WORKBENCH, listOf(CarryKind.WOOD to 6), Skill.CARPENTRY, 0, 120, thing = ThingKind.CRIB,
            blurb = "A barred wooden cot where a baby sleeps safe."),
        Recipe("throne_wood", "Carve an oak throne", Structure.WORKBENCH, listOf(CarryKind.WOOD to 8, CarryKind.CLOTH to 2), Skill.CARPENTRY, 3, 260, thing = ThingKind.THRONE_WOOD, royal = true,
            blurb = "A high-backed seat with a cushion, fit for a king or queen."),
        Recipe("throne_stone", "Chisel a stone throne", Structure.WORKBENCH, listOf(CarryKind.STONE to 10, CarryKind.CLOTH to 2), Skill.CARPENTRY, 4, 320, thing = ThingKind.THRONE_STONE, royal = true,
            blurb = "A great carved seat that will outlast the dynasty."),
        Recipe("throne_iron", "Forge an iron throne", Structure.FORGE, listOf(CarryKind.IRON to 5, CarryKind.CLOTH to 2), Skill.SMITHING, 4, 340, thing = ThingKind.THRONE_IRON, royal = true,
            blurb = "A grim, magnificent seat of forged iron."),
        Recipe("tan", "Tan hides", Structure.TANNING_RACK, listOf(CarryKind.HIDE to 2), Skill.TAILORING, 0, 120, CarryKind.LEATHER, 2,
            blurb = "Scrape, soak and cure raw hides into leather."),
        Recipe("cure_fur", "Cure pelts", Structure.TANNING_RACK, listOf(CarryKind.PELT to 2), Skill.TAILORING, 0, 140, CarryKind.FUR, 2,
            blurb = "Cure thick pelts into soft, warm fur."),
        Recipe("jerkin", "Sew a leather jerkin", Structure.TANNING_RACK, listOf(CarryKind.LEATHER to 3), Skill.TAILORING, 1, 150, thing = ThingKind.LEATHER_JERKIN),
        Recipe("cap", "Sew a leather cap", Structure.TANNING_RACK, listOf(CarryKind.LEATHER to 1), Skill.TAILORING, 0, 80, thing = ThingKind.LEATHER_CAP),
        Recipe("boots", "Make leather boots", Structure.TANNING_RACK, listOf(CarryKind.LEATHER to 2), Skill.TAILORING, 1, 110, thing = ThingKind.LEATHER_BOOTS),
        Recipe("mantle", "Sew a fur mantle", Structure.TANNING_RACK, listOf(CarryKind.FUR to 3), Skill.TAILORING, 3, 170, thing = ThingKind.FUR_MANTLE)
    )
    private val byId = all.associateBy { it.id }
    fun get(id: String): Recipe? = byId[id]
    fun forBench(s: Structure): List<Recipe> = all.filter { it.bench == s }
    fun forThing(k: ThingKind): Recipe? = all.firstOrNull { it.thing == k }
}

/** A standing order: make [count] more of a recipe, or keep [count] in stock. */
class Bill(val recipe: String, var count: Int, var keep: Boolean, var auto: Boolean = false) : Serializable {
    var made = 0
    var paused = false
    var worker = -1
    companion object { private const val serialVersionUID = 1L }
}

// ==================================================================== quality of made things

object Craft {

    /** How good something comes out, from the maker's skill, talent, passion and a little luck. */
    fun quality(world: World, p: Person, r: Recipe): Float {
        val st = p.skill(r.skill)
        var q = 0.2f + 0.04f * st.level + (world.rng.nextFloat() - 0.5f) * 0.24f
        if (st.passion == Passion.PASSIONATE) q += 0.04f
        q += (st.talent - 1f) * 0.08f
        q += p.mood / 600f
        if (p.body.manipulation < 0.8f) q -= (0.8f - p.body.manipulation) * 0.3f
        if (r.minLevel > st.level) q -= 0.08f * (r.minLevel - st.level)
        if (world.rng.nextFloat() < 0.03f) q += 0.2f   // a flash of inspiration
        return clamp(q, 0.02f, 1f)
    }

    fun canCraft(p: Person, r: Recipe): Boolean = p.skill(r.skill).level >= r.minLevel || p.skill(r.skill).level + 2 >= r.minLevel

    fun benchCount(world: World, s: Structure): Int = world.tiles.count { it.structure == s }

    /** Count of a recipe's product the colony has right now (for keep-in-stock orders). */
    fun stockOf(world: World, r: Recipe): Int {
        r.thing?.let { k -> return world.things.values.count { it.kind == k && it.wear < 0.9f } }
        return world.total(r.outKind!!)
    }

    fun materialsAvailable(world: World, r: Recipe, reserved: Map<CarryKind, Int> = emptyMap()): Boolean =
        r.inputs.all { (k, n) -> world.total(k) - (reserved[k] ?: 0) >= n }

    /** The bill a worker at a bench should work on, or null. */
    fun nextBill(world: World, bench: Structure, p: Person?): Bill? {
        for (b in world.bills) {
            if (b.paused) continue
            val r = Recipes.get(b.recipe) ?: continue
            if (r.bench != bench) continue
            if (!Research.unlocked(world, r)) continue
            if (b.worker >= 0 && b.worker != p?.id && world.person(b.worker)?.action?.type == ActionType.CRAFT) continue
            if (b.keep) { if (stockOf(world, r) >= b.count) continue } else if (b.made >= b.count) continue
            if (!materialsAvailable(world, r, world.reservedMaterials(p))) continue
            if (p != null && !canCraft(p, r)) continue
            return b
        }
        return null
    }

    /** Keep the colony supplied: standing orders for what people lack and what the colony runs on. */
    fun autoBills(world: World) {
        val ppl = world.people.size
        fun want(id: String, n: Int) {
            val r = Recipes.get(id) ?: return
            if (benchCount(world, r.bench) == 0 || !Research.unlocked(world, r)) return
            val existing = world.bills.firstOrNull { it.recipe == id && it.keep }
            if (existing != null) { if (existing.auto) existing.count = n; return }
            if (world.bills.any { it.recipe == id && it.auto }) return
            if (n > 0) world.bills.add(Bill(id, n, true, auto = true))
        }
        want("smelt", 6)
        want("glass", 4)
        want("cloth", 8 + ppl)
        // Clothing for everyone who lacks it.
        val lacking = HashMap<ThingKind, Int>()
        for (k in ThingKind.values()) if (k.cat == ThingCat.CLOTHING) {
            val needed = if (k == ThingKind.COAT && world.temperature > 8f && world.season != Season.AUTUMN && world.season != Season.WINTER) 0 else if (k == ThingKind.HAT) ppl / 2 else ppl
            val have = world.people.count { Gear.worn(world, it, k.slot!!)?.kind == k } + world.things.values.count { it.owner < 0 && it.kind == k }
            lacking[k] = max(0, needed - have)
        }
        for ((k, n) in lacking) if (n > 0) want(Recipes.forThing(k)!!.id, world.things.values.count { it.kind == k && it.owner < 0 } + n)
        // Tools for the skills people use.
        for (k in ThingKind.values()) if (k.cat == ThingCat.TOOL) {
            val users = world.people.count { p -> k.skills.any { s -> p.skill(s).level >= 2 || p.skill(s).passion != Passion.NONE } }
            val have = world.things.values.count { it.kind == k && it.wear < 0.8f }
            if (users > 0 && have < min(users, 3)) want(Recipes.forThing(k)!!.id, have + 1)
        }
        if (world.things.values.none { it.kind == ThingKind.SCISSORS && it.wear < 0.9f }) want("scissors", 1)
        // Whatever the work needs: a spare axe, pickaxe and mop for those who are sent to fetch one.
        for (k in listOf(ThingKind.AXE, ThingKind.PICKAXE)) {
            val have = world.things.values.count { it.kind == k && it.wear < 0.8f }
            if (have < 2) want(Recipes.forThing(k)!!.id, have + 1)
        }
        if (world.things.values.count { it.kind == ThingKind.MOP && it.wear < 0.8f } < 2) want("mop", world.things.values.count { it.kind == ThingKind.MOP && it.wear < 0.8f } + 1)
        // Hunting, tanning and leather armour.
        val hunters = world.people.count { it.age >= 16 && (it.skill(Skill.HUNTING).level >= 2 || it.skill(Skill.HUNTING).passion != Passion.NONE) }
        val danger = world.animals.any { it.species.predator }
        if (hunters > 0) want("bow", hunters)
        want("tan", 8)
        want("cure_fur", 6)
        val guards = if (danger) max(hunters, (ppl + 1) / 2) else hunters
        if (guards > 0) {
            want("jerkin", guards)
            want("cap", guards)
            want("boots", guards)
            if (world.total(CarryKind.FUR) >= 3 || world.things.values.any { it.kind == ThingKind.FUR_MANTLE }) want("mantle", max(1, min(guards, 3)))
        }
        want("ale", ppl)
        want("cigarette", ppl * 2)
        if (world.people.any { it.skill(Skill.BREWING).level >= 4 }) want("cigar", max(2, ppl / 2))
        // Something to do for fun, once there is a crafting table and wood to spare.
        if (benchCount(world, Structure.WORKBENCH) > 0 && ppl >= 2) {
            val spare = world.total(CarryKind.WOOD) >= 14
            val carp = world.people.maxOfOrNull { it.skill(Skill.CARPENTRY).level } ?: 0
            if (world.total(CarryKind.FIBRE) >= 2) want("ball", 1)
            if (spare) {
                want("dice", 1)
                if (world.people.any { it.age < 10 }) want("toy_horse", 1)
                if (carp >= 1 && ppl >= 3) want("flute", 1)
                if (carp >= 1 && ppl >= 3 && world.total(CarryKind.STONE) >= 6) want("game_board", 1)
                if (carp >= 1 && ppl >= 4 && world.total(CarryKind.HIDE) >= 1) want("drum", 1)
                if (carp >= 3 && ppl >= 4 && world.total(CarryKind.FIBRE) >= 2) want("lute", 1)
            }
        }
        // Seats for the rooms, and a throne for a ruling king or queen.
        val chairs = world.things.values.count { it.kind.seat > 0f && !it.kind.throne }
        val stools = world.tiles.count { it.structure == Structure.STOOL }
        if (benchCount(world, Structure.WORKBENCH) > 0 && world.total(CarryKind.WOOD) >= 12 && chairs + stools < world.people.size) want("chair_wood", chairs + 1)
        if (Research.monarchy(world) && world.things.values.none { it.kind.throne } && Roles.holder(world, Role.LEADER) != null && benchCount(world, Structure.WORKBENCH) > 0 && world.total(CarryKind.CLOTH) >= 2) {
            if (world.total(CarryKind.STONE) >= 18 && world.people.any { it.skill(Skill.CARPENTRY).level >= 4 }) want("throne_stone", 1)
            else if (world.total(CarryKind.WOOD) >= 14 && world.people.any { it.skill(Skill.CARPENTRY).level >= 3 }) want("throne_wood", 1)
        }
        // A crib for every baby, and for the one on the way.
        val littles = world.people.count { it.age < 3 && !it.body.dead } + world.people.count { (it.pregnancy?.progress(world) ?: 0f) > 0.6f }
        val cribs = world.things.values.count { it.kind.crib }
        if (littles > cribs && benchCount(world, Structure.WORKBENCH) > 0 && world.total(CarryKind.WOOD) >= 8) want("crib", cribs + 1)
        // Something nice for the rooms people live in.
        val decorHave = world.things.values.count { it.kind.cat == ThingCat.DECOR }
        val homes = world.rooms.values.count { it.tiles.size >= 5 && it.role != "Workshop" && it.role != "Storeroom" }
        if (homes > 0 && decorHave < homes * 2) {
            if (world.total(CarryKind.GLASS) >= 3) want(if (world.people.any { it.skill(Skill.GLASSWORK).level >= 2 }) "vase" else "goblet", decorHave + 1)
            if (world.total(CarryKind.STONE) >= 14 && benchCount(world, Structure.WORKBENCH) > 0 && world.people.any { it.skill(Skill.CARPENTRY).level >= 3 }) want("statuette", decorHave + 1)
        }
    }
}

// ==================================================================== gear: clothes, tools and weapons

object Gear {
    fun things(world: World, p: Person): List<Thing> = p.gear.mapNotNull { world.thing(it) }

    /** Things the person has put away on purpose (taken off, lowered): they ride in the pack and are not worn or wielded. */
    fun isStowed(p: Person, id: Int): Boolean = p.stowed?.contains(id) == true

    private fun active(world: World, p: Person): List<Thing> {
        val st = p.stowed
        if (st == null || st.isEmpty()) return things(world, p)
        st.removeAll { it !in p.gear }
        return p.gear.filter { it !in st }.mapNotNull { world.thing(it) }
    }

    /** Is [t] one of the things that is worn or wielded right now? */
    fun inUse(world: World, p: Person, t: Thing): Boolean = t.id in Inventory.equippedIds(world, p)

    /** Can [t] be worn or wielded at all? */
    fun wearable(t: Thing): Boolean = t.kind.slot != null || (t.kind.cat == ThingCat.WEAPON)

    /** Put [t] away into the pack. False if there is no room for it there. */
    fun unequip(world: World, p: Person, t: Thing): Boolean {
        if (!inUse(world, p, t)) return true
        if (Inventory.free(world, p) <= 0) return false
        val st = p.stowed ?: ArrayList<Int>().also { p.stowed = it }
        if (t.id !in st) st.add(t.id)
        return true
    }

    /** Wear or wield [t]; whatever it replaces goes into the pack. */
    fun equip(world: World, p: Person, t: Thing) {
        val st = p.stowed ?: ArrayList<Int>().also { p.stowed = it }
        st.remove(t.id)
        val rivals = things(world, p).filter { o ->
            o.id != t.id && ((t.kind.slot != null && o.kind.slot == t.kind.slot) ||
                (t.kind.cat == ThingCat.WEAPON && o.kind.cat == ThingCat.WEAPON && o.kind.ranged == t.kind.ranged))
        }
        for (o in rivals) if (o.id !in st) st.add(o.id)
    }

    fun worn(world: World, p: Person, slot: Slot): Thing? =
        active(world, p).filter { it.kind.slot == slot }.maxByOrNull { it.kind.warmth * (0.6f + 0.8f * it.effective) + it.effective * 0.01f }

    fun tool(world: World, p: Person, skill: Skill): Thing? =
        things(world, p).filter { it.kind.cat == ThingCat.TOOL && skill in it.kind.skills }.maxByOrNull { it.effective }

    /** The best hand weapon. Bows are for hunting and are not drawn in a brawl. */
    fun weapon(world: World, p: Person): Thing? =
        active(world, p).filter { it.kind.cat == ThingCat.WEAPON && !it.kind.ranged }.maxByOrNull { it.kind.power * (0.7f + 0.6f * it.effective) }

    fun bow(world: World, p: Person): Thing? =
        active(world, p).filter { it.kind.ranged && it.wear < 0.95f }.maxByOrNull { it.effective }

    /** Which worn slots shield a part of the body. */
    fun slotsFor(part: BodyPart): List<Slot> = when (part) {
        BodyPart.HEAD, BodyPart.BRAIN, BodyPart.LEFT_EYE, BodyPart.RIGHT_EYE, BodyPart.NOSE, BodyPart.LEFT_EAR, BodyPart.RIGHT_EAR -> listOf(Slot.HEAD, Slot.HELM)
        BodyPart.PRIVATES -> listOf(Slot.LEGS)
        BodyPart.TORSO, BodyPart.NECK, BodyPart.HEART, BodyPart.LEFT_LUNG, BodyPart.RIGHT_LUNG, BodyPart.LIVER, BodyPart.STOMACH,
        BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND -> listOf(Slot.BODY, Slot.OUTER, Slot.ARMOUR)
        BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG -> listOf(Slot.LEGS)
        BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT -> listOf(Slot.FEET)
    }

    /** 0..0.7: how much of a blow to [part] is turned aside by what the person wears. */
    fun protection(world: World, p: Person, part: BodyPart): Float {
        var s = 0f
        for (slot in slotsFor(part)) worn(world, p, slot)?.let { s += it.kind.armor * (0.6f + 0.8f * it.effective) }
        return min(0.7f, s)
    }

    /**
     * A blow of [dmg] lands on [part]. Returns the damage that gets through and, when armour mattered,
     * a few words saying so. The armour that took the blow wears a little.
     */
    fun absorb(world: World, p: Person, part: BodyPart, dmg: Float): Pair<Float, String?> {
        val prot = protection(world, p, part)
        if (prot <= 0.02f) return dmg to null
        val taken = dmg * prot
        for (slot in slotsFor(part)) worn(world, p, slot)?.let {
            if (it.kind.armor > 0f) {
                it.wear += 0.0035f * taken / max(0.2f, it.kind.armor)
                if (it.wear >= 1f) breakThing(world, p, it)
            }
        }
        val note = if (taken >= 2.5f && prot >= 0.14f) {
            val worn = slotsFor(part).mapNotNull { worn(world, p, it) }.filter { it.kind.armor >= 0.08f }.maxByOrNull { it.kind.armor }
            worn?.let { "${if (p.female) "her" else "his"} ${it.kind.label} takes the worst of it" }
        } else null
        return (dmg - taken) to note
    }

    fun insulation(world: World, p: Person): Float {
        var s = 0f
        for (slot in Slot.values()) worn(world, p, slot)?.let { s += it.kind.warmth * (0.6f + 0.8f * it.effective) }
        return s
    }

    /** 0..1 look of what they wear: fine clothes lift the mood. */
    fun finery(world: World, p: Person): Float {
        var s = 0f; var n = 0
        for (slot in Slot.values()) worn(world, p, slot)?.let { s += it.kind.beauty * it.effective; n++ }
        return if (n == 0) 0f else s / 2.5f
    }

    fun bareSlots(world: World, p: Person): Int = listOf(Slot.BODY, Slot.LEGS, Slot.FEET).count { worn(world, p, it) == null }

    /** Work speed multiplier from the tool in hand. Bare hands are slow. */
    fun speed(world: World, p: Person, skill: Skill): Float {
        if (skill == Skill.SOCIAL || skill == Skill.ATHLETICS) return 1f
        val needs = ThingKind.values().any { it.cat == ThingCat.TOOL && skill in it.skills }
        if (!needs) return 1f
        val t = tool(world, p, skill) ?: return if (skill == Skill.WOODCUTTING || skill == Skill.MINING) 0.4f else 0.72f
        return 0.9f + 0.55f * t.effective
    }

    fun wearTool(world: World, p: Person, skill: Skill, amount: Float) {
        val t = tool(world, p, skill) ?: return
        t.wear += amount
        if (t.wear >= 1f) breakThing(world, p, t)
    }

    fun breakThing(world: World, p: Person, t: Thing) {
        world.log("${p.name}'s ${t.name} ${if (t.kind.pair) "were" else "was"} worn out and thrown away.", LogKind.WORK)
        if (t.kind.cat == ThingCat.TOOL) Notices.post(world, NoticeKind.TOOL, "${p.name}'s ${t.name} broke", p.tile, key = "broke-${t.kind.name}", lifetime = 600)
        world.destroyThing(t)
    }

    /** What a person wants to pick up, in order of how much it would help. */
    fun wanted(world: World, p: Person): Thing? {
        val free = world.things.values.filter { it.owner < 0 && it.tile >= 0 && !it.placed && it.wear < 0.9f && world.tiles[it.tile].reservedBy < 0 }
        var best: Thing? = null; var bestV = 0f
        for (t in free) {
            val k = t.kind
            var v = 0f
            when (k.cat) {
                ThingCat.CLOTHING -> {
                    val cur = worn(world, p, k.slot!!)
                    val curV = if (cur == null) 0f else cur.kind.warmth * (0.6f + 0.8f * cur.effective) + 0.001f
                    val newV = k.warmth * (0.6f + 0.8f * t.effective)
                    if (cur == null) v = 30f + newV * 100f else if (newV > curV * 1.25f && newV - curV > 0.01f) v = 8f + (newV - curV) * 80f
                }
                ThingCat.TOOL -> if (k == ThingKind.SCISSORS) {
                    if (p.age >= 13 && world.people.none { Life.scissors(world, it) != null }) v = 16f
                } else {
                    val relevant = k.skills.maxOfOrNull { s -> p.skill(s).level + (if (p.skill(s).passion != Passion.NONE) 3 else 0) } ?: 0
                    if (relevant >= 2) {
                        val cur = k.skills.mapNotNull { tool(world, p, it) }.filter { it.kind == k }.maxByOrNull { it.effective }
                        if (cur == null) v = 18f + relevant else if (t.effective > cur.effective + 0.15f) v = 6f
                    }
                }
                ThingCat.WEAPON -> if (k.ranged) {
                    val hunter = p.skill(Skill.HUNTING).level >= 1 || p.skill(Skill.HUNTING).passion != Passion.NONE
                    if (hunter && p.age >= 16 && bow(world, p) == null) v = 22f
                } else {
                    val fighter = p.skill(Skill.ATHLETICS).level >= 3 || p.personality.agreeableness < -0.2f
                    if (fighter && weapon(world, p) == null) v = 10f
                }
                ThingCat.ARMOUR -> if (p.age >= 13) {
                    val cur = worn(world, p, k.slot!!)
                    val curA = if (cur == null) 0f else cur.kind.armor * (0.6f + 0.8f * cur.effective)
                    val newA = k.armor * (0.6f + 0.8f * t.effective)
                    val exposed = p.skill(Skill.HUNTING).level >= 1 || p.skill(Skill.ATHLETICS).level >= 3 || world.animals.any { it.species.predator }
                    if (cur == null) v = (if (exposed) 24f else 12f) + newA * 40f
                    else if (newA > curA * 1.25f && newA - curA > 0.02f) v = 8f + (newA - curA) * 60f
                    if (cur != null && cur.kind.cat == ThingCat.CLOTHING && k.warmth < cur.kind.warmth * 0.5f && k.armor < 0.15f) v = 0f
                }
                ThingCat.JEWELRY -> if (p.age >= 4 && worn(world, p, k.slot!!) == null)
                    v = 9f + k.beauty * 6f + 8f * max(0f, p.personality.openness) + 6f * max(0f, p.personality.extraversion)
                ThingCat.DECOR, ThingCat.FURNITURE -> {}
                ThingCat.TOY -> if (p.age >= max(3, k.minAge) && Inventory.free(world, p) > 0 && Inventory.things(world, p).none { it.kind.cat == ThingCat.TOY })
                    v = 7f + 6f * k.joy + (if (p.age < 13) 8f else 0f)
            }
            if (v <= 0f) continue
            if (!Inventory.canTake(world, p, t)) continue
            v -= world.dist(p.tile, t.tile) * 0.25f
            if (v > bestV) { bestV = v; best = t }
        }
        return best
    }

    /** The first items settlers arrive with: made by real craftspeople in their home town. */
    fun startingKit(world: World) {
        val realm = world.realm
        val year = realm.historyYears
        val rng = world.rng
        val col = realm.colony(realm.playerColony) ?: return
        val origin = realm.colony(col.parent)
        val coldStart = world.climate < 8f
        for (p in world.people) {
            val f = realm.fig(p.figureId) ?: continue
            val kit = ArrayList<ThingKind>()
            kit += ThingKind.SHIRT; kit += ThingKind.TROUSERS; kit += ThingKind.SHOES
            if (coldStart || rng.nextFloat() < 0.4f) kit += ThingKind.COAT
            if (rng.nextFloat() < 0.4f) kit += ThingKind.HAT
            if (rng.nextFloat() < 0.28f) kit += ThingKind.BRACELET
            if (rng.nextFloat() < 0.22f) kit += if (p.female) ThingKind.BEAD_NECKLACE else ThingKind.BRACELET
            if (p.female && rng.nextFloat() < 0.2f) kit += ThingKind.EARRINGS
            if (world.people.indexOf(p) % 3 == 0) kit += ThingKind.SCISSORS
            when (f.occupation) {
                Occupation.WOODCUTTER, Occupation.BUILDER -> kit += if (f.occupation == Occupation.WOODCUTTER) ThingKind.AXE else ThingKind.HAMMER
                Occupation.MINER -> kit += ThingKind.PICKAXE
                Occupation.FARMER, Occupation.FORAGER, Occupation.FISHER -> kit += ThingKind.SICKLE
                Occupation.COOK -> kit += ThingKind.KNIFE
                Occupation.HEALER -> kit += ThingKind.SCALPEL
                Occupation.SMITH -> kit += ThingKind.HAMMER
                Occupation.SOLDIER -> kit += if (rng.nextBoolean()) ThingKind.SWORD else ThingKind.SPEAR
                Occupation.HUNTER -> {
                    kit += if (rng.nextBoolean()) ThingKind.SPEAR else ThingKind.DAGGER
                    kit += ThingKind.KNIFE
                    if (rng.nextFloat() < 0.7f) kit += ThingKind.BOW
                    if (rng.nextFloat() < 0.5f) kit += ThingKind.LEATHER_JERKIN
                    if (rng.nextFloat() < 0.35f) kit += ThingKind.LEATHER_BOOTS
                }
                else -> {}
            }
            for (k in kit) {
                val th = madeInHistory(world, k, p, f, origin)
                th.owner = p.id
                p.gear.add(th.id)
            }
        }
        // Shared tools for the storage area: a spare axe and pickaxe and two mops.
        val store = world.tiles.indices.filter { world.tiles[it].stockpile }
        if (store.isNotEmpty()) {
            val any = world.people.firstOrNull()
            val anyFig = any?.let { realm.fig(it.figureId) }
            if (any != null && anyFig != null) {
                for (k in listOf(ThingKind.AXE, ThingKind.PICKAXE, ThingKind.MOP, ThingKind.MOP)) {
                    val th = madeInHistory(world, k, any, anyFig, origin)
                    th.owner = -1
                    th.wear = (th.wear * 0.5f)
                    world.dropThingNear(th, store[world.rng.nextInt(store.size)])
                }
            }
        }
        // Every band that sets out brings someone who can hunt: the likeliest hand is given a bow and a blade.
        if (world.people.none { Gear.bow(world, it) != null }) {
            val pick = world.people.filter { it.age in 16..55 && it.body.manipulation > 0.8f }
                .maxByOrNull { (if (realm.fig(it.figureId)?.occupation == Occupation.HUNTER) 6 else 0) + it.skill(Skill.ATHLETICS).level + world.rng.nextFloat() * 3f }
            val f = pick?.let { realm.fig(it.figureId) }
            if (pick != null && f != null) {
                val extra = arrayListOf(ThingKind.BOW, ThingKind.SPEAR)
                if (pick.gear.none { id -> world.thing(id)?.kind == ThingKind.KNIFE }) extra += ThingKind.KNIFE
                for (k in extra) { val th = madeInHistory(world, k, pick, f, origin); th.owner = pick.id; pick.gear.add(th.id) }
                val hs = pick.skill(Skill.HUNTING)
                if (hs.level < 3) { hs.level = 3; hs.xp = 0f }
            }
        }
    }

    /** Make an old belonging, credited to a real craftsperson from the home colony's past (or to the owner or kin). */
    private fun madeInHistory(world: World, k: ThingKind, owner: Person, ownerFig: HFigure, origin: HColony?): Thing {
        val realm = world.realm
        val rng = world.rng
        val histEnd = realm.historyYears
        val trades: Set<Occupation> = when (k.cat) {
            ThingCat.CLOTHING -> setOf(Occupation.WEAVER, Occupation.CRAFTER)
            ThingCat.ARMOUR -> setOf(Occupation.HUNTER, Occupation.CRAFTER)
            ThingCat.WEAPON -> if (k.ranged) setOf(Occupation.HUNTER, Occupation.CRAFTER) else setOf(Occupation.SMITH)
            ThingCat.TOOL -> setOf(Occupation.SMITH)
            ThingCat.TOY -> setOf(Occupation.CRAFTER)
            ThingCat.JEWELRY -> setOf(Occupation.CRAFTER, Occupation.SMITH)
            else -> setOf(Occupation.CRAFTER)
        }
        val town = origin?.id ?: ownerFig.colony
        // A craftsperson who really lived in the owner's home town and was grown by the time of making.
        val pool = realm.figures.filter { f -> f.occupation in trades && f.colony == town &&
            (f.alive || f.died >= histEnd - 15) && f.born + 16 <= histEnd - 1 }
        val kin = realm.kinIds(ownerFig).mapNotNull { realm.fig(it) }.filter { it.born + 16 < histEnd && (it.alive || it.died >= histEnd - 15) }
        val maker: HFigure? = when {
            rng.nextFloat() < 0.35f && k.cat == ThingCat.CLOTHING -> (kin.filter { it.female } + listOf(ownerFig)).randomOrNull(rng)
            pool.isNotEmpty() -> pool[rng.nextInt(pool.size)]
            else -> ownerFig
        }
        val lastYear = min(histEnd - 1, maker?.let { if (it.alive) histEnd else it.died } ?: histEnd - 1)
        val firstYear = max((maker?.born ?: 0) + 16, histEnd - 14)
        val made = if (lastYear >= firstYear) firstYear + rng.nextInt(lastYear - firstYear + 1) else histEnd - 1
        val q = clamp(0.16f + 0.036f * (maker?.let { realm.skillOfFigure(it) } ?: 3) + (rng.nextFloat() - 0.5f) * 0.26f, 0.08f, 0.95f)
        val th = Thing(world.nextThing++, k, q, maker?.name ?: owner.fullName, if (maker?.id == owner.figureId) owner.id else -1, maker?.id ?: -1, made, rng.nextInt(DAYS_PER_YEAR))
        th.wear = clamp(0.02f + (histEnd - made) * 0.015f + rng.nextFloat() * 0.08f, 0f, 0.4f)
        th.origin = origin?.name ?: ""
        world.things[th.id] = th
        if (maker != null) {
            val art = realm.makeArtifact(k, th, maker, made, origin ?: realm.colony(maker.colony))
            th.artifact = art.id
        }
        return th
    }
}

private fun <T> List<T>.randomOrNull(rng: java.util.Random): T? = if (isEmpty()) null else this[rng.nextInt(size)]
