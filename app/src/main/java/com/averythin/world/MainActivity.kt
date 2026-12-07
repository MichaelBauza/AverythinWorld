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
import android.content.res.ColorStateList
import android.widget.SeekBar
import com.averythin.world.sim.Research
import com.averythin.world.sim.Zones
import com.averythin.world.sim.ZoneType
import com.averythin.world.sim.Notices
import com.averythin.world.sim.NoticeKind
import com.averythin.world.sim.iz
import com.averythin.world.sim.Festival
import com.averythin.world.sim.animalAt
import com.averythin.world.sim.Inventory
import com.averythin.world.sim.AnimalAct
import com.averythin.world.sim.PersonAct
import com.averythin.world.sim.Interact
import com.averythin.world.sim.ActionType
import com.averythin.world.sim.Weather
import com.averythin.world.ui.SoundEngine
import kotlin.math.hypot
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
import com.averythin.world.ui.ColonyPanel
import com.averythin.world.ui.FightPanel
import com.averythin.world.ui.PixelDialog
import com.averythin.world.ui.Platform
import com.averythin.world.ui.GameUpdates
import android.view.KeyEvent
import com.averythin.world.sim.Crop
import com.averythin.world.sim.Designation
import com.averythin.world.sim.StoreGroup
import com.averythin.world.sim.plotOf
import com.averythin.world.sim.setPlotRefuse
import com.averythin.world.sim.MAX_Z
import com.averythin.world.sim.MIN_Z
import com.averythin.world.ui.TouchAwareLayout
import com.averythin.world.ui.WRAP
import com.averythin.world.ui.chip
import com.averythin.world.ui.describeTile
import com.averythin.world.ui.dpi
import com.averythin.world.ui.label
import com.averythin.world.ui.lp
import com.averythin.world.ui.rounded
import com.averythin.world.ui.pixelButton
import com.averythin.world.ui.caps
import com.averythin.world.ui.MainMenu
import com.averythin.world.ui.SkyScene
import java.io.File

class MainActivity : Activity(), GameHost, Choreographer.FrameCallback {

    override lateinit var world: World
    override var ready = false
    override var selectedId = -1
    override var tool = Tool.SELECT
    override var buildKind = Structure.WALL_WOOD
    override var fieldCrop = Crop.GRAIN
    override var followId = -1
    override var viewLevel = 0
    override var showRoofs = false
    override var showGas = false
    override val gameSpeed: Int get() = speed
    override var pixelArt = true
    override var frameAlpha = 0f

    private enum class Tray { NONE, ORDERS, BUILD, STORAGE }
    private lateinit var craft: CraftPanel
    private lateinit var caravan: com.averythin.world.ui.CaravanPanel
    private lateinit var caravanBtn: IconButton
    private lateinit var colony: ColonyPanel
    private lateinit var fightPanel: FightPanel
    private var tray = Tray.NONE

    private lateinit var game: GameView
    private lateinit var hud: HudView
    private lateinit var portraits: PortraitStrip
    private lateinit var speedCtl: SpeedControl
    private lateinit var levelBox: LinearLayout
    private lateinit var roofBtn: IconButton
    private lateinit var gasBtn: IconButton
    private lateinit var levelLabel: TextView
    private lateinit var levelSub: TextView
    private lateinit var banner: LinearLayout
    private lateinit var bannerText: TextView
    private lateinit var bannerCount: TextView
    private lateinit var dropPanel: LinearLayout
    private lateinit var battleBar: LinearLayout
    private lateinit var hudBox: FrameLayout
    private var battleSig = ""
    private lateinit var dropList: LinearLayout
    private class Hist(val text: String, val color: Int, val tick: Long)
    private val history = ArrayList<Hist>()
    private var curAlerts: List<Alert> = emptyList()
    private val muted = HashSet<String>()
    private var prevAlertTexts: Set<String> = emptySet()
    private var toastText: String? = null
    private var toastColor = 0
    private var toastUntil = 0L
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
    private lateinit var sheetInteract: IconButton
    private var interactFrom = -1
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
    private lateinit var chrome: FrameLayout          // every in-game control; hidden while the main menu is up
    private lateinit var mainMenu: MainMenu
    private var sky: SkyScene? = null
    private var creating = false                      // a new world is being simulated; Back must wait
    private lateinit var dockButtons: Map<Tray, IconButton>
    private lateinit var dockSelect: IconButton
    private lateinit var guide: LinearLayout
    private lateinit var inspector: Inspector

    private lateinit var menu: FrameLayout
    private lateinit var menuCard: LinearLayout
    private lateinit var sound: SoundEngine
    private var menuOpen = false
    private enum class MenuPage { MAIN, SAVES, UPDATES }
    private var menuPage = MenuPage.MAIN
    private var speedBeforeMenu = 1
    private var confirmLoad = ""
    private var menuNote = ""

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

    private val saveFile by lazy { File(filesDir, "world8.sav") }
    private val manualFile by lazy { File(filesDir, "world8_manual.sav") }
    private val previousFile by lazy { File(filesDir, "world8_previous.sav") }      // the colony you left when founding a new one
    private val prefs by lazy { getSharedPreferences("averythin", Context.MODE_PRIVATE) }

