package com.averythin.world

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.averythin.world.sim.Beasts
import com.averythin.world.sim.LogKind
import com.averythin.world.sim.Need
import com.averythin.world.sim.Person
import com.averythin.world.sim.SaveGame
import com.averythin.world.sim.Structure
import com.averythin.world.sim.TICKS_PER_DAY
import com.averythin.world.sim.World
import com.averythin.world.sim.ix
import com.averythin.world.sim.iy
import com.averythin.world.sim.timeString
import com.averythin.world.ui.AvatarView
import com.averythin.world.ui.BarView
import com.averythin.world.ui.ChroniclePanel
import com.averythin.world.ui.GameHost
import com.averythin.world.ui.GameView
import com.averythin.world.ui.HudView
import com.averythin.world.ui.Icon
import com.averythin.world.ui.IconButton
import com.averythin.world.ui.Inspector
import com.averythin.world.ui.MATCH
import com.averythin.world.ui.Palette
import com.averythin.world.ui.PortraitStrip
import com.averythin.world.ui.SpeedControl
import com.averythin.world.ui.Tab
import com.averythin.world.ui.Tool
import com.averythin.world.ui.CraftPanel
import com.averythin.world.sim.Crop
import com.averythin.world.ui.TouchAwareLayout
import com.averythin.world.ui.WRAP
import com.averythin.world.ui.chip
import com.averythin.world.ui.describeTile
import com.averythin.world.ui.dpi
import com.averythin.world.ui.label
import com.averythin.world.ui.lp
import com.averythin.world.ui.rounded
import java.io.File

class MainActivity : Activity(), GameHost, Choreographer.FrameCallback {

    override lateinit var world: World
    override var ready = false
    override var selectedId = -1
    override var tool = Tool.SELECT
    override var buildKind = Structure.WALL_WOOD
    override var fieldCrop = Crop.GRAIN
    override var followId = -1
    override var frameAlpha = 0f

    private enum class Tray { NONE, ORDERS, BUILD, STORAGE }
    private lateinit var craft: CraftPanel
    private var tray = Tray.NONE

    private lateinit var game: GameView
    private lateinit var hud: HudView
    private lateinit var portraits: PortraitStrip
    private lateinit var speedCtl: SpeedControl
    private lateinit var alertRow: LinearLayout
    private lateinit var toastCol: LinearLayout
    private lateinit var trayBox: LinearLayout
    private lateinit var trayRow: LinearLayout
    private lateinit var trayTitle: TextView
    private lateinit var trayHint: TextView
    private lateinit var tileCard: LinearLayout
    private lateinit var sheet: LinearLayout
    private lateinit var sheetAvatar: AvatarView
    private lateinit var sheetName: TextView
    private lateinit var sheetSub: TextView
    private lateinit var sheetFollow: IconButton
    private lateinit var peek: LinearLayout
    private lateinit var peekThought: TextView
    private lateinit var peekMood: BarView
    private lateinit var peekBars: List<BarView>
    private lateinit var expanded: LinearLayout
    private lateinit var tabRow: LinearLayout
    private lateinit var content: TouchAwareLayout
    private lateinit var contentScroll: ScrollView
    private lateinit var chronicle: ChroniclePanel
    private lateinit var newWorldCard: LinearLayout
    private lateinit var dockButtons: Map<Tray, IconButton>
    private lateinit var dockSelect: IconButton
    private lateinit var guide: LinearLayout
    private lateinit var inspector: Inspector

    private var sheetOpen = false
    private var tab = Tab.OVERVIEW
    private var speed = 1
    private var running = false
    private var lastFrame = 0L
    private var acc = 0f
    private var lastUi = 0L
    private var lastBuiltFor = ""
    private var lastSave = 0L
    private var seenLog = 0L
    private var alertSig = ""
    private var historyYears = 150
    private val handler = Handler(Looper.getMainLooper())

    private val saveFile by lazy { File(filesDir, "world7.sav") }
    private val prefs by lazy { getSharedPreferences("averythin", Context.MODE_PRIVATE) }

