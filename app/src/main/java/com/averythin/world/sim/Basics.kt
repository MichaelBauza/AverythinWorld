package com.averythin.world.sim

import java.io.Serializable

const val MAP_W = 64
const val MAP_H = 64
const val LEVELS = 21                 // ten below, ground, ten above
const val GROUND = 10                 // array offset of level 0
const val LEVEL_TILES = MAP_W * MAP_H
const val TOTAL_TILES = LEVELS * LEVEL_TILES
const val MIN_Z = -GROUND
const val MAX_Z = LEVELS - 1 - GROUND
const val TICKS_PER_HOUR = 60
const val TICKS_PER_DAY = 1440
const val DAYS_PER_SEASON = 10
const val FIRE_RADIUS = 4.5f

enum class Terrain(val passable: Boolean, val label: String) {
    GRASS(true, "Grass"),
    DIRT(true, "Dirt"),
    SAND(true, "Sand"),
    WATER(false, "Water"),
    ROCKY(true, "Rocky ground"),
    AIR(false, "Open air")
}

/** What fills a cell of the 3D world. Everything above the surface is AIR; below it is earth. */
enum class Cell(val label: String, val solid: Boolean, val mineable: Boolean) {
    AIR("Open air", false, false),
    OPEN("Cavity", false, false),
    DIRT("Soil", true, true),
    ROCK("Rock", true, true),
    IRON_ORE("Iron ore", true, true),
    COAL("Coal", true, true),
    SAND("Sand", true, true),
    GEMS("Gems", true, true),
    WATER("Water", true, false)
}

enum class Feature(val label: String, val blocks: Boolean) {
    NONE("", false),
    TREE("Tree", true),
    BUSH("Berry bush", false),
    BOULDER("Boulder", true),
    CAMPFIRE("Campfire", true)
}

enum class Designation(val label: String) {
    NONE(""), CHOP("Chop"), HARVEST("Harvest"), MINE("Mine"), DECONSTRUCT("Remove"), DIG("Dig sand"), DIG_DOWN("Dig down"), GRAVE("Dig grave"), HAUL("Haul")
}

/** What a farm plot grows. */
enum class Crop(val label: String, val yields: CarryKind, val days: Float, val perPlot: Int,
                val spring: Float, val summer: Float, val autumn: Float, val winter: Float, val hardy: Boolean, val note: String) {
    GRAIN("Grain", CarryKind.GRAIN, 7f, 6, 1f, 1.25f, 0.6f, 0f, false, "Likes spring and summer. Frost kills young plants."),
    TOBACCO("Tobacco", CarryKind.LEAF, 8f, 4, 0.6f, 1.45f, 0.4f, 0f, false, "Loves summer heat. Frost kills young plants."),
    FLAX("Flax", CarryKind.FIBRE, 6f, 6, 1.2f, 1f, 0.5f, 0f, false, "Quick in spring. Frost kills young plants."),
    ROOTS("Roots", CarryKind.FOOD, 6f, 7, 0.9f, 1f, 0.9f, 0.12f, true, "Hardy food crop: survives frost, grows slowly even in winter."),
    POPPY("Poppy", CarryKind.POPPY, 7f, 4, 1.1f, 1.2f, 0.4f, 0f, false, "Seed pods that give opium for laudanum, a strong painkiller and a dangerous habit. Frost kills young plants."),
    COCA("Coca", CarryKind.COCA, 8f, 4, 1.0f, 1.2f, 0.4f, 0f, false, "Leaves that lift the spirits and chase off weariness. Processed, they become a far stronger stimulant. Frost kills young plants."),
    HEMP("Hemp", CarryKind.HEMP, 7f, 5, 1.0f, 1.3f, 0.5f, 0f, false, "Hardy, quick plant whose buds calm the nerves when smoked. Pressed into hashish it is much stronger. Frost kills young plants.");

    fun rate(s: Season): Float = when (s) { Season.SPRING -> spring; Season.SUMMER -> summer; Season.AUTUMN -> autumn; Season.WINTER -> winter }
}

