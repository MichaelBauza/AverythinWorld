package com.averythin.world.sim

import kotlin.math.abs

/** What a cell gives up when it is dug out, and how long it takes (before skill). */
fun yieldOf(c: Cell, lvl: Int): Pair<CarryKind, Int> = when (c) {
    Cell.ROCK -> CarryKind.STONE to 4 + lvl / 4
    Cell.IRON_ORE -> CarryKind.ORE to 5 + lvl / 3
    Cell.COAL -> CarryKind.COAL to 4 + lvl / 4
    Cell.SAND -> CarryKind.SAND to 6 + lvl / 3
    Cell.GEMS -> CarryKind.GEM to 1 + lvl / 8
    else -> CarryKind.NONE to 0            // soil is just shovelled aside
}

fun digWork(c: Cell): Float = when (c) {
    Cell.DIRT -> 55f
    Cell.SAND -> 50f
    Cell.ROCK -> 150f
    Cell.COAL -> 130f
    Cell.IRON_ORE -> 170f
    Cell.GEMS -> 230f
    else -> 100f
}

/** Dig out the solid cell at [i]. Opens a cavity; if natural water is next to it, the water breaks in. */
fun World.openCell(i: Int, by: Person?): Boolean {
    val t = tiles[i]
    if (!t.cell.mineable) return false
    t.cell = Cell.OPEN
    t.terrain = Terrain.ROCKY
    t.surface = false
    t.designation = Designation.NONE
    t.floodOk = false
    t.feature = Feature.NONE
    roomsDirty = true
    if (Levels.breach(this, i, by?.name ?: "")) {
        val z = iz(i)
        val where = if (z < 0) "${-z} below the ground" else "level $z"
        val text = "${by?.name ?: "The diggers"} broke through into water ${where}! The tunnel is flooding."
        log(text, LogKind.WORLD)
        if (by != null) chronicle(text, 3, listOf(by), 12f)
        if (by != null) for (o in people) if (o !== by && !o.asleep && o.z == iz(i) && Social.dist(o, by) < 10f) o.remember(this, MemoryKind.HURT, what = "the water breaking in")
    }
    return true
}

/** Null if people could dig down from the floor of tile [i], otherwise why not. */
fun World.canDigDown(i: Int): String? {
    val t = tiles[i]
    val z = iz(i)
    if (z <= MIN_Z) return "That is as deep as the world goes"
    if (t.cell.solid || t.water) return "There is no floor here"
    if (!(t.surface || t.cell == Cell.OPEN || t.floored)) return "Needs solid footing"
    if (t.terrain == Terrain.WATER) return "Can't dig in water"
    if (t.feature != Feature.NONE) return "Clear the ${t.feature.label.lowercase()} first"
    if (t.structure != null || t.blueprint != null) return "Something is built here"
    if (t.crop != null) return "That is a farm plot"
    val b = tiles[onLevel(i, z - 1)]
    if (b.cell == Cell.WATER) return "Water below"
    if (!b.cell.mineable && b.cell != Cell.OPEN) return "Nothing to dig below"
    if (b.structure != null || b.blueprint != null) return "Something is built below"
    if (b.water) return "Flooded below"
    return null
}

private fun World.joinStairs(a: Int, b: Int, s: Structure, by: Person?) {
    val ta = tiles[a]; val tb = tiles[b]
    ta.structure = s; tb.structure = s
    ta.link = b; tb.link = a
    for (t in arrayOf(ta, tb)) {
        t.builtBy = by?.fullName ?: ""; t.builtById = by?.id ?: -1
        t.builtQuality = buildQuality(by, rng); t.builtYear = year
        t.stockpile = false
    }
    // The landing needs a floor to stand on.
    if (tb.terrain == Terrain.AIR) tb.floored = true
    if (ta.terrain == Terrain.AIR) ta.floored = true
    roomsDirty = true
}

/** Carve stairs down from the floor at [i] into the cell below. Returns the cell that was dug (or -1). */
fun World.digDown(i: Int, by: Person?): Int {
    if (canDigDown(i) != null) return -1
    val j = onLevel(i, iz(i) - 1)
    val b = tiles[j]
    val wasSolid = b.cell.mineable
    if (wasSolid) openCell(j, by)
    joinStairs(i, j, Structure.STAIRS, by)
    tiles[i].designation = Designation.NONE
    return if (wasSolid) j else -1
}

/** Extra checks for stairs and ladders: what is overhead must be open. */
fun World.canLink(i: Int, s: Structure): String? {
    val z = iz(i)
    if (z >= MAX_Z) return "That is the top of the world"
    val up = tiles[onLevel(i, z + 1)]
    if (up.cell.solid) return "Solid rock above: dig it out first"
    if (up.water) return "Flooded above"
    if (up.feature.blocks) return "Something is in the way above"
    if (up.structure != null || up.blueprint != null) return "Something is built above"
    val t = tiles[i]
    if (s == Structure.CHIMNEY) {
        if (t.terrain == Terrain.AIR && !t.floored) return "Needs a floor to start from"
        if (up.thing >= 0 || up.itemCount > 0) return "Items are in the way above"
        return null
    }
    if (!(t.passable || t.terrain == Terrain.AIR && t.floored)) return "Needs a floor to start from"
    return null
}

fun World.completeLink(i: Int, s: Structure, by: Person?) {
    val j = onLevel(i, iz(i) + 1)
    if (s == Structure.CHIMNEY) { joinChimney(i, j, by); return }
    joinStairs(i, j, s, by)
}

/** A chimney is a flue through the ceiling: it joins two tiles for air only, and nobody can walk through it. */
private fun World.joinChimney(a: Int, b: Int, by: Person?) {
    val ta = tiles[a]; val tb = tiles[b]
    ta.structure = Structure.CHIMNEY; tb.structure = Structure.CHIMNEY
    ta.link = b; tb.link = a
    for (t in arrayOf(ta, tb)) {
        t.builtBy = by?.fullName ?: ""; t.builtById = by?.id ?: -1
        t.builtQuality = buildQuality(by, rng); t.builtYear = year
        t.stockpile = false
    }
    if (tb.itemCount > 0) { val k = tb.item; val n = tb.itemCount; tb.itemCount = 0; tb.item = CarryKind.NONE; stockDirty = true; dropNear(b, k, n) }
    roomsDirty = true
    hotList = null
}

/** Can a floor at tile [i] (above ground) be held up? Needs solid ground or a wall below, or within two tiles of one. */
fun World.floorSupported(i: Int): Boolean {
    val z = iz(i)
    if (z <= MIN_Z) return true
    val x = ix(i); val y = iy(i)
    for (dy in -2..2) for (dx in -2..2) {
        if (!inMap(x + dx, y + dy)) continue
        val tb = tiles[idx(x + dx, y + dy, z - 1)]
        if (tb.isWallLike || tb.cell.solid || (tb.isStairLike && abs(dx) + abs(dy) <= 1)) return true
    }
    return false
}

/** The wording the player sees about what is behind a tile they want to dig. */
fun World.digWarning(i: Int): String = Levels.riskText(Levels.waterRisk(this, i))
