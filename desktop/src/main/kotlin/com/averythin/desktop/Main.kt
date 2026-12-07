package com.averythin.desktop

import android.content.Context
import android.content.res.Resources
import android.graphics.Surface
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Choreographer
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ScrollView
import com.averythin.world.MainActivity
import com.averythin.world.ui.GameView
import com.averythin.world.ui.Platform
import java.awt.Cursor
import java.awt.Dimension
import java.awt.Frame
import java.awt.GraphicsEnvironment
import java.awt.Point
import java.awt.Toolkit
import java.awt.event.ComponentAdapter
import java.awt.event.ComponentEvent
import java.awt.event.FocusAdapter
import java.awt.event.FocusEvent
import java.awt.event.KeyAdapter
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.event.MouseWheelEvent
import java.awt.event.WindowAdapter
import java.awt.event.WindowEvent
import java.awt.image.BufferedImage
import java.awt.image.DataBufferInt
import java.awt.image.DirectColorModel
import java.awt.image.Raster
import java.io.File
import java.io.RandomAccessFile
import javax.imageio.ImageIO
import javax.swing.JOptionPane
import kotlin.math.hypot
import kotlin.system.exitProcess

/** The window the game lives in: one thread runs the world, the interface and the drawing; the window system only passes it input. */
class Desktop(private val test: SelfTest?) {
    private val handler = Handler(Looper.getMainLooper())
    private val frame = Frame("Averythin World")
    private val canvas = object : java.awt.Canvas() { override fun paint(g: java.awt.Graphics) {}; override fun update(g: java.awt.Graphics) {} }
    private lateinit var app: MainActivity
    private lateinit var game: View
    private var screen = Surface(1, 1)
    private var shown: BufferedImage? = null
    private var ui = Surface(1, 1)
    private var mapCanvas = android.graphics.Canvas(screen)
    private var uiCanvas = android.graphics.Canvas(ui)
    private var full = false
    private var windowed = java.awt.Rectangle()
    private var asleep = false
    private val fixed = HashMap<View, Float>()     // scroll areas sized as a share of the window's height
    private var lastH = 0
    var fps = 0f
    private var updater: Updater? = null
    private var exitCode = 0

    fun origin(): Point = canvas.locationOnScreen
    fun setSize(w: Int, h: Int) = frame.setSize(w, h)

    fun start() {
        val gc = GraphicsEnvironment.getLocalGraphicsEnvironment().defaultScreenDevice.defaultConfiguration
        val ins = Toolkit.getDefaultToolkit().getScreenInsets(gc)
        val scr = gc.bounds
        val m = Resources.METRICS
        // The interface is laid out for a screen about 860 units high, whatever the monitor.
        m.density = (Math.round(scr.height / 864f * 4f) / 4f).coerceIn(1f, 3.5f)
        test?.let { m.density = it.density }
        val w = test?.w ?: (scr.width * 0.8f).toInt()
        val h = test?.h ?: (scr.height * 0.8f).toInt()
        canvas.background = java.awt.Color(0x14171B)
        canvas.preferredSize = Dimension(w, h)
        canvas.ignoreRepaint = true
        canvas.isFocusable = true
        canvas.focusTraversalKeysEnabled = false
        frame.background = canvas.background
        frame.iconImages = listOf(16, 32, 48, 256).mapNotNull { n -> javaClass.getResourceAsStream("/icon/$n.png")?.use { ImageIO.read(it) } }
        frame.add(canvas)
        frame.pack()
        frame.minimumSize = Dimension((940 * m.density).toInt().coerceAtMost(scr.width), (620 * m.density).toInt().coerceAtMost(scr.height - ins.top - ins.bottom))
        frame.setLocationRelativeTo(null)
        if (test == null) frame.extendedState = Frame.MAXIMIZED_BOTH
        listen()
        frame.isVisible = true
        canvas.requestFocus()
        Thread.sleep(250)      // let the window reach its real size before the interface is built for it
        m.widthPixels = canvas.width.coerceAtLeast(640); m.heightPixels = canvas.height.coerceAtLeast(480)
        lastH = m.heightPixels

        Platform.desktop = System.getProperty("averythin.phone") == null      // the property is only for previewing the phone layout on a PC
        app = MainActivity()
        app.create()
        game = find(app.screen()) ?: error("The map is missing")
        View.live = game
        app.resume()
        updater = Updater.create(app, test != null) { exitCode = Updater.RESTART; app.finish() }
        Platform.updates = updater
        app.updatesReady()
        updater?.check(true)
        loop()
    }

