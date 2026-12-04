package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.abs
import kotlin.math.max

/** A dug grave: who lies in it, and its three slots: a marker (tombstone or cross), flowers, and a border. */
class Grave : Serializable {
    var who = -1                   // person id of the one buried here, or -1 while the grave is open
    var name = ""
    var born = ""
    var died = ""
    var ageAtDeath = 0
    var buriedTick = 0L
    var marker = CarryKind.NONE    // TOMBSTONE or CROSS
    var flowersTick = 0L           // when flowers were laid (0 = none)
    var border = CarryKind.NONE    // BORDER_WOOD or BORDER_STONE
    var wantMarker = 0             // 0 any, 1 tombstone, 2 cross, 3 none
    var wantBorder = 0             // 0 any, 1 wooden, 2 stone, 3 none
    var wantFlowers = true
    val occupied: Boolean get() = who >= 0

    companion object { private const val serialVersionUID = 1L }
}

/** A restless dead person, risen because nobody laid flowers on their grave. */
class Ghost(val who: Int, val name: String, var x: Float, var y: Float, var z: Int, val home: Int, val since: Long) : Serializable {
    var tx = x
    var ty = y
    companion object { private const val serialVersionUID = 1L }
}

/** How far gone a body or a carcass is. */
object Decay {
    private fun speed(w: World): Float = when (w.season) { Season.SUMMER -> 1.4f; Season.WINTER -> 0.6f; else -> 1f }
    val words = arrayOf("fresh", "bloated", "rotting", "bones")

    /** 0 fresh, 1 bloating, 2 rotting, 3 nothing but bones. */
    fun stage(w: World, ageTicks: Long, cool: Float = 1f): Int {
        val d = ageTicks.toFloat() / TICKS_PER_DAY * speed(w) / cool
        return if (d < 1f) 0 else if (d < 3f) 1 else if (d < 7f) 2 else 3
    }

    fun bodyStage(w: World, tile: Int): Int {
        val t = w.tiles[tile]
        if (t.corpse == 0) return 0
        val dead = Care.anyPerson(w, t.corpse - 1) ?: return 3
        return stage(w, w.tick - dead.deathTick, if (t.zone == ZoneType.MORGUE.ordinal) 2f else 1f)
    }

    fun carcassStage(w: World, c: Carcass): Int = stage(w, w.tick - c.tick)
}

object Graves {
    const val FLOWER_DAYS = 15
    const val BONES_GONE_DAYS = 80L

    fun at(w: World, i: Int): Grave? = w.graves?.get(i)

    private fun map(w: World): HashMap<Int, Grave> = w.graves ?: HashMap<Int, Grave>().also { w.graves = it }

    /** "Spring 3, year 12". */
    fun dateText(w: World, tick: Long): String {
        val d = Math.floorDiv(tick, TICKS_PER_DAY.toLong()).toInt()
        val cur = (w.tick / TICKS_PER_DAY).toInt()
        val yr = w.year - (Math.floorDiv(cur, DAYS_PER_YEAR) - Math.floorDiv(d, DAYS_PER_YEAR))
        val inYear = Math.floorMod(d, DAYS_PER_YEAR)
        val season = Season.values()[(inYear / DAYS_PER_SEASON).coerceIn(0, 3)].label
        return "$season ${inYear % DAYS_PER_SEASON + 1}, year $yr"
    }

    fun canMark(w: World, i: Int): Boolean {
        val t = w.tiles[i]
        if (t.zone != ZoneType.CEMETERY.ordinal || !t.passable || t.water) return false
        if (t.structure != null || t.feature != Feature.NONE || t.crop != null || t.blueprint != null || t.floored) return false
        if (t.cell.solid || t.stockpile) return false
        return at(w, i) == null
    }

    /** Someone has finished digging: an open grave. */
    fun dug(w: World, i: Int) {
        map(w)[i] = Grave()
        val t = w.tiles[i]
        t.designation = Designation.NONE
        t.itemCount = 0; t.item = CarryKind.NONE
    }

