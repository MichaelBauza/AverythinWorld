package com.averythin.world.ui

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.averythin.world.sim.Cell
import com.averythin.world.sim.Season
import com.averythin.world.sim.Terrain
import com.averythin.world.sim.ix
import com.averythin.world.sim.iy
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Hand-placed pixel details for the world. One art "pixel" is [u] canvas units, and every mark is snapped to that grid
 * so the world reads as chunky pixel art whatever the zoom. All marks come from tile numbers, so nothing shimmers by chance.
 */
class PixelArt(private val p: Paint) {
    var u = 1f

    fun hs(a: Int): Int {
        var x = a * -0x61c88647
        x = x xor (x ushr 15); x *= 0x2c1b3c6d; x = x xor (x ushr 12)
        return x and 0x7fffffff
    }

    /** Round to the nearest pixel edge. (Rounding, not flooring: a tile corner that is a hair under a whole pixel must not drop a pixel.) */
    fun snap(v: Float): Float = floor(v / u + 0.5f) * u

    /** How many art pixels wide a tile is. */
    fun grid(ts: Float): Int = (ts / u + 0.5f).toInt().coerceIn(8, 48)

    fun shade(col: Int, f: Float): Int =
        Color.argb(Color.alpha(col), (Color.red(col) * f).toInt().coerceIn(0, 255), (Color.green(col) * f).toInt().coerceIn(0, 255), (Color.blue(col) * f).toInt().coerceIn(0, 255))

    /** A block of pixels at canvas position (x, y). */
    fun dot(c: Canvas, x: Float, y: Float, col: Int, w: Int = 1, h: Int = 1) {
        p.color = col
        val sx = snap(x); val sy = snap(y)
        c.drawRect(sx, sy, sx + w * u, sy + h * u, p)
    }

    /** A block of pixels at grid position (gx, gy) of the tile whose corner is (l, t). */
    fun px(c: Canvas, l: Float, t: Float, gx: Int, gy: Int, col: Int, w: Int = 1, h: Int = 1) {
        p.color = col
        val x0 = snap(l) + gx * u; val y0 = snap(t) + gy * u
        c.drawRect(x0, y0, x0 + w * u, y0 + h * u, p)
    }

    /** A filled ellipse made of whole pixel rows. */
    fun ellipse(c: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, col: Int) {
        val rxp = max(1, (rx / u + 0.5f).toInt()); val ryp = max(1, (ry / u + 0.5f).toInt())
        val ox = snap(cx); val oy = snap(cy)
        p.color = col
        for (dy in -ryp..ryp) {
            val f = 1f - (dy.toFloat() * dy) / (ryp.toFloat() * ryp) + 0.18f / ryp
            if (f <= 0f) continue
            val half = (rxp * sqrt(f)).toInt()
            c.drawRect(ox - half * u, oy + dy * u, ox + (half + 1) * u, oy + (dy + 1) * u, p)
        }
    }

    fun disc(c: Canvas, cx: Float, cy: Float, r: Float, col: Int) = ellipse(c, cx, cy, r, r, col)

    // ------------------------------------------------------------------ ground

    private val FLOWERS = intArrayOf(0xFFF4E36A.toInt(), 0xFFF08AA8.toInt(), 0xFFFFFFFF.toInt(), 0xFF9FB8F5.toInt())