/** Things people can build. Floors sit under other things; everything else occupies the tile. */
enum class Structure(
    val label: String,
    val wood: Int,
    val stone: Int,
    val work: Int,
    val blocks: Boolean,
    val beauty: Float,
    val isFloor: Boolean,
    val desc: String
) {
    WALL_WOOD("Wood wall", 3, 0, 100, true, 0f, false, "Walls and doors enclose rooms. Rooms keep out rain and hold heat."),
    WALL_STONE("Stone wall", 0, 4, 150, true, 0.6f, false, "Sturdier and nicer than wood."),
    DOOR("Door", 3, 0, 90, false, 0f, false, "Lets people through a wall. Tap it to lock it, hold it open or leave it automatic."),
    FLOOR("Wood floor", 1, 0, 35, false, 0.6f, true, "Makes rooms nicer and walking faster."),
    BED("Bed", 6, 0, 130, false, 1f, false, "A real bed. Each person claims one. Private bedrooms are best."),
    TABLE("Table", 5, 0, 110, true, 1f, false, "People enjoy eating at a table."),
    STOOL("Stool", 2, 0, 50, false, 0.4f, false, "A place to sit. Adds a little comfort to a room."),
    CRATE("Storage box", 5, 0, 90, false, 0.2f, false, "A box that holds up to 30 tools, clothes, weapons and toys. Haulers fill it."),
    TORCH("Torch", 1, 0, 40, false, 0.2f, false, "Lights up the dark from dusk to dawn. Walls and people cast shadows against it."),
    STAIRS("Stairs", 5, 2, 120, false, 0.3f, false, "Joins this floor to the one above. Build them on a floor with open air overhead."),
    LADDER("Ladder", 3, 0, 70, false, 0f, false, "A cheap, slow way up to the floor above."),
    STOVE("Stove", 2, 6, 150, true, 0f, false, "Cooks berries into meals. Needs a cook."),
    HEARTH("Hearth", 0, 8, 150, true, 1.5f, false, "Warms the room it is in."),
    WORKBENCH("Crafting table", 6, 0, 140, true, 0f, false, "Tap it to choose what to make: clubs, bows, statuettes, and games, toys and instruments for fun."),
    FORGE("Forge", 2, 10, 220, true, 0f, false, "Smelts ore into iron and forges tools and weapons."),
    KILN("Glass kiln", 0, 8, 200, true, 0f, false, "Melts sand into glass and blows it into vessels."),
    LOOM("Loom", 6, 0, 160, true, 0f, false, "Weaves flax into cloth and sews clothing."),
    BREWERY("Brewing vat", 7, 0, 130, true, 0f, false, "Ferments grain into ale."),
    CURING_RACK("Curing rack", 4, 0, 90, true, 0f, false, "Cures tobacco leaf into cigars and cigarettes."),
    TANNING_RACK("Tanning rack", 5, 0, 110, true, 0f, false, "Tans hides and pelts, and sews leather armour and furs."),
    RESEARCH_TABLE("Research table", 6, 2, 150, true, 0f, false, "Scientists study here, one technology at a time (you choose which), and craft instruments."),
    DRUG_STATION("Drug station", 5, 3, 160, true, 0f, false, "Presses and steeps raw plants into potent, valuable doses. Needs Pharmacology research."),
    LAMP("Lamp", 2, 4, 70, false, 0.5f, false, "A steady electric light that burns all night without fuel. Needs Electricity research."),
    CHIMNEY("Chimney", 0, 6, 120, true, 0.2f, false, "A stone flue through the ceiling. Smoke and foul air rise up it to the space above, and fresh air drifts down. Needs open space overhead: dig the rock out first."),
    MASON_BENCH("Stone craft table", 2, 8, 150, true, 0f, false, "Cuts stone into tombstones and grave borders."),
    CART("Caravan cart", 12, 0, 160, true, 0f, false, "A sturdy cart. Tap it to plan a caravan: who goes, where, and what rides in the cart.");

    val isBench: Boolean get() = ordinal >= WORKBENCH.ordinal && this != CHIMNEY && this != CART
}

