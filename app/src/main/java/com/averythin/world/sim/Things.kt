package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/** Where a piece of clothing sits on the body. */
enum class Slot(val label: String) { HEAD("Head"), BODY("Body"), OUTER("Outer layer"), LEGS("Legs"), FEET("Feet"), ARMOUR("Armour"), HELM("Helm"), NECK("Neck"), EARS("Ears"), WRIST("Wrist") }

enum class ThingCat(val label: String) { TOOL("Tool"), WEAPON("Weapon"), CLOTHING("Clothing"), DECOR("Decoration"), ARMOUR("Armour"), TOY("Toy or instrument"), JEWELRY("Jewelry"), FURNITURE("Furniture") }

/**
 * Everything a person can make that stays a single, individual object.
 * [skills] are the skills a tool helps with; [warmth] is clothing insulation;
 * [power] is how hard a weapon hits; [injury] is the wound it leaves.
 */
enum class ThingKind(
    val label: String,
    val material: String,
    val cat: ThingCat,
    val base: Int,
    val skills: List<Skill> = emptyList(),
    val slot: Slot? = null,
    val warmth: Float = 0f,
    val beauty: Float = 0f,
    val power: Float = 0f,
    val injury: InjuryType = InjuryType.BRUISE,
    val swing: String = "swings",
    val strike: String = "strikes",
    val armor: Float = 0f,
    val ranged: Boolean = false,
    val joy: Float = 0f,           // how much fun an hour with it is worth
    val music: Boolean = false,    // heard by everyone nearby
    val players: Int = 1,          // 2+ means it is best with company
    val minAge: Int = 0,
    val seat: Float = 0f,          // comfort of sitting on it; 0 means it is not a seat
    val throne: Boolean = false,
    val crib: Boolean = false      // a baby sleeps safer in one
) {
    AXE("axe", "iron", ThingCat.TOOL, 22, listOf(Skill.WOODCUTTING)),
    PICKAXE("pickaxe", "iron", ThingCat.TOOL, 26, listOf(Skill.MINING)),
    HAMMER("hammer", "iron", ThingCat.TOOL, 18, listOf(Skill.CONSTRUCTION, Skill.SMITHING, Skill.CARPENTRY)),
    SICKLE("sickle", "iron", ThingCat.TOOL, 16, listOf(Skill.FARMING, Skill.FORAGING)),
    KNIFE("kitchen knife", "iron", ThingCat.TOOL, 14, listOf(Skill.COOKING, Skill.TAILORING, Skill.HUNTING)),
    SCALPEL("scalpel", "iron", ThingCat.TOOL, 30, listOf(Skill.MEDICINE)),
    SCISSORS("scissors", "iron", ThingCat.TOOL, 16),

    CLUB("club", "oak", ThingCat.WEAPON, 8, power = 1.5f, injury = InjuryType.CRUSH, swing = "swings a club at", strike = "clubs"),
    DAGGER("dagger", "iron", ThingCat.WEAPON, 20, power = 1.5f, injury = InjuryType.STAB, swing = "lunges with a dagger at", strike = "stabs"),
    SPEAR("spear", "ash and iron", ThingCat.WEAPON, 24, power = 1.8f, injury = InjuryType.STAB, swing = "thrusts a spear at", strike = "spears"),
    SWORD("sword", "iron", ThingCat.WEAPON, 60, power = 2.2f, injury = InjuryType.CUT, swing = "slashes with a sword at", strike = "cuts"),
    BOW("bow", "ash", ThingCat.WEAPON, 32, power = 0.8f, injury = InjuryType.STAB, swing = "lashes with a bow at", strike = "whips", ranged = true),

    SHIRT("shirt", "linen", ThingCat.CLOTHING, 12, slot = Slot.BODY, warmth = 0.08f, beauty = 0.6f, armor = 0.02f),
    TROUSERS("trousers", "linen", ThingCat.CLOTHING, 12, slot = Slot.LEGS, warmth = 0.08f, beauty = 0.4f, armor = 0.02f),
    SHOES("shoes", "linen", ThingCat.CLOTHING, 10, slot = Slot.FEET, warmth = 0.05f, beauty = 0.3f),
    HAT("hat", "linen", ThingCat.CLOTHING, 6, slot = Slot.HEAD, warmth = 0.04f, beauty = 0.5f),
    COAT("coat", "linen", ThingCat.CLOTHING, 28, slot = Slot.OUTER, warmth = 0.18f, beauty = 0.8f, armor = 0.04f),

    LEATHER_JERKIN("jerkin", "leather", ThingCat.ARMOUR, 26, slot = Slot.ARMOUR, warmth = 0.12f, beauty = 0.5f, armor = 0.30f),
    FUR_MANTLE("mantle", "fur", ThingCat.ARMOUR, 48, slot = Slot.ARMOUR, warmth = 0.30f, beauty = 1.5f, armor = 0.20f),
    LEATHER_CAP("cap", "leather", ThingCat.ARMOUR, 14, slot = Slot.HELM, warmth = 0.05f, beauty = 0.3f, armor = 0.22f),
    LEATHER_BOOTS("boots", "leather", ThingCat.ARMOUR, 20, slot = Slot.FEET, warmth = 0.09f, beauty = 0.4f, armor = 0.10f),

    BEAD_NECKLACE("necklace", "glass bead", ThingCat.JEWELRY, 30, slot = Slot.NECK, beauty = 1.5f),
    GEM_PENDANT("pendant", "gem", ThingCat.JEWELRY, 90, slot = Slot.NECK, beauty = 2.6f),
    EARRINGS("earrings", "iron", ThingCat.JEWELRY, 22, slot = Slot.EARS, beauty = 1.0f),
    BRACELET("bracelet", "woven cloth", ThingCat.JEWELRY, 14, slot = Slot.WRIST, beauty = 0.8f),

    GLASS_VASE("glass vase", "glass", ThingCat.DECOR, 40, beauty = 2.2f),
    GOBLET("goblet", "glass", ThingCat.DECOR, 22, beauty = 1.2f),
    STATUETTE("statuette", "stone", ThingCat.DECOR, 45, beauty = 2.6f),

    BALL("ball", "", ThingCat.TOY, 10, joy = 1.3f, players = 2),
    TOY_HORSE("toy horse", "wooden", ThingCat.TOY, 12, joy = 1.5f, minAge = 0),
    DICE("set of dice", "", ThingCat.TOY, 8, joy = 1.2f, players = 2, minAge = 8),
    GAME_BOARD("game board", "", ThingCat.TOY, 30, joy = 1.9f, players = 2, minAge = 8),
    FLUTE("flute", "wooden", ThingCat.TOY, 22, joy = 1.5f, music = true, minAge = 8),
    DRUM("drum", "hide", ThingCat.TOY, 28, joy = 1.6f, music = true, players = 2, minAge = 6),
    LUTE("lute", "wooden", ThingCat.TOY, 48, joy = 2.0f, music = true, minAge = 10),

    MAGNIFIER("magnifying glass", "glass and iron", ThingCat.TOOL, 28, listOf(Skill.SCIENCE)),
    MICROSCOPE("microscope", "glass and iron", ThingCat.TOOL, 85, listOf(Skill.SCIENCE)),
    MOP("mop", "wooden", ThingCat.TOOL, 10),

    CHAIR_WOOD("chair", "oak", ThingCat.FURNITURE, 14, beauty = 0.5f, seat = 1.0f),
    CHAIR_STONE("chair", "stone", ThingCat.FURNITURE, 18, beauty = 0.7f, seat = 0.6f),
    CHAIR_IRON("chair", "iron", ThingCat.FURNITURE, 32, beauty = 0.8f, seat = 0.8f),
    THRONE_WOOD("throne", "oak", ThingCat.FURNITURE, 90, beauty = 2.4f, seat = 0.9f, throne = true),
    THRONE_STONE("throne", "stone", ThingCat.FURNITURE, 130, beauty = 3.0f, seat = 0.7f, throne = true),
    THRONE_IRON("throne", "iron", ThingCat.FURNITURE, 200, beauty = 3.6f, seat = 0.8f, throne = true),
    CRIB("crib", "oak", ThingCat.FURNITURE, 40, beauty = 0.4f, crib = true);

    val pair: Boolean get() = this == SHOES || this == TROUSERS || this == LEATHER_BOOTS || this == EARRINGS
    val title: String get() = if (material.isEmpty()) label else "$material $label"
}

