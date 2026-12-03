package com.averythin.world.sim

import java.io.Serializable
import java.util.ArrayDeque
import java.util.Random
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

private val CELLS = Cell.values()

/** A breach that is spreading through the open cells of the world. */
class Flood(val cap: Int) : Serializable {
    var front = ArrayList<Int>()
    var source = ""
    companion object { private const val serialVersionUID = 1L }
}

/** Mountains, soil, rock, ores, gems and water beneath the ground: generated once, when the world is made. */
object Levels {
    private val dx6 = intArrayOf(1, -1, 0, 0, 0, 0)
    private val dy6 = intArrayOf(0, 0, 1, -1, 0, 0)
    private val dz6 = intArrayOf(0, 0, 0, 0, 1, -1)

    fun cellOf(w: World, i: Int): Cell = CELLS[w.geo[i].toInt()]

    fun terrainFor(c: Cell, z: Int, h: Int): Terrain = when (c) {
        Cell.AIR -> if (z == h && z > 0) Terrain.ROCKY else Terrain.AIR
        Cell.OPEN -> Terrain.ROCKY
        Cell.DIRT -> Terrain.DIRT
        Cell.SAND -> Terrain.SAND
        Cell.WATER -> Terrain.WATER
        else -> Terrain.ROCKY
    }

    /** What the tile at [i] was when the world was made (for everything above or below the ground). */
    fun natural(w: World, i: Int): Tile {
        val c = cellOf(w, i)
        val z = iz(i)
        val h = w.mh[iy(i) * MAP_W + ix(i)].toInt()
        val t = Tile(terrainFor(c, z, h))
        t.cell = c
        t.surface = c == Cell.AIR && z == h && z > 0
        return t
    }

    /** True when a tile off the ground level is exactly as generated, so the save need not record it. */
    fun isPlain(w: World, i: Int, t: Tile): Boolean {
        val c = cellOf(w, i)
        val z = iz(i)
        val h = w.mh[iy(i) * MAP_W + ix(i)].toInt()
        return t.cell == c && t.terrain == terrainFor(c, z, h) && t.surface == (c == Cell.AIR && z == h && z > 0) &&
            !t.water && t.link < 0 && t.feature == Feature.NONE && t.structure == null && !t.floored && t.blueprint == null &&
            t.designation == Designation.NONE && t.itemCount == 0 && t.thing < 0 && t.carcass == null && !t.stockpile &&
            t.crop == null && t.owner < 0 && !t.vein && !t.floodOk && t.refuse == 0 && t.matWood == 0 && t.matStone == 0 &&
            !t.grimy && t.zone == 0 && t.corpse == 0
    }

    // ------------------------------------------------------------------ generation

