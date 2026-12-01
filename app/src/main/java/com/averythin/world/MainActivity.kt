package com.averythin.world

import android.app.Activity
import android.os.Bundle
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.averythin.world.sim.Person
import com.averythin.world.sim.SaveGame
import com.averythin.world.sim.TICKS_PER_DAY
import com.averythin.world.sim.World
import com.averythin.world.sim.timeString
import com.averythin.world.ui.GameHost
import com.averythin.world.ui.GameView
import com.averythin.world.ui.Inspector
import com.averythin.world.ui.MATCH
import com.averythin.world.ui.Palette
import com.averythin.world.ui.Tab
import com.averythin.world.ui.Tool
import com.averythin.world.ui.TouchAwareLayout
import com.averythin.world.ui.WRAP
import com.averythin.world.ui.chip
import com.averythin.world.ui.dpi
import com.averythin.world.ui.label
import com.averythin.world.ui.lp
import com.averythin.world.ui.rounded
import java.io.File

class MainActivity : Activity(), GameHost, Choreographer.FrameCallback {

    override lateinit var world: World
    override var selectedId = -1
    override var tool = Tool.SELECT
    override var frameAlpha = 0f

    private lateinit var game: GameView
    private lateinit var status: TextView
    private lateinit var speedRow: LinearLayout
    private lateinit var roster: LinearLayout
    private lateinit var inspectorBox: LinearLayout
    private lateinit var inspectorTitle: TextView
    private lateinit var inspectorSub: TextView
    private lateinit var tabRow: LinearLayout
    private lateinit var content: TouchAwareLayout
    private lateinit var contentScroll: ScrollView
    private lateinit var toolRow: LinearLayout
    private lateinit var hint: TextView
    private lateinit var logBox: LinearLayout
    private lateinit var logText: TextView
    private lateinit var inspector: Inspector

    private var tab = Tab.OVERVIEW
    private var speed = 1
    private var running = false
    private var lastFrame = 0L
    private var acc = 0f
    private var lastUi = 0L
    private var lastBuiltFor = ""
    private var lastSave = 0L
    private var hintUntil = 0L
    private var newWorldArmed = 0L

    private val saveFile by lazy { File(filesDir, "world.sav") }

    companion object {
        const val TICKS_PER_SECOND = 10f
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF14171B.toInt()
        world = SaveGame.load(saveFile) ?: World.create(System.currentTimeMillis())
        inspector = Inspector(this) { p, proc, part -> world.planProcedure(p, proc, part); lastBuiltFor = "" }
        buildUi()
        game.centerOn(world.campX + 0.5f, world.campY + 0.5f)
    }

    // ------------------------------------------------------------------ layout

    private fun buildUi() {
        val root = FrameLayout(this)
        game = GameView(this, this)
        root.addView(game, FrameLayout.LayoutParams(MATCH, MATCH))

        val overlay = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(overlay, FrameLayout.LayoutParams(MATCH, MATCH))

        // Top bar
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(Palette.PANEL, 0f)
            setPadding(dpi(10f), dpi(6f), dpi(6f), dpi(6f))
        }
        status = label("", 12f)
        top.addView(status, lp(0, WRAP, 1f))
        speedRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        top.addView(speedRow, lp(WRAP, WRAP))
        overlay.addView(top, lp(MATCH, WRAP))
        rebuildSpeed()