fun qualityRank(q: Float): String = when {
    q < 0.12f -> "Awful"
    q < 0.28f -> "Poor"
    q < 0.50f -> "Ordinary"
    q < 0.70f -> "Good"
    q < 0.86f -> "Excellent"
    q < 0.97f -> "Masterwork"
    else -> "Legendary"
}

fun qualityMultiplier(q: Float): Float = 0.3f + 2.2f * q * q

/** One individual made object with a maker, a quality and a value. */
class Thing(
    val id: Int,
    val kind: ThingKind,
    val quality: Float,
    val makerName: String,
    val makerId: Int,          // person id in the player's colony, or -1
    val makerFigure: Int,      // history figure id, or -1
    val year: Int,
    val day: Int
) : Serializable {
    var owner = -1             // person carrying or wearing it
    var tile = -1              // where it lies, when nobody has it
    var placed = false         // set down as decoration: not hauled away
    var wear = 0f              // 0 new .. 1 worn out
    var artifact = -1          // its entry in the realm's list of artifacts
    var kills = 0
    var origin = ""            // for old belongings: where it was made

    val rank: String get() = qualityRank(quality)
    val name: String get() = kind.title

    /** Quality after wear. */
    val effective: Float get() = max(0f, quality * (1f - 0.55f * wear))

    val value: Int get() = max(1, Math.round(kind.base * qualityMultiplier(quality) * (1f - 0.6f * wear)))

    val condition: String get() = when {
        wear < 0.1f -> "like new"
        wear < 0.35f -> "used"
        wear < 0.65f -> "worn"
        wear < 0.9f -> "badly worn"
        else -> "falling apart"
    }

    fun describe(): String = "${rank} ${kind.title}"

    /** "a good iron axe" / "a pair of ordinary linen shoes" */
    fun indefinite(): String {
        val d = describe().lowercase()
        return if (kind.pair) "a pair of $d" else (if (d[0] in "aeiou") "an " else "a ") + d
    }

    companion object { private const val serialVersionUID = 1L }
}

