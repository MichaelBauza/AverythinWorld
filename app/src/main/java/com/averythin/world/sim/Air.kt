package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/**
 * What is hanging in the air, tile by tile, stored sparsely:
 * smoke (soot and carbon monoxide), thin air (an oxygen deficit; 0 = fresh) and firedamp (methane from coal).
 */
class Air : Serializable {
    val smoke = HashMap<Int, Float>()
    val low = HashMap<Int, Float>()
    val damp = HashMap<Int, Float>()
    companion object { private const val serialVersionUID = 1L }
}

/**
 * Air, smoke and gas. Everything spreads through open tiles, leaks slowly through doors, is blocked by walls and
 * rock, and drains away into the open sky. Fires use up oxygen and make smoke; people breathe it.
 */
object Atmosphere {
    private val DX = intArrayOf(1, -1, 0, 0)
    private val DY = intArrayOf(0, 0, 1, -1)

    fun air(w: World): Air = w.airField ?: Air().also { w.airField = it }

    fun smokeAt(w: World, i: Int): Float = w.airField?.smoke?.get(i) ?: 0f
    fun lowAt(w: World, i: Int): Float = w.airField?.low?.get(i) ?: 0f
    fun dampAt(w: World, i: Int): Float = w.airField?.damp?.get(i) ?: 0f

    /** Usable oxygen, 0..1 (1 is fresh air, about 21%). Firedamp displaces it. */
    fun breathable(w: World, i: Int): Float {
        val a = w.airField ?: return 1f
        val l = a.low[i] ?: 0f
        val m = a.damp[i] ?: 0f
        return ((1f - l) * (1f - 0.9f * m)).coerceIn(0f, 1f)
    }

    fun add(w: World, map: HashMap<Int, Float>, i: Int, v: Float, cap: Float = 1.5f) {
        if (v <= 0f) return
        map[i] = min(cap, (map[i] ?: 0f) + v)
    }

    // ------------------------------------------------------------ the shape of the air

    /** How freely air moves through a tile: 0 is shut (rock, walls), a closed door leaks a little. */
    private fun perm(w: World, t: Tile, i: Int): Float {
        if (t.cell.solid || t.water) return 0f
        return when (t.structure) {
            Structure.WALL_WOOD, Structure.WALL_STONE -> 0f
            Structure.DOOR -> if (t.doorMode == 2 || w.people.any { it.tile == i }) 1f else 0.12f
            else -> 1f
        }
    }

    /** Open to the sky: outdoors, above ground, not under a roof. */
    fun sky(w: World, i: Int, t: Tile): Boolean =
        t.room < 0 && !t.cell.solid && !t.water && iz(i) >= w.mh[i % LEVEL_TILES].toInt() && (t.structure?.blocks != true || t.structure == Structure.CHIMNEY)

    private fun vertOpen(lower: Tile, upper: Tile): Boolean =
        lower.room < 0 && !lower.cell.solid && !upper.cell.solid && !lower.water && !upper.water && !upper.floored && upper.structure?.isFloor != true

    private fun nbrs(w: World, i: Int, out: IntArray): Int {
        var n = 0
        val x = ix(i); val y = iy(i)
        for (d in 0 until 4) {
            val nx = x + DX[d]; val ny = y + DY[d]
            if (inMap(nx, ny)) out[n++] = i + DX[d] + DY[d] * MAP_W
        }
        val t = w.tiles[i]
        if (i + LEVEL_TILES < TOTAL_TILES && vertOpen(t, w.tiles[i + LEVEL_TILES])) out[n++] = i + LEVEL_TILES
        if (i - LEVEL_TILES >= 0 && vertOpen(w.tiles[i - LEVEL_TILES], t)) out[n++] = i - LEVEL_TILES
        if (t.link >= 0 && n < out.size) out[n++] = t.link
        return n
    }

