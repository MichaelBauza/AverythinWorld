package com.averythin.world.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.SystemClock
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import com.averythin.world.sim.ActionType
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.Designation
import com.averythin.world.sim.Feature
import com.averythin.world.sim.MAP_H
import com.averythin.world.sim.MAP_W
import com.averythin.world.sim.Person
import com.averythin.world.sim.Season
import com.averythin.world.sim.Terrain
import com.averythin.world.sim.Weather
import com.averythin.world.sim.World
import com.averythin.world.sim.idx
import com.averythin.world.sim.inMap
import com.averythin.world.sim.ix
import com.averythin.world.sim.iy
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

enum class Tool(val label: String, val hint: String) {
    SELECT("Select", "Tap a person to select. With someone selected, tap the ground to send them, or a tree, bush or boulder to put them to work."),
    CHOP("Chop", "Tap or drag over trees to mark them for chopping. Pinch with two fingers to move the map."),
    HARVEST("Harvest", "Tap or drag over berry bushes to mark them for harvesting."),
    MINE("Mine", "Tap or drag over boulders to mark them for mining."),
    CLEAR("Clear", "Tap or drag to remove marks.")
}

interface GameHost {
    val world: World
    var selectedId: Int
    var tool: Tool
    val frameAlpha: Float
    fun onPersonTapped(p: Person?)
}

class GameView(context: Context, private val host: GameHost) : View(context) {
    private val baseTile = context.dp(30f)
    var zoom = 1f
    var camX = MAP_W / 2f
    var camY = MAP_H / 2f
    private val tilePx get() = baseTile * zoom

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD; textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private var orderMarkTile = -1
    private var orderMarkTime = 0L
    private val dragMarked = HashSet<Int>()

    fun centerOn(x: Float, y: Float) { camX = x; camY = y; invalidate() }