    fun build(w: World) {
        val rng = w.rng
        val ground = IntArray(LEVEL_TILES)
        // 1. Mountains: cones that never get steeper than one step per tile, so every slope can be walked.
        val mh = w.mh
        java.util.Arrays.fill(mh, 0.toByte())
        var made = 0
        var tries = 0
        val want = 5 + rng.nextInt(5)
        while (made < want && tries++ < 400) {
            val px = 3 + rng.nextInt(MAP_W - 6); val py = 3 + rng.nextInt(MAP_H - 6)
            if (w.tile(px, py).terrain == Terrain.WATER) continue
            val top = 4 + rng.nextInt(7)
            val rx = top * (1.4f + rng.nextFloat() * 1.0f); val ry = top * (1.4f + rng.nextFloat() * 1.0f)
            val gap = max(rx, ry).toInt()
            var ok = hypot((px - w.campX).toFloat(), (py - w.campY).toFloat()) > gap + 11f
            if (ok && tries < 300) {
                // Don't stack a new peak exactly on an old one.
                for (y in max(0, py - 2)..min(MAP_H - 1, py + 2)) for (x in max(0, px - 2)..min(MAP_W - 1, px + 2)) if (mh[y * MAP_W + x] > 3) ok = false
            }
            if (!ok) continue
            for (y in max(0, py - gap - 1)..min(MAP_H - 1, py + gap + 1)) for (x in max(0, px - gap - 1)..min(MAP_W - 1, px + gap + 1)) {
                val d = sqrt(((x - px) / rx) * ((x - px) / rx) + ((y - py) / ry) * ((y - py) / ry))
                if (d >= 1f) continue
                val h = Math.round(top * (1f - d))
                if (h > mh[y * MAP_W + x]) mh[y * MAP_W + x] = h.toByte()
            }
            made++
        }
        // Mountains don't rise out of water, and they keep clear of the camp.
        for (y in 0 until MAP_H) for (x in 0 until MAP_W) {
            val t = w.tile(x, y)
            if (t.terrain == Terrain.WATER) mh[y * MAP_W + x] = 0
            if (hypot((x - w.campX).toFloat(), (y - w.campY).toFloat()) < 9f) mh[y * MAP_W + x] = 0
            ground[y * MAP_W + x] = t.terrain.ordinal
        }
        // Smooth any step of more than one that clearing left behind.
        for (pass in 0 until 12) {
            var changed = false
            for (y in 0 until MAP_H) for (x in 0 until MAP_W) {
                val h = mh[y * MAP_W + x].toInt()
                if (h == 0) continue
                for (k in 0 until 4) {
                    val nx = x + dx6[k]; val ny = y + dy6[k]
                    if (!inMap(nx, ny)) continue
                    if (w.tile(nx, ny).terrain == Terrain.WATER) continue
                    if (h - mh[ny * MAP_W + nx] > 1) { mh[y * MAP_W + x] = (mh[ny * MAP_W + nx] + 1).toByte(); changed = true; break }
                }
            }
            if (!changed) break
        }

        // 2. Distance from shore for the water bodies, so deep water is deeper.
        val shore = IntArray(LEVEL_TILES) { if (w.tiles[idx(ix(it), it / MAP_W)].terrain == Terrain.WATER) -1 else 0 }
        run {
            val q = ArrayDeque<Int>()
            for (k in 0 until LEVEL_TILES) if (shore[k] == 0) { /* land */ }
            val dist = IntArray(LEVEL_TILES) { if (shore[it] == 0) 0 else 99 }
            for (k in 0 until LEVEL_TILES) if (dist[k] == 0) q.add(k)
            while (q.isNotEmpty()) {
                val c = q.poll()!!
                val cx = c % MAP_W; val cy = c / MAP_W
                for (k in 0 until 4) {
                    val nx = cx + dx6[k]; val ny = cy + dy6[k]
                    if (!inMap(nx, ny)) continue
                    val n = ny * MAP_W + nx
                    if (dist[n] > dist[c] + 1) { dist[n] = dist[c] + 1; q.add(n) }
                }
            }
            for (k in 0 until LEVEL_TILES) shore[k] = dist[k]
        }

        // 3. The cells of every column.
        val geo = w.geo
        for (y in 0 until MAP_H) for (x in 0 until MAP_W) {
            val col = y * MAP_W + x
            val h = mh[col].toInt()
            val terr = Terrain.values()[ground[col]]
            val depth = if (terr == Terrain.WATER) 1 + min(shore[col], 5) else 0
            for (z in MIN_Z..MAX_Z) {
                val c: Cell = when {
                    z >= h -> Cell.AIR
                    z >= 0 -> Cell.ROCK
                    h > 0 -> Cell.ROCK
                    terr == Terrain.WATER -> if (-z <= depth) Cell.WATER else Cell.ROCK
                    -z <= 2 -> if (terr == Terrain.SAND) Cell.SAND else Cell.DIRT
                    else -> Cell.ROCK
                }
                geo[idx(x, y, z)] = c.ordinal.toByte()
            }
        }

        // 4. Ores, coal, sand pockets and gems: random clusters that grow in all three dimensions.
        fun cluster(kind: Cell, cx: Int, cy: Int, cz: Int, len: Int, only: Set<Cell>) {
            var x = cx; var y = cy; var z = cz
            repeat(len) {
                if (inMap(x, y) && inZ(z)) {
                    val i = idx(x, y, z)
                    if (CELLS[geo[i].toInt()] in only) geo[i] = kind.ordinal.toByte()
                }
                when (rng.nextInt(6)) { 0 -> x++; 1 -> x--; 2 -> y++; 3 -> y--; 4 -> z++; else -> z-- }
            }
        }
        val earth = setOf(Cell.ROCK, Cell.DIRT)
        val rockOnly = setOf(Cell.ROCK)
        fun scatter(kind: Cell, n: Int, zLo: Int, zHi: Int, lenLo: Int, lenHi: Int, only: Set<Cell>, mountain: Boolean = false) {
            var placed = 0; var guard = 0
            while (placed < n && guard++ < n * 40) {
                val x = rng.nextInt(MAP_W); val y = rng.nextInt(MAP_H)
                val z = zLo + rng.nextInt(zHi - zLo + 1)
                if (mountain && mh[y * MAP_W + x] < 2) continue
                cluster(kind, x, y, if (mountain) rng.nextInt(max(1, mh[y * MAP_W + x].toInt())) else z, lenLo + rng.nextInt(lenHi - lenLo + 1), only)
                placed++
            }
        }
        scatter(Cell.IRON_ORE, 16, -10, -2, 6, 16, earth)
        scatter(Cell.COAL, 14, -10, -2, 6, 14, earth)
        scatter(Cell.SAND, 8, -4, -1, 8, 16, earth)
        scatter(Cell.GEMS, 6, -10, -6, 2, 5, rockOnly)
        scatter(Cell.IRON_ORE, 6, 0, 0, 5, 12, rockOnly, mountain = true)
        scatter(Cell.COAL, 4, 0, 0, 4, 10, rockOnly, mountain = true)
        scatter(Cell.GEMS, 4, 0, 0, 2, 4, rockOnly, mountain = true)
        // A little of everything within a day's digging of camp.
        for (k in 0 until 3) {
            val a = rng.nextFloat() * 6.283f
            val r = 5f + rng.nextFloat() * 7f
            val x = w.campX + (r * kotlin.math.cos(a)).toInt(); val y = w.campY + (r * kotlin.math.sin(a)).toInt()
            cluster(Cell.IRON_ORE, x, y, -2 - rng.nextInt(3), 14, earth)
            cluster(Cell.COAL, x + 2, y - 1, -3 - rng.nextInt(3), 12, earth)
        }
        cluster(Cell.SAND, w.campX + 4, w.campY - 5, -1, 14, earth)

        // 5. Underground water: pockets of it in the rock, away from camp.
        var pockets = 0; tries = 0
        val wantPockets = 6 + rng.nextInt(4)
        while (pockets < wantPockets && tries++ < 300) {
            val x = 3 + rng.nextInt(MAP_W - 6); val y = 3 + rng.nextInt(MAP_H - 6)
            if (hypot((x - w.campX).toFloat(), (y - w.campY).toFloat()) < 8f) continue
            val z = -3 - rng.nextInt(7)
            val r = 2 + rng.nextInt(2)
            for (zz in z - r..z + r) for (yy in y - r..y + r) for (xx in x - r..x + r) {
                if (!inMap(xx, yy) || !inZ(zz) || zz > -2) continue
                val d = sqrt(((xx - x) * (xx - x) + (yy - y) * (yy - y) + (zz - z) * (zz - z)).toFloat())
                if (d > r + 0.4f * rng.nextFloat() - 0.2f) continue
                val i = idx(xx, yy, zz)
                if (CELLS[geo[i].toInt()].solid) geo[i] = Cell.WATER.ordinal.toByte()
            }
            pockets++
        }

        // 6. Moisture: earth near water is damp, fading over four cells.
        val moist = w.moist
        java.util.Arrays.fill(moist, 0.toByte())
        run {
            val dist = ByteArray(TOTAL_TILES) { 100 }
            val q = ArrayDeque<Int>()
            for (i in 0 until TOTAL_TILES) {
                val z = iz(i)
                val src = CELLS[geo[i].toInt()] == Cell.WATER || (z == 0 && w.tiles[i].terrain == Terrain.WATER)
                if (src) { dist[i] = 0; q.add(i) }
            }
            while (q.isNotEmpty()) {
                val c = q.poll()!!
                val d = dist[c].toInt()
                if (d >= 4) continue
                val x = ix(c); val y = iy(c); val z = iz(c)
                for (k in 0 until 6) {
                    val nx = x + dx6[k]; val ny = y + dy6[k]; val nz = z + dz6[k]
                    if (!inMap(nx, ny) || !inZ(nz)) continue
                    val n = idx(nx, ny, nz)
                    if (dist[n] <= d + 1) continue
                    val nc = CELLS[geo[n].toInt()]
                    // Damp spreads through earth, and along the surface at ground level; not through the sky.
                    if (nc == Cell.AIR && nz != 0) continue
                    dist[n] = (d + 1).toByte()
                    moist[n] = (5 - (d + 1)).toByte()
                    q.add(n)
                }
            }
        }

        // 7. Put the cells into the live tiles.
        for (i in 0 until TOTAL_TILES) {
            val z = iz(i)
            val c = CELLS[geo[i].toInt()]
            val t = w.tiles[i]
            val x = ix(i); val y = iy(i)
            val h = mh[y * MAP_W + x].toInt()
            if (z == 0) {
                t.cell = c
                if (c == Cell.AIR) t.surface = t.terrain != Terrain.WATER
                else { t.terrain = Terrain.ROCKY; t.surface = false; t.feature = Feature.NONE; t.vein = false; t.berries = 0; t.stockpile = false }
            } else {
                t.cell = c
                t.terrain = terrainFor(c, z, h)
                t.surface = c == Cell.AIR && z == h && z > 0
            }
        }
        // Boulders on the high ground, some of them iron-bearing.
        for (y in 0 until MAP_H) for (x in 0 until MAP_W) {
            val h = mh[y * MAP_W + x].toInt()
            if (h < 1) continue
            if (rng.nextFloat() < 0.12f) {
                val t = w.tiles[idx(x, y, h)]
                t.feature = Feature.BOULDER
                t.vein = rng.nextFloat() < 0.3f
            }
        }
    }