    fun ground(c: Canvas, terrain: Terrain, season: Season, i: Int, l: Float, t: Float, ts: Float, now: Long) {
        val np = grid(ts)
        val dark = 0x26000000; val light = 0x22FFFFFF
        when (terrain) {
            Terrain.GRASS -> {
                val win = season == Season.WINTER
                for (k in 0 until 9) {
                    val g = hs(i * 31 + k * 7)
                    val gx = g % np; val gy = (g ushr 8) % (np - 2)
                    when ((g ushr 16) % 5) {
                        0 -> px(c, l, t, gx, gy, dark)
                        1 -> px(c, l, t, gx, gy, light)
                        2, 3 -> { // a tuft of blades
                            px(c, l, t, gx, gy + 1, if (win) 0x33607080 else 0x40204010)
                            px(c, l, t, gx, gy, if (win) 0x55FFFFFF else 0x30D8F5A0)
                        }
                        else -> px(c, l, t, gx, gy, if (win) 0x44FFFFFF else 0x20000000, 2, 1)
                    }
                }
                if (!win && hs(i * 91 + 5) % 11 == 0) {
                    val g = hs(i * 57)
                    px(c, l, t, 2 + g % (np - 4), 2 + (g ushr 8) % (np - 4), FLOWERS[(g ushr 16) % FLOWERS.size])
                }
                if (season == Season.AUTUMN) for (k in 0 until 3) {
                    val g = hs(i * 17 + k * 3)
                    px(c, l, t, g % np, (g ushr 8) % np, if (k % 2 == 0) 0x99C9742B.toInt() else 0x88A8501E.toInt())
                }
                if (win) for (k in 0 until 3) { val g = hs(i * 19 + k); px(c, l, t, g % np, (g ushr 8) % np, 0x66FFFFFF, 2, 1) }
            }
            Terrain.DIRT -> {
                for (k in 0 until 8) {
                    val g = hs(i * 29 + k * 11)
                    val gx = g % np; val gy = (g ushr 8) % np
                    when ((g ushr 16) % 4) {
                        0, 1 -> px(c, l, t, gx, gy, dark)
                        2 -> { px(c, l, t, gx, gy, 0x2EFFFFFF, 2, 1); px(c, l, t, gx, gy + 1, 0x22000000, 2, 1) }
                        else -> px(c, l, t, gx, gy, 0x1E000000, 2, 2)
                    }
                }
            }
            Terrain.SAND -> {
                for (k in 0 until 2) {
                    val g = hs(i * 23 + k * 5)
                    px(c, l, t, g % (np - 5), 3 + (g ushr 8) % (np - 6), 0x1E000000, 3 + (g ushr 16) % 3, 1)
                }
                for (k in 0 until 7) {
                    val g = hs(i * 13 + k * 9)
                    px(c, l, t, g % np, (g ushr 8) % np, if (k % 2 == 0) 0x1EFFFFFF else 0x22000000)
                }
            }
            Terrain.ROCKY -> {
                for (k in 0 until 3) {
                    val g = hs(i * 41 + k * 7)
                    val gx = g % (np - 3); val gy = (g ushr 8) % (np - 3)
                    px(c, l, t, gx, gy, 0x2AFFFFFF, 2, 2); px(c, l, t, gx, gy + 2, 0x30000000, 2, 1)
                }
                val g = hs(i * 5 + 1)
                val cx0 = 2 + g % (np - 6); val cy0 = 2 + (g ushr 8) % (np - 6)
                for (s in 0 until 4) px(c, l, t, cx0 + s, cy0 + s / 2, 0x30000000)
            }
            Terrain.WATER -> water(c, i, l, t, ts, now)
            Terrain.AIR -> {}
        }
    }

    fun water(c: Canvas, i: Int, l: Float, t: Float, ts: Float, now: Long) {
        val np = grid(ts)
        val x = ix(i); val y = iy(i)
        val wave = sin(now / 650.0 + x * 0.7 + y * 0.4).toFloat()
        val gy = (np * 0.45f + wave * 2f).toInt().coerceIn(1, np - 2)
        val g0 = hs(i * 7)
        px(c, l, t, 2 + g0 % (np / 3), gy, 0x2EFFFFFF, np / 4 + 2, 1)
        px(c, l, t, np / 2 + (g0 ushr 8) % (np / 4), (gy + np / 3) % np, 0x22FFFFFF, np / 5 + 1, 1)
        val phase = (now / 420).toInt()
        for (k in 0 until 2) {
            val g = hs(i * 11 + k * 5 + phase / 2 * 3)
            if ((g ushr 20) % 3 == 0) px(c, l, t, g % np, (g ushr 8) % np, 0x66FFFFFF)
        }
        px(c, l, t, (g0 ushr 4) % np, (g0 ushr 12) % np, 0x22000000, 2, 1)
    }

    /** Stone faces, dirt walls and ore seams cut into the rock. */
    fun rockCell(c: Canvas, kind: Cell, season: Season, i: Int, l: Float, t: Float, ts: Float, now: Long) {
        val np = grid(ts)
        when (kind) {
            Cell.DIRT -> ground(c, Terrain.DIRT, season, i, l, t, ts, now)
            Cell.SAND -> ground(c, Terrain.SAND, season, i, l, t, ts, now)
            Cell.WATER -> water(c, i, l, t, ts, now)
            Cell.OPEN -> for (k in 0 until 6) {
                val g = hs(i * 17 + k * 3)
                px(c, l, t, g % np, (g ushr 8) % np, if (k % 2 == 0) 0x1E000000 else 0x14FFFFFF)
            }
            Cell.ROCK, Cell.IRON_ORE, Cell.COAL, Cell.GEMS -> {
                // Natural rock: broad lighter and darker patches, jagged cracks and speckle. No courses or mortar.
                for (k in 0 until 4) {
                    val g = hs(i * 19 + k * 11)
                    val bw = 3 + g % 4; val bh = 2 + (g ushr 4) % 3
                    px(c, l, t, (g ushr 8) % np, (g ushr 16) % np, if (k % 2 == 0) 0x1AFFFFFF else 0x1E000000, bw, bh)
                }
                for (k in 0 until 3) {
                    val g = hs(i * 23 + k * 13)
                    var cx = 1 + g % (np - 2); var cy = 1 + (g ushr 8) % (np - 2)
                    val len = 3 + (g ushr 16) % 5
                    var dir = if ((g ushr 20) % 2 == 0) 1 else -1
                    for (s2 in 0 until len) {
                        if (cx !in 0 until np || cy !in 0 until np) break
                        px(c, l, t, cx, cy, 0x38000000)
                        if (cx + 1 < np && cy + 1 < np) px(c, l, t, cx + 1, cy + 1, 0x14FFFFFF)
                        val h2 = hs(i * 5 + k * 31 + s2)
                        cy += 1
                        cx += if (h2 % 3 == 0) dir else if (h2 % 3 == 1) 0 else -dir
                        if (h2 % 7 == 0) dir = -dir
                    }
                }
                for (k in 0 until 9) {
                    val g = hs(i * 13 + k * 7)
                    px(c, l, t, g % np, (g ushr 8) % np, if (k % 2 == 0) 0x24FFFFFF else 0x26000000)
                }
                if (kind != Cell.ROCK) {
                    val (main, edge) = when (kind) {
                        Cell.IRON_ORE -> 0xFFD08A4E.toInt() to 0xFF8A4F26.toInt()
                        Cell.COAL -> 0xFF15181B.toInt() to 0xFF3A4046.toInt()
                        else -> 0xFF6BE0F2.toInt() to 0xFFEFFFFF.toInt()
                    }
                    for (k in 0 until 5) {
                        val g = hs(i * 11 + k * 5)
                        val gx = 1 + g % (np - 3); val gy2 = 1 + (g ushr 8) % (np - 3)
                        if (kind == Cell.GEMS) { px(c, l, t, gx, gy2, main); px(c, l, t, gx + 1, gy2 - 1, edge) }
                        else { px(c, l, t, gx, gy2, main, 2, 2); px(c, l, t, gx, gy2 + 2, shade(main, 0.6f), 2, 1); px(c, l, t, gx, gy2, if (kind == Cell.COAL) edge else 0x55FFFFFF) }
                    }
                }
            }
            Cell.AIR -> {}
        }
    }