class Tile(var terrain: Terrain) : Serializable {
    var feature: Feature = Feature.NONE
    var berries: Int = 0
    var regrow: Int = 0
    var designation: Designation = Designation.NONE
    var reservedBy: Int = -1

    var structure: Structure? = null
    var floored: Boolean = false
    var blueprint: Structure? = null
    var buildProgress: Float = 0f
    var matWood: Int = 0
    var matStone: Int = 0
    var owner: Int = -1             // bed owner

    var vein: Boolean = false       // a boulder holding iron ore
    var crop: Crop? = null          // farm plot
    var cropGrowth: Float = -1f     // -1 = bare, 0..1 growing, 1 = ripe
    var thing: Int = -1             // a crafted object lying here (id in World.things)
    var carcass: Carcass? = null    // a dead animal lying here

    // Who built what stands here, how well, and when.
    var builtBy: String = ""
    var builtById: Int = -1
    var builtQuality: Float = 0.5f
    var builtYear: Int = 0

    var item: CarryKind = CarryKind.NONE
    var itemCount: Int = 0
    var itemQuality: Float = 0.5f   // for meals
    var stockpile: Boolean = false
    var refuse: Int = 0             // StoreGroup bits this storage tile will not take (0 = takes everything)
    var room: Int = -1              // room id, -1 = outdoors

    var cell: Cell = Cell.AIR
    var link: Int = -1              // the other end of stairs or a ladder (tile index on the next level)
    var surface: Boolean = false    // a walkable top of the ground: grass, sand, mountain slopes
    var water: Boolean = false      // flooded: an open cell filled with water
    var floodOk: Boolean = false    // the player confirmed digging here despite the water warning
    var doorMode: Int = 0           // doors: 0 automatic, 1 locked, 2 held open

    // Grime: dirt tracked indoors, blood, spilled liquids and fire.
    var filth: Float = 0f           // 0..1 dirt on a floor
    var gore: Float = 0f            // 0..1 blood
    var liq: Int = 0                // Liquid ordinal lying here (0 = none)
    var wet: Float = 0f             // 0..1 how much liquid
    var fire: Int = 0               // ticks of burning left
    var burn: Float = 0f            // how long a wooden structure here has been in the fire
    val liquid: Liquid get() = Liquid.values()[liq.coerceIn(0, Liquid.values().size - 1)]

    // Zones the player paints (ZoneType ordinal), who a room zone is for, and a body lying here (person id + 1).
    var zone: Int = 0
    var zoneOwn: Int = 0            // room zone: assigned person id + 1
    var zoneFam: String? = null     // room zone: assigned family (last name)
    var corpse: Int = 0
    var urgent: Boolean = false     // a planned build the player has put first
    val grimy: Boolean get() = filth > 0.01f || gore > 0.01f || wet > 0.01f || fire > 0

    val passable: Boolean get() {
        if (water || cell.solid || feature.blocks || structure?.blocks == true) return false
        if (doorMode == 1 && structure == Structure.DOOR) return false
        return if (terrain == Terrain.AIR) (floored || link >= 0) else terrain.passable
    }
    /** A tile that is blocked only by a tree: its trunk is at the centre, so the corners beside it are free to walk past. */
    val trunkOnly: Boolean get() = feature == Feature.TREE && !water && !cell.solid && structure?.blocks != true && !passable
    val isStairLike: Boolean get() = structure == Structure.STAIRS || structure == Structure.LADDER || structure == Structure.CHIMNEY
    val isWallLike: Boolean get() = structure == Structure.WALL_WOOD || structure == Structure.WALL_STONE || structure == Structure.DOOR

    companion object { private const val serialVersionUID = 6L }
}

