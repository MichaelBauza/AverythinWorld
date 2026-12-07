package com.averythin.world.ui

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class Weather { SUNNY, SUNSET, STORM }

/**
 * The animated sky behind the main menu: a stepped colour sky, chunky pixel clouds drifting by, hills and pines on the horizon,
 * and one of three moods (sunny, sunset, storm). Everything is drawn as flat blocks one "art pixel" big, so it needs no bitmaps
 * and looks the same on the phone and on the PC. Call [draw] every frame.
 */
class SkyScene(val weather: Weather, seed: Long = System.nanoTime()) {
    private val rnd = java.util.Random(seed)
    private val paint = Paint().apply { isAntiAlias = false; style = Paint.Style.FILL }
    private val start = System.nanoTime()
    private var lastT = 0f
    private lateinit var cv: Canvas
    private var u = 8f                 // one art pixel, in screen pixels
    private var gw = 0; private var gh = 0
    private var hz = 0                 // the row where the far hills begin
    private var builtFor = ""

    // ------------------------------------------------------------------ the things in the scene

    private class Cloud(val w: Int, val h: Int, val runs: Array<IntArray>, var x: Float, val y: Int, val speed: Float, val layer: Int)
    private class Bird(var x: Float, val y: Float, val speed: Float, val phase: Float, val bob: Float)
    private class Pine(val x: Int, val layer: Int, val h: Int, val phase: Float)

    private var clouds = ArrayList<Cloud>()
    private var birds = ArrayList<Bird>()
    private var pines = ArrayList<Pine>()
    private var stars = FloatArray(0)             // x, y, phase
    private var rainX = FloatArray(0); private var rainY = FloatArray(0); private var rainV = FloatArray(0)
    private val hillPhase = FloatArray(12) { rnd.nextFloat() * 6.28f }
    private val hillShape = Array(3) { IntArray(0) }       // the top row of each hill layer, per column

    // lightning
    private var nextBolt = 2.2f
    private var boltAt = -1f
    private var bolt = IntArray(0)
    private var branch = IntArray(0)
    private var flash = 0f

    // ------------------------------------------------------------------ colours

    private fun mix(a: Int, b: Int, t: Float): Int {
        val k = t.coerceIn(0f, 1f)
        val r = ((a shr 16 and 255) + ((b shr 16 and 255) - (a shr 16 and 255)) * k).toInt()
        val g = ((a shr 8 and 255) + ((b shr 8 and 255) - (a shr 8 and 255)) * k).toInt()
        val bl = ((a and 255) + ((b and 255) - (a and 255)) * k).toInt()
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or bl
    }

    private fun withAlpha(c: Int, a: Float) = ((a.coerceIn(0f, 1f) * 255).toInt() shl 24) or (c and 0xFFFFFF)

    private fun gradient(stops: IntArray, t: Float): Int {
        val x = t.coerceIn(0f, 1f) * (stops.size - 1)
        val i = min(stops.size - 2, x.toInt())
        return mix(stops[i], stops[i + 1], x - i)
    }

    private val skyStops: IntArray = when (weather) {
        Weather.SUNNY -> intArrayOf(0xFF2E6FCB.toInt(), 0xFF5BA3EA.toInt(), 0xFF9CD3F7.toInt(), 0xFFD6F0FB.toInt())
        Weather.SUNSET -> intArrayOf(0xFF1E1747.toInt(), 0xFF51266F.toInt(), 0xFFB23F6E.toInt(), 0xFFF2764B.toInt(), 0xFFFFC36B.toInt(), 0xFFFFE3A1.toInt())
        Weather.STORM -> intArrayOf(0xFF171C25.toInt(), 0xFF2B333F.toInt(), 0xFF454F5D.toInt(), 0xFF6A7684.toInt())
    }
    private val hillColors: IntArray = when (weather) {
        Weather.SUNNY -> intArrayOf(0xFF8FBBD0.toInt(), 0xFF5EA35C.toInt(), 0xFF3E8040.toInt())
        Weather.SUNSET -> intArrayOf(0xFF9A4F7C.toInt(), 0xFF51295F.toInt(), 0xFF2A173B.toInt())
        Weather.STORM -> intArrayOf(0xFF3A4350.toInt(), 0xFF29313B.toInt(), 0xFF1B2128.toInt())
    }
    private val grassTop: Int = when (weather) { Weather.SUNNY -> 0xFF7FC96B.toInt(); Weather.SUNSET -> 0xFF5E3A6E.toInt(); Weather.STORM -> 0xFF2C3640.toInt() }
    private val pineColor: Int = when (weather) { Weather.SUNNY -> 0xFF2C6A39.toInt(); Weather.SUNSET -> 0xFF1B0E2A.toInt(); Weather.STORM -> 0xFF10161B.toInt() }