    private fun diffuse(w: World, f: HashMap<Int, Float>, rate: Float, rise: Float, ventKeep: Float, decay: Float, cap: Float) {
        if (f.isEmpty()) return
        val buf = IntArray(8)
        val cells = HashSet<Int>()
        for (i in f.keys) { cells.add(i); val n = nbrs(w, i, buf); for (k in 0 until n) cells.add(buf[k]) }
        val out = HashMap<Int, Float>()
        for (i in cells) {
            val t = w.tiles[i]
            val pi = perm(w, t, i)
            if (pi <= 0f) continue
            val cur = f[i] ?: 0f
            var v = cur
            val n = nbrs(w, i, buf)
            for (k in 0 until n) {
                val j = buf[k]
                val pj = perm(w, w.tiles[j], j)
                if (pj <= 0f) continue
                v += min(pi, pj) * rate * ((f[j] ?: 0f) - cur)
            }
            v *= 1f - decay
            if (sky(w, i, t)) v *= ventKeep
            if (v > 0.002f) out[i] = min(cap, v)
        }
        // Light gas climbs, heavy gas sinks.
        if (rise != 0f) {
            val moves = ArrayList<Triple<Int, Int, Float>>()
            for ((i, v) in out) {
                val j = if (rise > 0f) i + LEVEL_TILES else i - LEVEL_TILES
                if (j < 0 || j >= TOTAL_TILES) continue
                val ok = if (rise > 0f) vertOpen(w.tiles[i], w.tiles[j]) else vertOpen(w.tiles[j], w.tiles[i])
                if (ok) moves.add(Triple(i, j, kotlin.math.abs(rise) * v))
            }
            // A chimney draws smoke hard up its flue.
            if (rise > 0f) for (c in Fire.hotList(w)) {
                val ct = w.tiles[c]
                if (ct.structure != Structure.CHIMNEY || ct.link <= c) continue
                val cx = ix(c); val cy = iy(c)
                for (dy in -2..2) for (dx in -2..2) {
                    if (!inMap(cx + dx, cy + dy)) continue
                    val j = c + dx + dy * MAP_W
                    if (j != c && (ct.room < 0 || w.tiles[j].room != ct.room)) continue
                    val v = out[j] ?: continue
                    val pull = if (dx == 0 && dy == 0) 0.7f else if (kotlin.math.abs(dx) <= 1 && kotlin.math.abs(dy) <= 1) 0.3f else 0.12f
                    moves.add(Triple(j, ct.link, pull * v))
                }
            }
            for ((i, j, amt) in moves) {
                out[i] = ((out[i] ?: 0f) - amt).coerceAtLeast(0f)
                out[j] = min(cap, (out[j] ?: 0f) + amt)
            }
        }
        f.clear()
        for ((i, v) in out) if (v > 0.002f) f[i] = v
    }

    // ------------------------------------------------------------ every 10 ticks

    fun step(w: World) {
        sources(w)
        val a = w.airField
        if (a != null) {
            diffuse(w, a.smoke, 0.16f, 0.10f, 0.35f, 0.012f, 1.5f)
            diffuse(w, a.low, 0.14f, -0.05f, 0f, 0f, 1f)
            diffuse(w, a.damp, 0.15f, 0.10f, 0.3f, 0f, 1f)
            if (a.damp.isNotEmpty()) firedamp(w, a)
        }
        persons(w)
    }

    private val benches = setOf(Structure.STOVE, Structure.FORGE, Structure.KILN)

    private fun sources(w: World) {
        val a = air(w)
        for (p in w.people) {
            if (p.body.dead) continue
            // Breathing uses up air; people at work or in a hurry use more.
            val use = if (p.asleep) 0.009f else 0.0135f
            add(w, a.low, p.tile, use * (if (p.age < 8) 0.5f else 1f), 1f)
            val act = p.action
            if (act != null && (act.type == ActionType.COOK || act.type == ActionType.CRAFT) && act.target >= 0) {
                val s = w.tiles[act.target].structure
                if (s in benches) { add(w, a.smoke, act.target, 0.012f); add(w, a.low, act.target, 0.004f, 1f) }
            }
        }
        // Open flames smoulder: the campfire, hearths and (a little) torches.
        if (w.fireLit) { val ct = w.campTile(); add(w, a.smoke, ct, 0.02f); add(w, a.low, ct, 0.004f, 1f) }
        for (s in Fire.hotList(w)) {
            val st = w.tiles[s]
            if (st.structure == Structure.HEARTH) { add(w, a.smoke, s, 0.009f); add(w, a.low, s, 0.002f, 1f) }
            else if (st.structure == Structure.TORCH && (w.isNight || iz(s) < 0)) add(w, a.smoke, s, 0.002f)
        }
        // Coal seams breathe out firedamp into any open space beside them.
        if (w.tick % 60L == 0L) seep(w, a)
    }