    // ------------------------------------------------------------------ input

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        var lastFx = 0f; var lastFy = 0f
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { lastFx = d.focusX; lastFy = d.focusY; return true }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom * d.scaleFactor).coerceIn(0.45f, 3f)
            camX -= (d.focusX - lastFx) / tilePx
            camY -= (d.focusY - lastFy) / tilePx
            lastFx = d.focusX; lastFy = d.focusY
            clampCam(); invalidate(); return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { dragMarked.clear(); return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean { tap(e.x, e.y); return true }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (e2.pointerCount > 1 || scale.isInProgress) return true
            if (host.tool == Tool.SELECT) {
                camX += dx / tilePx; camY += dy / tilePx
                clampCam()
            } else {
                val t = screenToTile(e2.x, e2.y)
                if (t >= 0 && dragMarked.add(t)) applyTool(t, toggle = false)
            }
            invalidate(); return true
        }
    })

    override fun onTouchEvent(event: MotionEvent): Boolean {
        scale.onTouchEvent(event)
        gestures.onTouchEvent(event)
        return true
    }

    private fun clampCam() {
        camX = camX.coerceIn(0f, MAP_W.toFloat())
        camY = camY.coerceIn(0f, MAP_H.toFloat())
    }

    private fun worldX(sx: Float) = camX + (sx - width / 2f) / tilePx
    private fun worldY(sy: Float) = camY + (sy - height / 2f) / tilePx
    private fun sx(wx: Float) = (wx - camX) * tilePx + width / 2f
    private fun sy(wy: Float) = (wy - camY) * tilePx + height / 2f

    private fun screenToTile(x: Float, y: Float): Int {
        val tx = floor(worldX(x)).toInt(); val ty = floor(worldY(y)).toInt()
        return if (inMap(tx, ty)) idx(tx, ty) else -1
    }

    private fun applyTool(t: Int, toggle: Boolean) {
        val w = host.world
        val want = when (host.tool) {
            Tool.CHOP -> Designation.CHOP
            Tool.HARVEST -> Designation.HARVEST
            Tool.MINE -> Designation.MINE
            else -> Designation.NONE
        }
        val cur = w.tiles[t].designation
        if (toggle && cur == want && want != Designation.NONE) w.designate(t, Designation.NONE) else w.designate(t, want)
    }

    private fun tap(x: Float, y: Float) {
        val t = screenToTile(x, y)
        if (host.tool != Tool.SELECT) { if (t >= 0) applyTool(t, toggle = true); invalidate(); return }
        val wx = worldX(x); val wy = worldY(y)
        val hit = host.world.people.minByOrNull { hypot(it.x - wx, it.y - (wy + 0.15f)) }
        if (hit != null && hypot(hit.x - wx, hit.y - (wy + 0.15f)) < 0.75f) { host.onPersonTapped(hit); return }
        val sel = host.world.person(host.selectedId)
        if (sel != null && t >= 0) {
            host.world.orderPerson(sel, t)
            orderMarkTile = t; orderMarkTime = SystemClock.uptimeMillis()
        } else host.onPersonTapped(null)
        invalidate()
    }

    // ------------------------------------------------------------------ drawing

    private fun hash(i: Int): Int { var h = i * 0x27d4eb2d; h = h xor (h ushr 15); return h }

    private fun terrainColor(t: Terrain, i: Int, season: Season): Int {
        val v = (hash(i) and 0xF) - 8
        val base = when (t) {
            Terrain.GRASS -> when (season) {
                Season.WINTER -> 0xFFBCC6C4.toInt()
                Season.AUTUMN -> 0xFF7F8A3A.toInt()
                Season.SUMMER -> 0xFF6A9A3C.toInt()
                Season.SPRING -> 0xFF5E9440.toInt()
            }
            Terrain.DIRT -> 0xFF8B6B43.toInt()
            Terrain.SAND -> 0xFFD8C58A.toInt()
            Terrain.WATER -> 0xFF3A6EA5.toInt()
            Terrain.ROCKY -> 0xFF8A8A80.toInt()
        }
        val r = (Color.red(base) + v).coerceIn(0, 255)
        val g = (Color.green(base) + v).coerceIn(0, 255)
        val b = (Color.blue(base) + v).coerceIn(0, 255)
        return Color.rgb(r, g, b)
    }

    override fun onDraw(canvas: Canvas) {
        val w = host.world
        val ts = tilePx
        canvas.drawColor(0xFF20242A.toInt())
        val x0 = max(0, floor(worldX(0f)).toInt()); val x1 = min(MAP_W - 1, floor(worldX(width.toFloat())).toInt())
        val y0 = max(0, floor(worldY(0f)).toInt()); val y1 = min(MAP_H - 1, floor(worldY(height.toFloat())).toInt())
        val now = SystemClock.uptimeMillis()
        val season = w.season

        // Ground
        for (y in y0..y1) for (x in x0..x1) {
            val i = idx(x, y); val t = w.tiles[i]
            paint.color = terrainColor(t.terrain, i, season)
            val l = sx(x.toFloat()); val tp = sy(y.toFloat())
            canvas.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
            if (t.terrain == Terrain.WATER) {
                paint.color = 0x33FFFFFF
                val wave = sin((now / 600.0 + x * 0.7 + y * 0.4)).toFloat()
                canvas.drawRect(l + ts * 0.2f, tp + ts * (0.45f + wave * 0.1f), l + ts * 0.7f, tp + ts * (0.5f + wave * 0.1f), paint)
            }
        }
        // Features and marks
        for (y in y0..y1) for (x in x0..x1) {
            val i = idx(x, y); val t = w.tiles[i]
            val cx = sx(x + 0.5f); val cy = sy(y + 0.5f)
            when (t.feature) {
                Feature.TREE -> {
                    paint.color = 0xFF5A3A22.toInt()
                    canvas.drawRect(cx - ts * 0.07f, cy, cx + ts * 0.07f, cy + ts * 0.42f, paint)
                    paint.color = when (season) {
                        Season.AUTUMN -> 0xFFB0652A.toInt()
                        Season.WINTER -> 0xFF4E6B5C.toInt()
                        else -> 0xFF2F5E2A.toInt()
                    }
                    canvas.drawCircle(cx, cy - ts * 0.05f, ts * 0.42f, paint)
                    paint.color = 0x22FFFFFF
                    canvas.drawCircle(cx - ts * 0.12f, cy - ts * 0.17f, ts * 0.16f, paint)
                }
                Feature.BUSH -> {
                    paint.color = if (season == Season.WINTER) 0xFF5D6B55.toInt() else 0xFF3E7A35.toInt()
                    canvas.drawCircle(cx, cy, ts * 0.33f, paint)
                    if (t.berries > 0) {
                        paint.color = 0xFFD8304A.toInt()
                        for (k in 0 until t.berries) {
                            val a = k * 2.1f
                            canvas.drawCircle(cx + kotlin.math.cos(a) * ts * 0.17f, cy + sin(a) * ts * 0.17f, ts * 0.06f, paint)
                        }
                    }
                }
                Feature.BOULDER -> {
                    paint.color = 0xFF6F6F6A.toInt()
                    rect.set(cx - ts * 0.4f, cy - ts * 0.3f, cx + ts * 0.4f, cy + ts * 0.35f)
                    canvas.drawRoundRect(rect, ts * 0.2f, ts * 0.2f, paint)
                    paint.color = 0x33FFFFFF
                    canvas.drawCircle(cx - ts * 0.12f, cy - ts * 0.1f, ts * 0.12f, paint)
                }
                Feature.CAMPFIRE -> drawFire(canvas, cx, cy, ts, w.fireLit, now)
                Feature.NONE -> {}
            }
            if (t.designation != Designation.NONE) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.06f
                paint.color = when (t.designation) {
                    Designation.CHOP -> 0xFFFFB347.toInt()
                    Designation.HARVEST -> 0xFFFF6B8A.toInt()
                    else -> 0xFF9AD0FF.toInt()
                }
                val l = sx(x.toFloat()); val tp = sy(y.toFloat())
                rect.set(l + ts * 0.08f, tp + ts * 0.08f, l + ts * 0.92f, tp + ts * 0.92f)
                canvas.drawRoundRect(rect, ts * 0.15f, ts * 0.15f, paint)
                paint.style = Paint.Style.FILL
            }
        }

        // Order marker
        if (orderMarkTile >= 0 && now - orderMarkTime < 900) {
            val k = (now - orderMarkTime) / 900f
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.08f
            paint.color = Color.argb(((1 - k) * 255).toInt(), 255, 220, 90)
            canvas.drawCircle(sx(ix(orderMarkTile) + 0.5f), sy(iy(orderMarkTile) + 0.5f), ts * (0.2f + 0.4f * k), paint)
            paint.style = Paint.Style.FILL
        }

        // Selected person's path
        val sel = w.person(host.selectedId)
        val path = sel?.path
        if (sel != null && path != null && sel.pathPos < path.size) {
            paint.color = 0xAAFFE08A.toInt()
            var px = sx(sel.x); var py = sy(sel.y)
            for (k in sel.pathPos until path.size) {
                val nx = sx(ix(path[k]) + 0.5f); val ny = sy(iy(path[k]) + 0.5f)
                canvas.drawCircle(nx, ny, ts * 0.05f, paint)
                px = nx; py = ny
            }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.04f
            canvas.drawCircle(px, py, ts * 0.25f, paint)
            paint.style = Paint.Style.FILL
        }

        // The dead
        for (p in w.dead) {
            val cx = sx(p.x); val cy = sy(p.y)
            if (cx < -ts || cx > width + ts || cy < -ts || cy > height + ts) continue
            paint.color = 0xFF555555.toInt()
            rect.set(cx - ts * 0.35f, cy - ts * 0.1f, cx + ts * 0.25f, cy + ts * 0.15f)
            canvas.drawRoundRect(rect, ts * 0.1f, ts * 0.1f, paint)
            paint.color = 0xFF9A9A9A.toInt()
            canvas.drawCircle(cx + ts * 0.32f, cy + ts * 0.02f, ts * 0.12f, paint)
        }

        // People
        val alpha = host.frameAlpha
        for (p in w.people) drawPerson(canvas, w, p, alpha, p.id == host.selectedId, ts)

        drawLight(canvas, w)
        drawWeather(canvas, w, now)
    }

    private fun drawFire(c: Canvas, cx: Float, cy: Float, ts: Float, lit: Boolean, now: Long) {
        paint.color = 0xFF6B4A2E.toInt()
        c.save(); c.rotate(25f, cx, cy)
        c.drawRect(cx - ts * 0.4f, cy - ts * 0.06f, cx + ts * 0.4f, cy + ts * 0.06f, paint)
        c.restore(); c.save(); c.rotate(-25f, cx, cy)
        c.drawRect(cx - ts * 0.4f, cy - ts * 0.06f, cx + ts * 0.4f, cy + ts * 0.06f, paint)
        c.restore()
        if (!lit) { paint.color = 0xFF777777.toInt(); c.drawCircle(cx, cy, ts * 0.15f, paint); return }
        val f = sin(now / 120.0).toFloat() * 0.05f
        paint.color = 0xFFF28C28.toInt(); c.drawCircle(cx, cy - ts * 0.1f, ts * (0.3f + f), paint)
        paint.color = 0xFFFFD54F.toInt(); c.drawCircle(cx, cy - ts * 0.05f, ts * (0.16f - f), paint)
    }

    private fun drawPerson(c: Canvas, w: World, p: Person, alpha: Float, selected: Boolean, ts: Float) {
        val px = p.prevX + (p.x - p.prevX) * alpha
        val py = p.prevY + (p.y - p.prevY) * alpha
        val cx = sx(px); val cy = sy(py)
        if (cx < -ts * 2 || cx > width + ts * 2 || cy < -ts * 2 || cy > height + ts * 2) return
        val lying = p.asleep || p.body.downed
        if (selected) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.06f; paint.color = Palette.ACCENT
            c.drawCircle(cx, cy, ts * 0.48f, paint); paint.style = Paint.Style.FILL
        }
        paint.color = 0x44000000
        rect.set(cx - ts * 0.3f, cy + ts * 0.18f, cx + ts * 0.3f, cy + ts * 0.32f); c.drawOval(rect, paint)
        if (lying) {
            paint.color = p.color
            rect.set(cx - ts * 0.35f, cy - ts * 0.08f, cx + ts * 0.2f, cy + ts * 0.2f); c.drawRoundRect(rect, ts * 0.12f, ts * 0.12f, paint)
            paint.color = p.skin; c.drawCircle(cx + ts * 0.3f, cy + ts * 0.05f, ts * 0.14f, paint)
            text.textSize = ts * 0.35f
            text.color = if (p.body.downed) Palette.BAD else Color.WHITE
            c.drawText(if (p.body.downed) "!" else "z", cx + ts * 0.35f, cy - ts * 0.2f, text)
        } else {
            paint.color = p.color
            rect.set(cx - ts * 0.22f, cy - ts * 0.12f, cx + ts * 0.22f, cy + ts * 0.28f); c.drawRoundRect(rect, ts * 0.14f, ts * 0.14f, paint)
            paint.color = p.skin; c.drawCircle(cx, cy - ts * 0.26f, ts * 0.17f, paint)
            if (p.carry != CarryKind.NONE) {
                paint.color = when (p.carry) { CarryKind.FOOD -> 0xFFD8304A.toInt(); CarryKind.WOOD -> 0xFF8B5A2B.toInt(); else -> 0xFF9A9A9A.toInt() }
                c.drawRect(cx + ts * 0.14f, cy - ts * 0.05f, cx + ts * 0.32f, cy + ts * 0.13f, paint)
            }
            if (p.action?.type == ActionType.FIGHT) {
                text.textSize = ts * 0.3f; text.color = Palette.BAD
                c.drawText("✶", cx - ts * 0.35f, cy - ts * 0.3f, text)
            }
        }
        // Mood dot and bleeding marker
        paint.color = Palette.mood(p.mood)
        c.drawCircle(cx + ts * 0.22f, cy - ts * 0.42f, ts * 0.07f, paint)
        if (p.body.bleedingPerHour() > 0.003f) {
            paint.color = 0xFFFF2020.toInt()
            c.drawCircle(cx - ts * 0.22f, cy - ts * 0.42f, ts * 0.07f, paint)
        }
        // Name
        if (zoom > 0.6f) {
            text.textSize = max(context.dp(9f), ts * 0.3f)
            text.color = 0xCC000000.toInt()
            c.drawText(p.name, cx + 1, cy + ts * 0.62f + 1, text)
            text.color = if (selected) Palette.ACCENT else Color.WHITE
            c.drawText(p.name, cx, cy + ts * 0.62f, text)
        }
        // Speech bubble
        if (p.speechUntil > w.tick && p.speech.isNotEmpty()) {
            text.textSize = max(context.dp(10f), ts * 0.32f)
            val tw = text.measureText(p.speech) + ts * 0.3f
            val bx = cx; val by = cy - ts * 0.85f
            rect.set(bx - tw / 2, by - text.textSize, bx + tw / 2, by + text.textSize * 0.35f)
            paint.color = 0xF2FFFFFF.toInt()
            c.drawRoundRect(rect, ts * 0.15f, ts * 0.15f, paint)
            text.color = 0xFF222222.toInt()
            c.drawText(p.speech, bx, by, text)
        }
    }

    private fun drawLight(c: Canvas, w: World) {
        val dark = (1f - w.daylight) * 0.62f + (if (w.weather == Weather.STORM) 0.12f else if (w.weather == Weather.RAIN) 0.06f else 0f)
        if (dark <= 0.01f) return
        val a = (dark.coerceAtMost(0.75f) * 255).toInt()
        val night = Color.argb(a, 8, 12, 35)
        if (w.fireLit) {
            val fx = sx(w.campX + 0.5f); val fy = sy(w.campY + 0.5f)
            val rad = tilePx * 7f
            paint.shader = RadialGradient(fx, fy, rad, intArrayOf(Color.argb(0, 40, 20, 0), Color.argb(a / 3, 20, 14, 30), night),
                floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
        } else {
            paint.color = night
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        }
    }

    private fun drawWeather(c: Canvas, w: World, now: Long) {
        when (w.weather) {
            Weather.RAIN, Weather.STORM -> {
                paint.color = 0x66B8D0FF; paint.strokeWidth = context.dp(1.2f)
                val n = if (w.weather == Weather.STORM) 140 else 80
                for (k in 0 until n) {
                    val h = hash(k * 7919)
                    val x = ((h and 0xFFFF) / 65535f * width + now * 0.05f) % width
                    val y = (((h ushr 16) and 0xFFFF) / 65535f * height + now * 0.9f) % height
                    c.drawLine(x, y, x - context.dp(3f), y + context.dp(12f), paint)
                }
                if (w.weather == Weather.STORM && (now / 97) % 61 == 0L) {
                    paint.color = 0x66FFFFFF; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
                }
            }
            Weather.SNOW -> {
                paint.color = 0xCCFFFFFF.toInt()
                for (k in 0 until 90) {
                    val h = hash(k * 104729)
                    val x = ((h and 0xFFFF) / 65535f * width + sin(now / 900.0 + k).toFloat() * context.dp(8f) + width) % width
                    val y = (((h ushr 16) and 0xFFFF) / 65535f * height + now * 0.06f) % height
                    c.drawCircle(x, y, context.dp(1.8f), paint)
                }
            }
            else -> {}
        }
    }
}