    // ------------------------------------------------------------------ drawing helpers (art-pixel units)

    private fun rect(x0: Int, y0: Int, x1: Int, y1: Int, color: Int) {
        if (x1 <= x0 || y1 <= y0) return
        paint.color = color
        cv.drawRect(x0 * u, y0 * u, x1 * u, y1 * u, paint)
    }

    private fun disk(cx: Int, cy: Int, r: Int, color: Int) {
        for (dy in -r..r) {
            val half = (sqrt((r * r - dy * dy).toFloat()) + 0.5f).toInt()
            rect(cx - half, cy + dy, cx + half, cy + dy + 1, color)
        }
    }

    // ------------------------------------------------------------------ building the scene for a given screen size

    private fun build(w: Int, h: Int) {
        val short = min(w, h)
        u = max(2f, (short / 110f).roundToInt().toFloat())
        gw = ceil(w / u).toInt() + 1
        gh = ceil(h / u).toInt() + 1
        hz = (gh * (if (w >= h) 0.74f else 0.70f)).toInt()
        builtFor = "$w x $h"

        // hills: three layers, each a gentle stepped line
        val scale = gh / 110f
        val base = intArrayOf(hz - (3 * scale).toInt(), hz + (4 * scale).toInt(), hz + (11 * scale).toInt())
        val amp = floatArrayOf(7f * scale, 6f * scale, 4.5f * scale)
        for (l in 0..2) {
            hillShape[l] = IntArray(gw + 1) { x ->
                val t = x / gw.toFloat() * 6.2832f
                val a = sin(t * (1.0f + l * 0.6f) + hillPhase[l * 3]) * 0.55f + sin(t * (2.3f + l) + hillPhase[l * 3 + 1]) * 0.3f + sin(t * (5f + l * 2f) + hillPhase[l * 3 + 2]) * 0.15f
                (base[l] - a * amp[l]).toInt()
            }
        }
        pines = ArrayList()
        val treeCount = max(6, gw / 8)
        for (i in 0 until treeCount) pines.add(Pine(rnd.nextInt(gw), if (rnd.nextInt(3) == 0) 1 else 2, (6 + rnd.nextInt(6) * scale).toInt().coerceAtLeast(5), rnd.nextFloat() * 6.28f))
        pines.sortBy { it.layer }

        // clouds
        clouds = ArrayList()
        fun add(n: Int, layer: Int, wLo: Float, wHi: Float, yLo: Float, yHi: Float, sLo: Float, sHi: Float, ratio: Float) {
            for (i in 0 until n) {
                val cw = max(14, (gw * (wLo + rnd.nextFloat() * (wHi - wLo))).toInt())
                val ch = max(5, (cw * ratio).toInt())
                val y = (hz * (yLo + rnd.nextFloat() * (yHi - yLo))).toInt()
                clouds.add(makeCloud(cw, ch, layer, rnd.nextFloat() * (gw + cw) - cw, y, sLo + rnd.nextFloat() * (sHi - sLo)))
            }
        }
        when (weather) {
            Weather.SUNNY -> {
                add(5, 0, 0.09f, 0.15f, 0.06f, 0.42f, 0.5f, 0.9f, 0.30f)
                add(4, 1, 0.16f, 0.26f, 0.10f, 0.52f, 1.1f, 1.7f, 0.30f)
                add(2, 2, 0.28f, 0.40f, 0.16f, 0.56f, 2.0f, 2.8f, 0.30f)
            }
            Weather.SUNSET -> {
                add(4, 0, 0.10f, 0.18f, 0.08f, 0.55f, 0.4f, 0.8f, 0.20f)
                add(4, 1, 0.20f, 0.32f, 0.14f, 0.62f, 0.9f, 1.4f, 0.20f)
                add(2, 2, 0.30f, 0.46f, 0.30f, 0.70f, 1.6f, 2.2f, 0.18f)
            }
            Weather.STORM -> {
                add(6, 0, 0.34f, 0.60f, -0.06f, 0.16f, 1.6f, 2.6f, 0.34f)
                add(6, 1, 0.30f, 0.52f, 0.02f, 0.30f, 2.6f, 3.8f, 0.36f)
                add(5, 2, 0.24f, 0.42f, 0.14f, 0.46f, 3.8f, 5.6f, 0.38f)
            }
        }
        clouds.sortBy { it.layer }

        birds = ArrayList()
        if (weather != Weather.STORM) for (i in 0 until (if (weather == Weather.SUNNY) 4 else 5)) {
            birds.add(Bird(rnd.nextFloat() * gw, hz * (0.12f + rnd.nextFloat() * 0.34f), 3.5f + rnd.nextFloat() * 3f, rnd.nextFloat() * 6f, 1.5f + rnd.nextFloat() * 2f))
        }

        stars = FloatArray(0)
        if (weather == Weather.SUNSET) {
            val n = max(30, gw * hz / 220)
            stars = FloatArray(n * 3)
            for (i in 0 until n) { stars[i * 3] = rnd.nextFloat() * gw; stars[i * 3 + 1] = rnd.nextFloat() * hz * 0.5f; stars[i * 3 + 2] = rnd.nextFloat() * 6.28f }
        }

        if (weather == Weather.STORM) {
            val n = (gw * gh / 110).coerceIn(90, 230)
            rainX = FloatArray(n) { rnd.nextFloat() * (gw + 30) }
            rainY = FloatArray(n) { rnd.nextFloat() * gh }
            rainV = FloatArray(n) { 42f + rnd.nextFloat() * 26f }
        }
    }

