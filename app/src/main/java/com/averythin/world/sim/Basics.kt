package com.averythin.world.sim

import java.io.Serializable

const val MAP_W = 64
const val MAP_H = 64
const val TICKS_PER_HOUR = 60
const val TICKS_PER_DAY = 1440
const val DAYS_PER_SEASON = 10
const val FIRE_RADIUS = 4.5f

enum class Terrain(val passable: Boolean, val label: String) {
    GRASS(true, "Grass"),
    DIRT(true, "Dirt"),
    SAND(true, "Sand"),
    WATER(false, "Water"),
    ROCKY(true, "Rocky ground")
}

enum class Feature(val label: String, val blocks: Boolean) {
    NONE("", false),
    TREE("Tree", true),
    BUSH("Berry bush", false),
    BOULDER("Boulder", true),
    CAMPFIRE("Campfire", true)
}

enum class Designation(val label: String) {
    NONE(""), CHOP("Chop"), HARVEST("Harvest"), MINE("Mine"), DECONSTRUCT("Remove")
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
    DOOR("Door", 3, 0, 90, false, 0f, false, "Lets people through a wall."),
    FLOOR("Wood floor", 1, 0, 35, false, 0.6f, true, "Makes rooms nicer and walking faster."),
    BED("Bed", 6, 0, 130, false, 1f, false, "A real bed. Each person claims one. Private bedrooms are best."),
    TABLE("Table", 5, 0, 110, true, 1f, false, "People enjoy eating at a table."),
    STOOL("Stool", 2, 0, 50, false, 0.4f, false, "A place to sit. Adds a little comfort to a room."),
    STOVE("Stove", 2, 6, 150, true, 0f, false, "Cooks berries into meals. Needs a cook."),
    HEARTH("Hearth", 0, 8, 150, true, 1.5f, false, "Warms the room it is in.")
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

    var item: CarryKind = CarryKind.NONE
    var itemCount: Int = 0
    var itemQuality: Float = 0.5f   // for meals
    var stockpile: Boolean = false
    var room: Int = -1              // room id, -1 = outdoors

    val passable: Boolean get() = terrain.passable && !feature.blocks && structure?.blocks != true
    val isWallLike: Boolean get() = structure == Structure.WALL_WOOD || structure == Structure.WALL_STONE || structure == Structure.DOOR

    companion object { private const val serialVersionUID = 3L }
}

/** An enclosed area bounded by walls and doors. Recomputed when building changes. */
class Room(val id: Int) : Serializable {
    val tiles = ArrayList<Int>()
    var beds = 0
    var tables = 0
    var stoves = 0
    var hearths = 0
    var stools = 0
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

    companion object { private const val serialVersionUID = 2L }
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
    COOKING("Cooking"), SOCIAL("Social"), ATHLETICS("Athletics"), MEDICINE("Medicine")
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

enum class CarryKind(val label: String, val stackMax: Int) {
    NONE("", 0), FOOD("berries", 40), WOOD("wood", 50), STONE("stone", 50), MEAL("meals", 30)
}

enum class LogKind { GENERAL, COMBAT, TALK, BODY, SOCIAL, WORK, WORLD }

class LogEntry(val tick: Long, val text: String, val kind: LogKind = LogKind.GENERAL) : Serializable {
    companion object { private const val serialVersionUID = 3L }
}

/** Short-lived text over the map (combat hits, misses, injuries). Not saved. */
class Floater(val x: Float, val y: Float, val text: String, val color: Int, val until: Long)

fun clamp(v: Float, lo: Float, hi: Float): Float = if (v < lo) lo else if (v > hi) hi else v
fun idx(x: Int, y: Int): Int = y * MAP_W + x
fun ix(i: Int): Int = i % MAP_W
fun iy(i: Int): Int = i / MAP_W
fun inMap(x: Int, y: Int): Boolean = x in 0 until MAP_W && y in 0 until MAP_H

fun timeString(tick: Long): String {
    val m = (tick % TICKS_PER_DAY).toInt()
    val h = m / 60
    val mm = m % 60
    return String.format("%02d:%02d", h, mm)
}