    // ------------------------------------------------------------------ water

    fun isSource(w: World, j: Int): Boolean = w.tiles[j].cell == Cell.WATER

    /** 0 = dry. 1 = damp ground, 2 = water within two cells, 3 = water in the very next cell: it will break through. */
    fun waterRisk(w: World, i: Int): Int {
        val x = ix(i); val y = iy(i); val z = iz(i)
        for (k in 0 until 6) {
            val nx = x + dx6[k]; val ny = y + dy6[k]; val nz = z + dz6[k]
            if (!inMap(nx, ny) || !inZ(nz)) continue
            if (isSource(w, idx(nx, ny, nz))) return 3
        }
        for (zz in z - 2..z + 2) for (yy in y - 2..y + 2) for (xx in x - 2..x + 2) {
            if (!inMap(xx, yy) || !inZ(zz)) continue
            if (isSource(w, idx(xx, yy, zz))) return 2
        }
        return if (w.moist[i] > 0) 1 else 0
    }

    fun riskText(r: Int): String = when (r) {
        3 -> "WATER right behind this wall. Breaking through will flood this level and everything connected below it."
        2 -> "Water is very close. Digging here may break into it."
        1 -> "The rock is damp. There is water nearby."
        else -> ""
    }

    /** The highest cell of the water body touching [i]: how far up a breach will rise. */
    private fun waterTop(w: World, i: Int): Int {
        val x = ix(i); val y = iy(i); val z = iz(i)
        var top = MIN_Z
        val seen = HashSet<Int>()
        val q = ArrayDeque<Int>()
        for (k in 0 until 6) {
            val nx = x + dx6[k]; val ny = y + dy6[k]; val nz = z + dz6[k]
            if (!inMap(nx, ny) || !inZ(nz)) continue
            val n = idx(nx, ny, nz)
            if (isSource(w, n) && seen.add(n)) q.add(n)
        }
        while (q.isNotEmpty() && seen.size < 4000) {
            val c = q.poll()!!
            top = max(top, iz(c))
            val cx = ix(c); val cy = iy(c); val cz = iz(c)
            for (k in 0 until 6) {
                val nx = cx + dx6[k]; val ny = cy + dy6[k]; val nz = cz + dz6[k]
                if (!inMap(nx, ny) || !inZ(nz)) continue
                val n = idx(nx, ny, nz)
                if (isSource(w, n) && seen.add(n)) q.add(n)
            }
        }
        return top
    }

