package com.averythin.world.sim

import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A* on the tile grid with 8-way moves and no corner cutting. */
object Pathfinder {
    private val dx = intArrayOf(1, -1, 0, 0, 1, 1, -1, -1)
    private val dy = intArrayOf(0, 0, 1, -1, 1, -1, 1, -1)

    private fun h(x: Int, y: Int, tx: Int, ty: Int): Float {
        val ax = abs(x - tx); val ay = abs(y - ty)
        return max(ax, ay) + 0.41f * min(ax, ay)
    }

    /**
     * Returns the list of tiles to walk through (excluding the start), or null.
     * If [adjacent] is true the goal is any tile next to [goal] (for trees, boulders, people).
     */
    fun find(world: World, start: Int, goal: Int, adjacent: Boolean, maxNodes: Int = 4096): IntArray? {
        val tx = ix(goal); val ty = iy(goal)
        fun isGoal(i: Int): Boolean {
            if (i == goal) return true
            if (!adjacent) return false
            return max(abs(ix(i) - tx), abs(iy(i) - ty)) == 1
        }
        if (isGoal(start)) return IntArray(0)
        if (!adjacent && !world.tiles[goal].passable) return null

        val n = MAP_W * MAP_H
        val g = FloatArray(n) { Float.MAX_VALUE }
        val came = IntArray(n) { -1 }
        val closed = BooleanArray(n)
        val open = PriorityQueue<Long>(256)
        fun key(f: Float, i: Int): Long = (java.lang.Float.floatToIntBits(f).toLong() shl 32) or i.toLong()

        g[start] = 0f
        open.add(key(h(ix(start), iy(start), tx, ty), start))
        var expanded = 0
        while (open.isNotEmpty()) {
            val cur = (open.poll()!! and 0xffffffffL).toInt()
            if (closed[cur]) continue
            if (isGoal(cur)) return build(came, start, cur)
            closed[cur] = true
            if (++expanded > maxNodes) return null
            val cx = ix(cur); val cy = iy(cur)
            for (d in 0 until 8) {
                val nx = cx + dx[d]; val ny = cy + dy[d]
                if (!inMap(nx, ny)) continue
                val ni = idx(nx, ny)
                if (closed[ni] || !world.tiles[ni].passable) continue
                if (d >= 4) {
                    if (!world.tiles[idx(cx + dx[d], cy)].passable || !world.tiles[idx(cx, cy + dy[d])].passable) continue
                }
                val cost = (if (d >= 4) 1.41f else 1f) * world.tiles[ni].terrainCost()
                val ng = g[cur] + cost
                if (ng < g[ni]) {
                    g[ni] = ng
                    came[ni] = cur
                    open.add(key(ng + h(nx, ny, tx, ty), ni))
                }
            }
        }
        return null
    }

    private fun build(came: IntArray, start: Int, end: Int): IntArray {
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