    private fun seep(w: World, a: Air) {
        var faces = w.coalFaces
        if (faces == null || w.tick - w.coalAt > 1200L) {
            val list = ArrayList<Int>()
            for (i in 0 until TOTAL_TILES) {
                if (w.tiles[i].cell != Cell.COAL) continue
                val x = ix(i); val y = iy(i)
                var open = false
                for (d in 0 until 4) { val nx = x + DX[d]; val ny = y + DY[d]; if (inMap(nx, ny) && !w.tiles[i + DX[d] + DY[d] * MAP_W].cell.solid) { open = true; break } }
                if (!open && i + LEVEL_TILES < TOTAL_TILES && !w.tiles[i + LEVEL_TILES].cell.solid) open = true
                if (!open && i - LEVEL_TILES >= 0 && !w.tiles[i - LEVEL_TILES].cell.solid) open = true
                if (open) list.add(i)
            }
            faces = list.toIntArray(); w.coalFaces = faces; w.coalAt = w.tick
        }
        for (i in faces) {
            if (w.tiles[i].cell != Cell.COAL) continue
            val x = ix(i); val y = iy(i)
            for (d in 0 until 4) {
                val nx = x + DX[d]; val ny = y + DY[d]
                if (!inMap(nx, ny)) continue
                val j = i + DX[d] + DY[d] * MAP_W
                if (!w.tiles[j].cell.solid && !w.tiles[j].water && !sky(w, j, w.tiles[j])) add(w, a.damp, j, 0.003f, 1f)
            }
            if (i + LEVEL_TILES < TOTAL_TILES && !w.tiles[i + LEVEL_TILES].cell.solid && !sky(w, i + LEVEL_TILES, w.tiles[i + LEVEL_TILES])) add(w, a.damp, i + LEVEL_TILES, 0.003f, 1f)
            if (i - LEVEL_TILES >= 0 && !w.tiles[i - LEVEL_TILES].cell.solid) add(w, a.damp, i - LEVEL_TILES, 0.003f, 1f)
        }
    }

    // ------------------------------------------------------------ firedamp

    private fun lit(w: World, i: Int): Boolean {
        val t = w.tiles[i]
        if (t.fire > 0) return true
        if (t.structure == Structure.TORCH && (w.isNight || iz(i) < 0)) return true
        if (t.structure == Structure.HEARTH) return true
        return false
    }

    private fun firedamp(w: World, a: Air) {
        var boom = -1
        for ((i, v) in a.damp) {
            if (v < 0.05f || v > 0.6f) continue
            if (lit(w, i)) { boom = i; break }
            if (w.people.any { it.tile == i && it.action?.type == ActionType.SMOKE }) { boom = i; break }
        }
        if (boom >= 0) explode(w, a, boom)
    }