    /** Called when a cell opens: if natural water is next to it, the water breaks in. Returns true on a breach. */
    fun breach(w: World, i: Int, by: String): Boolean {
        if (waterRisk(w, i) < 3) return false
        val top = waterTop(w, i)
        val t = w.tiles[i]
        t.water = true
        val f = Flood(top)
        f.source = by
        f.front.add(i)
        w.floods.add(f)
        return true
    }

    private fun open(t: Tile): Boolean = !t.cell.solid && !t.water && (t.cell == Cell.OPEN || t.terrain != Terrain.AIR || t.floored || t.link >= 0)

    /** Spread every flood by one step. Water runs sideways, down any stairs, and up only as far as the water it came from. */
    fun floodStep(w: World) {
        val it = w.floods.iterator()
        while (it.hasNext()) {
            val f = it.next()
            val next = ArrayList<Int>()
            for (c in f.front) {
                val x = ix(c); val y = iy(c); val z = iz(c)
                for (k in 0 until 4) {
                    val nx = x + dx6[k]; val ny = y + dy6[k]
                    if (!inMap(nx, ny)) continue
                    val n = idx(nx, ny, z)
                    val nt = w.tiles[n]
                    if (z <= f.cap && open(nt)) { nt.water = true; next.add(n) }
                }
                val l = w.tiles[c].link
                if (l >= 0) {
                    val nt = w.tiles[l]
                    val lz = iz(l)
                    if (lz < z || lz <= f.cap) if (open(nt) && !nt.water) { nt.water = true; next.add(l) }
                }
            }
            f.front = next
            if (next.isEmpty()) it.remove()
            w.floodChanged = true
        }
    }

