package com.averythin.world.sim

import kotlin.math.max

/** Seasons, frost, dry spells and spoiling: what the weather does to crops and stored food. */
object Farming {
    /** True when a plot lies near open water, so a dry spell does not reach it. */
    fun irrigated(world: World, i: Int): Boolean {
        val x0 = ix(i); val y0 = iy(i); val z = iz(i)
        for (dy in -4..4) for (dx in -4..4) {
            val x = x0 + dx; val y = y0 + dy
            if (x < 0 || y < 0 || x >= MAP_W || y >= MAP_H) continue
            if (world.tiles[idx(x, y, z)].terrain == Terrain.WATER) return true
        }
        return false
    }

    /** Growth per hour relative to a normal day for this plot. */
    fun growth(world: World, i: Int, c: Crop): Float {
        var g = c.rate(world.season) * (if (world.weather.wet) 1.1f else 1f) * (if (Research.has(world, Tech.AGRONOMY)) 1.15f else 1f)
        if (world.dryDays >= 5 && !irrigated(world, i)) g *= if (world.dryDays >= 9) 0.15f else 0.5f
        return g
    }

    /** Whether it is worth sowing now: tender crops wait for spring if frost is near. */
    fun worthSowing(world: World, c: Crop): Boolean {
        return when (world.season) { Season.WINTER -> false; Season.AUTUMN -> c.hardy; else -> true }
    }

    /** Per-unit chance per hour that stored goods spoil. */
    fun spoilRate(k: CarryKind): Float = when (k) {
        CarryKind.FOOD -> 0.0025f; CarryKind.MEAL -> 0.0018f; CarryKind.GRAIN -> 0.0002f; CarryKind.LEAF -> 0.0002f; CarryKind.FLOWERS -> 0.004f
        else -> 0f
    }

    /** How fast things go off here: cold underground keeps best, a roofed room is better than open air. */
    fun shelter(world: World, i: Int): Float = if (iz(i) < 0) 0.3f else if (world.tiles[i].room >= 0) 0.75f else 1.3f

    fun keepFactor(world: World, i: Int): Float {
        var f = shelter(world, i)
        f *= when (world.season) { Season.SUMMER -> 1.5f; Season.WINTER -> 0.4f; else -> 1f }
        return f
    }

    fun hourly(world: World) {
        if (world.weather.wet) world.rainedToday = true
        var lost = 0
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            if (t.itemCount <= 0) continue
            val r = spoilRate(t.item)
            if (r <= 0f) continue
            val exp = t.itemCount * r * keepFactor(world, i)
            var n = exp.toInt()
            if (world.rng.nextFloat() < exp - n) n++
            if (n > 0) { n = world.takeItemAt(i, t.item, n); lost += n }
        }
        if (lost > 0) {
            // Spoiled goods become rubbish someone has to carry away.
            val spot = world.tiles.indices.firstOrNull { world.tiles[it].stockpile && world.tiles[it].item == CarryKind.NONE && world.tiles[it].itemCount == 0 }
            if (spot != null && Zones.tiles(world, ZoneType.GARBAGE).isNotEmpty()) Care.garbage(world, spot, (lost + 1) / 2)
        }
        world.spoiledToday += lost
    }

    fun daily(world: World) {
        // Dry spells count days without rain.
        val season = world.season
        if (world.rainedToday || season == Season.WINTER) {
            if (world.dryDays >= 5 && world.rainedToday) world.log("Rain at last. The dry spell is over.", LogKind.WORLD)
            world.dryDays = 0
        } else {
            world.dryDays++
            if (world.dryDays == 5 && world.tiles.any { it.crop != null && it.cropGrowth in 0f..0.999f })
                world.log("A dry spell has set in. Fields away from water are growing slowly.", LogKind.WORLD)
        }
        world.rainedToday = false

        // Frost kills tender young plants; unharvested ripe ones rot in the snow; drought withers the dry fields.
        val frost = world.minTempTonight() < 0.5f
        val lostBy = HashMap<Crop, Int>()
        var frosted = 0; var withered = 0; var rotted = 0
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            val c = t.crop ?: continue
            if (t.cropGrowth < 0f) continue
            val ripe = t.cropGrowth >= 1f
            if (frost && !c.hardy && !ripe && world.rng.nextFloat() < 0.7f) { t.cropGrowth = -1f; frosted++; lostBy.merge(c, 1, Int::plus); continue }
            if (season == Season.WINTER && !c.hardy && ripe && world.rng.nextFloat() < 0.08f) { t.cropGrowth = -1f; rotted++; lostBy.merge(c, 1, Int::plus); continue }
            if (world.dryDays >= 10 && !ripe && !irrigated(world, i) && world.rng.nextFloat() < 0.12f) { t.cropGrowth = -1f; withered++; lostBy.merge(c, 1, Int::plus) }
        }
        if (frosted > 0) world.log("A hard frost killed $frosted young crop plot${if (frosted == 1) "" else "s"}.", LogKind.WORLD)
        if (rotted > 0) world.log("$rotted ripe plot${if (rotted == 1) "" else "s"} spoiled in the cold, unharvested.", LogKind.WORLD)
        if (withered > 0) world.log("$withered plot${if (withered == 1) "" else "s"} withered in the drought.", LogKind.WORLD)
        if (lostBy.isNotEmpty()) {
            val what = lostBy.keys.joinToString(" and ") { it.label.lowercase() }
            for (p in world.people) if (p.age >= 13 && p.skill(Skill.FARMING).level >= 2) p.remember(world, MemoryKind.CROPS_LOST, what = what, scale = 0.6f + 0.2f * max(1, lostBy.values.sum()).coerceAtMost(5))
        }

        if (world.spoiledToday >= 3) world.log("${world.spoiledToday} units of stored food and crops went off.", LogKind.WORLD)
        world.spoiledToday = 0
    }
}
