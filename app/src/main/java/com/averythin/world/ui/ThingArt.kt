package com.averythin.world.ui

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.max

/** Draws the pixel pictures in [ThingSprites]: every sprite gets a dark outline so it reads on any ground. */
object ThingArt {
    private class Compiled(val xs: IntArray, val ys: IntArray, val cols: IntArray)
    private val cache = HashMap<String, Compiled?>()

    private fun compile(key: String): Compiled? {
        val rows = ThingSprites.sprites[key] ?: return null
        val xs = ArrayList<Int>(); val ys = ArrayList<Int>(); val cols = ArrayList<Int>()
        fun filled(x: Int, y: Int) = y in rows.indices && x in 0 until rows[y].length && rows[y][x] != '.'
        for (y in -1..rows.size) for (x in -1..rows[0].length) {
            if (filled(x, y)) continue
            if (filled(x + 1, y) || filled(x - 1, y) || filled(x, y + 1) || filled(x, y - 1)) { xs.add(x); ys.add(y); cols.add(ThingSprites.OUTLINE) }
        }
        for (y in rows.indices) for (x in 0 until rows[y].length) {
            val ch = rows[y][x]
            if (ch != '.') { xs.add(x); ys.add(y); cols.add(ThingSprites.palette[ch] ?: 0xFFFF00FF.toInt()) }
        }
        return Compiled(xs.toIntArray(), ys.toIntArray(), cols.toIntArray())
    }

    fun has(key: String): Boolean = ThingSprites.sprites.containsKey(key)

    /** Draw sprite [key] centred on (cx, cy), about [target] canvas units across. Returns false if there is no such sprite. */
    fun draw(c: Canvas, pa: PixelArt, paint: Paint, key: String, cx: Float, cy: Float, target: Float): Boolean {
        val sp = cache.getOrPut(key) { compile(key) } ?: return false
        val k = max(1, Math.round(target / (12f * pa.u)))
        val su = k * pa.u
        val x0 = pa.snap(cx - 5f * su); val y0 = pa.snap(cy - 5f * su)
        paint.style = Paint.Style.FILL
        for (n in sp.xs.indices) {
            paint.color = sp.cols[n]
            val px = x0 + sp.xs[n] * su; val py = y0 + sp.ys[n] * su
            c.drawRect(px, py, px + su, py + su, paint)
        }
        return true
    }
}
