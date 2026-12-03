package com.averythin.world.sim

import java.util.ArrayDeque
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// ==================================================================== item stacks

fun World.total(k: CarryKind): Int {
    if (stockDirty) {
        for (i in stock.indices) stock[i] = 0
        for (t in tiles) if (t.itemCount > 0) stock[t.item.ordinal] += t.itemCount
        stockDirty = false
    }
    return stock[k.ordinal]
}

fun World.canHold(i: Int, k: CarryKind): Boolean {
    val t = tiles[i]
    if (!t.passable || t.crop != null || t.blueprint?.blocks == true || t.structure != null && t.structure != Structure.STOOL) return false
    if (k == CarryKind.GARBAGE && t.stockpile) return false
    if (t.stockpile && t.refuse != 0) { val g = StoreGroup.of(k); if (g != null && t.refuse and g.bit != 0) return false }
    return (t.itemCount == 0 && t.thing < 0) || (t.item == k && t.itemCount < k.stackMax)
}

/** True when this storage tile is allowed to hold kind [k]. Non-storage tiles take anything. */
fun Tile.takes(k: CarryKind): Boolean {
    if (k == CarryKind.GARBAGE) return zone == ZoneType.GARBAGE.ordinal
    if (!stockpile || refuse == 0) return true
    val g = StoreGroup.of(k) ?: return true
    return refuse and g.bit == 0
}

/** An item lying on a tile that is not where it should be kept. */
fun Tile.itemMisplaced(): Boolean =
    if (item == CarryKind.GARBAGE) zone != ZoneType.GARBAGE.ordinal else (!stockpile || !takes(item))

fun Tile.takesThings(): Boolean = !stockpile || refuse and StoreGroup.GOODS.bit == 0

/** Every storage tile joined to [i] (same level, side by side): one storage plot. */
fun World.plotOf(i: Int): List<Int> {
    if (!tiles[i].stockpile) return emptyList()
    val out = ArrayList<Int>(); val seen = HashSet<Int>(); val q = ArrayDeque<Int>()
    q.add(i); seen.add(i)
    while (q.isNotEmpty()) {
        val c = q.removeFirst(); out.add(c)
        val x = ix(c); val y = iy(c); val z = iz(c)
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            val nx = x + dx; val ny = y + dy
            if (!inMap(nx, ny)) continue
            val j = idx(nx, ny, z)
            if (tiles[j].stockpile && seen.add(j)) q.add(j)
        }
    }
    return out
}

/** Change what a whole storage plot refuses. Items already lying there that it now refuses are carried out by haulers. */
fun World.setPlotRefuse(i: Int, mask: Int) {
    for (j in plotOf(i)) tiles[j].refuse = mask
    stockDirty = true
}

/** Put items on a tile. Returns how many did NOT fit. */
fun World.addItemAt(i: Int, k: CarryKind, n: Int, quality: Float = 0.5f): Int {
    if (n <= 0 || k == CarryKind.NONE) return 0
    val t = tiles[i]
    if (t.itemCount == 0) { t.item = k; t.itemQuality = quality }
    if (t.item != k) return n
    val put = min(n, k.stackMax - t.itemCount)
    if (put <= 0) return n
    t.itemQuality = (t.itemQuality * t.itemCount + quality * put) / (t.itemCount + put)
    t.itemCount += put
    stockDirty = true
    return n - put
}

/** Take up to [n] items of kind [k] from tile [i]. Returns how many were taken. */
fun World.takeItemAt(i: Int, k: CarryKind, n: Int): Int {
    val t = tiles[i]
    if (t.item != k || t.itemCount <= 0) return 0
    val got = min(n, t.itemCount)
    t.itemCount -= got
    if (t.itemCount == 0) t.item = CarryKind.NONE
    stockDirty = true
    return got
}

fun World.nearestStack(from: Int, k: CarryKind, exclude: Set<Int> = emptySet()): Int {
    var best = -1; var bestD = Float.MAX_VALUE
    for (i in tiles.indices) {
        val t = tiles[i]
        if (t.item != k || t.itemCount <= 0 || i in exclude) continue
        val d = dist(from, i) - (if (t.stockpile) 0f else 3f)
        if (d < bestD) { bestD = d; best = i }
    }
    return best
}