        // People strip
        val rosterScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        roster = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(6f), dpi(6f), dpi(6f), dpi(6f)) }
        rosterScroll.addView(roster)
        overlay.addView(rosterScroll, lp(MATCH, WRAP))

        overlay.addView(View(this), lp(MATCH, 0, 1f))

        hint = label("", 12f).apply {
            background = rounded(Palette.PANEL, 10f)
            setPadding(dpi(10f), dpi(8f), dpi(10f), dpi(8f))
            visibility = View.GONE
        }
        overlay.addView(hint, lp(MATCH, WRAP).apply { setMargins(dpi(8f), 0, dpi(8f), dpi(6f)) })

        // Inspector
        inspectorBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Palette.PANEL, 14f)
            setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(8f))
            visibility = View.GONE
            isClickable = true
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val titles = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        inspectorTitle = label("", 18f, Palette.TEXT, true)
        inspectorSub = label("", 12f, Palette.TEXT_DIM)
        titles.addView(inspectorTitle); titles.addView(inspectorSub)
        head.addView(titles, lp(0, WRAP, 1f))
        head.addView(chip("Follow") { world.person(selectedId)?.let { game.centerOn(it.x, it.y) } }, lp(WRAP, WRAP).apply { rightMargin = dpi(6f) })
        head.addView(chip("✕") { select(null) }, lp(WRAP, WRAP))
        inspectorBox.addView(head, lp(MATCH, WRAP))
        val tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(8f), 0, dpi(6f)) }
        tabScroll.addView(tabRow)
        inspectorBox.addView(tabScroll, lp(MATCH, WRAP))
        contentScroll = ScrollView(this)
        // Don't rebuild the tab while the player is scrolling it.
        contentScroll.setOnTouchListener { _, _ -> content.lastTouch = SystemClock.uptimeMillis(); false }
        content = TouchAwareLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dpi(8f)) }
        contentScroll.addView(content)
        val h = (resources.displayMetrics.heightPixels * 0.40f).toInt()
        inspectorBox.addView(contentScroll, lp(MATCH, h))
        overlay.addView(inspectorBox, lp(MATCH, WRAP).apply { setMargins(dpi(6f), 0, dpi(6f), dpi(6f)) })
        rebuildTabs()

        // Log panel
        logBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(Palette.PANEL, 14f)
            setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
            visibility = View.GONE
            isClickable = true
        }
        val logHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        logHead.addView(label("Events", 18f, Palette.TEXT, true), lp(0, WRAP, 1f))
        lateinit var newBtn: TextView
        newBtn = chip("New world") {
            val now = SystemClock.uptimeMillis()
            if (now - newWorldArmed < 3000) {
                world = World.create(System.currentTimeMillis())
                select(null); logBox.visibility = View.GONE
                game.centerOn(world.campX + 0.5f, world.campY + 0.5f)
                rebuildRoster(); newWorldArmed = 0; newBtn.text = "New world"
            } else { newWorldArmed = now; newBtn.text = "Tap again" }
        }
        logHead.addView(newBtn, lp(WRAP, WRAP).apply { rightMargin = dpi(6f) })
        logHead.addView(chip("✕") { logBox.visibility = View.GONE }, lp(WRAP, WRAP))
        logBox.addView(logHead, lp(MATCH, WRAP))
        val logScroll = ScrollView(this)
        logText = label("", 13f)
        logScroll.addView(logText)
        logBox.addView(logScroll, lp(MATCH, (resources.displayMetrics.heightPixels * 0.45f).toInt()).apply { topMargin = dpi(8f) })
        overlay.addView(logBox, lp(MATCH, WRAP).apply { setMargins(dpi(6f), 0, dpi(6f), dpi(6f)) })

        // Tool bar
        val toolScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; background = rounded(Palette.PANEL, 0f) }
        toolRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(dpi(6f), dpi(6f), dpi(6f), dpi(8f)) }
        toolScroll.addView(toolRow)
        overlay.addView(toolScroll, lp(MATCH, WRAP))
        rebuildTools()

        setContentView(root)
        rebuildRoster()
    }

    private fun gap(): LinearLayout.LayoutParams = lp(WRAP, WRAP).apply { rightMargin = dpi(6f) }

    private fun rebuildSpeed() {
        speedRow.removeAllViews()
        for ((s, l) in listOf(0 to "❚❚", 1 to "1×", 2 to "2×", 4 to "4×")) speedRow.addView(chip(l, speed == s) { speed = s; rebuildSpeed() }, gap())
    }

    private fun rebuildTools() {
        toolRow.removeAllViews()
        for (t in Tool.values()) toolRow.addView(chip(t.label, tool == t) {
            tool = t; rebuildTools()
            showHint(t.hint)
        }, gap())
        toolRow.addView(chip("Log") { logBox.visibility = if (logBox.visibility == View.VISIBLE) View.GONE else View.VISIBLE; refreshLog() }, gap())
    }

    private fun rebuildTabs() {
        tabRow.removeAllViews()
        for (t in Tab.values()) tabRow.addView(chip(t.label, tab == t) { tab = t; rebuildTabs(); lastBuiltFor = ""; contentScroll.scrollTo(0, 0); refreshInspector(true) }, gap())
    }

    private val rosterChips = HashMap<Int, TextView>()

    private fun rebuildRoster() {
        roster.removeAllViews(); rosterChips.clear()
        for (p in world.people) {
            val c = chip(p.name, p.id == selectedId) { select(p); game.centerOn(p.x, p.y) }
            roster.addView(c, gap()); rosterChips[p.id] = c
        }
    }

    private fun showHint(text: String) {
        hint.text = text; hint.visibility = View.VISIBLE
        hintUntil = SystemClock.uptimeMillis() + 4500
    }

    // ------------------------------------------------------------------ selection

    override fun onPersonTapped(p: Person?) = select(p)

    private fun select(p: Person?) {
        selectedId = p?.id ?: -1
        inspectorBox.visibility = if (p == null) View.GONE else View.VISIBLE
        if (p != null) logBox.visibility = View.GONE
        lastBuiltFor = ""
        rebuildRoster()
        refreshInspector(true)
    }

    // ------------------------------------------------------------------ loop

    override fun onResume() {
        super.onResume()
        running = true
        lastFrame = System.nanoTime()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onPause() {
        super.onPause()
        running = false
        Choreographer.getInstance().removeFrameCallback(this)
        save()
    }

    private fun save() {
        try { SaveGame.save(world, saveFile) } catch (_: Exception) { }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        val dt = ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 0.25f)
        lastFrame = frameTimeNanos
        if (speed > 0) {
            acc += dt * TICKS_PER_SECOND * speed
            var steps = 0
            val before = world.people.size
            while (acc >= 1f && steps < 200) { world.update(); acc -= 1f; steps++ }
            if (world.people.size != before) {
                if (world.person(selectedId) == null) select(null) else rebuildRoster()
            }
        }
        frameAlpha = if (speed > 0) acc.coerceIn(0f, 1f) else 1f
        game.invalidate()

        val now = SystemClock.uptimeMillis()
        if (now - lastUi > 400) { lastUi = now; refreshUi() }
        if (now - lastSave > 60_000) { lastSave = now; save() }
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun refreshUi() {
        val w = world
        val bleeding = w.people.count { it.body.bleedingPerHour() > 0.003f }
        status.text = "Day ${(w.tick / TICKS_PER_DAY) + 1} · ${w.season.label} · Year ${w.year} · ${timeString(w.tick)}\n" +
            "${w.weather.label} ${w.temperature.toInt()}°C · Food ${w.food} · Wood ${w.wood} · Stone ${w.stone}" +
            (if (!w.fireLit) " · FIRE OUT" else "") + (if (bleeding > 0) " · $bleeding bleeding" else "")
        for (p in w.people) rosterChips[p.id]?.let { c ->
            val warn = if (p.body.downed) " ✚" else if (p.body.bleedingPerHour() > 0.003f) " •" else ""
            c.text = "${p.name}$warn"
            c.setTextColor(if (p.id == selectedId) 0xFF1B1F24.toInt() else Palette.mood(p.mood))
        }
        if (hint.visibility == View.VISIBLE && SystemClock.uptimeMillis() > hintUntil) hint.visibility = View.GONE
        refreshInspector(false)
        if (logBox.visibility == View.VISIBLE) refreshLog()
    }

    private fun refreshInspector(force: Boolean) {
        val p = world.person(selectedId) ?: return
        inspectorTitle.text = p.name
        inspectorSub.text = "${p.age} · ${p.stateLabel} · mood ${p.mood.toInt()} · ${p.action?.type?.label ?: if (p.asleep) "Sleeping" else "…"}"
        val key = "${p.id}/$tab"
        val touching = SystemClock.uptimeMillis() - content.lastTouch < 1500
        if (!force && key == lastBuiltFor && touching) return
        lastBuiltFor = key
        inspector.build(content, world, p, tab)
    }

    private fun refreshLog() {
        logText.text = world.logEntries.asReversed().take(120).joinToString("\n") {
            "Day ${it.tick / TICKS_PER_DAY + 1} ${timeString(it.tick)}  ${it.text}"
        }
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        if (logBox.visibility == View.VISIBLE) logBox.visibility = View.GONE
        else if (inspectorBox.visibility == View.VISIBLE) select(null)
        else super.onBackPressed()
    }
}