    private fun explode(w: World, a: Air, start: Int) {
        val seen = HashSet<Int>()
        val queue = ArrayDeque<Int>()
        queue.add(start); seen.add(start)
        val buf = IntArray(8)
        var total = 0f
        while (queue.isNotEmpty() && seen.size < 160) {
            val i = queue.removeFirst()
            total += a.damp[i] ?: 0f
            val n = nbrs(w, i, buf)
            for (k in 0 until n) { val j = buf[k]; if (j !in seen && (a.damp[j] ?: 0f) >= 0.03f) { seen.add(j); queue.add(j) } }
        }
        val where = start
        for (i in seen) {
            val v = a.damp[i] ?: 0f
            a.damp.remove(i)
            add(w, a.smoke, i, 0.6f)
            add(w, a.low, i, 0.35f, 1f)
            val x = ix(i); val y = iy(i); val z = iz(i)
            for (p in w.people) {
                if (p.body.dead || p.tile != i) continue
                val parts = listOf(BodyPart.TORSO, BodyPart.HEAD, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG)
                p.body.hit(w.rng, InjuryType.BURN, 3f + 14f * v + w.rng.nextFloat() * 3f, "an explosion of firedamp", parts[w.rng.nextInt(parts.size)])
                p.body.hit(w.rng, InjuryType.CRUSH, 2f + 9f * v, "the blast of firedamp", parts[w.rng.nextInt(parts.size)])
                p.body.recompute()
                w.floater(p.x, p.y - 0.6f, "Blast!", 0xFFFF7A6B.toInt())
            }
            val t = w.tiles[i]
            if (t.structure != null && Grime.wooden.contains(t.structure) && w.rng.nextFloat() < 0.5f) { t.structure = null; w.roomsDirty = true }
            if (w.rng.nextFloat() < 0.35f) Fire.ignite(w, i, "", true)
            if (inMap(x, y) && z > -100) { /* flames flung out */ }
        }
        w.log("Firedamp exploded in the workings!", LogKind.WORLD)
        w.chronicle("Firedamp exploded in the mine.", 3, emptyList(), 10f)
        Notices.post(w, NoticeKind.FIRE, "Explosion! Firedamp has gone up.", where, key = "boom-${where / 64}", lifetime = 600)
    }

    // ------------------------------------------------------------ people breathe

    /** Air nobody should walk into: thick smoke, gas, thin air or flames. */
    fun foul(w: World, i: Int): Boolean {
        val a = w.airField ?: return w.tiles[i].fire > 0
        if (w.tiles[i].fire > 0) return true
        if ((a.smoke[i] ?: 0f) > 0.12f || (a.damp[i] ?: 0f) > 0.03f) return true
        val l = a.low[i] ?: 0f
        return l > 0.16f
    }

    /** How the air here feels, for the screen. */
    fun feel(w: World, i: Int): String? {
        val s = smokeAt(w, i); val m = dampAt(w, i); val o = breathable(w, i)
        return when {
            m > 0.12f -> "Choking firedamp hangs here: it burns and it smothers."
            s > 0.5f -> "Thick, choking smoke."
            s > 0.16f -> "Smoke hangs in the air."
            m > 0.03f -> "A sour, gassy smell: firedamp."
            o < 0.6f -> "The air is dangerously thin."
            o < 0.82f -> "The air is thin and hard to breathe."
            o < 0.93f -> "The air is stuffy."
            s > 0.04f -> "A haze of smoke."
            else -> null
        }
    }