    companion object {
        const val TICKS_PER_SECOND = 10f
        /** On a PC the panels keep a readable width instead of stretching across the window. */
        private const val PC_TOP_W = 720f
        private const val PC_NOTE_W = 350f
        private const val PC_PANEL_W = 470f
        private const val PC_TRAY_W = 820f
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.averythin.world.ui.Fonts.init(this)
        val crashFile = File(filesDir, "crash.txt")
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            try { crashFile.writeText(android.util.Log.getStackTraceString(e).take(4000)) } catch (_: Throwable) { }
            prevHandler?.uncaughtException(t, e)
        }
        sound = SoundEngine(prefs)
        pixelArt = prefs.getBoolean("pixel_art", true)
        window.statusBarColor = 0xFF14171B.toInt()
        window.navigationBarColor = 0xFF14171B.toInt()
        inspector = Inspector(this, onRefresh = { lastBuiltFor = ""; refreshSheet(true) }, onExile = { p -> askExile(p) }) { p, proc, part -> world.planProcedure(p, proc, part); lastBuiltFor = "" }
        buildUi()
        showMainMenu()
        // If the last run crashed, show what went wrong so it can be fixed.
        if (crashFile.exists()) {
            val trace = try { crashFile.readText() } catch (_: Throwable) { "" }
            try { crashFile.delete() } catch (_: Throwable) { }
            if (trace.isNotEmpty()) handler.postDelayed({
                PixelDialog(this).title("The game crashed last time")
                    .message(trace.lines().take(14).joinToString("\n")).positive("OK")
                    .neutral("Copy text") {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Averythin World crash report", trace))
                        toast("Crash report copied", Palette.GOOD)
                    }.show()
            }, 800)
        }
    }

    private fun installWorld(w: World, fresh: Boolean) {
        world = w
        ready = true
        creating = false
        chrome.visibility = View.VISIBLE
        mainMenu.visibility = View.GONE
        sky = null
        Platform.updates?.onChange = null
        seenLog = w.logCount
        selectedId = -1; followId = -1; viewLevel = 0
        hud.bind(w); portraits.bind(w); portraits.selectedId = -1
        fitHud(true)
        sheet.visibility = View.GONE
        game.centerOn(w.campX + 0.5f, w.campY + 0.5f)
        newWorldCard.visibility = View.GONE
        updateLevelUi()
        if (fresh) {
            val col = w.realm.colony(w.realm.playerColony)
            val origin = w.realm.colony(col?.parent ?: -1)
            toast("Year ${w.year}: ${w.people.size} settlers${origin?.let { " from ${it.name}" } ?: ""} found ${col?.name} in ${w.home.name}.", Palette.ACCENT)
            save()
        }
        if (!prefs.getBoolean("guide_v8", false)) showGuide(0)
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
        else if (mainShowing()) actions.addView(chip("Back") { newWorldCard.visibility = View.GONE }, lp(WRAP, WRAP).apply { rightMargin = dpi(8f) })
        actions.addView(chip("Create world", true) {
            creating = true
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
        setPadding(dpi(20f), dpi(18f), dpi(20f), dpi(18f))
        isClickable = true
    }

    private fun spaced(bottom: Float) = lp(MATCH, WRAP).apply { bottomMargin = dpi(bottom) }

    private fun buildUi() {
        val root = FrameLayout(this)
        game = GameView(this, this)
        root.addView(game, FrameLayout.LayoutParams(MATCH, MATCH))

        // ---------- top: time and speed bar, people, one notification at a time
        val top = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(8f), dpi(8f), dpi(8f), 0) }
        hud = HudView(this)
        hudBox = FrameLayout(this)
        hudBox.addView(hud, FrameLayout.LayoutParams(MATCH, WRAP))
        // Time controls live in the lower strip of the top bar.
        val ctl = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        speedCtl = SpeedControl(this) { s -> speed = s }
        ctl.addView(speedCtl, lp(WRAP, WRAP))
        ctl.addView(View(this), lp(0, 1, 1f))
        val thoughtsBtn = label("💭", 14f).apply {
            gravity = Gravity.CENTER
            setPadding(dpi(10f), dpi(3f), dpi(10f), dpi(3f))
            fun paintIt() { alpha = if (game.showThoughts) 1f else 0.35f; background = rounded(0x66101418, 10f) }
            paintIt()
            setOnClickListener { game.showThoughts = !game.showThoughts; paintIt(); game.invalidate() }
        }
        ctl.addView(thoughtsBtn, lp(WRAP, WRAP).apply { leftMargin = dpi(6f) })
        val menuBtn = label("☰", 15f).apply {
            gravity = Gravity.CENTER
            setPadding(dpi(12f), dpi(2f), dpi(12f), dpi(2f))
            background = rounded(0x66101418, 10f)
            setOnClickListener { openMenu() }
        }
        ctl.addView(menuBtn, lp(WRAP, WRAP).apply { leftMargin = dpi(6f) })
        hudBox.addView(ctl, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
            leftMargin = dpi(12f); rightMargin = dpi(12f); bottomMargin = dpi(9f)
        })
        top.addView(hudBox, lp(if (Platform.desktop) hud.snugWidth() else MATCH, WRAP))
        val pScroll = HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false }
        portraits = PortraitStrip(this) { p -> pickPortrait(p) }
        pScroll.addView(portraits)
        top.addView(pScroll, lp(MATCH, WRAP).apply { topMargin = dpi(4f) })

        // One notification at a time; tap it to drop down everything, new and old.
        bannerText = label("", 12.5f, 0xFF15181C.toInt(), true).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }
        bannerCount = label("▾", 12.5f, 0xFF15181C.toInt(), true)
        banner = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dpi(14f), dpi(9f), dpi(14f), dpi(9f))
            setOnClickListener { toggleDrop() }
        }
        banner.addView(bannerText, lp(0, WRAP, 1f))
        banner.addView(bannerCount, lp(WRAP, WRAP).apply { leftMargin = dpi(10f) })
        dropList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val dropScroll = MaxHeightScroll(this, (resources.displayMetrics.heightPixels * 0.42f).toInt()).apply { addView(dropList) }
        dropPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded((Palette.PANEL and 0x00FFFFFF) or 0xCC000000.toInt(), 14f)
            setPadding(dpi(12f), dpi(10f), dpi(12f), dpi(10f))
            visibility = View.GONE
            isClickable = true
        }
        val dropHead = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        dropHead.addView(label("Notifications", 13.5f, Palette.TEXT, true), lp(0, WRAP, 1f))
        dropHead.addView(chip("Clear all", false) { clearNotifications() }, lp(WRAP, WRAP))
        dropPanel.addView(dropHead, lp(MATCH, WRAP).apply { bottomMargin = dpi(8f) })
        dropPanel.addView(dropScroll, lp(MATCH, WRAP))
        // Notifications on the left half, recent battles on the right half. On a PC they sit in opposite top corners instead.
        val half = if (Platform.desktop) dpi(PC_NOTE_W) else (resources.displayMetrics.widthPixels - dpi(16f) - dpi(6f)) / 2
        val leftCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        leftCol.addView(banner, lp(MATCH, WRAP))
        leftCol.addView(dropPanel, lp(MATCH, WRAP).apply { topMargin = dpi(4f) })
        battleBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded((Palette.PANEL and 0x00FFFFFF) or 0xCC000000.toInt(), 14f)
            setPadding(dpi(12f), dpi(10f), dpi(10f), dpi(8f))
            visibility = View.GONE
            isClickable = true
        }
        val noteRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (!Platform.desktop) noteRow.addView(leftCol, LinearLayout.LayoutParams(half, WRAP))
        noteRow.addView(battleBar, LinearLayout.LayoutParams(half, WRAP).apply { if (!Platform.desktop) leftMargin = dpi(6f) })
        top.addView(noteRow, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        updateBanner()
        root.addView(top, FrameLayout.LayoutParams(if (Platform.desktop) dpi(PC_TOP_W) else MATCH, WRAP, Gravity.TOP or Gravity.START))

        // ---------- level control, right edge
        levelBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = rounded(0x55101418, 16f)
            setPadding(dpi(1f), dpi(2f), dpi(1f), dpi(2f))
            alpha = 0.72f
        }
        levelBox.addView(IconButton(this, Icon.LEVEL_UP, "", false, 28f).apply { setOnClickListener { stepLevel(1) } })
        levelLabel = label("0", 11.5f, Palette.TEXT_DIM, true).apply {
            gravity = Gravity.CENTER
            setOnClickListener { setLevel(0) }
        }
        levelBox.addView(levelLabel, lp(dpi(32f), WRAP))
        levelSub = label("", 8f, Palette.TEXT_DIM)   // kept for the people count, hidden
        levelBox.addView(IconButton(this, Icon.LEVEL_DOWN, "", false, 28f).apply { setOnClickListener { stepLevel(-1) } })

        // ---------- bottom: cards above a floating dock
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dpi(8f), 0, dpi(8f), dpi(8f)) }
        tileCard = card().apply { visibility = View.GONE }
        bottom.addView(tileCard, spaced(8f))
        buildTray()
        if (!Platform.desktop) bottom.addView(trayBox, spaced(8f))
        buildSheet()
        bottom.addView(sheet, spaced(8f))
        chronicle = ChroniclePanel(this, { world }, { chronicle.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }, { showNewWorld() })
        bottom.addView(chronicle.root, spaced(8f))
        craft = CraftPanel(this, { world }, { toggleCraft() }, { i -> toggleCraft(); game.centerOn(ix(i) + 0.5f, iy(i) + 0.5f); onTileTapped(i) })
        bottom.addView(craft.root, spaced(8f))
        caravan = com.averythin.world.ui.CaravanPanel(this, { world }, { caravan.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE },
            { i -> game.centerOn(ix(i) + 0.5f, iy(i) + 0.5f) }, { msg -> toast(msg, Palette.TEXT) })
        bottom.addView(caravan.root, spaced(8f))
        colony = ColonyPanel(this, { world }, { toggleColony() }, { p -> toggleColony(); select(p) })
        bottom.addView(colony.root, spaced(8f))
        fightPanel = FightPanel(this, { world }, { if (selectedId >= 0) sheet.visibility = View.VISIBLE }, { p -> goTo(p) })
        bottom.addView(fightPanel.root, spaced(8f))
        if (Platform.desktop) {
            // PC: tools and dock in the middle, people and panels down the right-hand side, so the map stays clear.
            val mid = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, dpi(8f)) }
            mid.addView(trayBox, lp(dpi(PC_TRAY_W), WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dpi(8f) })
            mid.addView(buildDock(), lp(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
            root.addView(bottom, FrameLayout.LayoutParams(dpi(PC_PANEL_W), WRAP, Gravity.BOTTOM or Gravity.END).apply { rightMargin = dpi(40f); bottomMargin = dpi(72f) })
            root.addView(mid, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        } else {
            bottom.addView(buildDock(), lp(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
            root.addView(bottom, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM))
        }
        // A quiet toggle for roofs, just above the level control. Off unless the player turns it on.
        showRoofs = prefs.getBoolean("roofs", false)
        roofBtn = IconButton(this, Icon.ROOF, "", false, 24f).apply {
            tint = Palette.TEXT_DIM
            setOnClickListener { showRoofs = !showRoofs; prefs.edit().putBoolean("roofs", showRoofs).apply(); updateRoofUi(); game.invalidate() }
        }
        val roofBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER; background = rounded(0x55101418, 14f)
            setPadding(dpi(1f), dpi(1f), dpi(1f), dpi(1f)); addView(roofBtn)
        }
        showGas = prefs.getBoolean("gas", false)
        gasBtn = IconButton(this, Icon.AIR, "", false, 24f).apply {
            tint = Palette.TEXT_DIM
            setOnClickListener { showGas = !showGas; prefs.edit().putBoolean("gas", showGas).apply(); updateRoofUi(); game.invalidate() }
        }
        val gasBox = LinearLayout(this).apply {
            gravity = Gravity.CENTER; background = rounded(0x55101418, 14f)
            setPadding(dpi(1f), dpi(1f), dpi(1f), dpi(1f)); addView(gasBtn)
        }
        updateRoofUi()
        val levelCol = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        levelCol.addView(gasBox, lp(WRAP, WRAP).apply { bottomMargin = dpi(5f) })
        levelCol.addView(roofBox, lp(WRAP, WRAP).apply { bottomMargin = dpi(5f) })
        levelCol.addView(levelBox, lp(WRAP, WRAP))
        root.addView(levelCol, FrameLayout.LayoutParams(WRAP, WRAP, Gravity.END or Gravity.BOTTOM).apply { rightMargin = dpi(6f); bottomMargin = dpi(86f) })
        // Added after the panels and level control so the opened list drops over them.
        if (Platform.desktop) root.addView(leftCol, FrameLayout.LayoutParams(half, WRAP, Gravity.TOP or Gravity.END).apply { topMargin = dpi(8f); rightMargin = dpi(8f) })

        // All the in-game controls go into one layer so the main menu can hide them at once.
        chrome = FrameLayout(this)
        for (v in (1 until root.childCount).map { root.getChildAt(it) }) { root.removeView(v); chrome.addView(v, v.layoutParams) }
        root.addView(chrome, FrameLayout.LayoutParams(MATCH, MATCH))
        mainMenu = MainMenu(this, Platform.desktop, object : MainMenu.Actions {
            override fun onContinue() { sound.play(SoundEngine.FX_TICK); continueGame() }
            override fun onNewGame() { sound.play(SoundEngine.FX_TICK); showNewWorld() }
            override fun onLoad() { sound.play(SoundEngine.FX_TICK); showLoadList() }
            override fun onExit() { exitGame() }
            override fun onUpdate() { sound.play(SoundEngine.FX_TICK); openUpdates() }
        })
        root.addView(mainMenu, FrameLayout.LayoutParams(MATCH, MATCH))

        newWorldCard = card(20f).apply { visibility = View.GONE }
        root.addView(newWorldCard, FrameLayout.LayoutParams(if (Platform.desktop) dpi(520f) else MATCH, WRAP, Gravity.CENTER).apply { setMargins(dpi(20f), 0, dpi(20f), 0) })
        guide = card(20f).apply { visibility = View.GONE }
        root.addView(guide, FrameLayout.LayoutParams(if (Platform.desktop) dpi(520f) else MATCH, WRAP, Gravity.CENTER).apply { setMargins(dpi(24f), 0, dpi(24f), 0) })

        menu = FrameLayout(this).apply {
            visibility = View.GONE
            setBackgroundColor(0xCC0E1114.toInt())
            isClickable = true
            setOnClickListener { closeMenu() }
        }
        menuCard = card(20f)
        val menuScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(menuCard, lp(MATCH, WRAP)) }
        menu.addView(menuScroll, FrameLayout.LayoutParams(if (Platform.desktop) dpi(480f) else MATCH, WRAP, Gravity.CENTER).apply { setMargins(dpi(20f), dpi(24f), dpi(20f), dpi(24f)) })
        root.addView(menu, FrameLayout.LayoutParams(MATCH, MATCH))

        setContentView(root)
    }

    // ================================================================== main menu

    private fun mainShowing() = ::mainMenu.isInitialized && mainMenu.visibility == View.VISIBLE

    override fun drawBackdrop(c: android.graphics.Canvas, w: Int, h: Int) {
        val s = sky ?: SkyScene.random(System.getProperty("averythin.sky") ?: prefs.getString("sky_test", null)).also { sky = it }
        s.draw(c, w, h)
    }

    private fun newestSave(): File? = listOf(saveFile, manualFile).filter { it.exists() }.maxByOrNull { it.lastModified() }

    private fun refreshMainMenu(keepSelection: Boolean = false) {
        val newest = newestSave()
        val info = when (newest) { saveFile -> prefs.getString("info_auto", null); manualFile -> prefs.getString("info_manual", null); else -> null }
        val u = Platform.updates
        val availableNow = u?.state == GameUpdates.State.AVAILABLE
        mainMenu.refresh(newest != null, info, u?.version ?: 0, u?.let { if (availableNow) "Update ready: version ${it.newVersion}" else "Update" }, availableNow, keepSelection)
    }

    /** The menu's Update chip follows what the updater finds. */
    private fun hookMainMenuUpdates() {
        Platform.updates?.onChange = { if (mainShowing() && !menuOpen) refreshMainMenu(true) }
    }

    /** The updater exists now (the PC creates it after the window): show its Update button on the main menu. */
    fun updatesReady() { if (mainShowing() && !menuOpen) { hookMainMenuUpdates(); refreshMainMenu(true) } }

    private fun showMainMenu() {
        sky = null
        chrome.visibility = View.GONE
        guide.visibility = View.GONE; newWorldCard.visibility = View.GONE
        menu.visibility = View.GONE; menuOpen = false
        mainMenu.visibility = View.VISIBLE
        refreshMainMenu()
        hookMainMenuUpdates()
        game.invalidate()
    }

    private fun cantOpen() { PixelDialog(this).title("Can't open that save").message("The saved game couldn't be read.").positive("OK").show() }

    private fun continueGame() {
        val newest = newestSave() ?: return
        val w = SaveGame.load(newest) ?: listOf(saveFile, manualFile).filter { it != newest && it.exists() }.firstNotNullOfOrNull { SaveGame.load(it) }
        if (w == null) cantOpen() else installWorld(w, false)
    }

    private fun showLoadList() {
        val opts = ArrayList<Pair<String, File>>()
        if (manualFile.exists()) opts.add("Manual save" + (prefs.getString("info_manual", null)?.let { "  ·  $it" } ?: "") to manualFile)
        if (saveFile.exists()) opts.add("Autosave" + (prefs.getString("info_auto", null)?.let { "  ·  $it" } ?: "") to saveFile)
        if (previousFile.exists()) opts.add("Previous colony" + (prefs.getString("info_prev", null)?.let { "  ·  $it" } ?: "") to previousFile)
        if (opts.isEmpty()) { PixelDialog(this).title("Load game").message("There are no saved games yet.").positive("OK").show(); return }
        PixelDialog(this).title("Load game").items(opts.map { it.first }) { i ->
            val w = SaveGame.load(opts[i].second)
            if (w == null) cantOpen() else installWorld(w, false)
        }.negative("Back").show()
    }

    private fun exitGame() { if (ready) save(); finish() }

    /** Pause menu > New colony: keep this colony as the previous save, then found another in the same world. */
    private fun startNewColony() {
        if (!ready || creating) return
        val old = world
        try { SaveGame.save(old, previousFile); prefs.edit().putString("info_prev", stamp()).apply() }
        catch (_: Exception) { menuNote = "Couldn't keep a copy of this colony, so nothing was changed."; confirmLoad = ""; rebuildMenu(); return }
        confirmLoad = ""
        menuOpen = false; menu.visibility = View.GONE
        creating = true
        newWorldCard.removeAllViews()
        newWorldCard.visibility = View.VISIBLE
        newWorldCard.addView(label("A new colony", 20f, Palette.TEXT, true))
        newWorldCard.addView(label("Settlers set out from the world's colonies to found a new one…", 13.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        Thread {
            val w = try { World.nextColony(old) } catch (e: Throwable) { null }
            handler.post {
                if (w == null) {
                    // The world was touched on the way, so go back to the copy kept just now.
                    val back = SaveGame.load(previousFile)
                    if (back != null) installWorld(back, false) else { creating = false; newWorldCard.visibility = View.GONE }
                    speed = speedBeforeMenu; speedCtl.speed = speed; speedCtl.invalidate()
                    toast("A new colony couldn't be founded. Your colony carries on.", Palette.BAD)
                } else { speed = speedBeforeMenu; installWorld(w, true) }
            }
        }.start()
    }

    /** Pause menu > Main menu: save, put the world away and go back to the first screen. */
    private fun toMainMenu() {
        if (!ready) return
        save()
        menuOpen = false; menu.visibility = View.GONE
        speed = speedBeforeMenu; speedCtl.speed = speed; speedCtl.invalidate()
        releaseKeys()
        ready = false
        showMainMenu()
    }

    // ================================================================== pause menu

    private fun stamp(): String = "Year ${world.year} · Day ${world.dayOfYear + 1} · ${world.season.label}"

    private fun openMenu() {
        if (!ready || menuOpen) return
        menuOpen = true
        speedBeforeMenu = speed
        speed = 0; speedCtl.speed = 0; speedCtl.invalidate()
        confirmLoad = ""; menuNote = ""; menuPage = MenuPage.MAIN
        menu.visibility = View.VISIBLE
        rebuildMenu()
        sound.play(SoundEngine.FX_TICK)
    }

    private fun closeMenu() {
        if (!menuOpen || updating()) return
        menuOpen = false
        menu.visibility = View.GONE
        if (mainShowing()) { hookMainMenuUpdates(); refreshMainMenu(true); return }
        speed = speedBeforeMenu; speedCtl.speed = speed; speedCtl.invalidate()
    }

    /** An update is being fetched: the window stays up until it finishes or is cancelled. */
    private fun updating() = menuPage == MenuPage.UPDATES && Platform.updates?.state == GameUpdates.State.WORKING

    /** True while the Update window is in front, so the start-up pop-up needn't say the same thing. */
    fun showingUpdates() = menuOpen && menuPage == MenuPage.UPDATES

    /** Saves right away, for an update that is about to replace the game. */
    fun saveNow() { if (ready) save() }

    /** Opens the pause menu on the Update window (when it can be shown right now). */
    fun openUpdates() {
        if (mainShowing()) {
            if (!menuOpen) { menuOpen = true; confirmLoad = ""; menuNote = ""; menu.visibility = View.VISIBLE }
            menuPage = MenuPage.UPDATES
            rebuildMenu()
            return
        }
        if (!ready) return
        if (!menuOpen) openMenu()
        showPage(MenuPage.UPDATES)
    }

    /** The phone's start-up pop-up about a newer version; waits until the world has loaded. */
    fun offerUpdate(tries: Int = 0) {
        val u = Platform.updates ?: return
        if (u.state != GameUpdates.State.AVAILABLE || showingUpdates()) return
        if ((!ready && !mainShowing()) || menuOpen || newWorldCard.visibility == View.VISIBLE) { if (tries < 400) handler.postDelayed({ offerUpdate(tries + 1) }, 1500); return }
        holdTime(true)
        val d = PixelDialog(this).title("A new version is ready")
            .message("You have version ${u.version}. Version ${u.newVersion} is out (${u.newSizeMb} MB).\n\n" + (if (u.notes.isEmpty()) "" else "What's new:\n${u.notes}\n\n") + "Your world is saved first and carries over.")
            .negative("Not now").positive("Update now") { openUpdates(); u.update() }.show()
        d.setOnDismissListener { holdTime(false) }
    }

    private fun showPage(p: MenuPage) {
        if (updating()) return
        sound.play(SoundEngine.FX_TICK)
        menuPage = p; confirmLoad = ""; menuNote = ""
        rebuildMenu()
    }

    private fun doManualSave() {
        if (!ready) return
        menuNote = try {
            SaveGame.save(world, manualFile)
            SaveGame.save(world, saveFile)
            val st = stamp()
            prefs.edit().putString("info_manual", st).putString("info_auto", st).apply()
            "Game saved."
        } catch (e: Exception) { "Could not save the game." }
        rebuildMenu()
    }

    private fun doLoad(file: File) {
        val w = SaveGame.load(file)
        if (w == null) { menuNote = "That save could not be read."; confirmLoad = ""; rebuildMenu(); return }
        closeMenu()
        installWorld(w, false)
        toast("Game loaded.", Palette.GOOD)
    }

    private fun volumeRow(name: String, get: () -> Float, set: (Float) -> Unit, sample: Int = -1): View {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(label(name, 13f), lp(dpi(84f), WRAP))
        val pct = label("${(get() * 100).toInt()}%", 12f, Palette.TEXT_DIM).apply { gravity = Gravity.END }
        val bar = SeekBar(this).apply {
            max = 100; progress = (get() * 100).toInt()
            progressTintList = ColorStateList.valueOf(Palette.ACCENT)
            thumbTintList = ColorStateList.valueOf(Palette.ACCENT)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                    if (fromUser) { set(p / 100f); pct.text = "$p%" }
                }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) { sound.savePrefs(); if (sample >= 0) sound.play(sample) }
            })
        }
        row.addView(bar, lp(0, WRAP, 1f))
        row.addView(pct, lp(dpi(44f), WRAP))
        return row
    }

    private fun rebuildMenu() {
        menuCard.removeAllViews()
        Platform.updates?.onChange = null
        when (menuPage) {
            MenuPage.MAIN -> buildMainPage()
            MenuPage.SAVES -> buildSavesPage()
            MenuPage.UPDATES -> buildUpdatesPage()
        }
    }

    private fun addLoadRows() {
        fun loadRow(key: String, title: String, file: File, info: String?) {
            if (!file.exists()) {
                menuCard.addView(label("$title: nothing saved yet", 12.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
                return
            }
            val confirming = confirmLoad == key
            val text = if (confirming) "Tap again to load — unsaved progress is lost" else "Load $title" + (info?.let { "  ·  $it" } ?: "")
            menuCard.addView(chip(text, confirming) {
                sound.play(SoundEngine.FX_TICK)
                if (confirmLoad == key) doLoad(file) else {
                    confirmLoad = key; rebuildMenu()
                    handler.postDelayed({ if (confirmLoad == key) { confirmLoad = ""; if (menuOpen) rebuildMenu() } }, 4000)
                }
            }.apply { textSize = 12.5f }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        }
        loadRow("manual", "manual save", manualFile, prefs.getString("info_manual", null))
        loadRow("auto", "autosave", saveFile, prefs.getString("info_auto", null))
        if (previousFile.exists()) loadRow("prev", "previous colony", previousFile, prefs.getString("info_prev", null))
        menuCard.addView(label("The game autosaves every minute and whenever you leave it.", 11.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
    }

    private fun buildSavesPage() {
        menuCard.addView(label("Save / Load", 20f, Palette.TEXT, true))
        menuCard.addView(label(stamp() + " · " + timeString(world.tick), 12.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(2f) })

        menuCard.addView(label("SAVE", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        menuCard.addView(chip("Save game", true) { sound.play(SoundEngine.FX_TICK); doManualSave() }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        if (menuNote.isNotEmpty()) menuCard.addView(label(menuNote, 12.5f, if (menuNote == "Game saved.") Palette.GOOD else Palette.BAD), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })

        menuCard.addView(label("LOAD", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        addLoadRows()
        menuCard.addView(chip("Back") { showPage(MenuPage.MAIN) }, lp(MATCH, WRAP).apply { topMargin = dpi(16f) })
    }

    private fun buildUpdatesPage() {
        val u = Platform.updates ?: return
        fun line(t: String, size: Float, color: Int, top: Float, bold: Boolean = false) =
            label(t, size, color, bold).also { menuCard.addView(it, lp(MATCH, WRAP).apply { topMargin = dpi(top) }) }
        line("Update", 20f, Palette.TEXT, 0f, true)
        line("You have version ${u.version}", 12.5f, Palette.TEXT_DIM, 2f)

        if (u.state == GameUpdates.State.WORKING) {
            val text = line(u.message, 14f, Palette.TEXT, 16f, true)
            val bar = BarView(this, u.progress, Palette.GOOD)
            menuCard.addView(bar, lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
            line(u.workingNote, 11.5f, Palette.TEXT_DIM, 8f)
            menuCard.addView(chip("Cancel") { u.cancel() }, lp(MATCH, WRAP).apply { topMargin = dpi(16f) })
            // Only the bar and its label move, so the Cancel button stays put under the pointer.
            u.onChange = { whole -> if (whole) rebuildMenu() else { text.text = u.message; bar.value = u.progress; bar.invalidate() } }
            return
        }
        when (u.state) {
            GameUpdates.State.AVAILABLE -> {
                line("Version ${u.newVersion} is ready (${u.newSizeMb} MB)", 14f, Palette.GOOD, 16f, true)
                if (u.notes.isNotEmpty()) line(u.notes, 12.5f, Palette.TEXT_DIM, 6f)
                if (u.message.isNotEmpty()) line(u.message, 12.5f, Palette.BAD, 8f)
                menuCard.addView(chip("Update now", true) { sound.play(SoundEngine.FX_TICK); u.update() }, lp(MATCH, WRAP).apply { topMargin = dpi(12f) })
            }
            GameUpdates.State.UP_TO_DATE -> line("You have the newest version.", 14f, Palette.GOOD, 16f, true)
            GameUpdates.State.FAILED -> line(u.message, 13f, Palette.BAD, 16f)
            else -> {}
        }
        val checking = u.state == GameUpdates.State.CHECKING
        menuCard.addView(chip(if (checking) "Checking…" else "Check for updates") { if (!checking) { sound.play(SoundEngine.FX_TICK); u.check() } }, lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        line("Last checked: ${u.lastChecked}", 11.5f, Palette.TEXT_DIM, 6f)
        menuCard.addView(chip("Back") { if (mainShowing()) closeMenu() else showPage(MenuPage.MAIN) }, lp(MATCH, WRAP).apply { topMargin = dpi(16f) })
        u.onChange = { rebuildMenu() }
    }

    private fun buildMainPage() {
        menuCard.addView(label("Paused", 20f, Palette.TEXT, true))
        menuCard.addView(label(stamp() + " · " + timeString(world.tick), 12.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(2f) })
        menuCard.addView(chip("Resume", true) { sound.play(SoundEngine.FX_TICK); closeMenu() }, lp(MATCH, WRAP).apply { topMargin = dpi(12f) })

        menuCard.addView(label("GAME", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        val gameRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        if (Platform.desktop) gameRow.addView(chip("Save / Load") { showPage(MenuPage.SAVES) }, lp(0, WRAP, 1f).apply { rightMargin = dpi(8f) })
        else gameRow.addView(chip("Save game") { sound.play(SoundEngine.FX_TICK); doManualSave() }, lp(0, WRAP, 1f).apply { rightMargin = dpi(8f) })
        gameRow.addView(chip("New world") { sound.play(SoundEngine.FX_TICK); closeMenu(); showNewWorld() }, lp(0, WRAP, 1f))
        menuCard.addView(gameRow, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        Platform.updates?.let { u ->
            val ready = u.state == GameUpdates.State.AVAILABLE
            menuCard.addView(chip(if (ready) "Update  ·  version ${u.newVersion} is ready" else "Update", ready) { showPage(MenuPage.UPDATES) }, lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        }
        if (menuNote.isNotEmpty()) menuCard.addView(label(menuNote, 12.5f, Palette.GOOD), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        if (!Platform.desktop) {
            menuCard.addView(label("LOAD", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(12f) })
            addLoadRows()
        }

        menuCard.addView(label("LOOK", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        menuCard.addView(chip(if (pixelArt) "Pixel art is on" else "Pixel art is off — tap to turn on", pixelArt) {
            pixelArt = !pixelArt; prefs.edit().putBoolean("pixel_art", pixelArt).apply(); rebuildMenu(); game.invalidate()
        }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        menuCard.addView(label("FESTIVALS", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        menuCard.addView(chip(if (world.festivalsOff) "Festivals are off — tap to allow" else "Festivals are on: a fair each season", !world.festivalsOff) {
            world.festivalsOff = !world.festivalsOff; rebuildMenu()
        }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        val fest = world.festival
        menuCard.addView(chip(if (fest != null) "${fest.name} is being held tonight" else "Hold a gathering tonight") {
            if (fest == null) {
                val hr = if (world.hour < 16) 18 else if (world.hour < 21) world.hour + 1 else 42
                menuNote = if (Festival.start(world, "Gathering", false, hr, 3)) "A gathering is called for the evening." else "Not enough people to hold one."
                rebuildMenu()
            }
        }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        menuCard.addView(label("SOUND", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        menuCard.addView(chip(if (sound.muted) "Sound is off — tap to turn on" else "Sound is on", !sound.muted) {
            sound.muted = !sound.muted; sound.savePrefs(); rebuildMenu()
            if (!sound.muted) sound.play(SoundEngine.FX_TICK)
        }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        menuCard.addView(volumeRow("Master", { sound.master }, { sound.master = it }, SoundEngine.FX_TICK), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        menuCard.addView(volumeRow("Music", { sound.music }, { sound.music = it }), lp(MATCH, WRAP))
        menuCard.addView(volumeRow("Ambience", { sound.ambience }, { sound.ambience = it }), lp(MATCH, WRAP))
        menuCard.addView(volumeRow("Effects", { sound.effects }, { sound.effects = it }, SoundEngine.FX_CHOP), lp(MATCH, WRAP))

        menuCard.addView(label("COLONY", 12f, Palette.ACCENT, true), lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
        val confirming = confirmLoad == "colony"
        menuCard.addView(chip(if (confirming) "Tap again — leave this colony and found a new one" else "New colony in this world", confirming) {
            sound.play(SoundEngine.FX_TICK)
            if (confirmLoad == "colony") startNewColony() else {
                confirmLoad = "colony"; rebuildMenu()
                handler.postDelayed({ if (confirmLoad == "colony") { confirmLoad = ""; if (menuOpen) rebuildMenu() } }, 4000)
            }
        }, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        menuCard.addView(label("The world and its history carry on. Your people stay behind, and a new group of settlers founds a colony in free land. This colony is kept under Load as the previous colony.", 11.5f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(4f) })

        val more = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        more.addView(chip("How to play") { closeMenu(); showGuide(0) }, lp(0, WRAP, 1f).apply { rightMargin = dpi(8f) })
        more.addView(chip("Main menu") { sound.play(SoundEngine.FX_TICK); toMainMenu() }, lp(0, WRAP, 1f).apply { rightMargin = dpi(8f) })
        more.addView(chip("Quit") { save(); finish() }, lp(0, WRAP, 1f))
        menuCard.addView(more, lp(MATCH, WRAP).apply { topMargin = dpi(14f) })
    }

    private fun refreshSound() {
        val w = world
        sound.rain = when (w.weather) { Weather.RAIN -> 0.55f; Weather.STORM -> 1f; else -> 0f }
        sound.wind = when (w.weather) { Weather.STORM -> 0.9f; Weather.RAIN -> 0.45f; Weather.SNOW -> 0.5f; Weather.CLOUDY -> 0.3f; else -> 0.18f }
        val d = hypot(game.camX - (w.campX + 0.5f), game.camY - (w.campY + 0.5f))
        sound.fire = if (w.fireLit) (1f - d / 16f).coerceIn(0f, 1f) else 0f
        sound.day = w.daylight
        sound.night = 1f - w.daylight
    }

    /** The people nearest the camera make the sounds of their work. */
    private fun emitWorkSounds() {
        var n = 0
        for (p in world.people) {
            val a = p.action ?: continue
            if (a.stage != 1) continue
            val period: Int; val kind: Int
            when (a.type) {
                ActionType.CHOP -> { period = 14; kind = SoundEngine.FX_CHOP }
                ActionType.BUILD, ActionType.DECONSTRUCT -> { period = 11; kind = SoundEngine.FX_HAMMER }
                ActionType.MINE -> { period = 13; kind = SoundEngine.FX_PICK }
                ActionType.CRAFT -> { period = 17; kind = SoundEngine.FX_HAMMER }
                else -> continue
            }
            if ((world.tick + p.id * 7) % period != 0L) continue
            val vol = 1f - hypot(p.x - game.camX, p.y - game.camY) / 13f
            if (vol > 0.05f) { sound.play(kind, vol * vol + 0.05f); if (++n >= 3) return }
        }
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
        dock.addView(IconButton(this, Icon.COLONY, "Colony").apply { setOnClickListener { toggleColony() } })
        caravanBtn = IconButton(this, Icon.CART, "Caravan").apply { visibility = View.GONE; setOnClickListener { toggleCaravan() } }
        dock.addView(caravanBtn)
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
        if (::craft.isInitialized) craft.root.visibility = View.GONE; if (::caravan.isInitialized) caravan.root.visibility = View.GONE
        if (::colony.isInitialized) colony.root.visibility = View.GONE; hideFight()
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
                for (t in listOf(Tool.CHOP, Tool.HARVEST, Tool.MINE, Tool.DIG, Tool.DIG_DOWN, Tool.GRAVE, Tool.HAUL)) toolBtn(t, t.label)
                for (c in Crop.values()) {
                    val active = tool == Tool.FIELD && fieldCrop == c
                    trayRow.addView(IconButton(this, Icon.forCrop(c), c.label, active, 46f).apply {
                        setOnClickListener { tool = Tool.FIELD; fieldCrop = c; refreshTray(); game.invalidate() }
                    })
                }
                for (t in listOf(Tool.UNFIELD, Tool.REMOVE, Tool.CANCEL)) toolBtn(t, if (t == Tool.UNFIELD) "Plough" else t.label)
                trayHint.text = (if (tool == Tool.FIELD) "Drag to lay out ${fieldCrop.label.lowercase()} plots on grass or dirt. Sown in spring and summer, harvested when ripe." else tool.hint) + (if (Platform.desktop) " Right-drag moves the map." else " Two fingers move the map.")
            }
            Tray.BUILD -> {
                trayTitle.text = "Build"
                toolBtn(Tool.ROOM, "Room")
                for (s in Structure.values()) if (Research.allows(world, s)) toolBtn(Tool.BUILD, s.label.removePrefix("Wood ").replaceFirstChar { it.uppercase() }, s, Icon.forStructure(s))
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
                for (t in listOf(Tool.ZONE_MEDICAL, Tool.ZONE_GARBAGE, Tool.ZONE_MORGUE, Tool.ZONE_CEMETERY, Tool.ZONE_DORM, Tool.ZONE_ROOM)) toolBtn(t, t.label.removePrefix("Private "))
                toolBtn(Tool.ZONE_CLEAR, "Clear")
                trayHint.text = tool.hint + (if (tool == Tool.ZONE_ADD) " Food, wood and stone are kept here and taken from here." else "")
            }
            Tray.NONE -> {}
        }
    }

    private fun buildSheet() {
        sheet = card(20f).apply { visibility = View.GONE; setPadding(dpi(20f), dpi(12f), dpi(20f), dpi(14f)) }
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
        sheetInteract = IconButton(this, Icon.HEART, "", false, 38f).apply {
            setOnClickListener {
                interactFrom = if (interactFrom == selectedId) -1 else selectedId
                active = interactFrom >= 0; invalidate()
                if (interactFrom >= 0) toast("Tap a person or an animal to interact with.", Palette.ACCENT)
            }
        }
        head.addView(sheetInteract)
        head.addView(IconButton(this, Icon.CLOSE, "", false, 38f).apply { setOnClickListener { select(null) } })
        val toggle = View.OnClickListener { setSheetOpen(!sheetOpen) }
        handle.setOnClickListener(toggle); names.setOnClickListener(toggle); sheetAvatar.setOnClickListener(toggle)
        sheet.addView(head, lp(MATCH, WRAP))

        // Peek: thought, mood and needs at a glance.
        peek = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, dpi(8f), 0, 0); setOnClickListener(toggle) }
        peekThought = label("", 14f)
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
            val v = label(t.label, 13.5f, if (t == tab) 0xFF1A1C2C.toInt() else Palette.TEXT_DIM, true).apply {
                setPadding(dpi(12f), dpi(8f), dpi(12f), dpi(8f))
                background = pixelButton(t == tab)
                setOnClickListener { tab = t; rebuildTabs(); lastBuiltFor = ""; contentScroll.scrollTo(0, 0); refreshSheet(true) }
            }
            tabRow.addView(v)
        }
    }

    private fun toggleColony() {
        val show = colony.root.visibility != View.VISIBLE
        if (show) { openTray(Tray.NONE); craft.root.visibility = View.GONE; caravan.root.visibility = View.GONE; sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE; colony.show() }
        else { colony.root.visibility = View.GONE; hideFight(); if (selectedId >= 0) sheet.visibility = View.VISIBLE }
    }

    private fun toggleCaravan() {
        val show = caravan.root.visibility != View.VISIBLE
        if (show) { openTray(Tray.NONE); craft.root.visibility = View.GONE; colony.root.visibility = View.GONE; hideFight(); sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE; caravan.show() }
        else { caravan.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }
    }

    private fun toggleCraft() {
        val show = craft.root.visibility != View.VISIBLE
        if (show) { openTray(Tray.NONE); colony.root.visibility = View.GONE; caravan.root.visibility = View.GONE; hideFight(); sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE; craft.show() }
        else { craft.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }
    }

    private fun toggleLog() {
        val show = chronicle.root.visibility != View.VISIBLE
        if (show) { openTray(Tray.NONE); craft.root.visibility = View.GONE; caravan.root.visibility = View.GONE; colony.root.visibility = View.GONE; hideFight(); sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.show() }
        else { chronicle.root.visibility = View.GONE; if (selectedId >= 0) sheet.visibility = View.VISIBLE }
    }

    // ================================================================== levels

    private fun stepLevel(d: Int) = setLevel(viewLevel + d)

    private fun setLevel(z: Int) {
        val n = z.coerceIn(MIN_Z, MAX_Z)
        if (n == viewLevel) { updateLevelUi(); return }
        viewLevel = n
        followId = -1
        onLevelChanged()
    }

    override fun onLevelChanged() {
        updateLevelUi()
        if (this::game.isInitialized) game.invalidate()
    }

    private fun updateRoofUi() {
        if (!this::roofBtn.isInitialized) return
        roofBtn.tint = if (showRoofs) Palette.ACCENT else Palette.TEXT_DIM
        (roofBtn.parent as? View)?.alpha = if (showRoofs) 0.9f else 0.55f
        roofBtn.invalidate()
        if (this::gasBtn.isInitialized) {
            gasBtn.tint = if (showGas) Palette.ACCENT else Palette.TEXT_DIM
            (gasBtn.parent as? View)?.alpha = if (showGas) 0.9f else 0.55f
            gasBtn.invalidate()
        }
    }

    private fun updateLevelUi() {
        if (!this::levelLabel.isInitialized) return
        levelLabel.text = if (viewLevel > 0) "+$viewLevel" else "$viewLevel"
        levelLabel.setTextColor(if (viewLevel == 0) Palette.TEXT_DIM else if (viewLevel > 0) 0xFF9AD0FF.toInt() else 0xFFE0B77A.toInt())
    }

    override fun onFloodRisk(tiles: List<Int>, designation: Designation) {
        val n = tiles.size
        val where = if (designation == Designation.DIG_DOWN) "Digging down here" else "Mining here"
        PixelDialog(this)
            .title("Water ahead")
            .message("$where would breach water. The level it floods will fill up, and so will every connected tunnel and shaft below it, up to the height of the water. Anyone caught inside may drown. ${if (n > 1) "$n tiles are marked as dangerous. " else ""}Dig anyway?")
            .positive("Dig anyway", danger = true) {
                var done = 0
                for (i in tiles) { world.tiles[i].floodOk = true; if (world.designate(i, designation)) done++ }
                if (done > 0) toast("Marked $done to ${if (designation == Designation.DIG_DOWN) "dig down" else "mine"}, knowing the water risk.", Palette.BAD)
                game.invalidate()
            }
            .negative("Leave it")
            .show()
    }

    // ================================================================== guide

    private val guideSteps = listOfNotNull(
        if (Platform.desktop) "Mouse and keyboard" to "Left-drag moves the map, and so does right-drag while a tool is in hand. The wheel zooms. Right-click puts a tool away or closes a panel.\n\nWASD or arrows: move the map\nSpace: pause   ·   1, 2, 3: speed\nPage Up / Page Down: change level   ·   Home: back to camp\nTab: next person   ·   F: follow them\nJ work   ·   B build   ·   T storage   ·   C craft   ·   P colony   ·   L chronicle\nR roofs   ·   G gas   ·   F5 save   ·   F11 full screen   ·   Esc menu" else null,
        "Welcome to Averythin World" to "Your settlers have left their old home to make a new one. Each has a real past from this world's history, plus needs, feelings, memories, friends and dreams. You guide them; they decide how to live.",
        "The world remembers" to "Everything that happens is written into history: fights blow by blow, injuries and their causes, loves, deaths. Open the Chronicle to read it, see the map, and learn about other colonies, which live on without you.",
        "Meet your people" to "Tap a portrait at the top, or a person on the map, to see what they think and feel. Tap their card for health, mind, skills, relationships and memories.",
        "Schedules and orders" to "In a person's Work tab: set a priority for each job (1 first, – never), paint their day into Work, Free and Sleep hours, or tap a job under Do now to force them onto it. The 💭 button toggles thought bubbles over their heads.",
        "Light, shadow and roofs" to "The sun and moon cast shadows that swing across the day. Fires, hearths, busy benches and torches light the night, and walls, trees and people block their light. Rooms closed in by walls and doors are roofed automatically; tap a roof or select someone inside to lift it. Press the ☰ button (or ${if (Platform.desktop) "Esc" else "Back"}) for the pause menu: save, load and sound.",
        "Give them direction" to "With someone selected, tap a tree, bush, boulder or building plan to send them there. Or open Work and mark jobs that anyone can pick up.",
        "Make things" to "Lay out fields, dig sand and mine ore. Build a crafting table, forge, kiln, loom, brewery or curing rack, then tap it to choose what to make there (toys, games and instruments too), or open Craft to see every order. Every tool, garment and ornament is made by someone, and remembers who.",
        "Build a home" to "Open Build and drag out a Room. Then add beds, a table and a stove. Rooms keep out the rain and hold heat, and nice rooms lift spirits.",
        "Life goes on" to "People age, grow hair, sweat in the heat and catch colds in the cold. Couples may have children, who need feeding and care for years before they can work. A mother must eat and drink well to carry a healthy baby. Elders slow down and eventually pass on.",
        "The wild" to "Deer, boar and rabbits roam the land, and wolves and bears prowl the edges. Anyone with a bow or a blade may hunt; tap an animal to mark it. Fights are told blow by blow. Armour, fire and company keep people alive. Butcher kills for meat and hides, then tan them into leather and fur.",
        "Up and down" to "The world has 21 levels: ground (0), ten above and ten below. Use the small ▲ and ▼ at the lower right to look at other levels; tap the number between them to return to ground. Mountains rise from the plain. Build up with floors on walls, stairs and ladders. Mine or Dig down to make tunnels and underground rooms; stone, ore, coal and gems are hidden in the rock. Anyone underground carries a torch.",
        "Mind the water" to "Rivers, lakes and underground pools lie in the rock. Blue-tinted tiles are damp, so water is near. You get a warning before a dig comes close, and a confirmation before you open a wall into water. A breach floods that level and the shafts below it up to the height of the water, and people can drown.",
        "Time" to "Pause or speed up time at the top right. Tap anything on the map to learn about it. The game saves itself when you leave."
    )

    private fun showGuide(step: Int) {
        if (step >= guideSteps.size) { guide.visibility = View.GONE; prefs.edit().putBoolean("guide_v8", true).apply(); return }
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

    override fun onPersonTapped(p: Person?) {
        val from = world.person(interactFrom)
        if (from != null && p != null && p.id != from.id) { showPersonActs(from, p); return }
        select(p)
    }

    private fun clearInteract() { interactFrom = -1; if (::sheetInteract.isInitialized) { sheetInteract.active = false; sheetInteract.invalidate() } }

    private fun showPersonActs(from: Person, to: Person) {
        clearInteract()
        val acts = PersonAct.values().filter { act ->
            when (act) {
                PersonAct.FLIRT -> from.age >= 16 && to.age >= 16
                else -> true
            } && Interact.blocker(world, from, to, act) == null
        }
        PixelDialog(this).title("${from.name} and ${to.name}")
            .items(acts.map { it.label }) { which ->
                if (Interact.orderPersonAct(world, from, to, acts[which])) { toast("${from.name}: ${acts[which].label.lowercase()} ${to.name}", Palette.GOOD) }
            }.negative("Cancel").show()
    }

    private fun showAnimalActs(from: Person, an: com.averythin.world.sim.Animal) {
        clearInteract()
        val acts = AnimalAct.values().filter { Interact.animalBlocker(world, from, an, it) == null }
        val nm = if (an.petName.isNotEmpty()) an.petName else "the ${an.species.label}"
        PixelDialog(this).title("${from.name} and $nm")
            .items(acts.map { it.label }) { which ->
                if (Interact.orderAnimalAct(world, from, an, acts[which])) toast("${from.name}: ${acts[which].label.lowercase()} $nm", Palette.GOOD)
            }.negative("Cancel").show()
    }

    /** Cast someone out of the colony, after asking. */
    private fun askExile(p: Person) {
        if (world.people.size <= 1) { toast("You can't exile the last settler.", Palette.OK); return }
        PixelDialog(this).title("Exile ${p.name}?")
            .message("${p.name} will be cast out of the colony and will not come back. Posts are lost and friends will grieve. Anyone who loves ${if (p.female) "her" else "him"} may take it badly.")
            .positive("Exile", danger = true) {
                if (world.exile(p)) { select(null); toast("${p.name} was exiled.", Palette.BAD) }
            }
            .negative("Keep").show()
    }

    override fun onTileTapped(i: Int) {
        val picker = world.person(interactFrom)
        val beast = world.animalAt(i)
        if (picker != null && beast != null) { showAnimalActs(picker, beast); return }
        val st = world.tiles[i].structure
        if (st == Structure.CART && world.tiles[i].blueprint == null) {
            openTray(Tray.NONE); sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE
            craft.root.visibility = View.GONE; colony.root.visibility = View.GONE
            com.averythin.world.sim.Caravans.sync(world)
            caravan.show(i)
            return
        }
        if (st != null && st.isBench && world.tiles[i].blueprint == null) {
            openTray(Tray.NONE); sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE
            craft.showBench(st)
            return
        }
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
        if (world.tiles[i].stockpile) addStorageFilter(i)
        if (world.tiles[i].zone != 0) addZoneCard(i)
        tileCard.visibility = View.VISIBLE
        chronicle.root.visibility = View.GONE
        colony.root.visibility = View.GONE; hideFight()
    }

    /** What a painted zone is for; a private room can be given to a person or a family. */
    private fun addZoneCard(i: Int) {
        val w = world
        val t = w.tiles[i]
        val z = Zones.typeOf(t)
        val size = Zones.component(w, i).size
        tileCard.addView(label("${z.label} · $size tiles. ${z.blurb}", 12f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        if (z == ZoneType.ROOM) {
            tileCard.addView(label("Belongs to: ${Zones.ownerText(w, i)}", 13f, Palette.TEXT, true), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
            var row: LinearLayout? = null
            val chips = ArrayList<android.view.View>()
            chips.add(chip("No one", !Zones.assigned(w, i)) { Zones.assign(w, i, null, null); onTileTapped(i) })
            for (fam in w.people.filter { it.age >= 8 }.map { it.lastName }.filter { it.isNotEmpty() }.distinct()
                .filter { f -> w.people.count { it.lastName == f } > 1 }) {
                chips.add(chip("The $fam family", t.zoneFam == fam) { Zones.assign(w, i, null, fam); onTileTapped(i) })
            }
            for (p in w.people.filter { it.age >= 13 }) chips.add(chip(p.name, t.zoneOwn == p.id + 1) { Zones.assign(w, i, p, null); onTileTapped(i) })
            for ((n, c) in chips.withIndex()) {
                if (n % 3 == 0) { row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }; tileCard.addView(row, lp(MATCH, WRAP).apply { topMargin = dpi(6f) }) }
                row!!.addView(c, lp(WRAP, WRAP).apply { rightMargin = dpi(6f) })
            }
            val beds = Zones.component(w, i).count { w.tiles[it].structure == Structure.BED }
            tileCard.addView(label(if (beds == 0) "No bed in this room yet: build one inside." else "$beds bed${if (beds == 1) "" else "s"} here.", 12f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        }
        if (z == ZoneType.MEDICAL) {
            val beds = Zones.component(w, i).count { w.tiles[it].structure == Structure.BED }
            tileCard.addView(label(if (beds == 0) "No bed here yet: build beds inside for the badly hurt." else "$beds medical bed${if (beds == 1) "" else "s"}.", 12f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
        }
    }

    /** Chips to choose what this whole storage plot takes. A lit chip is stored here; a dim one is sent elsewhere. */
    private fun addStorageFilter(i: Int) {
        val w = world
        val plot = w.plotOf(i)
        val mask = w.tiles[i].refuse
        tileCard.addView(label("Storage plot of ${plot.size} tile${if (plot.size == 1) "" else "s"}: tap to choose what is kept here. Anything refused is carried to another plot.",
            12f, Palette.TEXT_DIM), lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
        val groups = StoreGroup.values()
        var row: LinearLayout? = null
        for ((n, g) in groups.withIndex()) {
            if (n % 3 == 0) {
                row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                tileCard.addView(row, lp(MATCH, WRAP).apply { topMargin = dpi(6f) })
            }
            val on = mask and g.bit == 0
            row!!.addView(chip(g.label, on) {
                w.setPlotRefuse(i, w.tiles[i].refuse xor g.bit)
                com.averythin.world.sim.Roles.lockPlot(w, i)
                onTileTapped(i)
            }, lp(WRAP, WRAP).apply { rightMargin = dpi(6f) })
        }
        val all = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        all.addView(chip("Take everything", mask == 0) { w.setPlotRefuse(i, 0); com.averythin.world.sim.Roles.lockPlot(w, i); onTileTapped(i) }, lp(WRAP, WRAP).apply { rightMargin = dpi(6f) })
        all.addView(chip("Take nothing", mask == StoreGroup.ALL) { w.setPlotRefuse(i, StoreGroup.ALL); com.averythin.world.sim.Roles.lockPlot(w, i); onTileTapped(i) })
        tileCard.addView(all, lp(MATCH, WRAP).apply { topMargin = dpi(8f) })
    }

    override fun onToast(text: String) = toast(text, Palette.ACCENT)

    private fun toast(text: String, color: Int, onTap: (() -> Unit)? = null) {
        addHistory(text, color)
        toastText = text; toastColor = color; toastUntil = SystemClock.uptimeMillis() + 4200
        updateBanner()
        handler.postDelayed({ updateBanner() }, 4300)
    }

    private fun addHistory(text: String, color: Int) {
        history.add(Hist(text, color, if (::world.isInitialized) world.tick else 0L))
        while (history.size > 80) history.removeAt(0)
    }

    private class MaxHeightScroll(ctx: Context, private val maxPx: Int) : ScrollView(ctx) {
        override fun onMeasure(w: Int, h: Int) = super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(maxPx, View.MeasureSpec.AT_MOST))
    }

    private fun toggleDrop() {
        if (dropPanel.visibility == View.VISIBLE) { dropPanel.visibility = View.GONE }
        else { dropPanel.visibility = View.VISIBLE; rebuildDrop() }
        updateBanner()
    }

    private fun updateBanner() {
        if (!::banner.isInitialized) return
        val showToast = toastText != null && SystemClock.uptimeMillis() < toastUntil
        val cur = curAlerts.firstOrNull()
        val ink = 0xFF15181C.toInt()
        val text: String; val fill: Int; val textCol: Int
        if (showToast) { text = toastText!!; fill = toastColor; textCol = ink }
        else if (cur != null) { text = cur.text; fill = cur.color; textCol = ink }
        else { text = "All quiet"; fill = Palette.PANEL; textCol = Palette.TEXT_DIM }
        val extra = curAlerts.size - (if (!showToast && cur != null) 1 else 0)
        val open = dropPanel.visibility == View.VISIBLE
        bannerText.text = text; bannerText.setTextColor(textCol)
        bannerCount.text = (if (extra > 0) "+$extra " else "") + (if (open) "▴" else "▾")
        bannerCount.setTextColor(textCol)
        banner.background = rounded((fill and 0x00FFFFFF) or 0xAA000000.toInt(), 14f)
    }

    private fun rebuildDrop() {
        dropList.removeAllViews()
        fun row(text: String, color: Int, dim: Boolean, tick: Long, act: (() -> Unit)?) {
            val stamp = if (tick > 0) "Day ${tick / TICKS_PER_DAY + 1} · ${timeString(tick)}   " else ""
            val v = label(stamp + text, 12.5f, if (dim) Palette.TEXT_DIM else Palette.TEXT).apply {
                setPadding(dpi(4f), dpi(8f), dpi(4f), dpi(8f))
                val dot = android.graphics.drawable.GradientDrawable().apply { setColor(color); setSize(dpi(8f), dpi(8f)) }
                setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null)
                compoundDrawablePadding = dpi(8f)
                if (act != null) setOnClickListener { act() }
            }
            dropList.addView(v, lp(MATCH, WRAP))
        }
        if (curAlerts.isNotEmpty()) {
            dropList.addView(label("NOW", 10.5f, Palette.TEXT_DIM, true), lp(WRAP, WRAP).apply { bottomMargin = dpi(2f) })
            for (a in curAlerts) row(a.text, a.color, false, 0L) { dropPanel.visibility = View.GONE; updateBanner(); a.act() }
        }
        if (history.isNotEmpty()) {
            dropList.addView(label("EARLIER", 10.5f, Palette.TEXT_DIM, true), lp(WRAP, WRAP).apply { topMargin = dpi(8f); bottomMargin = dpi(2f) })
            for (h in history.asReversed()) row(h.text, h.color, true, h.tick, null)
        }
        if (curAlerts.isEmpty() && history.isEmpty()) dropList.addView(label("Nothing to report.", 12.5f, Palette.TEXT_DIM), lp(WRAP, WRAP))
    }

    private fun clearNotifications() {
        history.clear()
        Notices.list(world).clear()
        muted.addAll(prevAlertTexts)
        toastText = null
        alertSig = ""
        refreshAlerts()
        if (dropPanel.visibility == View.VISIBLE) rebuildDrop()
    }

    /** A click on a portrait (or the Tab key). On a PC there is room to go straight to the tabs. */
    private fun pickPortrait(p: Person) {
        select(p)
        if (Platform.desktop && !sheetOpen) setSheetOpen(true)
        game.centerOn(p.x, p.y)
    }

    private fun select(p: Person?) {
        selectedId = p?.id ?: -1
        if (p != null && p.z != viewLevel) { viewLevel = p.z; onLevelChanged() }
        portraits.selectedId = selectedId; portraits.invalidate()
        if (p == null) { sheet.visibility = View.GONE; followId = -1; clearInteract(); return }
        if (tray != Tray.NONE) openTray(Tray.NONE)
        tileCard.visibility = View.GONE
        chronicle.root.visibility = View.GONE
        colony.root.visibility = View.GONE; hideFight()
        sheet.visibility = View.VISIBLE
        sheetFollow.active = followId == selectedId; sheetFollow.invalidate()
        lastBuiltFor = ""
        refreshSheet(true)
    }

    // ================================================================== loop

    override fun onResume() {
        super.onResume()
        running = true
        sound.start()
        lastFrame = System.nanoTime()
        Choreographer.getInstance().postFrameCallback(this)
    }

    override fun onPause() {
        super.onPause()
        running = false
        sound.stop()
        Choreographer.getInstance().removeFrameCallback(this)
        save()
    }

    private fun save() {
        if (!ready) return
        try { SaveGame.save(world, saveFile); prefs.edit().putString("info_auto", stamp()).apply() } catch (_: Exception) { }
    }

    override fun doFrame(frameTimeNanos: Long) {
        if (!running) return
        if (!ready) { lastFrame = frameTimeNanos; Choreographer.getInstance().postFrameCallback(this); return }
        val dt = ((frameTimeNanos - lastFrame) / 1e9f).coerceIn(0f, 0.25f)
        lastFrame = frameTimeNanos
        if (speed > 0) {
            acc += dt * TICKS_PER_SECOND * speed
            var steps = 0
            val before = world.people.size
            while (acc >= 1f && steps < 200) { world.update(); acc -= 1f; steps++; if (speed <= 2) emitWorkSounds() }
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
        fitHud()
        updateLevelUi()
        refreshSound()
        portraits.invalidate()
        refreshAlerts()
        refreshToasts()
        refreshSheet(false)
        chronicle.refresh(false)
        craft.refresh(false)
        caravan.refresh(false)
        colony.refresh(false)
        caravanBtn.visibility = if (world.caravans?.isNotEmpty() == true) View.VISIBLE else View.GONE
        if (::fightPanel.isInitialized) fightPanel.refresh()
    }

    private fun refreshToasts() {
        if (world.logCount <= seenLog) return
        val fresh = (world.logCount - seenLog).toInt().coerceAtMost(world.logEntries.size)
        seenLog = world.logCount
        for (e in world.logEntries.takeLast(fresh).takeLast(2)) {
            val t = e.text
            if (t.startsWith("The weather turns") && !t.contains("storm") && !t.contains("snow")) continue
            if (e.kind == LogKind.TALK && !t.contains("learned from")) continue
            if (e.kind == LogKind.COMBAT) continue   // fights have their own battle bar
            val bad = listOf("died", "collapsed", "fighting", "insulted", "botched", "gone out", "refused", "sulking", "broke", "lost",
                "frostbite", "crushed", "cut ", "fell", "burned", "springs at", "bursts out", "charges ", "runs for the fire").any { t.contains(it) }
            val good = listOf("friends", "love", "achieved", "built", "saved", "learned", "reached", "dream").any { t.contains(it) }
            toast(t, if (bad) Palette.BAD else if (good) Palette.GOOD else 0xFF8EC5FF.toInt()) { toggleLog() }
        }
    }

    private class Alert(val text: String, val color: Int, val act: () -> Unit)

    private fun hideFight() { if (::fightPanel.isInitialized && fightPanel.open) fightPanel.hide() }

    /** Move the map to a tile, changing level if needed. */
    private fun goTo(tile: Int) {
        if (iz(tile) != viewLevel) { viewLevel = iz(tile); onLevelChanged() }
        game.centerOn(ix(tile) + 0.5f, iy(tile) + 0.5f)
    }

    private fun openFight(id: Int) {
        openTray(Tray.NONE)
        sheet.visibility = View.GONE; tileCard.visibility = View.GONE; chronicle.root.visibility = View.GONE
        colony.root.visibility = View.GONE
        if (::craft.isInitialized) craft.root.visibility = View.GONE; if (::caravan.isInitialized) caravan.root.visibility = View.GONE
        fightPanel.show(id)
    }

    /** Fights still going or lately ended, newest first, that the player has not cleared. */
    private fun recentBattles(): List<com.averythin.world.sim.Fight> {
        val past = (world.pastFights ?: ArrayList()).filter { world.tick - it.endTick < 2 * TICKS_PER_DAY }
        return (world.fights + past).filter { !it.dismissed }.sortedByDescending { it.started }.take(6)
    }

    /** PC: keep the top bar as narrow as its contents. It grows at once but only shrinks for a real change, so it doesn't twitch. */
    private fun fitHud(now: Boolean = false) {
        if (!Platform.desktop || !::hudBox.isInitialized) return
        val want = hud.snugWidth()
        val p = hudBox.layoutParams
        if (want > p.width || want < p.width - dpi(12f) || (now && want != p.width)) { p.width = want; hudBox.requestLayout() }
    }

    private fun refreshBattles() {
        if (!::battleBar.isInitialized) return
        val list = recentBattles()
        val sig = list.joinToString("|") { "${it.id}:${it.verdict}:${world.fights.any { f -> f === it }}" }
        if (sig == battleSig) return
        battleSig = sig
        battleBar.removeAllViews()
        if (list.isEmpty()) { battleBar.visibility = View.GONE; return }
        battleBar.visibility = View.VISIBLE
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(label("Battles", 13f, Palette.TEXT, true), lp(0, WRAP, 1f))
        head.addView(chip("Clear", false) { recentBattles().forEach { it.dismissed = true }; battleSig = ""; refreshBattles() }, lp(WRAP, WRAP))
        battleBar.addView(head, lp(MATCH, WRAP).apply { bottomMargin = dpi(4f) })
        for (f in list) {
            val live = world.fights.any { it === f }
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            val txt = label("${f.nameA} vs ${f.nameB}" + if (live) "" else ": ${f.verdict}", 12f, if (live) Palette.TEXT else Palette.TEXT_DIM).apply {
                maxLines = 2; ellipsize = android.text.TextUtils.TruncateAt.END
                setPadding(0, dpi(7f), dpi(4f), dpi(7f))
                val dot = android.graphics.drawable.GradientDrawable().apply { setColor(if (live) Palette.BAD else 0xFF8A97A6.toInt()); setSize(dpi(8f), dpi(8f)) }
                setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null)
                compoundDrawablePadding = dpi(8f)
                setOnClickListener { openFight(f.id) }
            }
            row.addView(txt, lp(0, WRAP, 1f))
            row.addView(IconButton(this, Icon.CLOSE, "", false, 26f).apply { setOnClickListener { f.dismissed = true; battleSig = ""; refreshBattles() } }, lp(WRAP, WRAP))
            battleBar.addView(row, lp(MATCH, WRAP))
        }
    }

    private fun refreshAlerts() {
        refreshBattles()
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
        // Things that have happened: fights, fires, births, deaths, the wounded, shortages. Tap to go there.
        for (n in Notices.active(world).reversed()) {
            if (n.kind == NoticeKind.FIGHT) continue
            val col = when (n.kind) {
                NoticeKind.FIGHT, NoticeKind.FIRE, NoticeKind.DEATH, NoticeKind.WOUND -> Palette.BAD
                NoticeKind.BIRTH -> Palette.GOOD
                NoticeKind.STOCK, NoticeKind.TOOL, NoticeKind.ZONE -> Palette.OK
                NoticeKind.INFO -> 0xFF8EC5FF.toInt()
            }
            val pre = if (n.kind == NoticeKind.FIGHT && world.fights.any { it.id == n.fightId }) "▶ " else ""
            alerts.add(Alert(pre + n.text, col) {
                if (n.tile >= 0) goTo(n.tile)
                if (n.kind == NoticeKind.FIGHT && n.fightId >= 0) openFight(n.fightId)
                else if (n.kind != NoticeKind.DEATH) Notices.dismiss(world, n.id)
                alertSig = ""
            })
        }
        val texts = alerts.map { it.text }.toSet()
        for (al in alerts) if (al.text !in prevAlertTexts) addHistory(al.text, al.color)
        prevAlertTexts = texts
        muted.retainAll(texts)
        val shown = alerts.filter { it.text !in muted }.sortedBy { if (it.color == Palette.BAD) 0 else 1 }
        val sig = shown.joinToString("|") { it.text }
        if (sig == alertSig) return
        alertSig = sig
        curAlerts = shown
        updateBanner()
        if (dropPanel.visibility == View.VISIBLE) rebuildDrop()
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

    // ================================================================== mouse and keyboard (PC)

    private val heldKeys = HashSet<Int>()

    /** Right- or middle-drag: move the map whatever tool is in hand. */
    fun mousePan(dx: Float, dy: Float) { if (ready && !menuOpen) game.panBy(dx, dy) }

    /** Right-click: put the tool away or close whatever is open, but never open the menu. */
    fun mouseCancel() {
        val open = menuOpen || listOf(guide, newWorldCard, caravan.root, craft.root, colony.root, chronicle.root, tileCard, sheet).any { it.visibility == View.VISIBLE } || tray != Tray.NONE
        if (fightPanel.open) { hideFight(); if (selectedId >= 0) sheet.visibility = View.VISIBLE }
        else if (mainShowing()) { if (menuOpen || (newWorldCard.visibility == View.VISIBLE && !creating)) onBackPressed() }
        else if (open && (ready || newWorldCard.visibility != View.VISIBLE)) onBackPressed()
    }

    private var heldSpeed = 0

    /** Stop time while the PC version asks about an update, then carry on as before. */
    fun holdTime(hold: Boolean) {
        if (hold) { if (speed > 0 && !menuOpen) { heldSpeed = speed; setSpeed(0) } }
        else if (heldSpeed > 0) { if (speed == 0 && !menuOpen) setSpeed(heldSpeed); heldSpeed = 0 }
    }

    /** Forget held keys, when the window loses the keyboard. */
    fun releaseKeys() { heldKeys.clear(); game.keyPan(0f, 0f) }

    private fun updateKeyPan() {
        fun held(a: Int, b: Int) = if (a in heldKeys || b in heldKeys) 1f else 0f
        game.keyPan(held(KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_RIGHT) - held(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_DPAD_LEFT),
            held(KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_DPAD_DOWN) - held(KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_DPAD_UP))
    }

    private fun setSpeed(s: Int) { speed = s; speedCtl.speed = s; speedCtl.invalidate() }

    override fun onKeyUp(keyCode: Int, event: KeyEvent?): Boolean {
        if (!Platform.desktop) return super.onKeyUp(keyCode, event)
        if (heldKeys.remove(keyCode)) updateKeyPan()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (!Platform.desktop) return super.onKeyDown(keyCode, event)
        if (keyCode == KeyEvent.KEYCODE_ESCAPE) { if (ready || newWorldCard.visibility != View.VISIBLE || (mainShowing() && !creating)) onBackPressed(); return true }
        if (mainShowing() && !menuOpen && newWorldCard.visibility != View.VISIBLE) {
            when (keyCode) {
                KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_W -> mainMenu.move(-1)
                KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_S -> mainMenu.move(1)
                KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_SPACE -> mainMenu.activate()
                KeyEvent.KEYCODE_C -> mainMenu.press("c")
                KeyEvent.KEYCODE_N -> mainMenu.press("n")
                KeyEvent.KEYCODE_L -> mainMenu.press("l")
                KeyEvent.KEYCODE_X -> mainMenu.press("x")
            }
            return true
        }
        if (!ready || menuOpen || newWorldCard.visibility == View.VISIBLE) return true
        when (keyCode) {
            KeyEvent.KEYCODE_W, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_D, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
            KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT -> { heldKeys.add(keyCode); updateKeyPan(); return true }
            KeyEvent.KEYCODE_PAGE_UP -> { stepLevel(1); return true }
            KeyEvent.KEYCODE_PAGE_DOWN -> { stepLevel(-1); return true }
            KeyEvent.KEYCODE_EQUALS -> { game.zoomAt(game.width / 2f, game.height / 2f, 1.15f); return true }
            KeyEvent.KEYCODE_MINUS -> { game.zoomAt(game.width / 2f, game.height / 2f, 1f / 1.15f); return true }
        }
        if ((event?.repeatCount ?: 0) > 0) return true
        when (keyCode) {
            KeyEvent.KEYCODE_SPACE -> if (speed > 0) { speedBeforeMenu = speed; setSpeed(0) } else setSpeed(speedBeforeMenu.coerceAtLeast(1))
            KeyEvent.KEYCODE_1 -> setSpeed(1)
            KeyEvent.KEYCODE_2 -> setSpeed(2)
            KeyEvent.KEYCODE_3 -> setSpeed(4)
            KeyEvent.KEYCODE_MOVE_HOME -> { followId = -1; setLevel(0); game.centerOn(world.campX + 0.5f, world.campY + 0.5f) }
            KeyEvent.KEYCODE_TAB -> if (world.people.isNotEmpty()) {
                val n = world.people.size; val at = world.people.indexOfFirst { it.id == selectedId }
                val p = world.people[if (event?.isShiftPressed == true) (if (at <= 0) n - 1 else at - 1) else (at + 1) % n]
                if (followId >= 0) followId = p.id
                pickPortrait(p)
            }
            KeyEvent.KEYCODE_F -> if (selectedId >= 0) { followId = if (followId == selectedId) -1 else selectedId; sheetFollow.active = followId >= 0; sheetFollow.invalidate() }
            KeyEvent.KEYCODE_J -> openTray(if (tray == Tray.ORDERS) Tray.NONE else Tray.ORDERS)
            KeyEvent.KEYCODE_B -> openTray(if (tray == Tray.BUILD) Tray.NONE else Tray.BUILD)
            KeyEvent.KEYCODE_T -> openTray(if (tray == Tray.STORAGE) Tray.NONE else Tray.STORAGE)
            KeyEvent.KEYCODE_C -> toggleCraft()
            KeyEvent.KEYCODE_P -> toggleColony()
            KeyEvent.KEYCODE_L -> toggleLog()
            KeyEvent.KEYCODE_R -> roofBtn.performClick()
            KeyEvent.KEYCODE_G -> gasBtn.performClick()
            KeyEvent.KEYCODE_F5 -> { doManualSave(); toast(menuNote, if (menuNote == "Game saved.") Palette.GOOD else Palette.BAD) }
        }
        return true
    }

    @Deprecated("Deprecated in Java")
    @Suppress("DEPRECATION")
    override fun onBackPressed() {
        when {
            mainShowing() -> when {
                menuOpen -> closeMenu()
                newWorldCard.visibility == View.VISIBLE -> if (!creating) newWorldCard.visibility = View.GONE
                else -> if (!Platform.desktop) super.onBackPressed()
            }
            menuOpen && menuPage != MenuPage.MAIN -> showPage(MenuPage.MAIN)
            menuOpen -> closeMenu()
            guide.visibility == View.VISIBLE -> showGuide(guideSteps.size)
            newWorldCard.visibility == View.VISIBLE && ready -> newWorldCard.visibility = View.GONE
            caravan.root.visibility == View.VISIBLE -> toggleCaravan()
            craft.root.visibility == View.VISIBLE -> toggleCraft()
            colony.root.visibility == View.VISIBLE -> toggleColony()
            chronicle.root.visibility == View.VISIBLE -> toggleLog()
            tileCard.visibility == View.VISIBLE -> tileCard.visibility = View.GONE
            tray != Tray.NONE -> openTray(Tray.NONE)
            sheetOpen && !Platform.desktop -> setSheetOpen(false)     // a PC closes the panel in one go
            sheet.visibility == View.VISIBLE -> select(null)
            ready -> openMenu()
            else -> super.onBackPressed()
        }
    }
}