    private fun find(v: View): View? {
        if (v is GameView) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) find(v.getChildAt(i))?.let { return it }
        return null
    }

    // ------------------------------------------------------------------ input

    private fun listen() {
        fun touch(a: Int, e: MouseEvent) { val x = e.x.toFloat(); val y = e.y.toFloat(); handler.post { app.screen().dispatchTouchEvent(MotionEvent(a, x, y, 0f)) } }
        val mouse = object : MouseAdapter() {
            private var left = false
            private var pan: Point? = null
            private var from = Point()
            private var dragged = false
            override fun mousePressed(e: MouseEvent) {
                canvas.requestFocus()
                if (e.button == MouseEvent.BUTTON1 && pan == null) { left = true; touch(MotionEvent.ACTION_DOWN, e) }
                else if (e.button != MouseEvent.BUTTON1 && !left) { pan = e.point; from = e.point; dragged = false }
            }
            override fun mouseReleased(e: MouseEvent) {
                if (e.button == MouseEvent.BUTTON1 && left) { left = false; touch(MotionEvent.ACTION_UP, e) }
                else if (e.button != MouseEvent.BUTTON1 && pan != null) {
                    pan = null
                    if (!dragged && e.button == MouseEvent.BUTTON3) handler.post { if (!app.closeDialog()) app.mouseCancel() }
                }
            }
            override fun mouseDragged(e: MouseEvent) {
                if (left) touch(MotionEvent.ACTION_MOVE, e)
                val p = pan ?: return
                if (!dragged && hypot((e.x - from.x).toFloat(), (e.y - from.y).toFloat()) < 5f * Resources.METRICS.density) return
                dragged = true
                val dx = (e.x - p.x).toFloat(); val dy = (e.y - p.y).toFloat(); pan = e.point
                handler.post { if (!app.hasDialog()) app.mousePan(dx, dy) }
            }
            override fun mouseMoved(e: MouseEvent) { hover = e.point }
            override fun mouseWheelMoved(e: MouseWheelEvent) {
                val x = e.x.toFloat(); val y = e.y.toFloat(); val n = -e.preciseWheelRotation.toFloat()
                handler.post { app.screen().dispatchGenericMotionEvent(MotionEvent(MotionEvent.ACTION_SCROLL, x, y, n)) }
            }
        }
        canvas.addMouseListener(mouse); canvas.addMouseMotionListener(mouse); canvas.addMouseWheelListener(mouse)
        canvas.addKeyListener(object : KeyAdapter() {
            private val down = HashMap<Int, Int>()
            override fun keyPressed(e: java.awt.event.KeyEvent) {
                val n = down.merge(e.keyCode, 0) { a, _ -> a + 1 } ?: 0
                val alt = e.isAltDown; val shift = e.isShiftDown
                if (e.keyCode == java.awt.event.KeyEvent.VK_F11 || (alt && e.keyCode == java.awt.event.KeyEvent.VK_ENTER)) { if (n == 0) toggleFull(); return }
                if (alt || e.isControlDown || e.isMetaDown) return
                val k = keys[e.keyCode] ?: return
                handler.post {
                    if (app.hasDialog()) { if (k == KeyEvent.KEYCODE_ESCAPE) app.closeDialog() }
                    else app.onKeyDown(k, KeyEvent(n, shift))
                }
            }
            override fun keyReleased(e: java.awt.event.KeyEvent) { down.remove(e.keyCode); val k = keys[e.keyCode] ?: return; handler.post { app.onKeyUp(k, KeyEvent(0, false)) } }
        })
        canvas.addFocusListener(object : FocusAdapter() { override fun focusLost(e: FocusEvent) { handler.post { app.releaseKeys() } } })
        frame.addWindowListener(object : WindowAdapter() {
            override fun windowClosing(e: WindowEvent) { handler.post { app.finish() } }
            override fun windowIconified(e: WindowEvent) { handler.post { if (!asleep) { asleep = true; app.pause() } } }
            override fun windowDeiconified(e: WindowEvent) { handler.post { if (asleep) { asleep = false; app.resume() } } }
        })
        canvas.addComponentListener(object : ComponentAdapter() { override fun componentResized(e: ComponentEvent) { View.layoutDirty = true } })
    }

    @Volatile private var hover: Point? = null
    private var hand = false
    private fun cursor() {
        val p = hover ?: return
        hover = null
        val h = app.screen().hot(p.x.toFloat(), p.y.toFloat())
        if (h != hand) { hand = h; canvas.cursor = Cursor.getPredefinedCursor(if (h) Cursor.HAND_CURSOR else Cursor.DEFAULT_CURSOR) }
    }

    private fun toggleFull() {
        full = !full
        val scr = frame.graphicsConfiguration.bounds
        val max = frame.extendedState and Frame.MAXIMIZED_BOTH != 0
        if (full) windowed = if (max) java.awt.Rectangle() else frame.bounds
        frame.dispose()
        frame.isUndecorated = full
        if (full) { frame.extendedState = Frame.NORMAL; frame.bounds = scr }
        else if (windowed.isEmpty) frame.extendedState = Frame.MAXIMIZED_BOTH
        else frame.bounds = windowed
        frame.isVisible = true
        canvas.requestFocus()
    }

    // ------------------------------------------------------------------ drawing

    private fun resize(w: Int, h: Int) {
        screen.dispose(); ui.dispose()
        screen = Surface(w, h); ui = Surface(w, h)
        mapCanvas = android.graphics.Canvas(screen); uiCanvas = android.graphics.Canvas(ui)
        // The same pixels seen as an opaque picture, which the window system copies fastest.
        val cm = DirectColorModel(24, 0xFF0000, 0xFF00, 0xFF)
        shown = BufferedImage(cm, Raster.createPackedRaster(DataBufferInt(screen.px, screen.px.size), w, h, w, intArrayOf(0xFF0000, 0xFF00, 0xFF), null), false, null)
        Resources.METRICS.widthPixels = w; Resources.METRICS.heightPixels = h
        scale(app.screen(), h)
        lastH = h
        View.layoutDirty = true; View.uiDirty = true
    }

    /** Scrolling areas are built as a share of the window's height; keep that share when the window changes. */
    private fun scale(v: View, h: Int) {
        if (v is ScrollView) v.layoutParams?.let { p -> if (p.height > 0) { p.height = (fixed.getOrPut(v) { p.height / lastH.toFloat() } * h).toInt(); v.requestLayout() } }
        if (v is ViewGroup) for (i in 0 until v.childCount) scale(v.getChildAt(i), h)
    }

    private fun draw() {
        val w = canvas.width; val h = canvas.height
        if (w < 8 || h < 8 || !canvas.isDisplayable) return
        if (w != screen.w || h != screen.h) resize(w, h)
        val root: FrameLayout = app.screen()
        var n = 0
        while (View.layoutDirty && n++ < 3) {
            View.layoutDirty = false
            root.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            root.layout(0, 0, w, h)
            View.uiDirty = true
        }
        game.draw(mapCanvas)
        if (View.uiDirty) {
            View.uiDirty = false
            java.util.Arrays.fill(ui.px, 0)
            root.draw(uiCanvas)
            ui.findSpans()
        }
        screen.overlay(ui)
        val g = canvas.graphics ?: return
        try { g.drawImage(shown, 0, 0, null) } finally { g.dispose() }
        Toolkit.getDefaultToolkit().sync()
    }

    private fun loop() {
        var next = System.nanoTime()
        var t0 = next; var frames = 0
        while (!app.finished) {
            Looper.getMainLooper().drain()
            if (asleep) { Thread.sleep(50); next = System.nanoTime(); continue }
            val now = System.nanoTime()
            Choreographer.getInstance().runFrame(now)
            cursor()
            draw()
            frames++
            if (now - t0 > 1_000_000_000L) { fps = frames * 1e9f / (now - t0); frames = 0; t0 = now }
            test?.tick(this, app, screen)
            next += 16_666_667L
            val wait = next - System.nanoTime()
            if (wait > 1_000_000L) Thread.sleep(wait / 1_000_000L, (wait % 1_000_000L).toInt()) else if (wait < -100_000_000L) next = System.nanoTime()
        }
        if (!asleep) app.pause()      // saves the world
        frame.dispose()
        exitProcess(exitCode)
    }

    companion object {
        private val keys: Map<Int, Int> = HashMap<Int, Int>().apply {
            for (c in 'A'..'Z') put(c.code, KeyEvent.KEYCODE_A + (c - 'A'))
            for (c in '0'..'9') { put(c.code, KeyEvent.KEYCODE_0 + (c - '0')); put(java.awt.event.KeyEvent.VK_NUMPAD0 + (c - '0'), KeyEvent.KEYCODE_0 + (c - '0')) }
            put(java.awt.event.KeyEvent.VK_UP, KeyEvent.KEYCODE_DPAD_UP); put(java.awt.event.KeyEvent.VK_DOWN, KeyEvent.KEYCODE_DPAD_DOWN)
            put(java.awt.event.KeyEvent.VK_LEFT, KeyEvent.KEYCODE_DPAD_LEFT); put(java.awt.event.KeyEvent.VK_RIGHT, KeyEvent.KEYCODE_DPAD_RIGHT)
            put(java.awt.event.KeyEvent.VK_SPACE, KeyEvent.KEYCODE_SPACE); put(java.awt.event.KeyEvent.VK_TAB, KeyEvent.KEYCODE_TAB)
            put(java.awt.event.KeyEvent.VK_ESCAPE, KeyEvent.KEYCODE_ESCAPE); put(java.awt.event.KeyEvent.VK_HOME, KeyEvent.KEYCODE_MOVE_HOME)
            put(java.awt.event.KeyEvent.VK_PAGE_UP, KeyEvent.KEYCODE_PAGE_UP); put(java.awt.event.KeyEvent.VK_PAGE_DOWN, KeyEvent.KEYCODE_PAGE_DOWN)
            put(java.awt.event.KeyEvent.VK_F5, KeyEvent.KEYCODE_F5)
            put(java.awt.event.KeyEvent.VK_ENTER, KeyEvent.KEYCODE_ENTER)
            put(java.awt.event.KeyEvent.VK_EQUALS, KeyEvent.KEYCODE_EQUALS); put(java.awt.event.KeyEvent.VK_ADD, KeyEvent.KEYCODE_EQUALS)
            put(java.awt.event.KeyEvent.VK_MINUS, KeyEvent.KEYCODE_MINUS); put(java.awt.event.KeyEvent.VK_SUBTRACT, KeyEvent.KEYCODE_MINUS)
        }
    }
}

