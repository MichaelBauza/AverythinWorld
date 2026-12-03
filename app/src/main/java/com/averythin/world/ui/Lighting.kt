package com.averythin.world.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.averythin.world.sim.ActionType
import com.averythin.world.sim.Feature
import com.averythin.world.sim.MAP_H
import com.averythin.world.sim.MAP_W
import com.averythin.world.sim.Structure
import com.averythin.world.sim.Weather
import com.averythin.world.sim.World
import com.averythin.world.sim.idx
import com.averythin.world.sim.inMap
import com.averythin.world.sim.Cell
import com.averythin.world.sim.ix
import com.averythin.world.sim.iz
import com.averythin.world.sim.iy
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** One thing that gives off light, in tile coordinates. */
class LightSource(
    val x: Float, val y: Float, val radius: Float, val color: Int, val strength: Float,
    val tile: Int, val room: Int, val seed: Int
)

/**
 * Dynamic lighting. The sun and moon cast long directional shadows that swing across the day, and fires,
 * hearths, torches and busy benches light the dark with shadows thrown by walls, trees, furniture, people and animals.
 *
 * Point lights are rendered into a world-space light map (8 px per tile): a darkness layer with each light cut
 * out of it, and a warm glow layer on top. It is rebuilt about ten times a second and stretched over the map,
 * so panning and zooming cost nothing.
 */
class Lighting {
    companion object {
        private const val GROUND_OFF = com.averythin.world.sim.GROUND
        private const val LEVEL_T = com.averythin.world.sim.LEVEL_TILES
        const val R = 8                       // light map pixels per tile
        private const val MAX_RADIUS = 9
        private const val TMP_TILES = MAX_RADIUS * 2 + 3
        private const val NIGHT_R = 8
        private const val NIGHT_G = 12
        private const val NIGHT_B = 35
    }

    private val dark = Bitmap.createBitmap(MAP_W * R, MAP_H * R, Bitmap.Config.ARGB_8888)
    private val glow = Bitmap.createBitmap(MAP_W * R, MAP_H * R, Bitmap.Config.ARGB_8888)
    private val tmp = Bitmap.createBitmap(TMP_TILES * R, TMP_TILES * R, Bitmap.Config.ARGB_8888)
    private val darkC = Canvas(dark)
    private val glowC = Canvas(glow)
    private val tmpC = Canvas(tmp)

