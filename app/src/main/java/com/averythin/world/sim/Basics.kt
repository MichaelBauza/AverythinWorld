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
    NONE(""), CHOP("Chop"), HARVEST("Harvest"), MINE("Mine")
}

class Tile(var terrain: Terrain) : Serializable {
    var feature: Feature = Feature.NONE
    var berries: Int = 0
    var regrow: Int = 0
    var designation: Designation = Designation.NONE
    var reservedBy: Int = -1
    val passable: Boolean get() = terrain.passable && !feature.blocks

    companion object { private const val serialVersionUID = 1L }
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
    FORAGING("Foraging"), WOODCUTTING("Woodcutting"), MINING("Mining"), SOCIAL("Social"), ATHLETICS("Athletics"), MEDICINE("Medicine")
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

enum class CarryKind(val label: String) { NONE(""), FOOD("berries"), WOOD("wood"), STONE("stone") }

class LogEntry(val tick: Long, val text: String) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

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