    private fun persons(w: World) {
        val a = w.airField
        for (p in w.people) {
            if (p.body.dead) continue
            val b = p.body
            val i = p.tile
            val t = w.tiles[i]
            val s = a?.smoke?.get(i) ?: 0f
            val m = a?.damp?.get(i) ?: 0f
            val o2 = breathable(w, i)
            // Carbon monoxide builds in smoke and clears in clean air.
            if (s > 0.02f) p.co = min(1.2f, p.co + s * 0.3f) else p.co *= 0.96f
            val need = max(p.co - 0.15f, (0.82f - o2) / 0.4f).coerceAtLeast(0f) * (1.5f - 0.55f * b.breathing.coerceIn(0f, 1f))
            val before = b.airLack
            b.airLack = if (need > b.airLack) min(1f, b.airLack + min(0.2f, (need - b.airLack) * 0.6f)) else max(0f, b.airLack - 0.06f)
            if (b.airLack >= 0.97f) {
                p.chokeTicks++
                if (p.chokeTicks >= 3) b.die(if (s > 0.1f || p.co > 0.4f) "suffocated in smoke" else "suffocated in thin air")
            } else p.chokeTicks = max(0, p.chokeTicks - 1)
            // Smoke scorches the lungs.
            if (s > 0.12f && b.breathing > 0.02f && w.rng.nextFloat() < min(0.7f, s * 1.1f)) {
                val lung = if (w.rng.nextBoolean()) BodyPart.LEFT_LUNG else BodyPart.RIGHT_LUNG
                if (!b.isMissing(lung)) {
                    b.hit(w.rng, InjuryType.INHALATION, 0.3f + min(1f, s) * 1.4f, "breathing smoke", lung)
                    w.floater(p.x, p.y - 0.6f, "Coughing", 0xFFB0B0B0.toInt())
                    if (w.rng.nextFloat() < 0.5f) p.remember(w, MemoryKind.CHOKED)
                }
            }
            // Radiant heat from a fire next door.
            if (t.fire <= 0 && b.airLack < 0.9f) {
                var near = false
                val x = ix(i); val y = iy(i); val z = iz(i)
                loop@ for (dy in -1..1) for (dx in -1..1) {
                    if ((dx != 0 || dy != 0) && inMap(x + dx, y + dy) && w.tiles[idx(x + dx, y + dy, z)].fire > 0) { near = true; break@loop }
                }
                if (near && w.rng.nextFloat() < 0.08f) {
                    val part = listOf(BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.TORSO)[w.rng.nextInt(5)]
                    b.hit(w.rng, InjuryType.BURN, 0.5f + w.rng.nextFloat() * 1.2f, "the heat of a fire", part)
                }
            }
            if (before > 0f || b.airLack > 0f || s > 0.02f) b.recompute()
            // Anyone who can still move gets out.
            if (!b.downed && p.age >= 3 && b.airLack < 0.8f) {
                val threatened = t.fire > 0 || s > 0.16f || o2 < 0.78f || m > 0.10f
                if (threatened) flee(w, p, s, m, o2)
            }
        }
    }

    private fun safe(w: World, i: Int): Boolean {
        val t = w.tiles[i]
        if (t.fire > 0) return false
        if (smokeAt(w, i) > 0.04f || dampAt(w, i) > 0.02f || breathable(w, i) < 0.92f) return false
        val x = ix(i); val y = iy(i); val z = iz(i)
        for (dy in -1..1) for (dx in -1..1) if (inMap(x + dx, y + dy) && w.tiles[idx(x + dx, y + dy, z)].fire > 0) return false
        return true
    }

    private fun flee(w: World, p: Person, s: Float, m: Float, o2: Float) {
        if (p.action?.type == ActionType.EVACUATE) return
        // Firefighters at the edge of a small blaze stay at their work, unless the air is bad.
        if (p.action?.type == ActionType.CLEAN && s < 0.3f && o2 > 0.8f && m < 0.05f && w.tiles[p.tile].fire <= 0) return
        val dest = safeSpot(w, p) ?: return
        w.cancelAction(p)
        p.asleep = false
        p.action = Action(ActionType.EVACUATE, dest)
        p.path = null
        if (w.rng.nextFloat() < 0.6f) p.say(w, if (m > 0.1f) "Gas! Get out!" else if (s > 0.16f) "Smoke! Get out!" else "Can't breathe!")
        p.remember(w, MemoryKind.FIRE_FRIGHT)
    }

    /** A place with clean air well clear of trouble: outdoors if possible. */
    private fun good(w: World, i: Int): Boolean {
        if (!safe(w, i)) return false
        if (sky(w, i, w.tiles[i])) return true
        return breathable(w, i) > 0.97f && smokeAt(w, i) < 0.01f
    }

    private fun safeSpot(w: World, p: Person): Int? {
        val start = p.tile
        val seen = HashSet<Int>(); seen.add(start)
        val queue = ArrayDeque<Int>(); queue.add(start)
        var steps = 0
        var fallback = -1
        val goods = ArrayList<Int>()
        while (queue.isNotEmpty() && steps < 3000) {
            val i = queue.removeFirst(); steps++
            if (i != start && w.tiles[i].passable) {
                if (good(w, i)) { goods.add(i); if (goods.size >= 6) break }
                else if (fallback < 0 && safe(w, i)) fallback = i
            }
            val x = ix(i); val y = iy(i)
            val t = w.tiles[i]
            val next = ArrayList<Int>(5)
            for (d in 0 until 4) { val nx = x + DX[d]; val ny = y + DY[d]; if (inMap(nx, ny)) next.add(i + DX[d] + DY[d] * MAP_W) }
            if (t.link >= 0) next.add(t.link)
            for (j in next) {
                if (j in seen) continue
                val n = w.tiles[j]
                if (!n.passable && !(n.structure == Structure.DOOR && n.doorMode != 1)) continue
                if (n.fire > 0) continue
                seen.add(j); queue.add(j)
            }
            // Once a clean spot is in reach, stop looking far beyond it.
            if (goods.isNotEmpty() && steps > 400) break
        }
        if (goods.isNotEmpty()) return goods[w.rng.nextInt(goods.size)]
        return if (fallback >= 0) fallback else null
    }
}

