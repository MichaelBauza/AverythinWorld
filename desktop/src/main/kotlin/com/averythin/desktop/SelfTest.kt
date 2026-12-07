package com.averythin.desktop

import com.averythin.world.ui.Platform
import android.graphics.Surface
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.averythin.world.MainActivity
import java.io.File
import javax.imageio.ImageIO

/**
 * Plays a short script by itself and saves pictures, so each build can be checked without a person at the keyboard.
 * Run with: --selftest <folder> [width height density] -- step step ...
 * Steps: wait:ms  shot:name  click:text  at:x,y  drag:x,y,x,y  wheel:x,y,n  key:code  fps  quit
 * Through the real window: mouse:x,y,button  pan:x,y,x,y  type:awtKey  size:w,h
 */
class SelfTest(private val dir: File, val w: Int, val h: Int, val density: Float, private val steps: List<String>) {
    private var i = 0
    private var until = System.nanoTime() + 1_500_000_000L

    private fun find(v: View, t: String, x: Float, y: Float): Pair<Float, Float>? {
        if (v.visibility != View.VISIBLE) return null
        if (v is TextView && v.text.toString().contains(t)) return Pair(x + v.width / 2f, y + v.height / 2f)
        if (v is ViewGroup) for (k in v.childCount - 1 downTo 0) { val c = v.getChildAt(k); find(c, t, x + c.left - v.scrollX, y + c.top - v.scrollY)?.let { return it } }
        return null
    }

    /** Real mouse and keyboard events, sent through the window system. */
    private fun robot(run: java.awt.Robot.(java.awt.Point) -> Unit) { val o = origin(); Thread { java.awt.Robot().run(o) }.start() }
    private var updateSince = 0L
    private var origin: () -> java.awt.Point = { java.awt.Point() }

    fun tick(d: Desktop, app: MainActivity, s: Surface) {
        if (System.nanoTime() < until) return
        val root = app.screen()
        origin = { d.origin() }
        val step = steps.getOrNull(i++) ?: run { app.finish(); return }
        val op = step.substringBefore(':'); val arg = step.substringAfter(':', "")
        fun n() = arg.split(',').map { it.toFloat() }
        fun touch(a: Int, x: Float, y: Float) = root.dispatchTouchEvent(MotionEvent(a, x, y, 0f))
        until = System.nanoTime() + 150_000_000L
        when (op) {
            "wait" -> until = System.nanoTime() + arg.toLong() * 1_000_000L
            "shot" -> { dir.mkdirs(); ImageIO.write(s.img, "png", File(dir, "$arg.png")) }
            "click" -> {
                val p = find(root, arg, 0f, 0f)
                if (p == null) { System.err.println("SELFTEST could not find \"$arg\""); System.exit(3) } else { touch(MotionEvent.ACTION_DOWN, p.first, p.second); touch(MotionEvent.ACTION_UP, p.first, p.second) }
            }
            "at" -> { val (x, y) = n(); touch(MotionEvent.ACTION_DOWN, x, y); touch(MotionEvent.ACTION_UP, x, y) }
            "drag" -> { val (x, y, x2, y2) = n(); touch(MotionEvent.ACTION_DOWN, x, y); for (k in 1..8) touch(MotionEvent.ACTION_MOVE, x + (x2 - x) * k / 8, y + (y2 - y) * k / 8); touch(MotionEvent.ACTION_UP, x2, y2) }
            "wheel" -> { val (x, y, k) = n(); root.dispatchGenericMotionEvent(MotionEvent(MotionEvent.ACTION_SCROLL, x, y, k)) }
            "key" -> { app.onKeyDown(arg.toInt(), KeyEvent(0, false)); app.onKeyUp(arg.toInt(), KeyEvent(0, false)) }
            "mouse" -> { val (x, y, b) = n(); robot { o -> mouseMove(o.x + x.toInt(), o.y + y.toInt()); val m = java.awt.event.InputEvent.getMaskForButton(b.toInt()); delay(60); mousePress(m); delay(60); mouseRelease(m) } ; until += 400_000_000L }
            "pan" -> { val (x, y, x2, y2) = n(); robot { o -> mouseMove(o.x + x.toInt(), o.y + y.toInt()); val m = java.awt.event.InputEvent.BUTTON3_DOWN_MASK; delay(60); mousePress(m); for (k in 1..10) { mouseMove(o.x + (x + (x2 - x) * k / 10).toInt(), o.y + (y + (y2 - y) * k / 10).toInt()); delay(20) }; mouseRelease(m) }; until += 600_000_000L }
            "type" -> { robot { keyPress(arg.toInt()); delay(60); keyRelease(arg.toInt()) }; until += 400_000_000L }
            "size" -> { val (x, y) = n(); d.setSize(x.toInt(), y.toInt()); until += 600_000_000L }
            // Says yes to an update if one is offered, and notes which version this was.
            "update" -> {
                val p = find(root, "Update now", 0f, 0f)
                if (p == null && updateSince == 0L) updateSince = System.nanoTime()
                // A slow machine may still be looking for the update: keep trying for a while before saying there was none.
                if (p == null && System.nanoTime() - updateSince < 20_000_000_000L) { i--; until = System.nanoTime() + 300_000_000L }
                else {
                    updateSince = 0L
                    System.err.println("SELFTEST update state ${Platform.updates?.state} ${Platform.updates?.message}")
                    dir.mkdirs(); File(dir, "update.txt").appendText("build ${Updater.BUILD} offered ${p != null}\n")
                    if (p != null) { touch(MotionEvent.ACTION_DOWN, p.first, p.second); touch(MotionEvent.ACTION_UP, p.first, p.second); until += 60_000_000_000L }
                }
            }
            // Proves the bundled runtime can talk to GitHub.
            "https" -> { dir.mkdirs(); File(dir, "https.txt").writeText(try { "ok ${(java.net.URI("https://github.com/").toURL().openConnection() as java.net.HttpURLConnection).responseCode}" } catch (e: Exception) { "FAILED $e" }) }
            "fonts" -> { dir.mkdirs(); File(dir, "fonts.txt").writeText(android.graphics.TextRuns.check("·—…×♥•–✓−💭☰★▾”“✶✝▼▶▴▲→°", com.averythin.world.ui.Fonts.bold)) }
            "fps" -> { println("SELFTEST fps ${d.fps}"); dir.mkdirs(); File(dir, "fps.txt").appendText("${d.fps} at ${s.w}x${s.h}\n") }
            "quit" -> app.finish()
        }
    }

    companion object {
        fun from(a: Array<String>): SelfTest? {
            if (a.firstOrNull() != "--selftest") return null
            val cut = a.indexOf("--")
            return SelfTest(File(a[1]), a.getOrNull(2)?.toIntOrNull() ?: 1600, a.getOrNull(3)?.toIntOrNull() ?: 900, a.getOrNull(4)?.toFloatOrNull() ?: 1f, if (cut < 0) emptyList() else a.drop(cut + 1))
        }
    }
}
