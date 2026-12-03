package com.averythin.world.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.averythin.world.sim.Person
import com.averythin.world.sim.ThingKind
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Hands, tools, weapon swings and bow shots. People are drawn without arms: the hands float beside the body.
 * It is all drawn from real state: the work a person is doing, or the blow or arrow the simulation just resolved.
 */
object Anim {
    const val MODE_IDLE = 0
    const val MODE_SWING = 1      // a single blow or shot that just happened
    const val MODE_WORK = 2       // repeated swings while chopping, mining, digging or building
    const val MODE_MOP = 3        // sweeping a mop side to side across the floor

    /** How many game ticks a blow or shot takes on screen. */
    fun duration(kind: Int): Float = when (kind) { 1 -> 3f; 2 -> 5f; 3 -> 4f; 4 -> 8f; else -> 0f }

    /** Length of one work swing, in ticks. */
    const val WORK_CYCLE = 8f
    /** Point in a work swing (0..1) at which the tool lands. */
    const val IMPACT = 0.62f

    private val path = Path()
    private val rect = RectF()
    private const val TOOL = 0xFFE6E1D8.toInt()
    private const val STEEL = 0xFFDCE1E6.toInt()
    private const val WOOD = 0xFF8C5C35.toInt()

    private fun smooth(t: Float): Float { val k = t.coerceIn(0f, 1f); return k * k * (3f - 2f * k) }
    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

    /** Tool angle in degrees from straight up, positive toward the target: wind up, strike, recover. */
    private fun swingAngle(t: Float, windEnd: Float, strikeEnd: Float): Float = when {
        t < windEnd -> lerp(15f, -78f, smooth(t / windEnd))
        t < strikeEnd -> { val b = (t - windEnd) / (strikeEnd - windEnd); lerp(-78f, 82f, b * b) }
        else -> lerp(82f, 15f, smooth((t - strikeEnd) / (1f - strikeEnd)))
    }