fun World.takeNearest(from: Int, k: CarryKind, n: Int): Int {
    val s = nearestStack(from, k)
    return if (s >= 0) takeItemAt(s, k, n) else 0
}

/** Best stockpile tile to store [k], or -1. Prefers topping up existing stacks. */
fun World.storageSpot(from: Int, k: CarryKind): Int {
    if (k == CarryKind.GARBAGE) return Zones.garbageSpot(this, from)
    var best = -1; var bestD = Float.MAX_VALUE
    for (i in stockpileTiles()) {
        val t = tiles[i]
        if (!t.stockpile || !canHold(i, k)) continue
        var d = dist(from, i)
        if (t.item == k && t.itemCount > 0) d -= 4f
        if (d < bestD) { bestD = d; best = i }
    }
    return best
}

/** Drop items on or around a tile, spiralling outward until all are placed. */
fun World.dropNear(i: Int, k: CarryKind, n: Int, quality: Float = 0.5f) {
    var left = n
    val cx = ix(i); val cy = iy(i); val cz = iz(i)
    for (r in 0..6) {
        for (y in cy - r..cy + r) for (x in cx - r..cx + r) {
            if (left <= 0) return
            if (!inMap(x, y) || max(kotlin.math.abs(x - cx), kotlin.math.abs(y - cy)) != r) continue
            val j = idx(x, y, cz)
            if (canHold(j, k)) left = addItemAt(j, k, left, quality)
        }
    }
}

fun World.setStockpile(i: Int, on: Boolean): Boolean {
    val t = tiles[i]
    if (on && (!t.terrain.passable || t.structure?.blocks == true || t.feature.blocks)) return false
    t.stockpile = on
    if (on) {
        // A new tile joins its neighbour's rules.
        val x = ix(i); val y = iy(i); val z = iz(i)
        for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
            if (!inMap(x + dx, y + dy)) continue
            val n = tiles[idx(x + dx, y + dy, z)]
            if (n.stockpile) { t.refuse = n.refuse; break }
        }
    } else t.refuse = 0
    return true
}

// ==================================================================== construction

/** Null if [s] can be placed on tile [i], otherwise the reason it can't. */
fun World.canPlace(i: Int, s: Structure): String? {
    val t = tiles[i]
    if (t.cell.solid) return "Dig it out first"
    if (t.water) return "Flooded"
    if (t.terrain == Terrain.WATER) return "Can't build on water"
    if (t.terrain == Terrain.AIR && !t.floored) {
        // Building in the air: floors need something to hold them up; walls can stand on a wall below.
        if (s.isFloor) { if (!floorSupported(i)) return "Nothing holds a floor up here" }
        else if (s == Structure.WALL_WOOD || s == Structure.WALL_STONE) {
            val below = if (iz(i) > MIN_Z) tiles[onLevel(i, iz(i) - 1)] else null
            if (below == null || !below.isWallLike) return "Walls need a floor or a wall beneath"
        } else return "Build a floor here first"
    }
    if ((s == Structure.STAIRS || s == Structure.LADDER || s == Structure.CHIMNEY)) canLink(i, s)?.let { return it }
    if (t.feature == Feature.CAMPFIRE) return "That's the campfire"
    if (t.feature != Feature.NONE) return "Clear the ${t.feature.label.lowercase()} first"
    if (t.crop != null) return "That is a farm plot"
    if (s.isFloor) return if (t.floored) "Already has a floor" else null
    if (t.structure != null) return "Something is already built here"
    if ((s.blocks || s == Structure.CRATE) && (t.itemCount > 0 || t.thing >= 0)) return "Items are in the way"
    return null
}

fun World.placeBlueprint(i: Int, s: Structure): Boolean {
    if (canPlace(i, s) != null) return false
    val t = tiles[i]
    if (t.blueprint == s) return true
    refundMaterials(i)
    t.blueprint = s
    t.buildProgress = 0f
    if (s.blocks) t.stockpile = false
    return true
}

private fun World.refundMaterials(i: Int) {
    val t = tiles[i]
    if (t.matWood > 0) dropNear(i, CarryKind.WOOD, t.matWood)
    if (t.matStone > 0) dropNear(i, CarryKind.STONE, t.matStone)
    t.matWood = 0; t.matStone = 0
}

