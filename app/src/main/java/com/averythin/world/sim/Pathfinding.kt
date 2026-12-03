package com.averythin.world.sim

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A* over the 3D tile grid: 8-way moves on a level, orthogonal steps up and down slopes, and links (stairs, ladders). */
object Pathfinder {
    private val dx = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
    private val dy = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)

    // Pooled search state, stamped per search so nothing is cleared between calls.
    private val g = FloatArray(TOTAL_TILES)
    private val came = IntArray(TOTAL_TILES)
    private val seenGen = IntArray(TOTAL_TILES)
    private val closedGen = IntArray(TOTAL_TILES)
    private var gen = 0

    private fun h(x: Int, y: Int, z: Int, tx: Int, ty: Int, tz: Int): Float {
        val ax = abs(x - tx); val ay = abs(y - ty)
        return max(ax, ay) + 0.41f * min(ax, ay) + 2f * abs(z - tz)
    }

    /**
     * Returns the list of tiles to walk through (excluding the start), or null.
     * If [adjacent] is true the goal is any tile next to [goal] on the same level (for trees, boulders, people).
     */
    @Synchronized
    fun find(world: World, start: Int, goal: Int, adjacent: Boolean, maxNodes: Int = 9000): IntArray? {
        val tx = ix(goal); val ty = iy(goal); val tz = iz(goal)
        fun isGoal(i: Int): Boolean {
            if (i == goal) return true
            if (!adjacent) return false
            return iz(i) == tz && max(abs(ix(i) - tx), abs(iy(i) - ty)) == 1
        }
        if (isGoal(start)) return IntArray(0)
        if (!adjacent && !world.tiles[goal].passable) return null

        gen++
        val tiles = world.tiles
        val open = PriorityQueue<Long>(256)
        fun key(f: Float, i: Int): Long = (java.lang.Float.floatToIntBits(f).toLong() shl 32) or i.toLong()
        fun relax(cur: Int, n: Int, cost: Float) {
            if (closedGen[n] == gen) return
            val ng = g[cur] + cost
            if (seenGen[n] != gen || ng < g[n]) {
                seenGen[n] = gen; g[n] = ng; came[n] = cur
                open.add(key(ng + h(ix(n), iy(n), iz(n), tx, ty, tz), n))
            }
        }

        seenGen[start] = gen; g[start] = 0f; came[start] = -1
        open.add(key(h(ix(start), iy(start), iz(start), tx, ty, tz), start))
        var expanded = 0
        while (open.isNotEmpty()) {
            val cur = (open.poll()!! and 0xffffffffL).toInt()
            if (closedGen[cur] == gen) continue
            if (isGoal(cur)) return build(start, cur)
            closedGen[cur] = gen
            if (++expanded > maxNodes) return null
            val cx = ix(cur); val cy = iy(cur); val cz = iz(cur)
            val ct = tiles[cur]
            for (d in 0 until 8) {
                val nx = cx + dx[d]; val ny = cy + dy[d]
                if (!inMap(nx, ny)) continue
                val ni = idx(nx, ny, cz)
                if (closedGen[ni] == gen || !tiles[ni].passable) continue
                if (d >= 4) {
                    val sa = tiles[idx(cx + dx[d], cy, cz)]; val sb = tiles[idx(cx, cy + dy[d], cz)]
                    if (!(sa.passable || sa.trunkOnly) || !(sb.passable || sb.trunkOnly)) continue
                }
                relax(cur, ni, (if (d >= 4) 1.41f else 1f) * tiles[ni].terrainCost())
            }
            if (ct.surface) {
                // Walk up or down a slope: one step on the compass, one level.
                for (d in 0 until 4) {
                    val nx = cx + dx[d]; val ny = cy + dy[d]
                    if (!inMap(nx, ny)) continue
                    for (nz in intArrayOf(cz + 1, cz - 1)) {
                        if (!inZ(nz)) continue
                        val ni = idx(nx, ny, nz)
                        val nt = tiles[ni]
                        if (nt.surface && nt.passable) relax(cur, ni, 1.6f * nt.terrainCost())
                    }
                }
            }
            if (ct.link >= 0) {
                val l = ct.link
                if (tiles[l].passable) relax(cur, l, if (ct.structure == Structure.LADDER) 3.5f else 2f)
            }
        }
        return null
    }

    private fun build(start: Int, end: Int): IntArray {
        val list = ArrayList<Int>()
        var c = end
        while (c != start && c != -1) { list.add(c); c = came[c] }
        list.reverse()
        return list.toIntArray()
    }
}

fun Tile.terrainCost(): Float = when {
    structure == Structure.DOOR -> 1.4f
    floored -> 0.8f
    terrain == Terrain.SAND -> 1.3f
    terrain == Terrain.ROCKY -> 1.2f
    feature == Feature.BUSH -> 1.5f
    structure == Structure.BED || structure == Structure.STOOL -> 1.3f
    else -> 1f
}