    /**
     * Draws both hands and whatever they hold. [cx], [top] (shoulders) and [bottom] (hips) place the body, [u] is its size.
     * [t] is progress: through the blow for MODE_SWING (0..1), through the cycle for MODE_WORK.
     * ([aimX], [aimY]) is where the blow is aimed, in screen pixels. [held] is the tool or weapon in hand, if any.
     */
    fun drawLimbs(
        c: Canvas, paint: Paint, p: Person, cx: Float, top: Float, bottom: Float, u: Float,
        clock: Float, moving: Boolean, mode: Int, kind: Int, t: Float, aimX: Float, aimY: Float, held: ThingKind?
    ) {
        val sh = Figure.shoulders(p) * u
        val h = bottom - top
        val restY = top + h * 0.66f
        val chestY = top + h * 0.3f
        val lRestX = cx - sh - 0.1f * u
        val rRestX = cx + sh + 0.1f * u
        var lx = lRestX; var ly = restY; var rx = rRestX; var ry = restY
        var lFist = false; var rFist = false

        var dx = aimX - cx; var dy = aimY - chestY
        val dl = hypot(dx, dy)
        if (dl < 1f) { dx = 0f; dy = 1f } else { dx /= dl; dy /= dl }
        val s = if (dx >= 0f) 1 else -1            // which side the target is on; that hand does the work
        if (mode == MODE_IDLE) {
            if (moving) {
                val sw = sin(clock * 9f) * 0.075f * u
                ly = restY + sw; ry = restY - sw
                lx += 0.02f * u; rx -= 0.02f * u
            } else {
                val bob = sin(clock * 1.6f + p.id) * 0.012f * u
                ly += bob; ry += bob
            }
        } else if (mode == MODE_MOP) {
            // Both hands on the handle, the mop head sweeping in wide arcs in front of the feet.
            val sweep = sin(t * 2f * PI.toFloat())
            val headX = cx + sweep * 0.42f * u
            val headY = bottom + 0.08f * u
            val gripTopX = cx + sweep * 0.12f * u - 0.04f * u
            val gripTopY = top + h * 0.5f
            val gripLowX = lerp(gripTopX, headX, 0.45f)
            val gripLowY = lerp(gripTopY, headY, 0.45f)
            lx = gripLowX; ly = gripLowY; rx = gripTopX; ry = gripTopY
            lFist = true; rFist = true
            paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
            paint.color = WOOD; paint.strokeWidth = u * 0.055f
            c.drawLine(gripTopX, gripTopY - 0.1f * u, headX, headY, paint)
            // the head: a bundle of rags that trails behind the sweep
            paint.style = Paint.Style.FILL
            paint.color = 0xFFD9D2BE.toInt()
            val trail = -sweep * 0.05f * u
            rect.set(headX - 0.2f * u + trail, headY - 0.04f * u, headX + 0.2f * u + trail, headY + 0.1f * u)
            c.drawRoundRect(rect, 0.06f * u, 0.06f * u, paint)
            paint.color = 0x55000000
            c.drawRect(headX - 0.18f * u + trail, headY + 0.07f * u, headX + 0.18f * u + trail, headY + 0.1f * u, paint)
            // soap suds / wet streak left on the floor
            paint.color = 0x55BFE3F2
            c.drawOval(rect.apply { set(cx - 0.45f * u, headY + 0.06f * u, cx + 0.45f * u, headY + 0.13f * u) }, paint)
        } else if (mode == MODE_WORK || (mode == MODE_SWING && kind == 2)) {
            val tt = t
            val windEnd = if (mode == MODE_WORK) 0.5f else 0.4f
            val strikeEnd = if (mode == MODE_WORK) IMPACT + 0.08f else 0.65f
            val th = swingAngle(tt, windEnd, strikeEnd)
            val rad = th * (PI.toFloat() / 180f)
            val pivotX = cx + s * 0.06f * u; val pivotY = top + h * 0.14f
            val reach = 0.3f * u
            val hx = pivotX + s * reach * sin(rad)
            val hy = pivotY - reach * cos(rad) + 0.14f * u
            val mx = hx - s * 0.075f * u; val my = hy + 0.1f * u
            if (s > 0) { rx = hx; ry = hy; lx = mx; ly = my } else { lx = hx; ly = hy; rx = mx; ry = my }
            lFist = true; rFist = true
            if (held != null) {
                val ddx = s * sin(rad); val ddy = -cos(rad)
                drawHeld(c, paint, held, hx, hy, u, ddx, ddy)
            }
        } else if (mode == MODE_SWING) {
            when (kind) {
                1 -> { // punch or kick: the hand on the target's side drives out
                    val e = sin(PI.toFloat() * t.coerceIn(0f, 1f))
                    val hx = lerp(if (s > 0) rRestX else lRestX, cx + dx * 0.46f * u, e)
                    val hy = lerp(restY, chestY + dy * 0.4f * u, e)
                    if (s > 0) { rx = hx; ry = hy; lx = cx - 0.15f * u; ly = chestY + 0.1f * u } else { lx = hx; ly = hy; rx = cx + 0.15f * u; ry = chestY + 0.1f * u }
                    lFist = true; rFist = true
                }
                3 -> { // thrust
                    val e = sin(PI.toFloat() * t.coerceIn(0f, 1f))
                    val fx = cx + dx * (0.1f + 0.34f * e) * u; val fy = chestY + dy * (0.1f + 0.34f * e) * u
                    val bx = cx + dx * (-0.02f + 0.12f * e) * u; val by = chestY + dy * (-0.02f + 0.12f * e) * u + 0.05f * u
                    if (s > 0) { rx = fx; ry = fy; lx = bx; ly = by } else { lx = fx; ly = fy; rx = bx; ry = by }
                    lFist = true; rFist = true
                    if (held != null) drawWeapon(c, paint, held, bx, by, u, dx, dy)
                }
                4 -> { // bow: the hand toward the target holds the bow out, the other draws the string back, then looses
                    val release = 0.6f
                    val bowX = cx + dx * 0.34f * u; val bowY = chestY + dy * 0.34f * u
                    val pull = if (t < release) smooth(t / release) else 0f
                    val snap = if (t >= release) 1f - smooth((t - release) / (1f - release)) else 0f
                    val dist = 0.34f - 0.4f * pull + 0.06f * snap
                    val pxh = cx + dx * dist * u; val pyh = chestY + dy * dist * u + 0.03f * u
                    if (s > 0) { rx = bowX; ry = bowY; lx = pxh; ly = pyh } else { lx = bowX; ly = bowY; rx = pxh; ry = pyh }
                    lFist = true; rFist = true
                    // bow, rotated to point at the target
                    c.save()
                    c.translate(bowX, bowY)
                    c.rotate(atan2(dy, dx) * 180f / PI.toFloat())
                    Icons.draw(c, Icon.BOW, 0.08f * u, 0f, 0.95f * u, 0xFFE9D9B5.toInt())
                    c.restore()
                    // the arrow, nocked while drawing, then in flight
                    paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
                    if (t < release) {
                        paint.color = 0xFFEDE3CC.toInt(); paint.strokeWidth = u * 0.03f
                        c.drawLine(pxh, pyh, bowX + dx * 0.16f * u, bowY + dy * 0.16f * u, paint)
                    } else {
                        val f = (t - release) / 0.3f
                        if (f in 0f..1f) {
                            val sx0 = bowX + dx * 0.2f * u; val sy0 = bowY + dy * 0.2f * u
                            val ax = lerp(sx0, aimX, f); val ay = lerp(sy0, aimY, f)
                            paint.color = 0xFFF4EBD3.toInt(); paint.strokeWidth = u * 0.035f
                            c.drawLine(ax - dx * 0.5f * u, ay - dy * 0.5f * u, ax, ay, paint)
                            paint.style = Paint.Style.FILL
                            path.reset()
                            path.moveTo(ax + dx * 0.1f * u, ay + dy * 0.1f * u)
                            path.lineTo(ax - dx * 0.04f * u - dy * 0.06f * u, ay - dy * 0.04f * u + dx * 0.06f * u)
                            path.lineTo(ax - dx * 0.04f * u + dy * 0.06f * u, ay - dy * 0.04f * u - dx * 0.06f * u)
                            path.close(); c.drawPath(path, paint)
                        }
                    }
                    paint.style = Paint.Style.FILL
                }
            }
        }
        Figure.drawHand(c, p, paint, lx, ly, u, 1, lFist)
        Figure.drawHand(c, p, paint, rx, ry, u, -1, rFist)
    }