/**
 * Fire. A burning tile eats whatever can burn there, layer by layer (an object, a wall, a floor, stored wood, a tree, a crop,
 * the grass), makes smoke, and uses up the air. It spreads to neighbours that can burn, and starves without oxygen.
 */
object Fire {
    private enum class Layer { THING, STRUCTURE, FLOOR, STACK, FEATURE, CROP, GRASS, CARCASS }
    private class Fuel(val layer: Layer, val flam: Float, val ticks: Float, val smoke: Float)

    private val stackFlam = mapOf(
        CarryKind.WOOD to 0.7f, CarryKind.FIBRE to 0.55f, CarryKind.CLOTH to 0.45f, CarryKind.GRAIN to 0.4f, CarryKind.LEAF to 0.5f,
        CarryKind.HEMP to 0.5f, CarryKind.CIGAR to 0.5f, CarryKind.CIGARETTE to 0.5f, CarryKind.GARBAGE to 0.45f, CarryKind.ALE to 0.3f,
        CarryKind.HIDE to 0.2f, CarryKind.LEATHER to 0.25f, CarryKind.FUR to 0.3f, CarryKind.PELT to 0.25f, CarryKind.COAL to 0.12f
    )

    /** How dry the land is: 0 sodden .. 1 tinder. */
    private fun dryness(w: World): Float {
        val season = when (w.season) { Season.SUMMER -> 1f; Season.AUTUMN -> 0.6f; Season.SPRING -> 0.3f; Season.WINTER -> 0.02f }
        if (w.weather == Weather.SNOW) return 0f
        return (w.dryDays / 8f).coerceIn(0f, 1f) * season
    }

    private fun fuelOf(w: World, i: Int, t: Tile): Fuel? {
        val d = dryness(w)
        w.things[t.thing]?.let { return Fuel(Layer.THING, 0.3f, 60f, 0.8f) }
        val s = t.structure
        if (s != null && (s in Grime.wooden)) return Fuel(Layer.STRUCTURE, 0.45f, if (s == Structure.DOOR) 80f else 100f, 1f)
        if (t.floored) return Fuel(Layer.FLOOR, 0.4f, 80f, 0.8f)
        if (t.itemCount > 0) { val f = stackFlam[t.item]; if (f != null) return Fuel(Layer.STACK, f, 30f + t.itemCount * 2.5f, 1f) }
        when (t.feature) {
            Feature.TREE -> return Fuel(Layer.FEATURE, 0.02f + 0.3f * d, 160f, 1.3f)
            Feature.BUSH -> return Fuel(Layer.FEATURE, 0.03f + 0.35f * d, 50f, 0.7f)
            else -> {}
        }
        if (t.crop != null && t.cropGrowth >= 0f) return Fuel(Layer.CROP, 0.03f + 0.35f * d, 50f, 0.6f)
        if (t.carcass != null) return Fuel(Layer.CARCASS, 0.12f, 60f, 1.2f)
        if (t.terrain == Terrain.GRASS && t.cell == Cell.AIR && !t.water) return Fuel(Layer.GRASS, 0.01f + 0.32f * d, 20f, 0.45f)
        return null
    }

    fun flammable(w: World, i: Int): Boolean = fuelOf(w, i, w.tiles[i]) != null