/** An enclosed area bounded by walls and doors. Recomputed when building changes. */
class Room(val id: Int) : Serializable {
    val tiles = ArrayList<Int>()
    var beds = 0
    var tables = 0
    var stoves = 0
    var hearths = 0
    var stools = 0
    var benches = 0
    var floorShare = 0f
    var stoneShare = 0f
    var score = 0f
    var role = "Room"

    val quality: String get() = when {
        score < 10 -> "Awful"
        score < 25 -> "Dull"
        score < 45 -> "Decent"
        score < 65 -> "Nice"
        else -> "Impressive"
    }

    companion object { private const val serialVersionUID = 3L }
}

enum class Season(val label: String, val baseTemp: Float) {
    SPRING("Spring", 13f), SUMMER("Summer", 23f), AUTUMN("Autumn", 11f), WINTER("Winter", -3f)
}

enum class Weather(val label: String, val tempMod: Float, val wet: Boolean) {
    CLEAR("Clear", 0f, false),
    CLOUDY("Cloudy", -1.5f, false),
    RAIN("Rain", -3f, true),
    STORM("Storm", -5f, true),
    SNOW("Snow", -4f, false)
}

enum class Need(val label: String) {
    HUNGER("Food"), ENERGY("Energy"), SOCIAL("Company"), FUN("Fun"), WARMTH("Warmth"), HYGIENE("Hygiene")
}

enum class Emotion(val label: String) {
    JOY("Joy"), SADNESS("Sadness"), ANGER("Anger"), FEAR("Fear"), STRESS("Stress")
}

enum class Skill(val label: String) {
    FORAGING("Foraging"), WOODCUTTING("Woodcutting"), MINING("Mining"), CONSTRUCTION("Building"),
    COOKING("Cooking"), SOCIAL("Social"), ATHLETICS("Athletics"), MEDICINE("Medicine"),
    FARMING("Farming"), SMITHING("Smithing"), CARPENTRY("Carpentry"), TAILORING("Tailoring"),
    BREWING("Brewing & curing"), GLASSWORK("Glasswork"), HUNTING("Hunting"), SCIENCE("Science")
}

/** Medical procedures. minSkill = Medicine level needed; auto = healers do it without being asked. */
enum class Procedure(val label: String, val minSkill: Int, val difficulty: Float, val ticks: Int, val auto: Boolean) {
    TEND("Bandage wounds", 0, 0f, 30, true),
    STITCH("Stitch wounds", 3, 0.15f, 50, true),
    SET_BONE("Set broken bone", 2, 0.1f, 45, true),
    SURGERY("Organ surgery", 6, 0.45f, 120, false),
    AMPUTATE("Amputate", 4, 0.25f, 90, false)
}

class PlannedProcedure(val patient: Int, val procedure: Procedure, val part: BodyPart?) : Serializable {
    var doctor = -1
    companion object { private const val serialVersionUID = 1L }
}

enum class Passion(val label: String, val learn: Float) {
    NONE("", 0.6f), INTERESTED("Interested", 1.0f), PASSIONATE("Passionate", 1.5f)
}

enum class CarryKind(val label: String, val stackMax: Int, val value: Int = 1) {
    NONE("", 0), FOOD("berries and roots", 40), WOOD("wood", 50), STONE("stone", 50), MEAL("meals", 30, 4),
    ORE("iron ore", 50, 3), IRON("iron", 40, 8), SAND("sand", 50, 1), GLASS("glass", 30, 7),
    GRAIN("grain", 50, 2), LEAF("tobacco leaf", 40, 3), FIBRE("flax", 50, 2), CLOTH("cloth", 40, 6),
    ALE("ale", 30, 5), CIGAR("cigars", 30, 12), CIGARETTE("cigarettes", 40, 2),
    COAL("coal", 50, 2), GEM("gems", 20, 30), POPPY("poppy pods", 40, 4), LAUDANUM("laudanum", 20, 16),
    MEAT("raw meat", 40, 3), HIDE("hides", 30, 4), PELT("pelts", 30, 8), LEATHER("leather", 30, 8), FUR("cured fur", 30, 14),
    COCA("coca leaves", 40, 4), COCAINE("cocaine", 20, 22), HEMP("hemp buds", 40, 3), HASHISH("hashish", 20, 14),
    GARBAGE("rubbish", 20, 0),
    TOMBSTONE("tombstones", 10, 12), CROSS("wooden crosses", 10, 4), BORDER_WOOD("wooden grave borders", 20, 2),
    BORDER_STONE("stone grave borders", 20, 5), FLOWERS("flowers", 30, 1)
}