    private val fillP = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC) }
    private val gradP = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); style = Paint.Style.FILL }
    private val softP = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); style = Paint.Style.FILL_AND_STROKE }
    private val cutP = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT); style = Paint.Style.FILL }
    private val clearP = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    private val toDark = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT) }
    private val toGlow = Paint(Paint.FILTER_BITMAP_FLAG)
    private val screenP = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tintP = Paint()
    private val sunP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.FILL }
    private val lineP = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val path = Path()
    private val src = Rect()
    private val dst = Rect()
    private val dstF = RectF()

    /** The level being looked at: underground it is always dark, and lights only reach their own level. */
    var level = 0
    val lights = ArrayList<LightSource>()
    private var last = 0L
    private val busy = HashSet<Int>()

    /** Outdoor darkness 0..~0.75 (higher is darker). */
    fun ambient(w: World): Float {
        if (level < 0) return (0.6f + 0.015f * -level).coerceAtMost(0.75f)
        val d = (1f - w.daylight) * 0.62f + (if (w.weather == Weather.STORM) 0.12f else if (w.weather == Weather.RAIN) 0.06f else 0f)
        return d.coerceIn(0f, 0.75f)
    }

    // ------------------------------------------------------------------ light sources

    private fun collect(w: World) {
        lights.clear()
        busy.clear()
        for (p in w.people) {
            val a = p.action ?: continue
            if (a.type == ActionType.COOK || a.type == ActionType.CRAFT || a.type == ActionType.RESEARCH) busy.add(a.target)
        }
        val night = w.daylight < 0.65f || level < 0
        if (level < 0) for (p in w.people) {
            // Below the ground everyone carries a little torch.
            if (p.z == level && !p.body.dead && !p.asleep) lights.add(LightSource(p.x, p.y, 3.2f, 0xFFFFC066.toInt(), 0.6f, p.tile, w.tiles[p.tile].room, p.id))
        }
        if (w.fireLit && level == 0) {
            val ct = w.campTile()
            lights.add(LightSource(w.campX + 0.5f, w.campY + 0.5f, 7.5f, 0xFFFFAA50.toInt(), 1f, ct, w.tiles[ct].room, 1))
        }
        for (fi in w.fireSet()) if (iz(fi) == level && w.tiles[fi].fire > 0) {
            val ft = w.tiles[fi]
            lights.add(LightSource(ix(fi) + 0.5f, iy(fi) + 0.5f, 4.5f, 0xFFFF8A3A.toInt(), 0.9f, fi, ft.room, fi))
        }
        for (i in (level + GROUND_OFF) * LEVEL_T until (level + GROUND_OFF + 1) * LEVEL_T) {
            val t = w.tiles[i]
            val s = t.structure ?: continue
            val x = ix(i) + 0.5f; val y = iy(i) + 0.5f
            when (s) {
                Structure.HEARTH -> lights.add(LightSource(x, y, 5.5f, 0xFFFF9A48.toInt(), 0.95f, i, t.room, i))
                Structure.TORCH -> if (night) lights.add(LightSource(x, y, 5f, 0xFFFFC066.toInt(), 0.85f, i, t.room, i))
                Structure.LAMP -> if (night) lights.add(LightSource(x, y, 6.5f, 0xFFFFF1C4.toInt(), 0.95f, i, t.room, i))
                Structure.RESEARCH_TABLE -> if (i in busy && night) lights.add(LightSource(x, y, 3.5f, 0xFFCFE8FF.toInt(), 0.6f, i, t.room, i))
                Structure.FORGE -> if (i in busy) lights.add(LightSource(x, y, 4.5f, 0xFFFF7A30.toInt(), 0.9f, i, t.room, i))
                Structure.KILN -> if (i in busy) lights.add(LightSource(x, y, 4f, 0xFFFFB04A.toInt(), 0.8f, i, t.room, i))
                Structure.STOVE -> if (i in busy) lights.add(LightSource(x, y, 3f, 0xFFFFA040.toInt(), 0.7f, i, t.room, i))
                else -> {}
            }
        }
    }

    /** Is this tile lit by a flame right now (used to animate torches). */
    fun torchLit(w: World): Boolean = w.daylight < 0.65f

    // ------------------------------------------------------------------ point lights and the light map

    fun update(w: World, now: Long, alpha: Float, roofOf: (Int) -> Float) {
        if (now - last < 90L) return
        last = now
        collect(w)
        val a = ambient(w)
        val ai = (a * 255).toInt()
        darkC.drawColor(Color.argb(ai, NIGHT_R, NIGHT_G, NIGHT_B), PorterDuff.Mode.SRC)
        glowC.drawColor(0, PorterDuff.Mode.CLEAR)

        // Rooms keep the sun out: dim inside unless the roof is open.
        for (room in w.rooms.values) {
            if (room.tiles.isEmpty() || iz(room.tiles[0]) != level) continue
            val roof = roofOf(room.id)
            val inside = a + (max(a, 0.32f) - a) * (1f - roof)
            if (inside <= a + 0.01f) continue
            fillP.color = Color.argb((inside * 255).toInt(), NIGHT_R, NIGHT_G, NIGHT_B)
            for (i in room.tiles) darkC.drawRect((ix(i) * R).toFloat(), (iy(i) * R).toFloat(), ((ix(i) + 1) * R).toFloat(), ((iy(i) + 1) * R).toFloat(), fillP)
        }

        for (l in lights) {
            if (a < 0.08f && l.room < 0) continue
            drawLight(w, l, now, alpha, roofOf)
        }
    }

    private fun drawLight(w: World, l: LightSource, now: Long, alpha: Float, roofOf: (Int) -> Float) {
        val fl = 1f + 0.05f * sin(now / 83.0 + l.seed * 1.7).toFloat() + 0.035f * sin(now / 37.0 + l.seed * 3.1).toFloat()
        val rad = min(MAX_RADIUS.toFloat() - 0.6f, l.radius * fl)
        val pad = ceil(rad).toInt() + 1
        val size = pad * 2 + 1
        val x0 = floor(l.x).toInt() - pad
        val y0 = floor(l.y).toInt() - pad
        tmpC.drawColor(0, PorterDuff.Mode.CLEAR)
        val lx = (l.x - x0) * R; val ly = (l.y - y0) * R
        val str = (255 * l.strength).toInt().coerceIn(0, 255)
        gradP.shader = RadialGradient(lx, ly, rad * R,
            intArrayOf(Color.argb(str, 255, 255, 255), Color.argb((str * 0.62f).toInt(), 255, 255, 255), Color.argb((str * 0.2f).toInt(), 255, 255, 255), 0),
            floatArrayOf(0f, 0.35f, 0.72f, 1f), Shader.TileMode.CLAMP)
        tmpC.drawCircle(lx, ly, rad * R, gradP)
        gradP.shader = null

        // Occluders within reach cast shadows away from the light.
        val reach = rad + 1.5f
        for (yy in y0 until y0 + size) for (xx in x0 until x0 + size) {
            if (!inMap(xx, yy)) continue
            val i = idx(xx, yy, level)
            if (i == l.tile) continue
            val t = w.tiles[i]
            val s = t.structure
            var k = 0f; var half = 0.5f
            when {
                t.cell.solid -> {
                    // Earth only throws a shadow where it has an open face.
                    if (!(inMap(xx + 1, yy) && !w.tiles[idx(xx + 1, yy, level)].cell.solid || inMap(xx - 1, yy) && !w.tiles[idx(xx - 1, yy, level)].cell.solid ||
                            inMap(xx, yy + 1) && !w.tiles[idx(xx, yy + 1, level)].cell.solid || inMap(xx, yy - 1) && !w.tiles[idx(xx, yy - 1, level)].cell.solid)) continue
                    k = 1f
                }
                s == Structure.WALL_WOOD || s == Structure.WALL_STONE -> k = 1f
                t.feature == Feature.TREE -> { k = 0.78f; half = 0.28f }
                t.feature == Feature.BOULDER -> { k = 0.9f; half = 0.4f }
                t.feature == Feature.BUSH -> { k = 0.22f; half = 0.25f }
                s != null && s.blocks -> { k = 0.5f; half = 0.4f }
            }
            if (k <= 0f) continue
            val cx = xx + 0.5f; val cy = yy + 0.5f
            if (hypot(cx - l.x, cy - l.y) > reach) continue
            castBox(cx - half, cy - half, cx + half, cy + half, l.x, l.y, rad + 2f, x0, y0, k)
        }
        for (p in w.people) {
            if (p.body.dead || p.z != level) continue
            val px = p.prevX + (p.x - p.prevX) * alpha; val py = p.prevY + (p.y - p.prevY) * alpha
            if (hypot(px - l.x, py - l.y) > reach) continue
            if (p.tile == l.tile && hypot(px - l.x, py - l.y) < 0.4f) continue
            val half = if (p.age < 13) 0.12f else 0.16f
            castBox(px - half, py - half, px + half, py + half, l.x, l.y, rad + 1f, x0, y0, if (p.asleep) 0.35f else 0.55f)
        }
        if (level == 0) for (an in w.animals) {
            val px = an.prevX + (an.x - an.prevX) * alpha; val py = an.prevY + (an.y - an.prevY) * alpha
            if (hypot(px - l.x, py - l.y) > reach) continue
            castBox(px - 0.2f, py - 0.2f, px + 0.2f, py + 0.2f, l.x, l.y, rad + 1f, x0, y0, 0.4f)
        }

        // A room's own light does not light its roof.
        if (l.room >= 0) {
            val room = w.rooms[l.room]
            val roof = roofOf(l.room)
            if (room != null && roof > 0.01f) {
                cutP.color = Color.argb((roof * 255).toInt(), 0, 0, 0)
                for (i in room.tiles) {
                    val rx = (ix(i) - x0) * R; val ry = (iy(i) - y0) * R
                    if (rx < -R || ry < -R || rx > size * R || ry > size * R) continue
                    tmpC.drawRect(rx.toFloat(), ry.toFloat(), (rx + R).toFloat(), (ry + R).toFloat(), cutP)
                }
            }
        }

        src.set(0, 0, size * R, size * R)
        dst.set(x0 * R, y0 * R, (x0 + size) * R, (y0 + size) * R)
        darkC.drawBitmap(tmp, src, dst, toDark)
        toGlow.colorFilter = PorterDuffColorFilter(l.color, PorterDuff.Mode.SRC_IN)
        toGlow.alpha = (255 * 0.34f * l.strength).toInt()
        glowC.drawBitmap(tmp, src, dst, toGlow)
    }

    /** The shadow of a box (tile coordinates) as seen from a light, thrown out to [far] tiles from the light. */
    private fun castBox(bx0: Float, by0: Float, bx1: Float, by1: Float, lx: Float, ly: Float, far: Float, ox: Int, oy: Int, k: Float) {
        if (lx > bx0 - 0.05f && lx < bx1 + 0.05f && ly > by0 - 0.05f && ly < by1 + 0.05f) return
        val cx = (bx0 + bx1) / 2f - lx; val cy = (by0 + by1) / 2f - ly
        val dist = sqrt(cx * cx + cy * cy)
        if (dist < 0.3f) return
        val cxs = floatArrayOf(bx0, bx1, bx1, bx0)
        val cys = floatArrayOf(by0, by0, by1, by1)
        var minA = Float.MAX_VALUE; var maxA = -Float.MAX_VALUE
        var iMin = 0; var iMax = 0
        for (c in 0 until 4) {
            val vx = cxs[c] - lx; val vy = cys[c] - ly
            val ang = atan2(cx * vy - cy * vx, cx * vx + cy * vy)
            if (ang < minA) { minA = ang; iMin = c }
            if (ang > maxA) { maxA = ang; iMax = c }
        }
        fun px(v: Float) = (v - ox) * R
        fun py(v: Float) = (v - oy) * R
        val ax = cxs[iMin]; val ay = cys[iMin]
        val bx = cxs[iMax]; val by = cys[iMax]
        val avx = ax - lx; val avy = ay - ly; val bvx = bx - lx; val bvy = by - ly
        val al = max(0.2f, hypot(avx, avy)); val bl = max(0.2f, hypot(bvx, bvy))
        val axf = lx + avx / al * far; val ayf = ly + avy / al * far
        val bxf = lx + bvx / bl * far; val byf = ly + bvy / bl * far
        path.reset()
        path.moveTo(px(ax), py(ay)); path.lineTo(px(bx), py(by)); path.lineTo(px(bxf), py(byf)); path.lineTo(px(axf), py(ayf)); path.close()
        // A wide faint pass gives the shadow a soft edge, then the solid pass.
        softP.strokeWidth = R * 0.55f
        softP.color = Color.argb((255 * k * 0.42f).toInt(), 0, 0, 0)
        tmpC.drawPath(path, softP)
        shadowP.color = Color.argb((255 * k * 0.85f).toInt(), 0, 0, 0)
        tmpC.drawPath(path, shadowP)
    }

    /** Draws the darkness and glow over the world, and the colour of dawn and dusk. */
    fun draw(c: Canvas, w: World, left: Float, top: Float, right: Float, bottom: Float, viewW: Float, viewH: Float) {
        dstF.set(left, top, right, bottom)
        if (ambient(w) > 0.004f || w.rooms.isNotEmpty()) c.drawBitmap(dark, null, dstF, screenP)
        if (ambient(w) > 0.06f) c.drawBitmap(glow, null, dstF, screenP)
        val d = w.daylight
        if (level >= 0 && d in 0.03f..0.97f) {
            val bell = 1f - kotlin.math.abs(d - 0.5f) * 2f
            val clear = when (w.weather) { Weather.CLEAR -> 1f; Weather.CLOUDY -> 0.6f; else -> 0.25f }
            val warm = if (w.hourF < 12f) Color.rgb(255, 170, 90) else Color.rgb(255, 120, 60)
            tintP.color = Color.argb((bell * clear * 0.14f * 255).toInt(), Color.red(warm), Color.green(warm), Color.blue(warm))
            c.drawRect(0f, 0f, viewW, viewH, tintP)
        }
    }

    // ------------------------------------------------------------------ sun and moon shadows

    private fun skyClear(w: World): Float = when (w.weather) {
        Weather.CLEAR -> 1f; Weather.CLOUDY -> 0.55f; Weather.SNOW -> 0.4f; Weather.RAIN -> 0.22f; Weather.STORM -> 0.1f
    }

    /**
     * Long shadows of everything tall, thrown away from the sun (or the moon at night). The shadow of a thing is
     * longer the lower the sun is, and fainter under cloud.
     */
    fun drawSkyShadows(c: Canvas, w: World, camX: Float, camY: Float, ts: Float, viewW: Float, viewH: Float, alpha: Float) {
        if (level < 0) return
        val h = w.hourF
        val clear = skyClear(w)
        // Sun: rises in the east about 6, crosses the south, sets in the west about 20.
        val sunT = ((h - 6f) / 14f).coerceIn(0f, 1f)
        val sunElev = sin(sunT * PI).toFloat()
        val sunA = min(1f, sunElev * 2.2f) * clear * 0.42f * (if (h in 5.5f..20.5f) 1f else 0f)
        if (sunA > 0.03f) drawDirectional(c, w, camX, camY, ts, viewW, viewH, alpha, sunT, sunElev, 2.5f, sunA)
        // Moon: crosses the sky between the evening and the small hours.
        val dayLight = w.daylight
        if (dayLight < 0.45f) {
            val mt = (if (h >= 20f) h - 20f else h + 4f) / 9f
            if (mt in 0f..1f) {
                val me = sin(mt * PI).toFloat()
                val ma = min(1f, me * 2.2f) * clear * (1f - dayLight / 0.45f) * 0.17f
                if (ma > 0.025f) drawDirectional(c, w, camX, camY, ts, viewW, viewH, alpha, mt, me, 1.6f, ma)
            }
        }
    }

    private fun drawDirectional(c: Canvas, w: World, camX: Float, camY: Float, ts: Float, viewW: Float, viewH: Float, alpha: Float,
                                t: Float, elev: Float, maxLen: Float, layerAlpha: Float) {
        // Direction the shadows fall: away from a sun that sits east in the morning, south at noon, west in the evening.
        val dx0 = -cos(t * PI).toFloat()
        val dy0 = -sin(t * PI).toFloat() * 0.65f - 0.05f
        val dl = sqrt(dx0 * dx0 + dy0 * dy0)
        val ux = dx0 / dl; val uy = dy0 / dl
        // Tile-lengths of shadow per tile of height.
        val lf = min(maxLen, 0.32f + 2.3f * (1f - elev).pow(1.6f))
        val sxv = ux * lf; val syv = uy * lf

        val x0 = max(0, floor(camX - viewW / 2f / ts).toInt() - 4); val x1 = min(MAP_W - 1, floor(camX + viewW / 2f / ts).toInt() + 4)
        val y0 = max(0, floor(camY - viewH / 2f / ts).toInt() - 4); val y1 = min(MAP_H - 1, floor(camY + viewH / 2f / ts).toInt() + 4)
        fun X(v: Float) = (v - camX) * ts + viewW / 2f
        fun Y(v: Float) = (v - camY) * ts + viewH / 2f

        c.saveLayerAlpha(0f, 0f, viewW, viewH, (layerAlpha * 255).toInt().coerceIn(0, 255))
        for (yy in y0..y1) for (xx in x0..x1) {
            val i = idx(xx, yy, level)
            val t2 = w.tiles[i]
            val s = t2.structure
            val bx = xx.toFloat(); val by = yy.toFloat()
            when {
                s == Structure.WALL_WOOD -> block(c, X(bx), Y(by), X(bx + 1f), Y(by + 1f), sxv * ts * 1.0f, syv * ts * 1.0f)
                s == Structure.WALL_STONE -> block(c, X(bx), Y(by), X(bx + 1f), Y(by + 1f), sxv * ts * 1.15f, syv * ts * 1.15f)
                s == Structure.DOOR -> block(c, X(bx), Y(by), X(bx + 1f), Y(by + 1f), sxv * ts * 0.9f, syv * ts * 0.9f)
                s == Structure.TORCH -> pole(c, X(bx + 0.5f), Y(by + 0.5f), sxv * ts * 0.75f, syv * ts * 0.75f, ts * 0.08f)
                s != null && s.blocks -> block(c, X(bx + 0.12f), Y(by + 0.12f), X(bx + 0.88f), Y(by + 0.88f), sxv * ts * 0.4f, syv * ts * 0.4f)
            }
            when (t2.feature) {
                Feature.TREE -> {
                    val cx = X(bx + 0.5f); val cy = Y(by + 0.55f)
                    pole(c, cx, cy, sxv * ts * 1.35f, syv * ts * 1.35f, ts * 0.2f)
                    sunP.style = Paint.Style.FILL
                    c.drawCircle(cx + sxv * ts * 1.4f, cy + syv * ts * 1.4f, ts * 0.42f, sunP)
                    c.drawCircle(cx + sxv * ts * 1.0f, cy + syv * ts * 1.0f, ts * 0.4f, sunP)
                    c.drawCircle(cx, cy, ts * 0.28f, sunP)
                }
                Feature.BOULDER -> block(c, X(bx + 0.1f), Y(by + 0.15f), X(bx + 0.9f), Y(by + 0.85f), sxv * ts * 0.5f, syv * ts * 0.5f)
                Feature.BUSH -> {
                    sunP.style = Paint.Style.FILL
                    c.drawCircle(X(bx + 0.5f) + sxv * ts * 0.2f, Y(by + 0.5f) + syv * ts * 0.2f, ts * 0.33f, sunP)
                }
                else -> {}
            }
        }
        for (p in w.people) {
            if (p.body.dead || p.z != level) continue
            val px = X(p.prevX + (p.x - p.prevX) * alpha); val py = Y(p.prevY + (p.y - p.prevY) * alpha + 0.12f)
            if (px < -ts * 4 || px > viewW + ts * 4 || py < -ts * 4 || py > viewH + ts * 4) continue
            val k = when { p.age < 1 -> 0.5f; p.age < 13 -> 0.62f + 0.03f * (p.age - 3).coerceAtLeast(0); p.age < 18 -> 0.96f; else -> 1f }
            if (p.asleep || p.body.downed) {
                // Lying down: a low shape stretched along the ground.
                pole(c, px, py, sxv * ts * 0.22f, syv * ts * 0.22f, ts * 0.3f)
            } else {
                val hgt = 0.95f * k
                pole(c, px, py, sxv * ts * hgt, syv * ts * hgt, ts * 0.24f * k)
                sunP.style = Paint.Style.FILL
                c.drawCircle(px + sxv * ts * hgt, py + syv * ts * hgt, ts * 0.12f * k, sunP)
            }
        }
        if (level == 0) for (an in w.animals) {
            val px = X(an.prevX + (an.x - an.prevX) * alpha); val py = Y(an.prevY + (an.y - an.prevY) * alpha + 0.1f)
            if (px < -ts * 4 || px > viewW + ts * 4 || py < -ts * 4 || py > viewH + ts * 4) continue
            pole(c, px, py, sxv * ts * 0.5f, syv * ts * 0.5f, ts * 0.32f)
        }
        c.restore()
    }

    /** A box's shadow: its footprint swept along the shadow vector. All of it is solid black inside one translucent layer. */
    private fun block(c: Canvas, l: Float, t: Float, r: Float, b: Float, dx: Float, dy: Float) {
        sunP.style = Paint.Style.FILL
        c.drawRect(l, t, r, b, sunP)
        c.drawRect(l + dx, t + dy, r + dx, b + dy, sunP)
        // The four edges swept along the vector fill in the rest of the hull.
        quad(c, l, t, r, t, dx, dy)
        quad(c, l, b, r, b, dx, dy)
        quad(c, l, t, l, b, dx, dy)
        quad(c, r, t, r, b, dx, dy)
    }

    private fun quad(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float, dx: Float, dy: Float) {
        path.reset()
        path.moveTo(x1, y1); path.lineTo(x2, y2); path.lineTo(x2 + dx, y2 + dy); path.lineTo(x1 + dx, y1 + dy); path.close()
        sunP.style = Paint.Style.FILL
        c.drawPath(path, sunP)
    }

    /** A thin upright thing: a rounded stroke from its foot to the tip of its shadow. */
    private fun pole(c: Canvas, x: Float, y: Float, dx: Float, dy: Float, width: Float) {
        lineP.strokeWidth = width
        c.drawLine(x, y, x + dx, y + dy, lineP)
    }
}