// ==================================================================== world helpers

fun World.thing(id: Int): Thing? = if (id < 0) null else things[id]

fun World.newThing(kind: ThingKind, quality: Float, maker: Person?, makerName: String = maker?.fullName ?: "an unknown hand",
                   makerFigure: Int = maker?.figureId ?: -1, year: Int = this.year, day: Int = dayOfYear): Thing {
    val t = Thing(nextThing++, kind, clamp(quality, 0.02f, 1f), makerName, maker?.id ?: -1, makerFigure, year, day)
    things[t.id] = t
    return t
}

/** A free tile on or near [i] that can hold one object. */
fun World.thingSpot(i: Int, stockOnly: Boolean = false): Int {
    var best = -1; var bestD = Float.MAX_VALUE
    for (j in tiles.indices) {
        val t = tiles[j]
        if (stockOnly && !t.stockpile) continue
        if (!canHoldThing(j)) continue
        val d = dist(i, j) - (if (t.stockpile) 5f else 0f)
        if (d < bestD) { bestD = d; best = j }
    }
    return best
}

const val CRATE_CAP = 30

/** How many made objects are stored in the storage box at [i]. */
fun World.boxCount(i: Int): Int = things.values.count { it.tile == i && it.owner < 0 }

/** How comfortable a seat is on tile [i]: a stool, or a chair or throne set down there. 0 if none. */
fun World.seatAt(i: Int): Float {
    val t = tiles[i]
    if (t.structure == Structure.STOOL) return 1f
    val th = thing(t.thing) ?: return 0f
    return if (th.placed && th.kind.seat > 0f) th.kind.seat * (0.6f + 0.8f * th.effective) else 0f
}

/** Leave [th] lying on tile [j]; the tile remembers one object to show. */
fun World.seatThing(j: Int, th: Thing) {
    if (tiles[j].structure == Structure.CRATE) { if (tiles[j].thing < 0) tiles[j].thing = th.id }
    else tiles[j].thing = th.id
    th.tile = j
}

fun World.canHoldThing(i: Int): Boolean {
    val t = tiles[i]
    if (t.structure == Structure.CRATE) return t.takesThings() && boxCount(i) < CRATE_CAP
    return t.takesThings() && t.passable && t.thing < 0 && t.itemCount == 0 && t.blueprint?.blocks != true && (t.structure == null || t.structure == Structure.STOOL)
}

/** Put a thing down on or near tile [i]. */
fun World.dropThingNear(th: Thing, i: Int) {
    th.owner = -1
    val cx = ix(i); val cy = iy(i); val cz = iz(i)
    for (r in 0..8) for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
        if (!inMap(x, y) || max(kotlin.math.abs(x - cx), kotlin.math.abs(y - cy)) != r) continue
        val j = idx(x, y, cz)
        if (canHoldThing(j)) { seatThing(j, th); return }
    }
    // Nowhere: it lies where it fell, crowding the tile.
    th.tile = i
    if (tiles[i].thing < 0) tiles[i].thing = th.id
}

/** After a thing leaves tile [i], let the tile show another one still stored there, if any. */
fun World.reseat(i: Int, gone: Thing) {
    if (i < 0 || tiles[i].thing != gone.id) return
    tiles[i].thing = if (tiles[i].structure == Structure.CRATE) (things.values.firstOrNull { it !== gone && it.tile == i && it.owner < 0 }?.id ?: -1) else -1
}

fun World.pickUpThing(th: Thing, p: Person) {
    reseat(th.tile, th)
    th.tile = -1
    th.placed = false
    th.owner = p.id
}

fun World.destroyThing(th: Thing) {
    reseat(th.tile, th)
    things.remove(th.id)
    for (p in people) { p.gear.remove(th.id); if (p.carryThing == th.id) p.carryThing = -1 }
}

/** Value of everything made that the colony owns, in coin-equivalents. */
fun World.thingsValue(): Int = things.values.sumOf { it.value }

/** Structure value from its materials, craft and quality. */
fun structureValue(s: Structure, q: Float): Int = max(1, Math.round((s.wood * 2f + s.stone * 3f + s.work / 25f) * qualityMultiplier(q)))

/** Overall rank for a structure made by [p]. */
fun buildQuality(p: Person?, rng: java.util.Random): Float {
    val lvl = p?.skill(Skill.CONSTRUCTION)?.level ?: 0
    return clamp(0.2f + 0.04f * lvl + (rng.nextFloat() - 0.5f) * 0.22f, 0.02f, 1f)
}

@Suppress("unused")
private fun keep(a: Int, b: Int) = min(a, b)