    fun planks(c: Canvas, i: Int, l: Float, t: Float, ts: Float) {
        val np = grid(ts)
        var gy = 0; var row = 0
        while (gy < np) {
            val g = hs(i * 5 + row)
            px(c, l, t, 0, gy, if (g % 2 == 0) 0x12FFFFFF else 0x10000000, np, 4)
            px(c, l, t, 0, gy + 4, 0x30000000, np, 1)
            val jx = 3 + g % (np - 7)
            px(c, l, t, jx, gy, 0x28000000, 1, 4)
            px(c, l, t, jx + 1, gy + 1, 0x22FFFFFF)
            // Nails sit near the ends of each plank, where it meets the next one.
            px(c, l, t, jx - 2, gy + 2, 0x44000000); px(c, l, t, jx + 3, gy + 2, 0x44000000)
            gy += 5; row++
        }
    }

    /** Timber and masonry across a wall top: the rectangle (l, top)-(r, bottom). */
    fun wall(c: Canvas, l: Float, top: Float, r: Float, bottom: Float, stone: Boolean, seed: Int) {
        val wp = max(1, ((r - l) / u).toInt()); val hp = max(1, ((bottom - top) / u).toInt())
        val x0 = snap(l); val y0 = snap(top)
        if (stone) {
            var gy = 0; var row = 0
            while (gy < hp) {
                p.color = 0x28000000; c.drawRect(x0, y0 + (gy + 3) * u, x0 + wp * u, y0 + (gy + 4) * u, p)
                p.color = 0x18FFFFFF; c.drawRect(x0, y0 + gy * u, x0 + wp * u, y0 + (gy + 1) * u, p)
                var gx = if ((row + seed) % 2 == 0) 3 else 6
                while (gx < wp) { p.color = 0x24000000; c.drawRect(x0 + gx * u, y0 + gy * u, x0 + (gx + 1) * u, y0 + (gy + 3) * u, p); gx += 7 }
                gy += 4; row++
            }
        } else {
            var gx = 3 + seed % 2
            val vertical = hp > wp
            if (vertical) {
                while (gx < wp) { p.color = 0x24000000; c.drawRect(x0 + gx * u, y0, x0 + (gx + 1) * u, y0 + hp * u, p); gx += 5 }
            } else {
                var gy = 3 + seed % 2
                while (gy < hp) { p.color = 0x24000000; c.drawRect(x0, y0 + gy * u, x0 + wp * u, y0 + (gy + 1) * u, p); gy += 5 }
            }
        }
        for (k in 0 until 4) {
            val g = hs(seed * 13 + k * 7)
            p.color = if (k % 2 == 0) 0x20FFFFFF else 0x26000000
            c.drawRect(x0 + (g % wp) * u, y0 + ((g ushr 8) % hp) * u, x0 + (g % wp + 1) * u, y0 + ((g ushr 8) % hp + 1) * u, p)
        }
    }

    fun border(c: Canvas, l: Float, t: Float, ts: Float, inset: Int, col: Int) {
        val np = grid(ts)
        px(c, l, t, inset, inset, col, np - 2 * inset, 1)
        px(c, l, t, inset, np - inset - 1, col, np - 2 * inset, 1)
        px(c, l, t, inset, inset, col, 1, np - 2 * inset)
        px(c, l, t, np - inset - 1, inset, col, 1, np - 2 * inset)
    }
}