fun World.cancelBlueprint(i: Int) {
    val t = tiles[i]
    if (t.blueprint == null) return
    t.blueprint = null
    t.urgent = false
    t.buildProgress = 0f
    refundMaterials(i)
    if (t.reservedBy >= 0) person(t.reservedBy)?.let { if (it.action?.target == i) cancelAction(it) }
}

fun World.materialsMissing(i: Int): Pair<Int, Int> {
    val t = tiles[i]
    val s = t.blueprint ?: return 0 to 0
    return max(0, s.wood - t.matWood) to max(0, s.stone - t.matStone)
}

fun World.completeBlueprint(i: Int, builder: Person? = null) {
    val t = tiles[i]
    val s = t.blueprint ?: return
    if (s == Structure.STAIRS || s == Structure.LADDER || s == Structure.CHIMNEY) {
        completeLink(i, s, builder)
    } else if (s.isFloor) t.floored = true else t.structure = s
    if (s == Structure.CRATE) t.stockpile = true
    if (!s.isFloor && s != Structure.STAIRS && s != Structure.LADDER && s != Structure.CHIMNEY) {
        t.builtBy = builder?.fullName ?: ""
        t.builtById = builder?.id ?: -1
        t.builtQuality = buildQuality(builder, rng)
        t.builtYear = year
    }
    t.blueprint = null
    t.urgent = false
    t.buildProgress = 0f
    t.matWood = 0; t.matStone = 0
    if (s.blocks) {
        t.stockpile = false
        if (t.itemCount > 0) { val k = t.item; val n = t.itemCount; t.itemCount = 0; t.item = CarryKind.NONE; stockDirty = true; dropNear(i, k, n) }
        // Nudge anyone standing in the new wall to a free neighbour.
        for (p in people) if (p.tile == i) {
            val n = neighbours(i).firstOrNull { tiles[it].passable }
            if (n != null) { p.x = ix(n) + 0.5f; p.y = iy(n) + 0.5f; p.z = iz(n); p.prevX = p.x; p.prevY = p.y; p.path = null }
        }
    }
    roomsDirty = true
}

fun World.deconstruct(i: Int) {
    val t = tiles[i]
    val s = t.structure
    if (s != null && t.isStairLike) {
        val l = t.link
        t.link = -1
        if (l >= 0) { tiles[l].link = -1; if (tiles[l].structure == s) tiles[l].structure = null }
    }
    if (s == Structure.CRATE) {
        // Whatever was stored in the box is left lying about.
        t.structure = null
        t.stockpile = false
        val inside = things.values.filter { it.tile == i && it.owner < 0 }
        t.thing = -1
        for (th in inside) dropThingNear(th, i)
    }
    if (s != null) {
        t.structure = null
        t.owner = -1
        t.builtBy = ""; t.builtById = -1
        if (s.wood / 2 > 0) dropNear(i, CarryKind.WOOD, s.wood / 2)
        if (s.stone / 2 > 0) dropNear(i, CarryKind.STONE, s.stone / 2)
    } else if (t.floored) {
        t.floored = false
        dropNear(i, CarryKind.WOOD, 1)
    }
    t.designation = Designation.NONE
    roomsDirty = true
}

fun World.neighbours(i: Int): List<Int> {
    val x = ix(i); val y = iy(i); val z = iz(i)
    val out = ArrayList<Int>(8)
    for (dy in -1..1) for (dx in -1..1) if ((dx != 0 || dy != 0) && inMap(x + dx, y + dy)) out.add(idx(x + dx, y + dy, z))
    return out
}

// ==================================================================== rooms

/** A cell that walls a room in: a wall or door, solid earth, or water. */
private fun roomBarrier(t: Tile): Boolean = t.isWallLike || t.cell.solid || t.water
/** Open sky: air with no floor under it. Anything touching it is outdoors. */
private fun openSky(t: Tile): Boolean = t.terrain == Terrain.AIR && !t.floored && t.link < 0