/** What a storage plot can be told to take or refuse. */
enum class StoreGroup(val label: String, val kinds: List<CarryKind>) {
    FOOD("Food", listOf(CarryKind.FOOD, CarryKind.MEAL, CarryKind.MEAT, CarryKind.GRAIN)),
    WOOD("Wood", listOf(CarryKind.WOOD)),
    STONE("Stone & coal", listOf(CarryKind.STONE, CarryKind.COAL)),
    METAL("Ore & iron", listOf(CarryKind.ORE, CarryKind.IRON)),
    GLASS("Sand & glass", listOf(CarryKind.SAND, CarryKind.GLASS)),
    CLOTH("Flax & cloth", listOf(CarryKind.FIBRE, CarryKind.CLOTH)),
    HIDES("Hides & leather", listOf(CarryKind.HIDE, CarryKind.PELT, CarryKind.LEATHER, CarryKind.FUR)),
    DRINK("Ale, smokes & tinctures", listOf(CarryKind.ALE, CarryKind.CIGAR, CarryKind.CIGARETTE, CarryKind.LEAF, CarryKind.POPPY, CarryKind.LAUDANUM, CarryKind.COCA, CarryKind.COCAINE, CarryKind.HEMP, CarryKind.HASHISH)),
    GEMS("Gems", listOf(CarryKind.GEM)),
    GOODS("Tools, clothes & toys", emptyList());

    val bit: Int get() = 1 shl ordinal

    companion object {
        private val byKind = HashMap<CarryKind, StoreGroup>().also { m -> for (g in values()) for (k in g.kinds) m[k] = g }
        fun of(k: CarryKind): StoreGroup? = byKind[k]
        val ALL: Int = values().fold(0) { a, g -> a or g.bit }
    }
}

/** A dead animal lying where it fell, waiting for someone to butcher it. */
class Carcass(val species: Species, val tick: Long, val by: String, val how: String) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

enum class LogKind { GENERAL, COMBAT, TALK, BODY, SOCIAL, WORK, WORLD }

class LogEntry(val tick: Long, val text: String, val kind: LogKind = LogKind.GENERAL) : Serializable {
    companion object { private const val serialVersionUID = 3L }
}

/** Short-lived text over the map (combat hits, misses, injuries). Not saved. */
class Floater(val x: Float, val y: Float, val text: String, val color: Int, val until: Long)

fun clamp(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v
/** Tile index on the ground level (z = 0). */
fun idx(x: Int, y: Int): Int = GROUND * LEVEL_TILES + y * MAP_W + x
fun idx(x: Int, y: Int, z: Int): Int = (z + GROUND) * LEVEL_TILES + y * MAP_W + x
fun ix(i: Int): Int = i % MAP_W
fun iy(i: Int): Int = (i / MAP_W) % MAP_H
fun iz(i: Int): Int = i / LEVEL_TILES - GROUND
fun onLevel(i: Int, z: Int): Int = idx(ix(i), iy(i), z)
fun inZ(z: Int): Boolean = z in MIN_Z..MAX_Z
fun inMap(x: Int, y: Int): Boolean = x in 0 until MAP_W && y in 0 until MAP_H

fun timeString(tick: Long): String {
    val m = (tick % TICKS_PER_DAY).toInt()
    val h = m / 60
    val mm = m % 60
    return String.format("%02d:%02d", h, mm)
}