    /** The nearest empty grave nobody is heading for. */
    fun openGrave(w: World, from: Int): Int {
        var best = -1; var bd = Float.MAX_VALUE
        for ((i, g) in w.graves ?: return -1) {
            if (g.occupied || w.tiles[i].reservedBy >= 0) continue
            val d = w.dist(from, i) + 6f * abs(iz(i) - iz(from))
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    fun isGraveGood(k: CarryKind): Boolean = k == CarryKind.TOMBSTONE || k == CarryKind.CROSS || k == CarryKind.FLOWERS || k == CarryKind.BORDER_WOOD || k == CarryKind.BORDER_STONE

    /** A free storage spot for a dead animal, nearest first. */
    fun carcassSpot(w: World, from: Int): Int {
        var best = -1; var bd = Float.MAX_VALUE
        for (i in w.stockpileTiles()) {
            val t = w.tiles[i]
            if (iz(i) != iz(from) || t.carcass != null || t.corpse != 0 || !t.passable || t.reservedBy >= 0) continue
            val d = w.dist(from, i)
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    /** Whoever was carrying a dead animal sets it down. */
    fun dropCarcass(w: World, p: Person) {
        val c = p.carryCarcass ?: return
        var i = p.tile
        if (w.tiles[i].carcass != null || w.tiles[i].corpse != 0) {
            loop@ for (r in 1..4) for (dy in -r..r) for (dx in -r..r) {
                val x = p.tileX + dx; val y = p.tileY + dy
                if (!inMap(x, y) || max(abs(dx), abs(dy)) != r) continue
                val j = idx(x, y, p.z)
                if (w.tiles[j].passable && w.tiles[j].carcass == null && w.tiles[j].corpse == 0) { i = j; break@loop }
            }
        }
        w.tiles[i].carcass = c
        p.carryCarcass = null
    }

    fun hasOpenGrave(w: World): Boolean = w.graves?.values?.any { !it.occupied } == true

    fun bury(w: World, tile: Int, bodyId: Int) {
        val g = at(w, tile) ?: return
        val dead = Care.anyPerson(w, bodyId)
        g.who = bodyId
        g.name = dead?.fullName ?: "Someone"
        g.born = if (dead != null) dateText(w, dead.birthTick) else ""
        g.died = if (dead != null) dateText(w, dead.deathTick) else ""
        g.ageAtDeath = dead?.age ?: 0
        g.buriedTick = w.tick
    }

    fun flowersFresh(w: World, g: Grave): Boolean = g.flowersTick > 0L && w.tick - g.flowersTick < FLOWER_DAYS.toLong() * TICKS_PER_DAY

    /** For each grave that is waiting on an item that is in storage, what to bring. */
    fun needs(w: World): HashMap<Int, CarryKind> {
        val out = HashMap<Int, CarryKind>()
        val gm = w.graves ?: return out
        for ((i, g) in gm) {
            if (!g.occupied || w.tiles[i].reservedBy >= 0) continue
            nextNeed(w, g)?.let { out[i] = it }
        }
        return out
    }

    fun nextNeed(w: World, g: Grave): CarryKind? {
        if (g.marker == CarryKind.NONE) when (g.wantMarker) {
            1 -> if (w.total(CarryKind.TOMBSTONE) > 0) return CarryKind.TOMBSTONE
            2 -> if (w.total(CarryKind.CROSS) > 0) return CarryKind.CROSS
            0 -> { if (w.total(CarryKind.TOMBSTONE) > 0) return CarryKind.TOMBSTONE; if (w.total(CarryKind.CROSS) > 0) return CarryKind.CROSS }
        }
        if (g.wantFlowers && !flowersFresh(w, g) && w.total(CarryKind.FLOWERS) > 0) return CarryKind.FLOWERS
        if (g.border == CarryKind.NONE) when (g.wantBorder) {
            1 -> if (w.total(CarryKind.BORDER_WOOD) > 0) return CarryKind.BORDER_WOOD
            2 -> if (w.total(CarryKind.BORDER_STONE) > 0) return CarryKind.BORDER_STONE
            0 -> { if (w.total(CarryKind.BORDER_STONE) > 0) return CarryKind.BORDER_STONE; if (w.total(CarryKind.BORDER_WOOD) > 0) return CarryKind.BORDER_WOOD }
        }
        return null
    }

    fun place(w: World, tile: Int, kind: CarryKind) {
        val g = at(w, tile) ?: return
        when (kind) {
            CarryKind.TOMBSTONE, CarryKind.CROSS -> g.marker = kind
            CarryKind.FLOWERS -> g.flowersTick = w.tick
            CarryKind.BORDER_WOOD, CarryKind.BORDER_STONE -> g.border = kind
            else -> {}
        }
    }

    // ------------------------------------------------------------ the days go by

    /** Wild flowers come up on the grass in the warm months. */
    fun daily(w: World) {
        if (w.season != Season.SPRING && w.season != Season.SUMMER) return
        var onGround = 0
        for (t in w.tiles) if (t.item == CarryKind.FLOWERS && t.itemCount > 0) onGround++
        if (onGround >= 10) return
        repeat(3) {
            val ang = w.rng.nextFloat() * 6.2832f
            val r = 6f + w.rng.nextFloat() * 28f
            val x = (w.campX + kotlin.math.cos(ang) * r).toInt(); val y = (w.campY + kotlin.math.sin(ang) * r).toInt()
            if (!inMap(x, y)) return@repeat
            val i = idx(x, y)
            val t = w.tiles[i]
            if (t.terrain == Terrain.GRASS && t.cell == Cell.AIR && !t.water && t.feature == Feature.NONE && t.structure == null && t.itemCount == 0 &&
                t.crop == null && t.blueprint == null && t.carcass == null && t.zone == 0) {
                t.item = CarryKind.FLOWERS; t.itemCount = 1 + w.rng.nextInt(3)
            }
        }
    }

    fun hourly(w: World) {
        val ghosts = w.ghosts ?: ArrayList<Ghost>().also { w.ghosts = it }
        val gm = w.graves
        // Flowers on a grave let the dead rest.
        val it = ghosts.iterator()
        while (it.hasNext()) {
            val gh = it.next()
            val grave = gm?.values?.firstOrNull { g -> g.who == gh.who }
            if (grave != null && flowersFresh(w, grave)) {
                it.remove()
                w.log("${gh.name}'s ghost has found peace among the flowers.", LogKind.BODY)
            }
        }
        // The unquiet dead rise at night.
        if (!w.isNight || ghosts.size >= 5) return
        for (dead in w.dead) {
            if (ghosts.size >= 5) break
            if (w.tick - dead.deathTick < 2L * TICKS_PER_DAY) continue
            if (ghosts.any { g -> g.who == dead.id }) continue
            val grave = gm?.entries?.firstOrNull { e -> e.value.who == dead.id }
            if (grave != null && flowersFresh(w, grave.value)) continue
            var home = grave?.key ?: -1
            if (home < 0) for (i in w.tiles.indices) if (w.tiles[i].corpse == dead.id + 1) { home = i; break }
            if (home < 0) continue
            if (w.rng.nextFloat() > 0.05f) continue
            ghosts.add(Ghost(dead.id, dead.name, ix(home) + 0.5f, iy(home) + 0.5f, iz(home), home, w.tick))
            w.log("${dead.fullName}'s ghost has risen and wanders ${if (grave != null) "its grave" else "the place its body lies"}. Flowers on the grave would lay it to rest.", LogKind.BODY)
            Notices.post(w, NoticeKind.ZONE, "${dead.name}'s ghost has risen: lay flowers on the grave", home, key = "ghost-${dead.id}", lifetime = 1500)
        }
    }

    /** Every 10 ticks: ghosts drift about their resting place and frighten the living. */
    fun step(w: World) {
        val gs = w.ghosts ?: return
        if (gs.isEmpty()) return
        for (g in gs) {
            if (abs(g.x - g.tx) < 0.2f && abs(g.y - g.ty) < 0.2f || w.rng.nextFloat() < 0.02f) {
                g.tx = ix(g.home) + 0.5f + (w.rng.nextFloat() - 0.5f) * 8f
                g.ty = iy(g.home) + 0.5f + (w.rng.nextFloat() - 0.5f) * 8f
            }
            val dx = g.tx - g.x; val dy = g.ty - g.y
            val d = kotlin.math.hypot(dx, dy).coerceAtLeast(0.01f)
            val s = 0.16f
            g.x += dx / d * s; g.y += dy / d * s
            if (w.tick % 30L == 0L) {
                if (w.rng.nextFloat() < 0.15f) w.floater(g.x, g.y - 0.6f, "...", 0xFFBFD4FF.toInt())
                for (p in w.people) {
                    if (p.body.dead || p.asleep || p.z != g.z || p.age < 4) continue
                    if (kotlin.math.hypot(p.x - g.x, p.y - g.y) > 5f) continue
                    if (w.rng.nextFloat() < 0.35f) {
                        p.remember(w, MemoryKind.SAW_GHOST, what = g.name)
                        if (w.rng.nextFloat() < 0.6f) p.say(w, "A ghost! It's ${g.name}!", 60)
                    }
                }
            }
        }
    }
}