    /** Draws a tool or sword so its handle starts at the hand and points along (dx, dy). */
    private fun drawHeld(c: Canvas, paint: Paint, k: ThingKind, hx: Float, hy: Float, u: Float, dx: Float, dy: Float) {
        val icon = when (k) { ThingKind.AXE -> Icon.AXE; ThingKind.PICKAXE -> Icon.PICK; ThingKind.HAMMER -> Icon.HAMMER; else -> null }
        if (icon != null) {
            val size = u * 0.95f
            val up = size / 24f
            val theta = atan2(kotlin.math.abs(dx), -dy) * 180f / PI.toFloat()
            c.save()
            c.translate(hx, hy)
            if (dx < 0f) c.scale(-1f, 1f)
            c.rotate(theta - 35.5f)
            Icons.draw(c, icon, 6f * up, -8f * up, size, TOOL)
            c.restore()
        } else drawWeapon(c, paint, k, hx, hy, u, dx, dy)
    }

    /** Swords, daggers, spears and clubs: simple strokes along (dx, dy) from the hand. */
    private fun drawWeapon(c: Canvas, paint: Paint, k: ThingKind, hx: Float, hy: Float, u: Float, dx: Float, dy: Float) {
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        val nx = -dy; val ny = dx
        when (k) {
            ThingKind.SWORD, ThingKind.DAGGER -> {
                val len = (if (k == ThingKind.SWORD) 0.72f else 0.4f) * u
                paint.color = WOOD; paint.strokeWidth = u * 0.07f
                c.drawLine(hx - dx * 0.08f * u, hy - dy * 0.08f * u, hx + dx * 0.06f * u, hy + dy * 0.06f * u, paint)
                paint.color = 0xFFB89B57.toInt(); paint.strokeWidth = u * 0.05f
                c.drawLine(hx + dx * 0.06f * u + nx * 0.1f * u, hy + dy * 0.06f * u + ny * 0.1f * u, hx + dx * 0.06f * u - nx * 0.1f * u, hy + dy * 0.06f * u - ny * 0.1f * u, paint)
                paint.color = STEEL; paint.strokeWidth = u * 0.07f
                c.drawLine(hx + dx * 0.09f * u, hy + dy * 0.09f * u, hx + dx * len, hy + dy * len, paint)
            }
            ThingKind.SPEAR -> {
                paint.color = WOOD; paint.strokeWidth = u * 0.05f
                c.drawLine(hx - dx * 0.35f * u, hy - dy * 0.35f * u, hx + dx * 0.95f * u, hy + dy * 0.95f * u, paint)
                paint.style = Paint.Style.FILL; paint.color = STEEL
                path.reset()
                path.moveTo(hx + dx * 1.12f * u, hy + dy * 1.12f * u)
                path.lineTo(hx + dx * 0.92f * u + nx * 0.06f * u, hy + dy * 0.92f * u + ny * 0.06f * u)
                path.lineTo(hx + dx * 0.92f * u - nx * 0.06f * u, hy + dy * 0.92f * u - ny * 0.06f * u)
                path.close(); c.drawPath(path, paint)
            }
            ThingKind.CLUB -> {
                paint.color = WOOD; paint.strokeWidth = u * 0.08f
                c.drawLine(hx, hy, hx + dx * 0.4f * u, hy + dy * 0.4f * u, paint)
                paint.strokeWidth = u * 0.15f
                c.drawLine(hx + dx * 0.4f * u, hy + dy * 0.4f * u, hx + dx * 0.62f * u, hy + dy * 0.62f * u, paint)
            }
            else -> {}
        }
        paint.style = Paint.Style.FILL
    }
}