    fun ignite(w: World, i: Int, why: String, quiet: Boolean = false) {
        val t = w.tiles[i]
        if (t.fire > 0) return
        t.fire = 25 + (if (t.liquid.flammable) (t.wet * 140f).toInt() else 0)
        w.fireSet().add(i)
        Grime.mark(w, i)
        if (why.isNotEmpty()) {
            w.log(why, LogKind.WORLD)
            Notices.post(w, NoticeKind.FIRE, "Fire! $why", i, key = "fire-${i / 64}", lifetime = 400)
            if (w.tiles[i].room >= 0 || w.people.any { Math.abs(it.tileX - ix(i)) < 8 && Math.abs(it.tileY - iy(i)) < 8 }) w.chronicle(why, 2, emptyList(), 8f)
        } else if (!quiet) {
            Notices.post(w, NoticeKind.FIRE, "Fire is spreading.", i, key = "fire-${i / 64}", lifetime = 300)
        }
    }

    fun out(w: World, i: Int) {
        val t = w.tiles[i]
        t.fire = 0; t.burn = 0f
        w.fireSet().remove(i)
    }

    private fun consume(w: World, i: Int, t: Tile, f: Fuel) {
        t.burn = 0f
        when (f.layer) {
            Layer.THING -> w.things[t.thing]?.let { th ->
                if (th.value >= 30) w.log("A fire destroyed ${th.indefinite()}.", LogKind.WORLD)
                w.destroyThing(th); t.thing = -1
            }
            Layer.STRUCTURE -> {
                val what = t.structure?.label?.lowercase() ?: "wooden thing"
                t.structure = null; t.owner = -1
                w.roomsDirty = true
                w.log("A fire burned away the $what.", LogKind.WORLD)
                if (what.contains("wall") || what == "door") w.chronicle("A fire burned away a $what.", 2, emptyList(), 8f)
            }
            Layer.FLOOR -> { t.floored = false; w.roomsDirty = true }
            Layer.STACK -> {
                if (t.itemCount >= 10) w.log("Stored ${t.item.label} burned up.", LogKind.WORLD)
                t.itemCount = 0; t.item = CarryKind.NONE; w.stockDirty = true
            }
            Layer.FEATURE -> { t.feature = Feature.NONE; t.berries = 0; t.filth = min(1f, t.filth + 0.2f); t.designation = Designation.NONE }
            Layer.CROP -> { t.cropGrowth = -1f }
            Layer.CARCASS -> { t.carcass = null }
            Layer.GRASS -> { t.terrain = Terrain.DIRT; t.filth = min(1f, t.filth + 0.25f) }
        }
        w.roomsDirty = true
    }

    /** Every 5 ticks. */
    fun step(w: World) {
        if (w.tick % 10L == 0L) sparks(w)
        val fires = w.fireSet()
        if (fires.isEmpty()) return
        val a = Atmosphere.air(w)
        val wet = w.weather.wet
        for (i in ArrayList(fires)) {
            val t = w.tiles[i]
            if (t.fire <= 0) { fires.remove(i); continue }
            val sky = Atmosphere.sky(w, i, t)
            val o2 = Atmosphere.breathable(w, i)
            if (sky && wet && w.rng.nextFloat() < (if (w.weather == Weather.STORM) 0.25f else 0.12f)) { out(w, i); continue }
            val fuel = fuelOf(w, i, t)
            if (t.liquid.flammable && t.wet > 0f) { t.wet = max(0f, t.wet - 0.04f); if (t.wet <= 0.01f) { t.wet = 0f; t.liq = 0 } }
            if (fuel != null) {
                t.fire = max(t.fire, 10)
                t.burn += 5f * (0.4f + 0.6f * o2)
                if (t.burn >= fuel.ticks) consume(w, i, t, fuel)
                Atmosphere.add(w, a.smoke, i, 0.07f * fuel.smoke)
                Atmosphere.add(w, a.low, i, 0.03f, 1f)
            } else {
                t.fire -= 5
                Atmosphere.add(w, a.smoke, i, 0.015f)
                Atmosphere.add(w, a.low, i, 0.006f, 1f)
            }
            if (o2 < 0.55f) t.fire -= 15            // starved of air
            spread(w, i, t, o2, sky, wet)
            if (t.fire <= 0) {
                t.fire = 0; t.burn = 0f
                t.filth = min(1f, t.filth + 0.35f)
                fires.remove(i)
            }
        }
    }

