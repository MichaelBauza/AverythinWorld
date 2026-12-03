package com.averythin.world.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.averythin.world.sim.Life
import com.averythin.world.sim.Person
import kotlin.math.max
import kotlin.math.min

/** Draws people so that sex, age and build (from what they eat and how they work) can be told apart. */
object Figure {
    private val path = Path()
    private val rect = RectF()

    /** How wide the whole frame is, 0.72 (gaunt) to 1.6 (very heavy). */
    fun girth(p: Person): Float {
        val b = p.build
        return (0.80f + 0.9f * (b.fat - 0.18f) + 0.35f * (b.muscle - 0.3f)).coerceIn(0.72f, 1.6f)
    }

    /** Shoulder breadth: men and the muscular are broad. */
    fun shoulders(p: Person): Float {
        val b = p.build
        val base = if (p.female) 0.165f else 0.215f
        return base * (0.82f + 0.35f * girth(p)) * (1f + 0.55f * (b.muscle - 0.3f))
    }

    fun lighter(c: Int, f: Float): Int {
        fun ch(s: Int) = (((c shr s) and 0xFF) * (1 - f) + 255 * f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    fun darker(c: Int, f: Float): Int {
        fun ch(s: Int) = (((c shr s) and 0xFF) * (1 - f)).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    // ------------------------------------------------------------------ standing, on the map

    /**
     * The upright body. [cx] is the middle, [top] the shoulder line and [bottom] the hips, in pixels, for a person of
     * tile size [u] (already scaled for age).
     */
    fun drawStanding(c: Canvas, p: Person, paint: Paint, cx: Float, top: Float, bottom: Float, u: Float) {
        val b = p.build
        val g = girth(p)
        val sh = shoulders(p) * u
        val female = p.female && p.age >= 12
        val fatBulge = max(0f, b.fat - 0.35f)
        val wa = (if (female) 0.118f else 0.185f) * u * (0.8f + 0.45f * g) + fatBulge * 0.28f * u
        val hi = (if (female) 0.205f else 0.172f) * u * (0.8f + 0.42f * g) + fatBulge * 0.14f * u
        val h = bottom - top
        // Torso: shoulders, waist, hips.
        paint.color = p.color
        path.reset()
        val r = u * 0.05f
        path.moveTo(cx - sh + r, top)
        path.lineTo(cx + sh - r, top)
        path.quadTo(cx + sh, top, cx + sh, top + r * 1.6f)
        path.cubicTo(cx + sh, top + h * 0.38f, cx + wa, top + h * 0.34f, cx + wa, top + h * 0.55f)
        path.cubicTo(cx + wa, top + h * 0.78f, cx + hi, top + h * 0.72f, cx + hi, bottom - r)
        path.quadTo(cx + hi, bottom, cx + hi - r, bottom)
        path.lineTo(cx - hi + r, bottom)
        path.quadTo(cx - hi, bottom, cx - hi, bottom - r)
        path.cubicTo(cx - hi, top + h * 0.72f, cx - wa, top + h * 0.78f, cx - wa, top + h * 0.55f)
        path.cubicTo(cx - wa, top + h * 0.34f, cx - sh, top + h * 0.38f, cx - sh, top + r * 1.6f)
        path.quadTo(cx - sh, top, cx - sh + r, top)
        path.close()
        c.drawPath(path, paint)

        if (b.fat > 0.52f) {
            // A round belly.
            paint.color = lighter(p.color, 0.06f)
            val bw = wa * 1.08f
            rect.set(cx - bw, top + h * 0.42f, cx + bw, top + h * 0.98f + (b.fat - 0.52f) * u * 0.15f)
            c.drawOval(rect, paint)
        }
        if (female) {
            // Breasts: two soft curves on the chest, a touch lighter than the clothes, with a shadow beneath.
            val bs = (0.062f + 0.02f * max(0f, b.fat - 0.3f)) * u * (if (p.age < 18) 0.7f else 1f)
            val bx = sh * 0.42f
            val by = top + h * 0.34f
            paint.color = darker(p.color, 0.18f)
            c.drawCircle(cx - bx, by + bs * 0.28f, bs, paint)
            c.drawCircle(cx + bx, by + bs * 0.28f, bs, paint)
            paint.color = lighter(p.color, 0.14f)
            c.drawCircle(cx - bx, by, bs, paint)
            c.drawCircle(cx + bx, by, bs, paint)
        } else if (b.muscle > 0.42f) {
            // Chest and shoulders show on a strong man.
            paint.color = darker(p.color, 0.1f)
            val old = paint.style
            paint.style = Paint.Style.STROKE; paint.strokeWidth = u * 0.025f
            path.reset(); path.moveTo(cx - sh * 0.7f, top + h * 0.3f); path.quadTo(cx - sh * 0.35f, top + h * 0.45f, cx, top + h * 0.36f)
            path.quadTo(cx + sh * 0.35f, top + h * 0.45f, cx + sh * 0.7f, top + h * 0.3f)
            c.drawPath(path, paint)
            paint.style = old
        }
    }

    /** Hands float beside the body without arms, cartoon style. Bigger on the strong. */
    fun handRadius(p: Person, u: Float): Float = (0.066f + 0.032f * p.build.muscle + 0.012f * max(0f, p.build.fat - 0.3f)) * u

    /** One round hand with a thumb on the inner side ([inward] is +1 when the thumb points right). */
    fun drawHand(c: Canvas, p: Person, paint: Paint, x: Float, y: Float, u: Float, inward: Int, fist: Boolean) {
        val r = handRadius(p, u) * (if (fist) 1.12f else 1f)
        paint.color = darker(p.skin, 0.28f)
        c.drawCircle(x, y, r * 1.14f, paint)
        c.drawCircle(x + inward * r * 0.85f, y - r * 0.55f, r * 0.5f, paint)
        paint.color = p.skin
        c.drawCircle(x, y, r, paint)
        c.drawCircle(x + inward * r * 0.85f, y - r * 0.55f, r * 0.4f, paint)
        if (fist) {
            paint.color = darker(p.skin, 0.2f)
            for (k in -1..1) c.drawCircle(x - inward * r * 0.15f + k * r * 0.0f, y + k * r * 0.42f, r * 0.13f, paint)
        }
    }

    /** Head size follows build: a heavy face is rounder. */
    fun headScaleX(p: Person): Float = (1f + 0.35f * (p.build.fat - 0.3f)).coerceIn(0.88f, 1.25f)

    // ------------------------------------------------------------------ lying down

    fun drawLying(c: Canvas, p: Person, paint: Paint, cx: Float, cy: Float, u: Float, hairCol: Int) {
        val g = girth(p)
        val female = p.female && p.age >= 12
        val half = 0.11f * u * (0.75f + 0.4f * g)
        val hip = half * (if (female) 1.12f else 0.95f)
        val chest = half * (if (female) 0.95f else 1.1f)
        // Body on its back, feet to the left and head to the right.
        paint.color = p.color
        path.reset()
        val x0 = cx - 0.36f * u; val x1 = cx + 0.2f * u
        path.moveTo(x0, cy - hip)
        path.cubicTo(cx - 0.14f * u, cy - hip, cx - 0.12f * u, cy - half * 0.8f, cx - 0.02f * u, cy - half * 0.82f)
        path.cubicTo(cx + 0.06f * u, cy - half * 0.82f, cx + 0.08f * u, cy - chest, x1, cy - chest)
        path.lineTo(x1, cy + chest)
        path.cubicTo(cx + 0.08f * u, cy + chest, cx + 0.06f * u, cy + half * 0.82f, cx - 0.02f * u, cy + half * 0.82f)
        path.cubicTo(cx - 0.12f * u, cy + half * 0.8f, cx - 0.14f * u, cy + hip, x0, cy + hip)
        path.close()
        c.drawPath(path, paint)
        if (female) {
            val bs = 0.045f * u * (if (p.age < 18) 0.7f else 1f)
            paint.color = lighter(p.color, 0.14f)
            c.drawCircle(cx + 0.1f * u, cy - half * 0.55f, bs, paint)
            c.drawCircle(cx + 0.1f * u, cy + half * 0.55f, bs, paint)
        }
        // Hands rest on the chest.
        drawHand(c, p, paint, cx + 0.04f * u, cy - chest - 0.04f * u, u * 0.9f, 1, false)
        drawHand(c, p, paint, cx + 0.04f * u, cy + chest + 0.04f * u, u * 0.9f, 1, false)
        // The head lies at the right-hand end: hair at the crown (far end), face toward the body.
        val hr = 0.14f * u
        val hx = cx + 0.3f * u
        paint.color = p.skin
        rect.set(hx - hr * headScaleX(p), cy - hr, hx + hr * headScaleX(p), cy + hr)
        c.drawOval(rect, paint)
        if (p.hair > 0.8f) {
            paint.color = hairCol
            rect.set(hx - hr * 1.05f, cy - hr * 1.05f, hx + hr * 1.05f, cy + hr * 1.05f)
            c.drawArc(rect, 270f, 180f, true, paint)
        }
    }

    // ------------------------------------------------------------------ portraits

    /** Round head-and-shoulders portrait inside a circle of radius [rad] (the caller clips and fills the background). */
    fun drawBust(c: Canvas, p: Person, paint: Paint, cx: Float, cy: Float, rad: Float) {
        val g = girth(p)
        val female = p.female && p.age >= 12
        val hairCol = Life.hairShade(p)
        val sw = rad * (if (female) 0.72f else 0.88f) * (0.8f + 0.28f * g) * (1f + 0.3f * (p.build.muscle - 0.3f))
        val hr = rad * 0.40f
        val hy = cy - rad * 0.12f
        val hw = hr * headScaleX(p)
        // Long hair falls behind the shoulders.
        if (p.hair > 8f) {
            paint.color = hairCol
            val len = min(1f, p.hair / 30f)
            rect.set(cx - hw * 1.12f, hy - hr * 0.7f, cx + hw * 1.12f, hy + hr * (1.0f + 1.5f * len))
            c.drawRoundRect(rect, hr * 0.7f, hr * 0.7f, paint)
        }
        // Shoulders and chest.
        paint.color = p.color
        rect.set(cx - sw, cy + rad * 0.28f, cx + sw, cy + rad * 1.7f)
        c.drawOval(rect, paint)
        if (female && p.age >= 13) {
            paint.color = lighter(p.color, 0.12f)
            val bs = rad * 0.13f
            c.drawCircle(cx - sw * 0.3f, cy + rad * 0.72f, bs, paint)
            c.drawCircle(cx + sw * 0.3f, cy + rad * 0.72f, bs, paint)
        }
        // Neck, face.
        paint.color = p.skin
        rect.set(cx - hr * 0.38f, hy + hr * 0.7f, cx + hr * 0.38f, hy + hr * 1.5f)
        c.drawRect(rect, paint)
        rect.set(cx - hw, hy - hr, cx + hw, hy + hr * 1.08f)
        c.drawOval(rect, paint)
        if (p.hair > 0.8f) {
            paint.color = hairCol
            rect.set(cx - hw * 1.06f, hy - hr * 1.08f, cx + hw * 1.06f, hy + hr * 1.0f)
            c.drawArc(rect, 175f, 190f, true, paint)
        }
        if (p.beard > 0.3f && !p.female && p.age >= 15) {
            paint.color = hairCol
            // A beard hugs the jaw: its top edge sits at the mouth, below the eyes, and it grows down past the chin.
            val bl = min(1f, p.beard / 8f) * hr * 0.55f
            val y0 = hy + hr * 0.5f
            val h = (hy + hr * 1.05f + bl) - y0
            rect.set(cx - hw * 0.9f, y0 - h, cx + hw * 0.9f, y0 + h)
            c.drawArc(rect, 0f, 180f, true, paint)
        }
    }
}