fun World.rebuildRooms() {
    roomsDirty = false
    rooms.clear()
    for (t in tiles) t.room = -1
    val seen = BooleanArray(tiles.size)
    var nextRoom = 1
    val queue = ArrayDeque<Int>()
    for (start in tiles.indices) {
        if (seen[start]) continue
        val st = tiles[start]
        if (roomBarrier(st) || openSky(st)) { seen[start] = true; continue }
        val z = iz(start)
        val region = ArrayList<Int>()
        var edge = false
        queue.add(start); seen[start] = true
        while (queue.isNotEmpty()) {
            val c = queue.poll()!!
            region.add(c)
            val x = ix(c); val y = iy(c)
            if (x == 0 || y == 0 || x == MAP_W - 1 || y == MAP_H - 1) edge = true
            val ns = intArrayOf(x + 1, y, x - 1, y, x, y + 1, x, y - 1)
            for (k in 0 until 4) {
                val nx = ns[k * 2]; val ny = ns[k * 2 + 1]
                if (!inMap(nx, ny)) continue
                val n = idx(nx, ny, z)
                if (seen[n]) continue
                val nt = tiles[n]
                if (roomBarrier(nt)) continue
                if (openSky(nt)) { edge = true; continue }
                seen[n] = true
                queue.add(n)
            }
        }
        if (edge || region.size > 160) continue
        val room = Room(nextRoom++)
        room.tiles.addAll(region)
        for (i in region) tiles[i].room = room.id
        scoreRoom(room)
        rooms[room.id] = room
    }
}

private fun World.scoreRoom(room: Room) {
    var floors = 0; var beauty = 0f; var stoneWalls = 0; var walls = 0; var clutter = 0
    val counted = HashSet<Int>()
    for (i in room.tiles) {
        val t = tiles[i]
        if (t.floored) floors++
        when (t.structure) {
            Structure.BED -> room.beds++
            Structure.TABLE -> room.tables++
            Structure.STOVE -> room.stoves++
            Structure.HEARTH -> room.hearths++
            Structure.STOOL -> room.stools++
            else -> if (t.structure?.isBench == true) room.benches++
        }
        if (t.structure != Structure.STOOL && seatAt(i) > 0f) room.stools++
        t.structure?.let { beauty += it.beauty * (0.6f + 0.8f * t.builtQuality) }
        thing(t.thing)?.let { th -> if (th.placed) beauty += th.kind.beauty * (0.5f + th.quality) else if (!t.stockpile) clutter++ }
        if (t.itemCount > 0 && !t.stockpile) clutter++
        for (n in neighbours(i)) if (tiles[n].isWallLike && counted.add(n)) {
            walls++
            if (tiles[n].structure == Structure.WALL_STONE) stoneWalls++
        }
    }
    val size = room.tiles.size
    room.floorShare = floors.toFloat() / size
    room.stoneShare = if (walls > 0) stoneWalls.toFloat() / walls else 0f
    var score = room.floorShare * 30f + min(beauty, 12f) * 3f + room.stoneShare * 12f + min(size, 30) / 30f * 15f
    if (size < 6) score -= 15f
    score -= min(clutter * 2, 10)
    room.score = score
    val owners = room.tiles.mapNotNull { if (tiles[it].structure == Structure.BED) tiles[it].owner else null }
    val couple = owners.size == 2 && owners.all { it >= 0 } && person(owners[0])?.relations?.get(owners[1])?.partner == true
    room.role = when {
        room.beds == 1 || couple -> "Bedroom"
        room.beds >= 2 -> "Shared bedroom"
        room.stoves > 0 -> "Kitchen"
        room.benches > 0 -> "Workshop"
        room.tables > 0 -> "Dining room"
        room.tiles.count { tiles[it].stockpile } > size / 2 -> "Storeroom"
        else -> "Room"
    }
}

fun World.roomAt(i: Int): Room? = rooms[tiles[i].room]

/** Temperature a person feels before the campfire's warmth: rooms hold heat, hearths add it. */
fun World.tempAt(i: Int): Float {
    val room = roomAt(i) ?: return temperature
    return min(26f, temperature * 0.4f + 8f + room.hearths * 12f / max(1f, room.tiles.size / 25f))
}

// ==================================================================== beds and tables