private fun dataDir(): File {
    System.getProperty("averythin.data")?.let { return File(it) }
    val home = System.getProperty("user.home")
    return System.getenv("APPDATA")?.let { File(it, "Averythin World") } ?: File(home, ".averythin-world")
}

fun main(args: Array<String>) {
    val dir = dataDir()
    dir.mkdirs()
    Context.dataDir = dir
    // Two copies running at once would overwrite each other's saves.
    val lock = try { RandomAccessFile(File(dir, "running.lock"), "rw").channel.tryLock() } catch (e: Exception) { null }
    if (lock == null) {
        JOptionPane.showMessageDialog(null, "Averythin World is already running, or its save folder can't be written to:\n$dir", "Averythin World", JOptionPane.INFORMATION_MESSAGE)
        exitProcess(1)
    }
    val test = SelfTest.from(args)
    // Saving walks the whole web of people and memories, which needs a deep stack.
    Thread(null, {
        try { Desktop(test).start() } catch (t: Throwable) {
            val text = Log.getStackTraceString(t)
            try { File(dir, "crash.txt").writeText(text.take(4000)) } catch (_: Throwable) { }
            System.err.println(text)
            if (test == null) JOptionPane.showMessageDialog(null, "The game stopped because of an error. Your last autosave is safe.\n\n" + text.lines().take(12).joinToString("\n") + "\n\nThe newest version is always at ${Updater.PAGE}", "Averythin World", JOptionPane.ERROR_MESSAGE)
            exitProcess(2)
        }
    }, "game", 512L shl 20).start()
    lock.hashCode()
}