    /** Anyone standing in a flooded cell scrambles to the nearest dry floor, or drowns if there is none within reach. */
    fun rescue(w: World) {
        for (p in ArrayList(w.people)) {
            if (p.body.dead || !w.tiles[p.tile].water) continue
            val spot = nearestDry(w, p.tile)
            w.cancelAction(p)
            p.path = null
            if (spot >= 0) {
                p.x = ix(spot) + 0.5f; p.y = iy(spot) + 0.5f; p.z = iz(spot)
                p.prevX = p.x; p.prevY = p.y
                w.log("${p.name} scrambled clear of the rising water.", LogKind.WORLD)
                p.remember(w, MemoryKind.HURT, what = "the water pouring in")
            } else {
                w.log("${p.name} was caught by the flood and drowned.", LogKind.WORLD)
                p.body.die("drowned in a flooded tunnel")
            }
        }
    }

    /**
     * Someone sealed into a pocket nobody can reach (a flood that threw them onto an island of floor, a tunnel that
     * was filled in, a floor torn up under them) works free: after two hours with no route to the camp they dig or
     * climb their way out and end up at the camp.
     */
    fun unstick(w: World) {
        var ref = -1
        for (r in 0..4) {
            for (dy in -r..r) for (dx in -r..r) {
                if (ref >= 0) break
                if (maxOf(kotlin.math.abs(dx), kotlin.math.abs(dy)) != r) continue
                val x = w.campX + dx; val y = w.campY + dy
                if (!inMap(x, y)) continue
                val i = idx(x, y, 0)
                if (w.tiles[i].passable && !w.tiles[i].water) ref = i
            }
            if (ref >= 0) break
        }
        if (ref < 0) return
        for (p in ArrayList(w.people)) {
            if (p.body.dead || p.carriedBy != 0) { p.stuckHours = 0; continue }
            val route = Pathfinder.find(w, p.tile, ref, false, 30000)
            if (route != null) { p.stuckHours = 0; continue }
            if (++p.stuckHours < 2) continue
            p.stuckHours = 0
            w.cancelAction(p)
            p.path = null
            val spot = neighbourSpot(w, ref)
            p.x = ix(spot) + 0.5f; p.y = iy(spot) + 0.5f; p.z = iz(spot); p.prevX = p.x; p.prevY = p.y
            w.log("${p.name} was cut off with no way out, and worked free back to camp.", LogKind.WORLD)
        }
    }

    private fun neighbourSpot(w: World, ref: Int): Int {
        val free = w.neighbours(ref).filter { w.tiles[it].passable && !w.tiles[it].water && w.people.none { o -> o.tile == it } }
        return free.firstOrNull() ?: ref
    }

    private fun nearestDry(w: World, from: Int): Int {
        val seen = HashSet<Int>()
        val q = ArrayDeque<Int>()
        q.add(from); seen.add(from)
        while (q.isNotEmpty() && seen.size < 900) {
            val c = q.poll()!!
            val t = w.tiles[c]
            if (!t.water && t.passable) return c
            val x = ix(c); val y = iy(c); val z = iz(c)
            for (k in 0 until 8) {
                val nx = x + intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)[k]; val ny = y + intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)[k]
                if (!inMap(nx, ny)) continue
                val n = idx(nx, ny, z)
                if (w.tiles[n].cell.solid || w.tiles[n].terrain == Terrain.AIR && !w.tiles[n].floored) continue
                if (seen.add(n)) q.add(n)
            }
            if (t.link >= 0 && seen.add(t.link)) q.add(t.link)
        }
        return -1
    }
}