fun World.bedOf(p: Person): Int {
    for (i in tiles.indices) if (tiles[i].structure == Structure.BED && tiles[i].owner == p.id) return i
    return -1
}

/** The person's bed, claiming a free one if they don't have one. Partners try to share a room. */
fun World.claimBed(p: Person): Int {
    val own = bedOf(p)
    if (own >= 0) return own
    val free = tiles.indices.filter { tiles[it].structure == Structure.BED && tiles[it].owner < 0 }
    if (free.isEmpty()) return -1
    val partnerBed = p.partnerId().let { if (it >= 0) person(it)?.let { pp -> bedOf(pp) } ?: -1 else -1 }
    val pick = if (partnerBed >= 0) free.minByOrNull { if (tiles[it].room == tiles[partnerBed].room && tiles[it].room >= 0) 0f else 100f + dist(it, partnerBed) }
    else free.minByOrNull { (if (roomAt(it)?.beds == 1) 0f else 20f) + dist(it, p.tile) * 0.5f }
    if (pick != null) {
        tiles[pick].owner = p.id
        roomsDirty = true
        log("${p.name} claimed a bed.")
        return pick
    }
    return -1
}

fun World.dist(a: Int, b: Int): Float = hypot((ix(a) - ix(b)).toFloat(), (iy(a) - iy(b)).toFloat()) + 5f * abs(iz(a) - iz(b))

/** A free spot next to a table within [range] of [from], or -1. */
fun World.tableSeat(from: Int, range: Float, p: Person): Int {
    var best = -1; var bestD = Float.MAX_VALUE
    for (i in tiles.indices) {
        if (tiles[i].structure != Structure.TABLE) continue
        val d0 = dist(i, from)
        if (d0 > range) continue
        for (n in neighbours(i)) {
            val t = tiles[n]
            if (!t.passable || people.any { it !== p && (it.tile == n || it.action?.aux == n) }) continue
            val d = d0 + (if (seatAt(n) > 0f) -2f else 0f)
            if (d < bestD) { bestD = d; best = n }
        }
    }
    return best
}

/** Set how a door behaves: 0 automatic, 1 locked (nobody can pass), 2 held open. Anyone planning to pass a locked door re-plans. */
fun World.setDoorMode(i: Int, mode: Int) {
    val t = tiles[i]
    if (t.structure != Structure.DOOR) return
    t.doorMode = mode.coerceIn(0, 2)
    if (t.doorMode == 1) for (p in people) {
        val path = p.path ?: continue
        if (i in path) { p.path = null; if (p.action != null) cancelAction(p) }
    }
}


/** Put a planned build first: the nearest free adult drops what they are doing and goes to build it now. Returns who, or null. */
fun World.prioritizeBuild(i: Int): Person? {
    val t = tiles[i]
    if (t.blueprint == null) return null
    t.urgent = true
    var best: Person? = null; var bestD = Float.MAX_VALUE
    for (p in people) {
        if (p.body.dead || p.body.downed || p.age < 14 || p.carriedBy != 0) continue
        val ty = p.action?.type
        if (ty == ActionType.FIGHT || ty == ActionType.FIGHT_BEAST || ty == ActionType.BEING_TREATED || ty == ActionType.EVACUATE || ty == ActionType.LABOUR || ty == ActionType.DETAINED) continue
        var d = dist(p.tile, i) + 8f * abs(iz(i) - p.z)
        if (ty == ActionType.BUILD && p.action?.target == i) d -= 100f
        if (p.asleep) d += 25f
        if (ty != null && ty != ActionType.BUILD && ty != ActionType.IDLE && ty != ActionType.WANDER) d += 6f
        d -= p.skill(Skill.CONSTRUCTION).level * 0.5f
        if (d < bestD) { bestD = d; best = p }
    }
    val p = best ?: return null
    if (p.action?.type == ActionType.BUILD && p.action?.target == i) return p
    cancelAction(p)
    if (p.asleep) { p.asleep = false; p.remember(this, MemoryKind.WOKEN_UP) }
    p.order = null
    p.path = null
    p.action = Action(ActionType.BUILD, i, ordered = true)
    p.say(this, "Right away!")
    log("${p.name} drops everything to build the ${t.blueprint?.label?.lowercase() ?: "plan"}.")
    return p
}