    private fun spread(w: World, i: Int, t: Tile, o2: Float, sky: Boolean, wet: Boolean) {
        val air = ((o2 - 0.55f) / 0.3f).coerceIn(0f, 1f)
        if (air <= 0f) return
        val x = ix(i); val y = iy(i); val z = iz(i)
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            if (!inMap(x + dx, y + dy)) continue
            val j = idx(x + dx, y + dy, z)
            tryCatch(w, j, if (dx != 0 && dy != 0) 0.6f else 1f, air, wet)
        }
        if (i + LEVEL_TILES < TOTAL_TILES) tryCatch(w, i + LEVEL_TILES, 0.6f, air, wet)
    }

    private fun tryCatch(w: World, j: Int, geo: Float, air: Float, wet: Boolean) {
        val n = w.tiles[j]
        if (n.fire > 0 || n.cell.solid || n.water) return
        var p = 0f
        if (n.liquid.flammable && n.wet > 0.05f) p = 0.3f
        else {
            val fuel = fuelOf(w, j, n) ?: return
            p = 0.14f * fuel.flam
        }
        p *= geo * air
        if (wet && Atmosphere.sky(w, j, n)) p *= 0.1f
        if (w.moist[j] > 0) p *= 0.4f
        if (p > 0f && w.rng.nextFloat() < p) ignite(w, j, "", true)
    }

    // ------------------------------------------------------------ what starts them

    fun hotList(w: World): IntArray {
        var h = w.hotList
        if (h == null || w.tick - w.hotAt > 100L) {
            val list = ArrayList<Int>()
            for (i in 0 until TOTAL_TILES) {
                val s = w.tiles[i].structure
                if (s == Structure.TORCH || s == Structure.HEARTH || s == Structure.STOVE || s == Structure.FORGE || s == Structure.KILN || s == Structure.CHIMNEY) list.add(i)
            }
            h = list.toIntArray(); w.hotList = h; w.hotAt = w.tick
        }
        return h
    }

    private fun sparks(w: World) {
        // Lightning in a storm.
        if (w.weather == Weather.STORM && w.rng.nextFloat() < 0.01f) {
            val x = w.rng.nextInt(MAP_W); val y = w.rng.nextInt(MAP_H)
            val i = idx(x, y)
            val f = fuelOf(w, i, w.tiles[i])
            if (f != null && w.rng.nextFloat() < min(1f, f.flam * 4f)) ignite(w, i, "Lightning struck and set something alight!")
        }
        // Embers from hearths, stoves, forges, kilns and torches onto anything that burns nearby.
        for (s in hotList(w)) {
            val t = w.tiles[s]
            val on = when (t.structure) {
                Structure.TORCH -> w.isNight || iz(s) < 0
                Structure.HEARTH -> true
                else -> w.people.any { it.action?.target == s && (it.action?.type == ActionType.COOK || it.action?.type == ActionType.CRAFT) }
            }
            if (!on) continue
            val x = ix(s); val y = iy(s); val z = iz(s)
            for (dy in -1..1) for (dx in -1..1) {
                if (!inMap(x + dx, y + dy)) continue
                val j = idx(x + dx, y + dy, z)
                val n = w.tiles[j]
                if (n.fire > 0 || (dx == 0 && dy == 0 && t.structure != Structure.TORCH)) continue
                val f = fuelOf(w, j, n) ?: continue
                if (w.rng.nextFloat() < 0.00002f * 10f * f.flam) ignite(w, j, "A stray ember has set fire to the woodwork!")
            }
        }
        // A smoker who drops a spark.
        for (p in w.people) {
            if (p.action?.type != ActionType.SMOKE || p.body.dead) continue
            val f = fuelOf(w, p.tile, w.tiles[p.tile]) ?: continue
            if (w.rng.nextFloat() < 0.002f * f.flam) ignite(w, p.tile, "${p.name} dropped a spark and something caught.")
        }
    }
}