    companion object { const val TICKS_PER_SECOND = 10f }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = 0xFF14171B.toInt()
        window.navigationBarColor = 0xFF14171B.toInt()
        inspector = Inspector(this, { lastBuiltFor = ""; refreshSheet(true) }) { p, proc, part -> world.planProcedure(p, proc, part); lastBuiltFor = "" }
        buildUi()
        val saved = SaveGame.load(saveFile)
        if (saved != null) installWorld(saved, false) else showNewWorld()
    }

    private fun installWorld(w: World, fresh: Boolean) {
        world = w
        ready = true
        seenLog = w.logCount
        selectedId = -1; followId = -1
        hud.bind(w); portraits.bind(w); portraits.selectedId = -1
        sheet.visibility = View.GONE
        game.centerOn(w.campX + 0.5f, w.campY + 0.5f)
        newWorldCard.visibility = View.GONE
        if (fresh) {
            val col = w.realm.colony(w.realm.playerColony)
            val origin = w.realm.colony(col?.parent ?: -1)
            toast("Year ${w.year}: ${w.people.size} settlers${origin?.let { " from ${it.name}" } ?: ""} found ${col?.name} in ${w.home.name}.", Palette.ACCENT)
            save()
        }
        if (!prefs.getBoolean("guide_v7", false)) showGuide(0)
    }

    private fun showNewWorld() {
        chronicle.root.visibility = View.GONE
        newWorldCard.removeAllViews()
        newWorldCard.visibility = View.VISIBLE
        newWorldCard.addView(label("A new world", 20f, Palette.TEXT, true))
        newWorldCard.addView(label("Before your settlers arrive, the world lives through its own history: colonies rise and fall, families grow, wars are fought. Your people will come from it, with real pasts.", 13.5f, Palette.TEXT_DIM),
            lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        newWorldCard.addView(label("How many years of history?", 13f, Palette.TEXT, true), lp(MATCH, WRAP).apply { topMargin = dpi(12f) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun refreshChips() {
            row.removeAllViews()
            for (y in listOf(50, 150, 300, 500)) row.addView(chip("$y", y == historyYears) { historyYears = y; refreshChips() }, lp(WRAP, WRAP).apply { rightMargin = dpi(8f) })
        }
        refreshChips()
        newWorldCard.addView(row, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        val status = label("", 12.5f, Palette.TEXT_DIM)
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        if (ready) actions.addView(chip("Keep current world") { newWorldCard.visibility = View.GONE }, lp(WRAP, WRAP).apply { rightMargin = dpi(8f) })
        actions.addView(chip("Create world", true) {
            actions.visibility = View.GONE; row.visibility = View.GONE
            status.text = "Simulating $historyYears years of history…"
            val years = historyYears
            Thread {
                val w = World.create(System.currentTimeMillis(), years)
                handler.post { installWorld(w, true) }
            }.start()
        })
        newWorldCard.addView(status, lp(MATCH, WRAP).apply { topMargin = dpi(10f) })
        newWorldCard.addView(actions, lp(MATCH, WRAP).apply { topMargin = dpi(10f) })
    }

    // ================================================================== layout

    private fun card(radius: Float = 18f) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Palette.PANEL, radius)
        setPadding(dpi(14f), dpi(12f), dpi(14f), dpi(12f))
        isClickable = true
    }

    private fun spaced(bottom: Float) = lp(MATCH, WRAP).apply { bottomMargin = dpi(bottom) }

    private fun buildUi() {
        val root = FrameLayout(this)
        game = GameView(this, this)
        root.addView(game, FrameLayout.LayoutParams(MATCH, MATCH))

        // ---------- top: time, people, speed, alerts, toasts
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(8f), dpi(8f), dpi(8f), 0) }
        hud = HudView(this)
        top.addView(hud, lp(MATCH, WRAP))
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.TOP }
        val pScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        portraits = PortraitStrip(this) { p -> select(p); game.centerOn(p.x, p.y) }
        pScroll.addView(portraits)
        row.addView(pScroll, lp(0, WRAP, 1f))
        speedCtl = SpeedControl(this) { s -> speed = s }
        row.addView(speedCtl, lp(WRAP, WRAP).apply { topMargin = dpi(8f) })
        val thoughtsBtn = label("💭", 16f).apply {
            gravity = Gravity.CENTER
            setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
            fun paintIt() { alpha = if (game.showThoughts) 1f else 0.35f; background = rounded(0x66101418, 14f) }
            paintIt()
            setOnClickListener { game.showThoughts = !game.showThoughts; paintIt(); game.invalidate() }
        }
        row.addView(thoughtsBtn, lp(WRAP, WRAP).apply { topMargin = dpi(8f); leftMargin = dpi(6f) })
        top.addView(row, lp(MATCH, WRAP).apply { topMargin = dpi(4f) })
        val aScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        alertRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        aScroll.addView(alertRow)
        top.addView(aScroll, lp(MATCH, WRAP))
        toastCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        top.addView(toastCol, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        root.addView(top, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP))

        // ---------- bottom: cards above a floating dock
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(8f), 0, dpi(8f), dpi(8f)) }
        tileCard = card().apply { visibility = View.GONE }
        bottom.addView(tileCard, spaced(8f))
        buildTray()
        bottom.addView(trayBox, spaced(8f))
        buildSheet()
        bottom.addView(sheet, spaced(8f))
        chronicle = ChroniclePanel(this, { world }, { chronicle.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }, { showNewWorld() })
        bottom.addView(chronicle.root, spaced(8f))
        craft = CraftPanel(this, { world }, { toggleCraft() }, { i -> toggleCraft(); game.centerOn(ix(i) + 0.5f, iy(i) + 0.5f); onTileTapped(i) })
        bottom.addView(craft.root, spaced(8f))
        bottom.addView(buildDock(), lp(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        root.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))

        newWorldCard = card(20f).apply { visibility = View.GONE }
        root.addView(newWorldCard, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER).apply { setMargins(dpi(20f), 0, dpi(20f), 0) })
        guide = card(20f).apply { visibility = View.GONE }
        root.addView(guide, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER).apply { setMargins(dpi(24f), 0, dpi(24f), 0) })

        setContentView(root)
    }

    private fun buildDock(): View {
        val dock = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = rounded(Palette.PANEL, 26f)
            setPadding(dpi(8f), dpi(6f), dpi(8f), dpi(4f))
            gravity = Gravity.CENTER
            isClickable = true
        }
        dockSelect = IconButton(this, Icon.SELECT, "Select", true).apply { setOnClickListener { openTray(Tray.NONE) } }
        dock.addView(dockSelect)
        val orders = IconButton(this, Icon.AXE, "Work").apply { setOnClickListener { openTray(if (tray == Tray.ORDERS) Tray.NONE else Tray.ORDERS) } }
        val build = IconButton(this, Icon.HAMMER, "Build").apply { setOnClickListener { openTray(if (tray == Tray.BUILD) Tray.NONE else Tray.BUILD) } }
        val storage = IconButton(this, Icon.ZONE, "Storage").apply { setOnClickListener { openTray(if (tray == Tray.STORAGE) Tray.NONE else Tray.STORAGE) } }
        dock.addView(orders); dock.addView(build); dock.addView(storage)
        dock.addView(IconButton(this, Icon.WORKBENCH, "Craft").apply { setOnClickListener { toggleCraft() } })
        dockButtons = mapOf(Tray.ORDERS to orders, Tray.BUILD to build, Tray.STORAGE to storage)
        dock.addView(IconButton(this, Icon.LOG, "Chronicle").apply { setOnClickListener { toggleLog() } })
        return dock
    }

    private fun buildTray() {
        trayBox = card().apply { visibility = View.GONE }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        trayTitle = label("", 15f, Palette.TEXT, true)
        head.addView(trayTitle, lp(0, WRAP, 1f))
        head.addView(IconButton(this, Icon.CHECK, "", false, 34f).apply { setOnClickListener { openTray(Tray.NONE) } })
        trayBox.addView(head, lp(MATCH, WRAP))
        val sc = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        trayRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        sc.addView(trayRow)
        trayBox.addView(sc, lp(MATCH, WRAP).apply { topMargin = dpi(4f) })
        trayHint = label("", 12.5f, Palette.TEXT_DIM)
        trayBox.addView(trayHint, lp(MATCH, WRAP).apply { topMargin = dpi(4f) })
    }

    private fun openTray(t: Tray) {
        tray = t
        tileCard.visibility = View.GONE
        chronicle.root.visibility = View.GONE
        if (::craft.isInitialized) craft.root.visibility = View.GONE
        tool = when (t) {
            Tray.NONE -> Tool.SELECT
            Tray.ORDERS -> Tool.CHOP
            Tray.BUILD -> Tool.ROOM
            Tray.STORAGE -> Tool.ZONE_ADD
        }
        if (t != Tray.NONE) { sheet.visibility = View.GONE; followId = -1 }
        else if (selectedId >= 0) sheet.visibility = View.VISIBLE
        dockSelect.active = t == Tray.NONE; dockSelect.invalidate()
        for ((k, b) in dockButtons) { b.active = k == t; b.invalidate() }
        refreshTray()
        game.invalidate()
    }

    private fun refreshTray() {
        if (tray == Tray.NONE) { trayBox.visibility = View.GONE; return }
        trayBox.visibility = View.VISIBLE
        trayRow.removeAllViews()
        fun toolBtn(t: Tool, caption: String, kind: Structure? = null, icon: Icon = t.icon) {
            val active = tool == t && (kind == null || buildKind == kind)
            trayRow.addView(IconButton(this, icon, caption, active, 46f).apply {
                setOnClickListener { tool = t; if (kind != null) buildKind = kind; refreshTray(); game.invalidate() }
            })
        }
        when (tray) {
            Tray.ORDERS -> {
                trayTitle.text = "Work orders"
                for (t in listOf(Tool.CHOP, Tool.HARVEST, Tool.MINE, Tool.DIG)) toolBtn(t, t.label.removeSuffix(" sand"))
                for (c in Crop.values()) {
                    val active = tool == Tool.FIELD && fieldCrop == c
                    trayRow.addView(IconButton(this, Icon.forCrop(c), c.label, active, 46f).apply {
                        setOnClickListener { tool = Tool.FIELD; fieldCrop = c; refreshTray(); game.invalidate() }
                    })
                }
                for (t in listOf(Tool.UNFIELD, Tool.REMOVE, Tool.CANCEL)) toolBtn(t, if (t == Tool.UNFIELD) "Plough" else t.label)
                trayHint.text = (if (tool == Tool.FIELD) "Drag to lay out ${fieldCrop.label.lowercase()} plots on grass or dirt. Sown in spring and summer, harvested when ripe." else tool.hint) + " Two fingers move the map."
            }
            Tray.BUILD -> {
                trayTitle.text = "Build"
                toolBtn(Tool.ROOM, "Room")
                for (s in Structure.values()) toolBtn(Tool.BUILD, s.label.removePrefix("Wood ").replaceFirstChar { it.uppercase() }, s, Icon.forStructure(s))
                trayHint.text = if (tool == Tool.ROOM) "${Tool.ROOM.hint} Uses ${if (buildKind == Structure.WALL_STONE) "stone" else "wood"} walls (pick a wall type to switch)."
                else {
                    val s = buildKind
                    val how = when (s) {
                        Structure.WALL_WOOD, Structure.WALL_STONE -> "Drag to draw a wall."
                        Structure.FLOOR -> "Drag to cover an area."
                        else -> "Tap where it should go."
                    }
                    val cost = listOfNotNull(if (s.wood > 0) "${s.wood} wood" else null, if (s.stone > 0) "${s.stone} stone" else null).joinToString(" + ")
                    "${s.label} · $cost. ${s.desc} $how"
                }
            }
            Tray.STORAGE -> {
                trayTitle.text = "Storage"
                toolBtn(Tool.ZONE_ADD, "Add"); toolBtn(Tool.ZONE_REMOVE, "Remove")
                trayHint.text = tool.hint + " Food, wood and stone are kept here and taken from here."
            }
            Tray.NONE -> {}
        }
    }

    private fun buildSheet() {
        sheet = card(20f).apply { visibility = View.GONE; setPadding(dpi(14f), dpi(6f), dpi(14f), dpi(10f)) }
        val handle = View(this).apply { background = rounded(0x55FFFFFF, 3f) }
        sheet.addView(handle, lp(dpi(40f), dpi(5f)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dpi(6f) })
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        sheetAvatar = AvatarView(this)
        head.addView(sheetAvatar)
        val names = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(10f), 0, 0, 0) }
        sheetName = label("", 18f, Palette.TEXT, true)
        sheetSub = label("", 12f, Palette.TEXT_DIM)
        names.addView(sheetName); names.addView(sheetSub)
        head.addView(names, lp(0, WRAP, 1f))
        sheetFollow = IconButton(this, Icon.FOLLOW, "", false, 38f).apply {
            setOnClickListener { followId = if (followId == selectedId) -1 else selectedId; active = followId >= 0; invalidate() }
        }
        head.addView(sheetFollow)
        head.addView(IconButton(this, Icon.CLOSE, "", false, 38f).apply { setOnClickListener { select(null) } })
        val toggle = View.OnClickListener { setSheetOpen(!sheetOpen) }
        handle.setOnClickListener(toggle); names.setOnClickListener(toggle); sheetAvatar.setOnClickListener(toggle)
        sheet.addView(head, lp(MATCH, WRAP))

        // Peek: thought, mood and needs at a glance.
        peek = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dpi(8f), 0, 0); setOnClickListener(toggle) }
        peekThought = label("", 14f).apply { setTypeface(typeface, Typeface.ITALIC) }
        peek.addView(peekThought, lp(MATCH, WRAP))
        peek.addView(label("Mood", 10.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        peekMood = BarView(this, 0f, Palette.GOOD, true)
        peek.addView(peekMood, lp(MATCH, WRAP).apply { topMargin = dpi(2f) })
        val grid = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val bars = ArrayList<BarView>()
        for (n in Need.values()) {
            val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(2f), 0, dpi(2f), 0) }
            col.addView(label(n.label, 10.5f, Palette.TEXT_DIM), lp(MATCH, WRAP))
            val b = BarView(this, 0f, Palette.GOOD); bars.add(b)
            col.addView(b, lp(MATCH, WRAP).apply { topMargin = dpi(2f) })
            grid.addView(col, lp(0, WRAP, 1f))
        }
        peekBars = bars
        peek.addView(grid, lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        peek.addView(label("Tap for health, mind, skills, people, memories", 11f, Palette.TEXT_DIM).apply { gravity = Gravity.CENTER },
            lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        sheet.addView(peek, lp(MATCH, WRAP))

        // Expanded: tabs and detail.
        expanded = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; visibility = View.GONE }
        val tabScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        tabRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; setPadding(0, dpi(8f), 0, dpi(6f)) }
        tabScroll.addView(tabRow)
        expanded.addView(tabScroll, lp(MATCH, WRAP))
        contentScroll = ScrollView(this)
        content = TouchAwareLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dpi(8f)) }
        contentScroll.addView(content)
        contentScroll.setOnTouchListener { _, _ -> content.lastTouch = SystemClock.uptimeMillis(); false }
        expanded.addView(contentScroll, lp(MATCH, (resources.displayMetrics.heightPixels * 0.42f).toInt()))
        sheet.addView(expanded, lp(MATCH, WRAP))
        rebuildTabs()
    }

    private fun setSheetOpen(open: Boolean) {
        sheetOpen = open
        peek.visibility = if (open) View.GONE else View.VISIBLE
        expanded.visibility = if (open) View.VISIBLE else View.GONE
        lastBuiltFor = ""
        refreshSheet(true)
    }

    private fun rebuildTabs() {
        tabRow.removeAllViews()
        for (t in Tab.values()) {
            val v = label(t.label, 13.5f, if (t == tab) Palette.ACCENT else Palette.TEXT_DIM, t == tab).apply {
                setPadding(dpi(10f), dpi(6f), dpi(10f), dpi(6f))
                background = if (t == tab) rounded(0x26FFC857, 14f) else null
                setOnClickListener { tab = t; rebuildTabs(); lastBuiltFor = ""; contentScroll.scrollTo(0, 0); refreshSheet(true) }
            }
            tabRow.addView(v)
        }
    }

    private fun toggleCraft() {
        val show = craft.root.visibility != View.VISIBLE
        if (show) { openTray(Tray.NONE); sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE; craft.show() }
        else { craft.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }
    }

    private fun toggleLog() {
        val show = chronicle.root.visibility != View.VISIBLE
        if (show) { openTray(Tray.NONE); craft.root.visibility = View.GONE; sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.show() }
        else { chronicle.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }
    }

    // ================================================================== guide

    private val guideSteps = listOf(
        "Welcome to Averythin World" to "Your settlers have left their old home to make a new one. Each has a real past from this world's history, plus needs, feelings, memories, friends and dreams. You guide them; they decide how to live.",
        "The world remembers" to "Everything that happens is written into history: fights blow by blow, injuries and their causes, loves, deaths. Open the Chronicle to read it, see the map, and learn about other colonies, which live on without you.",
        "Meet your people" to "Tap a portrait at the top, or a person on the map, to see what they think and feel. Tap their card for health, mind, skills, relationships and memories.",
        "Schedules and orders" to "In a person's Work tab: set a priority for each job (1 first, – never), paint their day into Work, Free and Sleep hours, or tap a job under Do now to force them onto it. The 💭 button toggles thought bubbles over their heads.",
        "Give them direction" to "With someone selected, tap a tree, bush, boulder or building plan to send them there. Or open Work and mark jobs that anyone can pick up.",
        "Make things" to "Lay out fields, dig sand and mine ore. Build a workbench, forge, kiln, loom, brewery or curing rack, then open Craft to give orders. Every tool, garment and ornament is made by someone, and remembers who.",
        "Build a home" to "Open Build and drag out a Room. Then add beds, a table and a stove. Rooms keep out the rain and hold heat, and nice rooms lift spirits.",
        "Life goes on" to "People age, grow hair, sweat in the heat and catch colds in the cold. Couples may have children, who need feeding and care for years before they can work. A mother must eat and drink well to carry a healthy baby. Elders slow down and eventually pass on.",
        "The wild" to "Deer, boar and rabbits roam the land, and wolves and bears prowl the edges. Anyone with a bow or a blade may hunt; tap an animal to mark it. Fights are told blow by blow. Armour, fire and company keep people alive. Butcher kills for meat and hides, then tan them into leather and fur.",
        "Time" to "Pause or speed up time at the top right. Tap anything on the map to learn about it. The game saves itself when you leave."
    )

    private fun showGuide(step: Int) {
        if (step >= guideSteps.size) { guide.visibility = View.GONE; prefs.edit().putBoolean("guide_v7", true).apply(); return }
        guide.removeAllViews()
        guide.visibility = View.VISIBLE
        guide.addView(label("${step + 1} / ${guideSteps.size}", 11f, Palette.ACCENT, true))
        guide.addView(label(guideSteps[step].first, 19f, Palette.TEXT, true), lp(MATCH, WRAP).apply { topMargin = dpi(4f) })
        guide.addView(label(guideSteps[step].second, 14f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        row.addView(chip("Skip") { showGuide(guideSteps.size) }, lp(WRAP, WRAP).apply { rightMargin = dpi(8f) })
        row.addView(chip(if (step == guideSteps.size - 1) "Let's go" else "Next", true) { showGuide(step + 1) })
        guide.addView(row, lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
    }

    // ================================================================== host callbacks

    override fun onPersonTapped(p: Person?) = select(p)

    override fun onTileTapped(i: Int) {
        val info = describeTile(world, i)
        tileCard.removeAllViews()
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        info.icon?.let { head.addView(IconButton(this, it, "", false, 36f)) }
        head.addView(label(info.title, 17f, Palette.TEXT, true).apply { setPadding(dpi(4f), 0, 0, 0) }, lp(0, WRAP, 1f))
        head.addView(IconButton(this, Icon.CLOSE, "", false, 34f).apply { setOnClickListener { tileCard.visibility = View.GONE } })
        tileCard.addView(head, lp(MATCH, WRAP))
        for (l in info.lines) tileCard.addView(label(l, 13f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(3f) })
        if (info.actions.isNotEmpty()) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (a in info.actions) row.addView(chip(a.label, true) { a.run(); tileCard.visibility = View.GONE; game.invalidate() },
                lp(WRAP, WRAP).apply { rightMargin = dpi(8f) })
            tileCard.addView(row, lp(MATCH, WRAP).apply { topMargin = dpi(10f) })
        }
        tileCard.visibility = View.VISIBLE
        chronicle.root.visibility = View.GONE
    }

    override fun onToast(text: String) = toast(text, Palette.ACCENT)

    private fun toast(text: String, color: Int, onTap: (() -> Unit)? = null) {
        val v = label(text, 12.5f, Palette.TEXT).apply {
            background = rounded(Palette.PANEL, 14f)
            setPadding(dpi(12f), dpi(7f), dpi(12f), dpi(7f))
            val dot = rounded(color, 4f).apply { setSize(dpi(8f), dpi(8f)) }
            setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null)
            compoundDrawablePadding = dpi(8f)
            alpha = 0f
            if (onTap != null) setOnClickListener { onTap() }
        }
        toastCol.addView(v, lp(WRAP, WRAP).apply { bottomMargin = dpi(4f) })
        while (toastCol.childCount > 3) toastCol.removeViewAt(0)
        v.animate().alpha(1f).setDuration(180).start()
        handler.postDelayed({ v.animate().alpha(0f).setDuration(300).withEndAction { toastCol.removeView(v) }.start() }, 4200)
    }

    private fun select(p: Person?) {
        selectedId = p?.id ?: -1
        portraits.selectedId = selectedId; portraits.invalidate()
        if (p == null) { sheet.visibility = View.GONE; followId = -1; return }
        if (tray != Tray.NONE) openTray(Tray.NONE)
        tileCard.visibility = View.GONE
        chronicle.root.visibility = View.GONE
        sheet.visibility = View.VISIBLE
        sheetFollow.active = followId == selectedId; sheetFollow.invalidate()
        lastBuiltFor = ""
        refreshSheet(true)
    }

    // ================================================================== loop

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

    private fun save() { if (!ready) return; try { SaveGame.save(world, saveFile) } catch (_: Exception) { } }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!ready) { lastFrame = frameTimeNanos; Choreographer.getInstance().postFrameCallback(this); return }
        val dt = ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 0.25f)
        lastFrame = frameTimeNanos
        if (speed > 0) {
            acc += dt * TICKS_PER_SECOND * speed
            var steps = 0
            val before = world.people.size
            while (acc >= 1f && steps < 200) { world.update(); acc -= 1f; steps++ }
            if (world.people.size != before) {
                portraits.bind(world)
                if (world.person(selectedId) == null) select(null)
            }
        }
        frameAlpha = if (speed > 0) acc.coerceIn(0f, 1f) else 1f
        game.step(dt)
        game.invalidate()
        val now = SystemClock.uptimeMillis()
        if (now - lastUi > 350) { lastUi = now; refreshUi() }
        if (now - lastSave > 60_000) { lastSave = now; save() }
        Choreographer.getInstance().postFrameCallback(this)
    }

    private fun refreshUi() {
        hud.invalidate()
        portraits.invalidate()
        refreshAlerts()
        refreshToasts()
        refreshSheet(false)
        chronicle.refresh(false)
        craft.refresh(false)
    }

    private fun refreshToasts() {
        if (world.logCount <= seenLog) return
        val fresh = (world.logCount - seenLog).toInt().coerceAtMost(world.logEntries.size)
        seenLog = world.logCount
        for (e in world.logEntries.takeLast(fresh).takeLast(2)) {
            val t = e.text
            if (t.startsWith("The weather turns") && !t.contains("storm") && !t.contains("snow")) continue
            if (e.kind == LogKind.TALK && !t.contains("learned from")) continue
            if (e.kind == LogKind.COMBAT && !(t.contains(" attacks ") || t.contains("better of") || t.contains("breaks up") || t.contains("collapses") ||
                    t.contains("springs at") || t.contains("charges ") || t.contains("bursts out") || t.contains("runs for the fire") || t.contains("gives up and limps") || t.contains("runs to help"))) continue
            val bad = listOf("died", "collapsed", "fighting", "insulted", "botched", "gone out", "refused", "sulking", "broke", "lost",
                "frostbite", "crushed", "cut ", "fell", "burned", "springs at", "bursts out", "charges ", "runs for the fire").any { t.contains(it) }
            val good = listOf("friends", "love", "achieved", "built", "saved", "learned", "reached", "dream").any { t.contains(it) }
            toast(t, if (bad) Palette.BAD else if (good) Palette.GOOD else 0xFF8EC5FF.toInt()) { toggleLog() }
        }
    }

    private class Alert(val text: String, val color: Int, val act: () -> Unit)

    private fun refreshAlerts() {
        val alerts = ArrayList<Alert>()
        for (p in world.people) {
            when {
                p.body.downed -> alerts.add(Alert("${p.name} collapsed", Palette.BAD) { select(p); game.centerOn(p.x, p.y) })
                p.body.bleedingPerHour() > 0.003f -> alerts.add(Alert("${p.name} is bleeding", Palette.BAD) { select(p); game.centerOn(p.x, p.y) })
                p.sulking -> alerts.add(Alert("${p.name} is sulking", 0xFF8A97A6.toInt()) { select(p); game.centerOn(p.x, p.y) })
            }
        }
        val prowlers = Beasts.threats(world)
        if (prowlers.isNotEmpty()) {
            val a = prowlers.first()
            val n = prowlers.count { it.species == a.species }
            val name = if (n > 1) a.species.plural else a.species.label
            val fighting = prowlers.any { it.state == com.averythin.world.sim.AState.ATTACK }
            alerts.add(Alert(if (fighting) "$name attacking" else "$name stalking", Palette.BAD) { game.centerOn(a.x, a.y) })
        }
        if (!world.fireLit) alerts.add(Alert("Fire is out", Palette.OK) { game.centerOn(world.campX + 0.5f, world.campY + 0.5f) })
        if (world.food < world.people.size) alerts.add(Alert("Food is low", Palette.OK) { openTray(Tray.ORDERS); tool = Tool.HARVEST; refreshTray() })
        if (world.procedures.isNotEmpty()) alerts.add(Alert("${world.procedures.size} treatment planned", 0xFF8EC5FF.toInt()) {
            world.person(world.procedures.first().patient)?.let { select(it); tab = Tab.HEALTH; rebuildTabs(); setSheetOpen(true) }
        })
        val sig = alerts.joinToString("|") { it.text }
        if (sig == alertSig) return
        alertSig = sig
        alertRow.removeAllViews()
        for (a in alerts) {
            val v = label(a.text, 12f, 0xFF15181C.toInt(), true).apply {
                background = rounded(a.color, 14f)
                setPadding(dpi(10f), dpi(5f), dpi(10f), dpi(5f))
                setOnClickListener { a.act() }
            }
            alertRow.addView(v, lp(WRAP, WRAP).apply { rightMargin = dpi(6f); topMargin = dpi(6f) })
        }
    }

    private fun refreshSheet(force: Boolean) {
        val p = world.person(selectedId) ?: return
        if (sheet.visibility != View.VISIBLE) return
        sheetAvatar.person = p; sheetAvatar.invalidate()
        sheetName.text = p.name
        sheetSub.text = "${p.age} · ${p.stateLabel} · ${p.action?.type?.label ?: if (p.asleep) "Sleeping" else "Thinking"}"
        if (!sheetOpen) {
            peekThought.text = "“${p.thought}”"
            peekMood.value = p.mood / 100f; peekMood.color = Palette.mood(p.mood); peekMood.invalidate()
            for ((k, n) in Need.values().withIndex()) {
                val b = peekBars[k]; b.value = p.need(n); b.color = Palette.level(p.need(n)); b.invalidate()
            }
            return
        }
        val key = "${p.id}/$tab"
        val touching = SystemClock.uptimeMillis() - content.lastTouch < 1500
        if (!force && key == lastBuiltFor && touching) return
        lastBuiltFor = key
        inspector.build(content, world, p, tab)
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            guide.visibility == View.VISIBLE -> showGuide(guideSteps.size)
            newWorldCard.visibility == View.VISIBLE && ready -> newWorldCard.visibility = View.GONE
            craft.root.visibility == View.VISIBLE -> toggleCraft()
            chronicle.root.visibility == View.VISIBLE -> toggleLog()
            tileCard.visibility == View.VISIBLE -> tileCard.visibility = View.GONE
            tray != Tray.NONE -> openTray(Tray.NONE)
            sheetOpen -> setSheetOpen(false)
            sheet.visibility == View.VISIBLE -> select(null)
            else -> super.onBackPressed()
        }
    }
}