    /** A puffy cloud as rows of runs: a pile of overlapping ellipses on a flat base. */
    private fun makeCloud(w: Int, h: Int, layer: Int, x: Float, y: Int, speed: Float): Cloud {
        val mask = Array(h) { BooleanArray(w) }
        fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float) {
            for (yy in 0 until h) {
                val dy = (yy + 0.5f - cy) / ry
                if (abs(dy) >= 1f) continue
                val half = rx * sqrt(1f - dy * dy)
                val x0 = max(0, (cx - half).roundToInt()); val x1 = min(w, (cx + half).roundToInt())
                for (xx in x0 until x1) mask[yy][xx] = true
            }
        }
        // Bumps of different sizes along the top, tallest near the middle, sitting on a flat base.
        val puffs = max(4, if (weather == Weather.STORM) w / 4 else w / 5)
        for (i in 0 until puffs) {
            val cx = w * 0.10f + rnd.nextFloat() * w * 0.80f
            val mid = 1f - abs(cx / w - 0.5f) * 2f
            val r = rnd.nextFloat()
            val rad = h * (if (weather == Weather.STORM) 0.12f + 0.38f * r * r else 0.20f + 0.30f * r) * (0.62f + 0.38f * mid)
            ellipse(cx, h - rad, rad * 1.2f, rad)
        }
        ellipse(w / 2f, h - h * 0.2f, w * 0.46f, h * 0.2f)
        val runs = Array(h) { yy ->
            val list = ArrayList<Int>()
            var xx = 0
            while (xx < w) {
                if (mask[yy][xx]) { val s = xx; while (xx < w && mask[yy][xx]) xx++; list.add(s); list.add(xx) } else xx++
            }
            list.toIntArray()
        }
        return Cloud(w, h, runs, x, y, speed, layer)
    }

    private fun drawCloud(c: Cloud, dx: Int, dy: Int, color: Int) {
        val ox = c.x.toInt() + dx; val oy = c.y + dy
        for (row in 0 until c.h) {
            val r = c.runs[row]
            var i = 0
            while (i < r.size) { rect(ox + r[i], oy + row, ox + r[i + 1], oy + row + 1, color); i += 2 }
        }
    }

    // ------------------------------------------------------------------ the frame

    fun draw(canvas: Canvas, w: Int, h: Int) {
        if (w < 8 || h < 8) return
        cv = canvas
        if (builtFor != "$w x $h") build(w, h)
        val t = (System.nanoTime() - start) / 1e9f
        val dt = (t - lastT).coerceIn(0f, 0.1f)
        lastT = t

        updateLightning(t)

        // sky
        val bands = (hz / 4).coerceIn(12, 34)
        val bh = ceil(hz / bands.toFloat()).toInt()
        for (b in 0 until bands) {
            var c = gradient(skyStops, b / (bands - 1f))
            if (flash > 0f) c = mix(c, 0xFFB9CCEE.toInt(), flash * 0.35f)
            rect(0, b * bh, gw, (b + 1) * bh, c)
        }
        var low = gradient(skyStops, 1f)
        if (flash > 0f) low = mix(low, 0xFFB9CCEE.toInt(), flash * 0.35f)
        rect(0, bands * bh, gw, gh, low)

        if (weather == Weather.SUNSET) drawStars(t)
        when (weather) {
            Weather.SUNNY -> drawSun(t)
            Weather.SUNSET -> drawSetSun(t)
            else -> {}
        }

        drawClouds(dt, 0); drawBirds(t, dt); drawClouds(dt, 1)
        drawClouds(dt, 2)
        drawHills(t)
        if (weather == Weather.STORM) { drawBolt(); drawRain(dt) }
        if (flash > 0f) rect(0, 0, gw, gh, withAlpha(0xFFDCE8FF.toInt(), flash * 0.38f))
    }

    private fun drawStars(t: Float) {
        var i = 0
        while (i < stars.size) {
            val tw = 0.5f + 0.5f * sin(t * 1.6f + stars[i + 2])
            val fade = (1f - stars[i + 1] / (hz * 0.5f)).coerceIn(0f, 1f)
            val x = stars[i].toInt(); val y = stars[i + 1].toInt()
            rect(x, y, x + 1, y + 1, withAlpha(0xFFFFFFFF.toInt(), (0.25f + 0.75f * tw) * fade))
            i += 3
        }
    }

    private fun drawSun(t: Float) {
        val cx = (gw * (if (gw > gh) 0.72f else 0.68f)).toInt()
        val cy = (hz * 0.30f).toInt()
        val r = max(5, (min(gw, gh) * 0.07f).toInt())
        val pulse = 0.85f + 0.15f * sin(t * 0.9f)
        for (k in 3 downTo 1) disk(cx, cy, r + (r * 0.55f * k).toInt(), withAlpha(0xFFFFF2B0.toInt(), 0.10f * pulse * (4 - k)))
        disk(cx, cy, r, 0xFFFFE680.toInt())
        disk(cx, cy, (r * 0.72f).toInt(), 0xFFFFF6C4.toInt())
        // short rays that shimmer
        val rays = 12
        for (i in 0 until rays) {
            val a = i / rays.toFloat() * 6.2832f + t * 0.1f
            val len = r * (0.35f + 0.2f * sin(t * 1.3f + i))
            val x = cx + (kotlin.math.cos(a) * (r + 2 + len / 2)).toInt(); val y = cy + (sin(a) * (r + 2 + len / 2)).toInt()
            rect(x, y, x + 2, y + 2, withAlpha(0xFFFFF2B0.toInt(), 0.7f))
        }
    }

    private fun drawSetSun(t: Float) {
        val r = max(8, (min(gw, gh) * 0.13f).toInt())
        val cx = (gw * (if (gw > gh) 0.66f else 0.62f)).toInt()
        val cy = hz - (r * 0.15f).toInt() + (sin(t * 0.25f) * 1.2f).toInt()
        val pulse = 0.85f + 0.15f * sin(t * 0.7f)
        for (k in 4 downTo 1) disk(cx, cy, r + (r * 0.45f * k).toInt(), withAlpha(0xFFFFA24A.toInt(), 0.08f * pulse * (5 - k)))
        disk(cx, cy, r, 0xFFFFC85E.toInt())
        disk(cx, cy, (r * 0.78f).toInt(), 0xFFFFE08A.toInt())
        disk(cx, cy, (r * 0.45f).toInt(), 0xFFFFF3C0.toInt())
    }

    private fun cloudColors(c: Cloud, out: IntArray) {
        // out = light edge, body, underside
        when (weather) {
            Weather.SUNNY -> {
                val k = c.layer / 2f
                out[0] = 0xFFFFFFFF.toInt(); out[1] = mix(0xFFE4F1FB.toInt(), 0xFFF8FCFF.toInt(), k); out[2] = mix(0xFFA6C5E3.toInt(), 0xFFBDD6EC.toInt(), k)
            }
            Weather.SUNSET -> {
                val t = (c.y / hz.toFloat()).coerceIn(0f, 1f)
                val body = mix(0xFF72378A.toInt(), 0xFFF5846C.toInt(), t * t * 0.4f + t * 0.6f)
                out[0] = mix(body, 0xFFFFD58E.toInt(), 0.65f); out[1] = body; out[2] = mix(body, 0xFF35184F.toInt(), 0.55f)
            }
            Weather.STORM -> {
                val k = c.layer / 2f
                out[0] = mix(0xFF7A8695.toInt(), 0xFF626E7D.toInt(), k); out[1] = mix(0xFF5A6572.toInt(), 0xFF3F4853.toInt(), k); out[2] = mix(0xFF343B45.toInt(), 0xFF232930.toInt(), k)
            }
        }
        if (flash > 0f) for (i in 0..2) out[i] = mix(out[i], 0xFFE6EEFF.toInt(), flash * (if (weather == Weather.STORM) 0.55f else 0f))
    }

    private val cc = IntArray(3)

    private fun drawClouds(dt: Float, layer: Int) {
        for (c in clouds) {
            if (c.layer != layer) continue
            c.x += c.speed * dt
            if (c.x > gw) c.x = -c.w.toFloat()
            cloudColors(c, cc)
            val s = if (c.h >= 14) 2 else 1
            // the same shape three times, each higher than the last: the shadowed underside and the bright rim stay showing at the edges
            drawCloud(c, 0, 0, cc[2])
            drawCloud(c, 0, -2 * s, cc[0])
            drawCloud(c, 0, -s, cc[1])
        }
    }

    private fun drawBirds(t: Float, dt: Float) {
        val color = if (weather == Weather.SUNNY) 0xFF2F3E55.toInt() else 0xFF1C1230.toInt()
        for (b in birds) {
            b.x -= b.speed * dt
            if (b.x < -6f) b.x = gw + 6f
            val x = b.x.toInt(); val y = (b.y + sin(t * 0.8f + b.phase) * b.bob).toInt()
            if (((t * 3.2f + b.phase).toInt() and 1) == 0) {      // wings up
                rect(x - 2, y, x - 1, y + 1, color); rect(x - 1, y + 1, x, y + 2, color); rect(x, y, x + 1, y + 1, color)
                rect(x + 1, y + 1, x + 2, y + 2, color); rect(x + 2, y, x + 3, y + 1, color)
            } else {                                              // wings down
                rect(x - 2, y + 1, x - 1, y + 2, color); rect(x - 1, y, x, y + 1, color); rect(x, y + 1, x + 1, y + 2, color)
                rect(x + 1, y, x + 2, y + 1, color); rect(x + 2, y + 1, x + 3, y + 2, color)
            }
        }
    }

    private fun drawHills(t: Float) {
        for (l in 0..2) {
            val top = hillShape[l]
            var c = hillColors[l]
            if (flash > 0f) c = mix(c, 0xFFB9CCEE.toInt(), flash * 0.3f)
            var x = 0
            while (x < gw) {
                val y = top[x]; var e = x + 1
                while (e < gw && top[e] == y) e++
                rect(x, y, e, gh, c)
                if (l == 2) rect(x, y, e, y + 1, if (flash > 0f) mix(grassTop, 0xFFB9CCEE.toInt(), flash * 0.3f) else grassTop)
                x = e
            }
            if (l == 1) drawPines(t, 1)
        }
        drawPines(t, 2)
    }

    private fun drawPines(t: Float, layer: Int) {
        val windy = if (weather == Weather.STORM) 1.8f else 0.6f
        val c = if (flash > 0f) mix(pineColor, 0xFFB9CCEE.toInt(), flash * 0.25f) else pineColor
        for (p in pines) {
            if (p.layer != layer) continue
            val ground = hillShape[p.layer][min(p.x, gw)]
            val ph = if (layer == 1) (p.h * 0.7f).toInt().coerceAtLeast(4) else p.h
            val sway = sin(t * (if (weather == Weather.STORM) 2.4f else 0.9f) + p.phase) * windy
            rect(p.x, ground - 2, p.x + 1, ground + 1, c)
            val tiers = 3
            for (k in 0 until tiers) {
                val bottom = ground - 2 - k * (ph - 2) / tiers
                val topRow = bottom - (ph - 2) / tiers - 1
                val half = (tiers - k)
                val off = (sway * (k + 1) / tiers).roundToInt()
                for (row in topRow until bottom) {
                    val span = 1 + (row - topRow) * half / max(1, bottom - topRow)
                    rect(p.x - span + off, row, p.x + span + 1 + off, row + 1, c)
                }
            }
        }
    }

    private fun drawRain(dt: Float) {
        val dim = withAlpha(0xFFB8C8DA.toInt(), 0.55f); val bright = withAlpha(0xFFDCE6F2.toInt(), 0.8f)
        for (i in rainX.indices) {
            rainY[i] += rainV[i] * dt; rainX[i] -= rainV[i] * 0.28f * dt
            if (rainY[i] > gh || rainX[i] < -4f) { rainY[i] = -3f - rnd.nextFloat() * 8f; rainX[i] = rnd.nextFloat() * (gw + 30) }
            val x = rainX[i].toInt(); val y = rainY[i].toInt()
            val c = if (rainV[i] > 55f) bright else dim
            rect(x + 1, y, x + 2, y + 2, c); rect(x, y + 2, x + 1, y + 4, c)
        }
    }

    // ------------------------------------------------------------------ lightning (storm only)

    private fun updateLightning(t: Float) {
        if (weather != Weather.STORM) return
        if (boltAt < 0f && t >= nextBolt) {
            boltAt = t
            val pts = ArrayList<Int>()
            var x = gw * (0.12f + rnd.nextFloat() * 0.76f); var y = 4
            val endY = hz + 6 + rnd.nextInt(10)
            pts.add(x.toInt()); pts.add(y)
            val bx = ArrayList<Int>()
            while (y < endY) {
                y += 3 + rnd.nextInt(4); x += rnd.nextInt(11) - 5
                pts.add(x.toInt()); pts.add(min(y, endY))
                if (bx.isEmpty() && y > hz * 0.35f && rnd.nextInt(3) == 0) {
                    var bxx = x; var byy = y
                    bx.add(bxx.toInt()); bx.add(byy)
                    val dir = if (rnd.nextBoolean()) 1 else -1
                    for (k in 0 until 3) { byy += 3 + rnd.nextInt(3); bxx += dir * (2 + rnd.nextInt(5)); bx.add(bxx.toInt()); bx.add(byy) }
                }
            }
            bolt = pts.toIntArray(); branch = bx.toIntArray()
        }
        flash = 0f
        if (boltAt >= 0f) {
            val a = t - boltAt
            flash = when {
                a < 0.05f -> a / 0.05f
                a < 0.12f -> 1f - (a - 0.05f) / 0.07f * 0.75f
                a < 0.18f -> 0.25f + (a - 0.12f) / 0.06f * 0.65f
                a < 0.55f -> 0.9f * (1f - (a - 0.18f) / 0.37f)
                else -> 0f
            }
            if (a >= 0.55f) { boltAt = -1f; nextBolt = t + 2.5f + rnd.nextFloat() * 5.5f }
        }
    }

    private fun drawBolt() {
        if (boltAt < 0f || flash < 0.15f) return
        fun path(p: IntArray) {
            var i = 0
            while (i + 3 < p.size) {
                val x0 = p[i]; val y0 = p[i + 1]; val x1 = p[i + 2]; val y1 = p[i + 3]
                for (y in y0 until max(y0 + 1, y1)) {
                    val x = x0 + (x1 - x0) * (y - y0) / max(1, y1 - y0)
                    rect(x - 1, y, x + 3, y + 1, withAlpha(0xFFBFD4FF.toInt(), 0.35f))
                    rect(x, y, x + 2, y + 1, 0xFFF4F8FF.toInt())
                }
                i += 2
            }
        }
        path(bolt); path(branch)
    }

    companion object {
        private var last: Weather? = null

        /** A random mood, never the same one twice running. [force] is "sunny", "sunset" or "storm" (for testing). */
        fun random(force: String? = null): SkyScene {
            val forced = Weather.values().firstOrNull { it.name.equals(force, true) }
            val rnd = java.util.Random()
            var w = forced ?: Weather.values()[rnd.nextInt(3)]
            if (forced == null && w == last) w = Weather.values()[(w.ordinal + 1 + rnd.nextInt(2)) % 3]
            last = w
            return SkyScene(w)
        }
    }
}
