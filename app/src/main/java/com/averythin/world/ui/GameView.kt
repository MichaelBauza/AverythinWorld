package com.averythin.world.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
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
import com.averythin.world.sim.AState
import com.averythin.world.sim.ActionType
import com.averythin.world.sim.Graves
import com.averythin.world.sim.Caravans
import com.averythin.world.sim.Decay
import com.averythin.world.sim.Animal
import com.averythin.world.sim.Cell
import com.averythin.world.sim.Levels
import com.averythin.world.sim.Tile
import com.averythin.world.sim.MIN_Z
import com.averythin.world.sim.GROUND
import com.averythin.world.sim.LEVEL_TILES
import com.averythin.world.sim.TICKS_PER_DAY
import com.averythin.world.sim.canDigDown
import com.averythin.world.sim.iz
import com.averythin.world.sim.onLevel
import com.averythin.world.sim.Species
import com.averythin.world.sim.Gear
import com.averythin.world.sim.Skill
import com.averythin.world.sim.ThingKind
import com.averythin.world.sim.CarryKind
import com.averythin.world.sim.Crop
import com.averythin.world.sim.Designation
import com.averythin.world.sim.Feature
import com.averythin.world.sim.Slot
import com.averythin.world.sim.Festival
import com.averythin.world.sim.Life
import com.averythin.world.sim.Zones
import com.averythin.world.sim.ZoneType
import com.averythin.world.sim.Care
import com.averythin.world.sim.ToolNeed
import com.averythin.world.sim.MAP_H
import com.averythin.world.sim.MAP_W
import com.averythin.world.sim.Person
import com.averythin.world.sim.Season
import com.averythin.world.sim.Structure
import com.averythin.world.sim.Terrain
import com.averythin.world.sim.Weather
import com.averythin.world.sim.World
import com.averythin.world.sim.canPlace
import com.averythin.world.sim.cancelBlueprint
import com.averythin.world.sim.idx
import com.averythin.world.sim.inMap
import com.averythin.world.sim.ix
import com.averythin.world.sim.iy
import com.averythin.world.sim.placeBlueprint
import com.averythin.world.sim.setStockpile
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

enum class Tool(val label: String, val icon: Icon, val hint: String) {
    SELECT("Select", Icon.SELECT, "Tap a person to see their life. Tap anything else to learn about it."),
    CHOP("Chop", Icon.AXE, "Drag over trees to mark them for chopping."),
    HARVEST("Harvest", Icon.BASKET, "Drag over berry bushes to mark them for harvest."),
    MINE("Mine", Icon.PICK, "Drag over boulders, rock, ore and soil to mark them for mining. Tunnel into mountains or underground."),
    DIG("Dig sand", Icon.SHOVEL, "Drag over sand to have it dug up for glassmaking."),
    HAUL("Haul", Icon.CRATE, "Drag over loose goods, bodies or carcasses to have them carried to storage first."),
    GRAVE("Dig grave", Icon.SPADE, "Drag over grass or dirt inside a cemetery zone to mark grave plots to dig."),
    DIG_DOWN("Dig down", Icon.DIG_DOWN, "Drag over floor or ground to dig stairs down to the level below. You are warned if water is near."),
    FIELD("Field", Icon.FIELD, "Drag over grass or dirt to lay out a field for the chosen crop."),
    UNFIELD("Clear field", Icon.REMOVE, "Drag over fields to plough them under."),
    REMOVE("Remove", Icon.REMOVE, "Drag over buildings to have them taken apart."),
    CANCEL("Cancel", Icon.CANCEL, "Drag to cancel marks and unbuilt plans."),
    BUILD("Build", Icon.HAMMER, ""),
    ROOM("Room", Icon.ROOM, "Drag a rectangle: walls, a door and a floor are planned for you."),
    ZONE_ADD("Storage", Icon.ZONE, "Drag to mark a storage area. People bring goods here."),
    ZONE_REMOVE("Unzone", Icon.ZONE_OFF, "Drag to remove storage."),
    ZONE_MEDICAL("Medical bay", Icon.ZONE, "Drag over floor to mark the medical bay (at least 2 × 2). Put beds in it: the badly hurt are carried here."),
    ZONE_GARBAGE("Garbage", Icon.ZONE, "Drag to mark where rubbish and spoiled goods are dumped."),
    ZONE_MORGUE("Morgue", Icon.ZONE, "Drag to mark where the dead are laid."),
    ZONE_CEMETERY("Cemetery", Icon.ZONE, "Drag over open ground to mark a cemetery. Then mark graves in it to be dug."),
    ZONE_DORM("Dorm", Icon.ZONE, "Drag over floor (at least 2 × 2) to mark a shared sleeping area. Put beds in it."),
    ZONE_ROOM("Private room", Icon.ZONE, "Drag over floor (at least 2 × 2) to mark a private room. Tap it afterwards to give it to a person or a family."),
    ZONE_CLEAR("Clear zone", Icon.ZONE_OFF, "Drag over medical, garbage, morgue, dorm and room zones to remove them.");

    val zone: ZoneType? get() = when (this) {
        ZONE_MEDICAL -> ZoneType.MEDICAL; ZONE_GARBAGE -> ZoneType.GARBAGE; ZONE_MORGUE -> ZoneType.MORGUE; ZONE_CEMETERY -> ZoneType.CEMETERY
        ZONE_DORM -> ZoneType.DORM; ZONE_ROOM -> ZoneType.ROOM; else -> null
    }
}

interface GameHost {
    val ready: Boolean
    val world: World
    var selectedId: Int
    var tool: Tool
    var buildKind: Structure
    var fieldCrop: Crop
    var followId: Int
    var viewLevel: Int
    val gameSpeed: Int
    val pixelArt: Boolean
    val showRoofs: Boolean
    val showGas: Boolean
    val frameAlpha: Float
    fun onLevelChanged()
    fun onFloodRisk(tiles: List<Int>, designation: Designation)
    fun onPersonTapped(p: Person?)
    fun onTileTapped(i: Int)
    fun onToast(text: String)
    /** What to paint when there is no world yet: the main menu's sky. */
    fun drawBackdrop(c: Canvas, w: Int, h: Int)
}

class GameView(context: Context, private val host: GameHost) : View(context) {
    private val lv: Int get() = host.viewLevel
    private var animClock = 0f
    /** Tiles being hit right now, and how far past the moment of impact each swing is (0..1). */
    private val hits = HashMap<Int, Float>()
    private var wkTile = -1
    private var wkPhase = 0f
    private val baseTile = context.dp(30f)
    var zoom = 1f
    var camX = MAP_W / 2f
    var camY = MAP_H / 2f
    private var velX = 0f
    private var velY = 0f
    private val tilePx get() = baseTile * zoom

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Fonts.bold; textAlign = Paint.Align.CENTER }
    private val rect = RectF()
    private val pa = PixelArt(paint)
    private var lowBmp: Bitmap? = null
    private var lowCanvas: Canvas? = null
    private val upPaint = Paint().apply { isFilterBitmap = false; isAntiAlias = false }
    private val upRect = RectF()
    var showThoughts = true
    private val lighting = Lighting()
    private val roofAlpha = HashMap<Int, Float>()
    private var roofT = 0L
    private var peekRoom = -1
    private var peekUntil = 0L
    private class Bubble { var text = ""; var start = 0L; var until = 0L; var nextPop = 0L }
    private val bubbles = HashMap<Int, Bubble>()
    private var lastPop = 0L
    private var bubbleCount = 0
    private val thoughtPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC); textAlign = Paint.Align.CENTER
    }
    private var orderMarkTile = -1
    private var orderMarkTime = 0L

    // Drag-to-place state
    private var dragStart = -1
    private var dragEnd = -1
    private var dragging = false
    private var multiTouch = false

    fun centerOn(x: Float, y: Float) { camX = x; camY = y; velX = 0f; velY = 0f; invalidate() }

    /** Called every frame: fling momentum and follow-cam. */
    fun step(dt: Float) {
        if (!host.ready) return
        if (host.gameSpeed > 0) animClock += dt * min(host.gameSpeed, 3)
        val f = host.world.person(host.followId)
        if (f != null) {
            camX += (f.x - camX) * min(1f, dt * 5f)
            camY += (f.y - camY) * min(1f, dt * 5f)
            if (f.z != host.viewLevel) { host.viewLevel = f.z; host.onLevelChanged() }
        } else if (keyX != 0f || keyY != 0f) {
            val v = context.dp(620f) / tilePx * dt
            camX += keyX * v; camY += keyY * v
            clampCam()
        } else if (abs(velX) + abs(velY) > 0.05f) {
            camX += velX * dt; camY += velY * dt
            val decay = 0.02f.pow(dt)
            velX *= decay; velY *= decay
            clampCam()
        }
    }

    // ------------------------------------------------------------------ input

    private var keyX = 0f
    private var keyY = 0f

    /** Which way held keys are pushing the camera, -1..1 each way. */
    fun keyPan(x: Float, y: Float) { keyX = x; keyY = y; if (x != 0f || y != 0f) { host.followId = -1; velX = 0f; velY = 0f } }

    /** Drag the map by a distance in pixels. */
    fun panBy(dx: Float, dy: Float) { camX -= dx / tilePx; camY -= dy / tilePx; velX = 0f; velY = 0f; host.followId = -1; clampCam(); invalidate() }

    /** Zoom while keeping the spot under (x, y) where it is. */
    fun zoomAt(x: Float, y: Float, factor: Float) {
        val wx = worldX(x); val wy = worldY(y)
        zoom = (zoom * factor).coerceIn(0.45f, 3f)
        if (host.followId < 0) { camX += wx - worldX(x); camY += wy - worldY(y); clampCam() }
        invalidate()
    }

    /** Mouse wheel. */
    override fun onGenericMotionEvent(e: MotionEvent): Boolean {
        if (e.actionMasked != MotionEvent.ACTION_SCROLL || !host.ready) return super.onGenericMotionEvent(e)
        zoomAt(e.x, e.y, 1.12f.pow(e.getAxisValue(MotionEvent.AXIS_VSCROLL)))
        return true
    }

    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        var lastFx = 0f; var lastFy = 0f
        override fun onScaleBegin(d: ScaleGestureDetector): Boolean { lastFx = d.focusX; lastFy = d.focusY; return true }
        override fun onScale(d: ScaleGestureDetector): Boolean {
            zoom = (zoom * d.scaleFactor).coerceIn(0.45f, 3f)
            camX -= (d.focusX - lastFx) / tilePx
            camY -= (d.focusY - lastFy) / tilePx
            lastFx = d.focusX; lastFy = d.focusY
            host.followId = -1
            clampCam(); invalidate(); return true
        }
    })

    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { velX = 0f; velY = 0f; return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean { if (host.tool == Tool.SELECT) tap(e.x, e.y); return true }
        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
            if (host.tool != Tool.SELECT || e2.pointerCount > 1 || scale.isInProgress) return true
            camX += dx / tilePx; camY += dy / tilePx
            host.followId = -1
            clampCam(); invalidate(); return true
        }
        override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
            if (host.tool != Tool.SELECT || e2.pointerCount > 1) return true
            velX = -vx / tilePx; velY = -vy / tilePx
            return true
        }
    })

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!host.ready) return true
        scale.onTouchEvent(e)
        if (host.tool == Tool.SELECT) { gestures.onTouchEvent(e); return true }
        // Tool modes: one finger places, two fingers pan and zoom.
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                multiTouch = false
                dragStart = screenToTile(e.x, e.y); dragEnd = dragStart; dragging = dragStart >= 0
            }
            MotionEvent.ACTION_POINTER_DOWN -> { multiTouch = true; dragging = false }
            MotionEvent.ACTION_MOVE -> if (dragging && !multiTouch) {
                val t = screenToTile(e.x, e.y)
                if (t >= 0) dragEnd = t
            }
            MotionEvent.ACTION_UP -> {
                if (dragging && !multiTouch && dragStart >= 0) commit(previewTiles())
                dragging = false; dragStart = -1; dragEnd = -1
            }
            MotionEvent.ACTION_CANCEL -> { dragging = false; dragStart = -1; dragEnd = -1 }
        }
        invalidate()
        return true
    }

    private fun clampCam() {
        camX = camX.coerceIn(0f, MAP_W.toFloat())
        camY = camY.coerceIn(0f, MAP_H.toFloat())
    }

    private fun worldX(sx: Float) = camX + (sx - width / 2f) / tilePx
    private fun worldY(sy: Float) = camY + (sy - height / 2f) / tilePx
    // While the pixel layer is drawn, tiles sit on whole art pixels: the camera is snapped to the pixel grid and the
    // leftover sub-pixel shift is applied when the finished image is placed on screen, so nothing swims while panning.
    private var layerOn = false
    private val doorAnim = HashMap<Int, Float>()
    private var frameDt = 0.016f
    private var lastFrameT = 0L
    /** Text and badges are drawn after the pixel layer is scaled up, so they stay sharp. */
    private val deferred = ArrayList<(Canvas) -> Unit>()
    private fun later(c: Canvas, op: (Canvas) -> Unit) { if (layerOn) deferred.add(op) else op(c) }
    private var lcx = 0f; private var lcy = 0f; private var lbx = 0f; private var lby = 0f
    private fun sx(wx: Float) = if (layerOn) (wx - lcx) * tilePx + lbx else (wx - camX) * tilePx + width / 2f
    private fun sy(wy: Float) = if (layerOn) (wy - lcy) * tilePx + lby else (wy - camY) * tilePx + height / 2f

    private fun screenToTile(x: Float, y: Float): Int {
        val tx = floor(worldX(x)).toInt(); val ty = floor(worldY(y)).toInt()
        return if (inMap(tx, ty)) idx(tx, ty, lv) else -1
    }

    private fun lineMode() = host.tool == Tool.BUILD && (host.buildKind == Structure.WALL_WOOD || host.buildKind == Structure.WALL_STONE)
    private fun singleMode() = host.tool == Tool.BUILD && !lineMode() && host.buildKind != Structure.FLOOR

    /** The tiles the current drag covers: a straight line for walls, one tile for furniture, else a rectangle. */
    private fun previewTiles(): List<Int> {
        if (dragStart < 0 || dragEnd < 0) return emptyList()
        val x0 = ix(dragStart); val y0 = iy(dragStart); val x1 = ix(dragEnd); val y1 = iy(dragEnd)
        if (singleMode()) return listOf(dragEnd)
        if (lineMode()) {
            val out = ArrayList<Int>()
            if (abs(x1 - x0) >= abs(y1 - y0)) for (x in min(x0, x1)..max(x0, x1)) out.add(idx(x, y0, lv))
            else for (y in min(y0, y1)..max(y0, y1)) out.add(idx(x0, y, lv))
            return out
        }
        val out = ArrayList<Int>()
        for (y in min(y0, y1)..max(y0, y1)) for (x in min(x0, x1)..max(x0, x1)) out.add(idx(x, y, lv))
        return out
    }

    private fun roomPlan(tiles: List<Int>): Map<Int, Structure> {
        if (tiles.isEmpty()) return emptyMap()
        val xs = tiles.map { ix(it) }; val ys = tiles.map { iy(it) }
        val x0 = xs.min(); val x1 = xs.max(); val y0 = ys.min(); val y1 = ys.max()
        if (x1 - x0 < 2 || y1 - y0 < 2) return emptyMap()
        val wall = if (host.buildKind == Structure.WALL_STONE) Structure.WALL_STONE else Structure.WALL_WOOD
        val doorX = (x0 + x1) / 2
        val w = host.world
        // Put the door on the side facing camp.
        val doorY = if (w.campY < y0) y0 else y1
        val plan = HashMap<Int, Structure>()
        for (y in y0..y1) for (x in x0..x1) {
            val edge = x == x0 || x == x1 || y == y0 || y == y1
            plan[idx(x, y, lv)] = when {
                edge && x == doorX && y == doorY -> Structure.DOOR
                edge -> wall
                else -> Structure.FLOOR
            }
        }
        return plan
    }

    private fun valid(i: Int): Boolean {
        val w = host.world; val t = w.tiles[i]
        return when (host.tool) {
            Tool.CHOP -> t.feature == Feature.TREE
            Tool.HARVEST -> t.feature == Feature.BUSH
            Tool.MINE -> t.feature == Feature.BOULDER || (t.cell.mineable && t.structure == null)
            Tool.DIG_DOWN -> w.canDigDown(i) == null
            Tool.GRAVE -> Graves.canMark(w, i)
            Tool.HAUL -> w.haulPending(i)
            Tool.DIG -> t.terrain == Terrain.SAND && t.cell == Cell.AIR && t.feature == Feature.NONE && t.structure == null && t.blueprint == null
            Tool.FIELD -> (t.terrain == Terrain.GRASS || t.terrain == Terrain.DIRT) && t.feature == Feature.NONE && t.structure == null &&
                t.blueprint == null && !t.floored && t.itemCount == 0 && t.thing < 0
            Tool.UNFIELD -> t.crop != null
            Tool.REMOVE -> t.structure != null || t.floored
            Tool.CANCEL -> t.designation != Designation.NONE || t.blueprint != null
            Tool.ZONE_ADD -> t.terrain.passable && t.structure?.blocks != true && !t.feature.blocks
            Tool.ZONE_REMOVE -> t.stockpile
            Tool.BUILD -> w.canPlace(i, host.buildKind) == null
            Tool.ROOM -> true
            Tool.ZONE_MEDICAL, Tool.ZONE_GARBAGE, Tool.ZONE_MORGUE, Tool.ZONE_CEMETERY, Tool.ZONE_DORM, Tool.ZONE_ROOM -> Zones.ok(w, i, host.tool.zone!!)
            Tool.ZONE_CLEAR -> t.zone != 0
            Tool.SELECT -> false
        }
    }

    private fun commit(tiles: List<Int>) {
        val w = host.world
        var n = 0
        when (host.tool) {
            Tool.HAUL -> {
                tiles.forEach { if (w.designate(it, Designation.HAUL)) n++ }
                if (n == 0) { host.onToast("Nothing there needs hauling."); return }
            }
            Tool.GRAVE -> {
                tiles.forEach { if (w.designate(it, Designation.GRAVE)) n++ }
                if (n == 0) { host.onToast("Graves go inside a cemetery zone, on open ground."); return }
            }
            Tool.CHOP -> tiles.forEach { if (w.designate(it, Designation.CHOP) && w.tiles[it].feature == Feature.TREE) n++ }
            Tool.HARVEST -> tiles.forEach { if (w.tiles[it].feature == Feature.BUSH && w.designate(it, Designation.HARVEST)) n++ }
            Tool.MINE, Tool.DIG_DOWN -> {
                val d = if (host.tool == Tool.MINE) Designation.MINE else Designation.DIG_DOWN
                val risky = ArrayList<Int>()
                var worst = 0
                for (it in tiles) {
                    val t = w.tiles[it]
                    val probe = if (d == Designation.DIG_DOWN) onLevel(it, iz(it) - 1) else it
                    val ok = if (d == Designation.MINE) (t.feature == Feature.BOULDER || (t.cell.mineable && t.structure == null)) else w.canDigDown(it) == null
                    if (!ok) continue
                    val risk = if (t.feature == Feature.BOULDER) 0 else Levels.waterRisk(w, probe)
                    if (risk >= 3 && !t.floodOk) { risky.add(it); continue }
                    if (w.designate(it, d)) { n++; worst = max(worst, risk) }
                }
                if (risky.isNotEmpty()) { host.onFloodRisk(risky, d); return }
                if (worst >= 1 && n > 0) host.onToast(Levels.riskText(worst))
            }
            Tool.DIG -> {
                tiles.forEach { if (w.designate(it, Designation.DIG)) n++ }
                if (n == 0 && tiles.isNotEmpty()) { host.onToast("Dig sand only works on bare sand. To dig a hole or stairs down, use Dig down."); return }
            }
            Tool.FIELD -> {
                tiles.forEach { if (w.setField(it, host.fieldCrop)) n++ }
                if (n > 0) host.onToast("Laid out $n ${host.fieldCrop.label.lowercase()} plot" + (if (n > 1) "s" else ""))
                else if (tiles.isNotEmpty()) host.onToast("Fields need open grass or dirt")
                return
            }
            Tool.UNFIELD -> tiles.forEach { if (w.tiles[it].crop != null && w.setField(it, null)) n++ }
            Tool.REMOVE -> tiles.forEach { if ((w.tiles[it].structure != null || w.tiles[it].floored) && w.designate(it, Designation.DECONSTRUCT)) n++ }
            Tool.CANCEL -> tiles.forEach {
                val t = w.tiles[it]
                if (t.designation != Designation.NONE || t.blueprint != null) n++
                t.designation = Designation.NONE
                w.cancelBlueprint(it)
            }
            Tool.ZONE_ADD -> tiles.forEach { if (!w.tiles[it].stockpile && w.setStockpile(it, true)) n++ }
            Tool.ZONE_REMOVE -> tiles.forEach { if (w.tiles[it].stockpile) { w.setStockpile(it, false); n++ } }
            Tool.BUILD -> {
                var wood = 0; var stone = 0
                tiles.forEach { if (w.placeBlueprint(it, host.buildKind)) { n++; wood += host.buildKind.wood; stone += host.buildKind.stone } }
                if (n > 0) host.onToast("Planned $n × ${host.buildKind.label.lowercase()}" + cost(wood, stone))
                else if (tiles.isNotEmpty()) host.onToast(w.canPlace(tiles.last(), host.buildKind) ?: "Can't build there")
                return
            }
            Tool.ROOM -> {
                val plan = roomPlan(tiles)
                if (plan.isEmpty()) { host.onToast("Drag a bigger rectangle (at least 3 × 3)"); return }
                var wood = 0; var stone = 0; var skipped = 0
                for ((i, s) in plan) {
                    if (w.tiles[i].structure == s || (s == Structure.FLOOR && w.tiles[i].floored)) continue
                    if (w.placeBlueprint(i, s)) { n++; wood += s.wood; stone += s.stone } else skipped++
                }
                host.onToast("Room planned" + cost(wood, stone) + if (skipped > 0) " · $skipped tiles blocked" else "")
                return
            }
            Tool.ZONE_MEDICAL, Tool.ZONE_GARBAGE, Tool.ZONE_MORGUE, Tool.ZONE_CEMETERY, Tool.ZONE_DORM, Tool.ZONE_ROOM -> {
                val z = host.tool.zone!!
                val err = Zones.paint(w, tiles, z)
                if (err != null) host.onToast(err)
                else {
                    host.onToast("${z.label} marked")
                    if (z == ZoneType.ROOM) tiles.firstOrNull { w.tiles[it].zone == z.ordinal }?.let { host.onTileTapped(it) }
                }
                return
            }
            Tool.ZONE_CLEAR -> {
                val k = Zones.clear(w, tiles)
                if (k > 0) host.onToast("Zone cleared")
                return
            }
            Tool.SELECT -> {}
        }
        if (n == 0 && tiles.size == 1) host.onTileTapped(tiles[0])
    }

    private fun cost(wood: Int, stone: Int): String {
        val parts = ArrayList<String>()
        if (wood > 0) parts.add("$wood wood")
        if (stone > 0) parts.add("$stone stone")
        return if (parts.isEmpty()) "" else " · needs " + parts.joinToString(" + ")
    }

    private fun tap(x: Float, y: Float) {
        val t = screenToTile(x, y)
        if (t >= 0 && host.world.tiles[t].room >= 0) { peekRoom = host.world.tiles[t].room; peekUntil = SystemClock.uptimeMillis() + 7000L }
        val wx = worldX(x); val wy = worldY(y)
        val hit = host.world.people.filter { it.z == lv }.minByOrNull { hypot(it.x - wx, it.y - (wy + 0.15f)) }
        if (hit != null && hypot(hit.x - wx, hit.y - (wy + 0.15f)) < 0.75f) { host.onPersonTapped(hit); return }
        val beast = if (lv == 0) host.world.animals.minByOrNull { hypot(it.x - wx, it.y - wy) } else null
        if (beast != null && hypot(beast.x - wx, beast.y - wy) < 0.8f) { host.onTileTapped(beast.tile); invalidate(); return }
        val sel = host.world.person(host.selectedId)
        if (sel != null && t >= 0) {
            host.world.orderPerson(sel, t)
            orderMarkTile = t; orderMarkTime = SystemClock.uptimeMillis()
        } else if (t >= 0) host.onTileTapped(t)
        invalidate()
    }

    // ------------------------------------------------------------------ drawing

    private fun hash(i: Int): Int { var h = i * 0x27d4eb2d; h = h xor (h ushr 15); return h }

    private fun cellColor(c: Cell, i: Int): Int {
        val j = (hash(i) and 7) - 3
        fun sh(base: Int): Int {
            val r = ((base shr 16) and 255) + j; val g = ((base shr 8) and 255) + j; val b = (base and 255) + j
            return Color.rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255))
        }
        return when (c) {
            Cell.ROCK, Cell.IRON_ORE, Cell.COAL, Cell.GEMS -> sh(0x62666E)
            Cell.DIRT -> sh(0x6E5539)
            Cell.SAND -> sh(0xC9B67F)
            Cell.WATER -> 0xFF2F5F94.toInt()
            Cell.OPEN -> sh(0x40392F)
            Cell.AIR -> 0xFF26303A.toInt()
        }
    }

    /** One map cell of the viewed level: ground on the surface, rock and ore inside mountains, cavities, water, or open air. */
    private fun drawCell(c: Canvas, w: World, t: Tile, i: Int, x: Int, y: Int, l: Float, tp: Float, ts: Float, now: Long, season: Season) {
        val cell = t.cell
        if (cell == Cell.AIR) {
            if (t.terrain != Terrain.AIR) {
                paint.color = terrainColor(t.terrain, i, season)
                c.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
                pa.ground(c, t.terrain, season, i, l, tp, ts, now)
                return
            }
            // Open air: a faint view of whatever lies one level down.
            paint.color = if (lv > 0) 0xFF2B3B4B.toInt() else 0xFF1B2128.toInt()
            c.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
            if (lv > MIN_Z) {
                val b = w.tiles[idx(x, y, lv - 1)]
                val col = if (b.cell != Cell.AIR) cellColor(b.cell, i) else if (b.terrain != Terrain.AIR) terrainColor(b.terrain, i, season) else 0
                if (col != 0) { paint.color = (0x66 shl 24) or (col and 0xFFFFFF); c.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint) }
            }
            return
        }
        paint.color = cellColor(cell, i)
        c.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
        pa.rockCell(c, cell, season, i, l, tp, ts, now)
        if (cell.solid) {
            // A lit edge on the side that faces an open cell, so tunnels read as cut into the rock.
            if (inMap(x, y + 1) && !w.tiles[idx(x, y + 1, lv)].cell.solid) { paint.color = 0x55000000; c.drawRect(l, tp + ts * 0.86f, l + ts + 1, tp + ts + 1, paint) }
            if (inMap(x, y - 1) && !w.tiles[idx(x, y - 1, lv)].cell.solid) { paint.color = 0x22FFFFFF; c.drawRect(l, tp, l + ts + 1, tp + ts * 0.08f, paint) }
        }
    }

    /** Tracked dirt, blood, puddles and flames on a tile. */
    private fun drawGrime(c: Canvas, t: Tile, i: Int, l: Float, tp: Float, ts: Float, now: Long) {
        val np = pa.grid(ts)
        if (t.filth > 0.05f && (t.room >= 0 || t.floored)) {
            paint.color = ((t.filth * 70f).toInt().coerceIn(0, 110) shl 24) or 0x5A4630
            c.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
            val n = 3 + (t.filth * 10f).toInt()
            for (k in 0 until n) { val g = pa.hs(i * 31 + k * 7); pa.px(c, l, tp, g % np, (g ushr 8) % np, 0x884A3822.toInt(), if (k % 3 == 0) 2 else 1, 1) }
        }
        if (t.wet > 0.05f) {
            val col = when (t.liquid) {
                com.averythin.world.sim.Liquid.ALE -> 0x88D9962B.toInt()
                com.averythin.world.sim.Liquid.LAUDANUM -> 0x88402010.toInt()
                else -> 0x663F8FD6.toInt()
            }
            val r = ts * (0.18f + 0.24f * t.wet)
            pa.ellipse(c, l + ts * 0.5f + ((pa.hs(i) % 5) - 2) * ts * 0.03f, tp + ts * 0.55f, r, r * 0.8f, col)
            pa.ellipse(c, l + ts * 0.42f, tp + ts * 0.48f, r * 0.3f, r * 0.2f, 0x55FFFFFF)
        }
        if (t.gore > 0.05f) {
            val a = (90 + t.gore * 140f).toInt().coerceIn(0, 230)
            val n = 2 + (t.gore * 7f).toInt()
            for (k in 0 until n) {
                val g = pa.hs(i * 17 + k * 5)
                pa.px(c, l, tp, g % np, (g ushr 8) % np, (a shl 24) or 0x8B1A1A, if (k % 2 == 0) 2 else 1, if (k % 3 == 0) 2 else 1)
            }
        }
        if (t.fire > 0) {
            drawPuffs(c, l + ts * 0.5f, tp + ts * 0.4f, ts, now, i, 1f)
            val cx = l + ts * 0.5f; val cy = tp + ts * 0.6f
            for (k in 0 until 3) {
                val f = 1f + 0.25f * kotlin.math.sin(now / 80.0 + i * 3 + k * 2).toFloat()
                paint.color = 0xFFF2994A.toInt(); c.drawCircle(cx + (k - 1) * ts * 0.22f, cy - ts * 0.06f * k, ts * 0.17f * f, paint)
                paint.color = 0xFFFFD166.toInt(); c.drawCircle(cx + (k - 1) * ts * 0.22f, cy - ts * 0.06f * k + ts * 0.02f, ts * 0.09f * f, paint)
            }
        }
    }

    private fun terrainColor(t: Terrain, i: Int, season: Season): Int {
        val v = (hash(i) and 0x7) - 4
        val base = when (t) {
            Terrain.GRASS -> when (season) {
                Season.WINTER -> 0xFFC3CCCB.toInt()
                Season.AUTUMN -> 0xFF8A8F45.toInt()
                Season.SUMMER -> 0xFF6E9E48.toInt()
                Season.SPRING -> 0xFF63974A.toInt()
            }
            Terrain.DIRT -> 0xFF8E7150.toInt()
            Terrain.SAND -> 0xFFD9C893.toInt()
            Terrain.WATER -> 0xFF3F74AD.toInt()
            Terrain.ROCKY -> 0xFF8D8D85.toInt()
            Terrain.AIR -> 0xFF26303A.toInt()
        }
        return Color.rgb((Color.red(base) + v).coerceIn(0, 255), (Color.green(base) + v).coerceIn(0, 255), (Color.blue(base) + v).coerceIn(0, 255))
    }

    override fun onDraw(screen: Canvas) {
        if (!host.ready) { host.drawBackdrop(screen, width, height); invalidate(); return }
        val w = host.world
        val ts = tilePx
        // The world itself is drawn small and scaled up without smoothing, so every pixel is a crisp block.
        var canvas: Canvas = screen
        val pixelMode = host.pixelArt
        var pk = 1f
        var shiftX = 0f; var shiftY = 0f
        var lw = 0; var lh = 0
        if (pixelMode) {
            // Whole art pixels per tile, so a tile is always the same crisp grid.
            val n = (ts / 3f).toInt().coerceIn(8, 20)
            pk = ts / n
            lw = kotlin.math.ceil(width / pk).toInt() + 4; lh = kotlin.math.ceil(height / pk).toInt() + 4
            lcx = Math.round(camX * n) / n.toFloat(); lcy = Math.round(camY * n) / n.toFloat()
            lbx = (kotlin.math.floor(width / 2f / pk) + 2f) * pk; lby = (kotlin.math.floor(height / 2f / pk) + 2f) * pk
            shiftX = (lcx - camX) * ts + width / 2f - lbx; shiftY = (lcy - camY) * ts + height / 2f - lby
            val old = lowBmp
            if (old == null || old.width != lw || old.height != lh) {
                old?.recycle()
                val nb = Bitmap.createBitmap(lw, lh, Bitmap.Config.ARGB_8888)
                lowBmp = nb; lowCanvas = Canvas(nb)
            }
            canvas = lowCanvas!!
            canvas.save(); canvas.scale(1f / pk, 1f / pk)
            layerOn = true
            paint.isAntiAlias = false
            Icons.crisp(true)
        }
        pa.u = pk
        canvas.drawColor(0xFF1A1E23.toInt())
        val margin = if (pixelMode) 1 else 0
        val x0 = max(0, floor(worldX(0f)).toInt() - margin); val x1 = min(MAP_W - 1, floor(worldX(width.toFloat())).toInt() + margin)
        val y0 = max(0, floor(worldY(0f)).toInt() - margin); val y1 = min(MAP_H - 1, floor(worldY(height.toFloat())).toInt() + margin)
        val now = SystemClock.uptimeMillis()
        frameDt = if (lastFrameT == 0L) 0.016f else ((now - lastFrameT) / 1000f).coerceIn(0f, 0.1f)
        lastFrameT = now
        val season = w.season
        val buildView = host.tool == Tool.BUILD || host.tool == Tool.ROOM || host.tool == Tool.REMOVE

        // Ground, rock, water and floors on the level being viewed
        lighting.level = lv
        for (y in y0..y1) for (x in x0..x1) {
            val i = idx(x, y, lv); val t = w.tiles[i]
            val l = sx(x.toFloat()); val tp = sy(y.toFloat())
            drawCell(canvas, w, t, i, x, y, l, tp, ts, now, season)
            if (t.floored) {
                paint.color = 0xFFC4925C.toInt(); canvas.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
                pa.planks(canvas, i, l, tp, ts)
            }
            if (t.grimy) drawGrime(canvas, t, i, l, tp, ts, now)
            val m = w.moist[i].toInt()
            if (m > 0 && !t.water && t.cell != Cell.WATER) {
                paint.color = ((m * 13) shl 24) or 0x2F7FD8
                canvas.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
            }
            if (t.water) {
                paint.color = 0xB03F74AD.toInt()
                canvas.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
                pa.water(canvas, i, l, tp, ts, now)
            }
            t.crop?.let { drawField(canvas, it, t.cropGrowth, l, tp, ts, season, i) }
            if (t.stockpile) {
                paint.color = 0x22FFE08A
                canvas.drawRect(l + ts * 0.04f, tp + ts * 0.04f, l + ts * 0.96f, tp + ts * 0.96f, paint)
                pa.border(canvas, l, tp, ts, 1, 0x66FFE08A)
            }
            if (t.zone != 0) {
                val zt = Zones.typeOf(t)
                val col = zt.colour and 0xFFFFFF
                paint.color = 0x3A000000 or col
                canvas.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
                pa.border(canvas, l, tp, ts, 1, 0x99000000.toInt() or col)
            }
        }
        // Room overlay while building
        if (buildView) for (y in y0..y1) for (x in x0..x1) {
            val room = w.rooms[w.tiles[idx(x, y, lv)].room] ?: continue
            paint.color = when (room.quality) { "Awful" -> 0x30E05A4F; "Dull" -> 0x30E8C547; "Decent" -> 0x306CCB5F; else -> 0x305FD3C4 }
            canvas.drawRect(sx(x.toFloat()), sy(y.toFloat()), sx(x + 1f), sy(y + 1f), paint)
        }

        // Shadows of the sun and moon fall on the ground, under everything standing on it.
        if (pixelMode) {
            val vw = lw * pk; val vh = lh * pk
            lighting.drawSkyShadows(canvas, w, lcx - (lbx - vw / 2f) / ts, lcy - (lby - vh / 2f) / ts, ts, vw, vh, host.frameAlpha)
        } else lighting.drawSkyShadows(canvas, w, camX, camY, ts, width.toFloat(), height.toFloat(), host.frameAlpha)

        // Who is hitting what, for the shakes and flying chips: only work that is really under way.
        hits.clear()
        for (p in w.people) {
            if (p.z != lv || p.body.dead || p.body.downed) continue
            if (!workOf(w, p, host.frameAlpha)) continue
            val ty = p.action?.type
            if (ty != ActionType.CHOP && ty != ActionType.MINE && ty != ActionType.DIG) continue
            hits[wkTile] = (wkPhase - Anim.IMPACT + 1f) % 1f
        }

        // Features, structures, items, marks
        for (y in y0..y1) for (x in x0..x1) {
            val i = idx(x, y, lv); val t = w.tiles[i]
            val cx = sx(x + 0.5f); val cy = sy(y + 0.5f)
            val hitT = if (hits.isEmpty()) -1f else (hits[i] ?: -1f)
            val shaking = hitT >= 0f && (t.feature == Feature.TREE || t.feature == Feature.BOULDER || t.feature == Feature.BUSH)
            if (shaking) {
                val amp = kotlin.math.exp(-hitT * 4.5f) * sin(hitT * 38f)
                canvas.save()
                if (t.feature == Feature.TREE) { canvas.translate(amp * ts * 0.05f, 0f); canvas.rotate(amp * 5f, cx, cy + ts * 0.35f) }
                else canvas.translate(amp * ts * 0.05f, -kotlin.math.abs(amp) * ts * 0.02f)
            }
            w.graves?.get(i)?.let { g -> drawGrave(canvas, w, g, cx, cy, ts, now) }
            if (t.corpse != 0) Care.anyPerson(w, t.corpse - 1)?.let { dead ->
                val st = Decay.bodyStage(w, i)
                paint.color = 0x44000000
                rect.set(cx - ts * 0.34f, cy + ts * 0.02f, cx + ts * 0.34f, cy + ts * 0.2f); canvas.drawOval(rect, paint)
                if (st >= 3) drawBones(canvas, cx, cy, ts * 0.8f, false)
                else {
                    Figure.drawLying(canvas, dead, paint, cx, cy - ts * 0.04f, ts, Life.hairShade(dead))
                    if (st >= 1) {
                        paint.color = if (st == 1) 0x3A8FA05A else 0x66586B2E
                        rect.set(cx - ts * 0.34f, cy - ts * 0.14f, cx + ts * 0.34f, cy + ts * 0.1f); canvas.drawOval(rect, paint)
                    }
                    if (st >= 2) { text.textSize = ts * 0.22f; text.color = 0xFF9DB05A.toInt(); canvas.drawText("~", cx - ts * 0.05f, cy - ts * 0.2f - ((now / 400) % 3) * ts * 0.03f, text) }
                }
                text.textSize = ts * 0.26f; text.color = 0xFFBFC7D1.toInt()
                canvas.drawText("✝", cx + ts * 0.28f, cy - ts * 0.18f, text)
            }
            when (t.feature) {
                Feature.TREE -> drawTree(canvas, cx, cy, ts, season, i)
                Feature.BUSH -> {
                    val base = if (season == Season.WINTER) 0xFF5D6B55.toInt() else 0xFF3E7A35.toInt()
                    val u = pa.u
                    pa.ellipse(canvas, cx, cy + u, ts * 0.34f, ts * 0.3f, pa.shade(base, 0.7f))
                    pa.ellipse(canvas, cx, cy, ts * 0.33f, ts * 0.29f, base)
                    pa.ellipse(canvas, cx - ts * 0.09f, cy - ts * 0.09f, ts * 0.12f, ts * 0.09f, 0x2EFFFFFF)
                    for (k in 0 until 4) { val g = pa.hs(i * 7 + k); pa.dot(canvas, cx - ts * 0.22f + (g % 9) * ts * 0.05f, cy - ts * 0.18f + ((g ushr 8) % 7) * ts * 0.05f, if (k % 2 == 0) 0x30000000 else 0x24FFFFFF) }
                    if (t.berries > 0) {
                        for (k in 0 until t.berries) {
                            val a = k * 2.1f
                            val bx = cx + kotlin.math.cos(a) * ts * 0.17f; val by = cy + sin(a) * ts * 0.17f
                            pa.dot(canvas, bx, by, 0xFFE04563.toInt(), 1, 1)
                            pa.dot(canvas, bx, by - u, 0xFFFF9AAE.toInt(), 1, 1)
                        }
                    }
                }
                Feature.BOULDER -> {
                    val u = pa.u
                    pa.ellipse(canvas, cx, cy + ts * 0.05f, ts * 0.4f, ts * 0.31f, 0xFF4F4F4B.toInt())
                    pa.ellipse(canvas, cx, cy, ts * 0.38f, ts * 0.29f, 0xFF6F6F6A.toInt())
                    pa.ellipse(canvas, cx - ts * 0.1f, cy - ts * 0.1f, ts * 0.17f, ts * 0.1f, 0x30FFFFFF)
                    pa.dot(canvas, cx + ts * 0.1f, cy - ts * 0.05f, 0x44000000, 3, 1); pa.dot(canvas, cx + ts * 0.1f + u * 2, cy - ts * 0.05f + u, 0x44000000, 1, 2)
                    pa.dot(canvas, cx - ts * 0.2f, cy + ts * 0.1f, 0x30000000, 2, 1)
                    if (t.vein) {
                        pa.dot(canvas, cx + ts * 0.14f, cy + ts * 0.05f, 0xFFE0A458.toInt(), 2, 2)
                        pa.dot(canvas, cx - ts * 0.05f, cy + ts * 0.17f, 0xFFE0A458.toInt(), 2, 1)
                        pa.dot(canvas, cx + ts * 0.2f, cy - ts * 0.12f, 0xFFF6D28B.toInt(), 1, 1)
                    }
                }
                Feature.CAMPFIRE -> { drawFire(canvas, cx, cy, ts, w.fireLit, now); if (w.fireLit) drawPuffs(canvas, cx, cy - ts * 0.2f, ts, now, i, 0.7f) }
                Feature.NONE -> {}
            }
            if (shaking) canvas.restore()
            t.structure?.let { drawStructure(canvas, w, i, it, cx, cy, ts, now) }
            if (t.structure == Structure.HEARTH) drawPuffs(canvas, cx, cy - ts * 0.2f, ts, now, i, 0.55f)
            if (t.itemCount > 0) drawStack(canvas, t.item, t.itemCount, cx, cy, ts)
            if (t.thing >= 0 && t.structure != Structure.CRATE) w.things[t.thing]?.let { drawThing(canvas, it, cx, cy, ts) }
            t.blueprint?.let { bp ->
                paint.color = 0x553FA9F5
                rect.set(cx - ts * 0.45f, cy - ts * 0.45f, cx + ts * 0.45f, cy + ts * 0.45f)
                canvas.drawRoundRect(rect, ts * 0.12f, ts * 0.12f, paint)
                Icons.draw(canvas, Icon.forStructure(bp), cx, cy, ts * 0.6f, Color.WHITE)
                paint.color = 0x553FA9F5
                if (t.buildProgress > 0f) {
                    paint.color = 0xFF3FA9F5.toInt()
                    canvas.drawRect(cx - ts * 0.4f, cy + ts * 0.34f, cx - ts * 0.4f + ts * 0.8f * t.buildProgress, cy + ts * 0.42f, paint)
                }
            }
            if (t.designation != Designation.NONE) {
                paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.06f
                paint.color = when (t.designation) {
                    Designation.CHOP -> 0xFFFFB347.toInt()
                    Designation.HARVEST -> 0xFFFF6B8A.toInt()
                    Designation.DECONSTRUCT -> 0xFFE05A4F.toInt()
                    Designation.DIG -> 0xFFE3D197.toInt()
                    Designation.DIG_DOWN -> 0xFFB58AF0.toInt()
                    Designation.GRAVE -> 0xFF8FB58A.toInt()
                    Designation.HAUL -> 0xFFE8C46A.toInt()
                    else -> 0xFF9AD0FF.toInt()
                }
                rect.set(cx - ts * 0.42f, cy - ts * 0.42f, cx + ts * 0.42f, cy + ts * 0.42f)
                canvas.drawRoundRect(rect, ts * 0.15f, ts * 0.15f, paint)
                paint.style = Paint.Style.FILL
                if (t.designation == Designation.DIG_DOWN) Icons.draw(canvas, Icon.DIG_DOWN, cx, cy, ts * 0.5f, 0xFFD9C2FF.toInt())
                if (t.designation == Designation.HAUL) Icons.draw(canvas, Icon.CRATE, cx, cy, ts * 0.45f, 0xFFFFE9B0.toInt())
                if (t.designation == Designation.GRAVE) Icons.draw(canvas, Icon.SPADE, cx, cy, ts * 0.5f, 0xFFCFE8CB.toInt())
            }
        }

        // Chips of wood, stone and leaf fly off whatever was just struck.
        for ((i, k) in hits) {
            if (k > 0.35f) continue
            val t = w.tiles[i]
            val cx = sx(ix(i) + 0.5f); val cy = sy(iy(i) + 0.5f)
            val col = when { t.feature == Feature.TREE -> 0xFF7A5A3A.toInt(); t.cell == Cell.IRON_ORE -> 0xFFD08A4E.toInt(); t.cell == Cell.COAL -> 0xFF202428.toInt(); t.cell == Cell.GEMS -> 0xFF6BE0F2.toInt(); t.cell.solid -> 0xFFB5B8BE.toInt(); else -> 0xFFB5B8BE.toInt() }
            val fade = ((1f - k / 0.35f) * 230f).toInt().coerceIn(0, 255)
            for (n in 0 until 4) {
                val hh = hash(i * 7 + n * 13 + (w.tick / 8).toInt())
                val ang = ((hh and 255) / 255f) * 6.283f
                val dist = k * ts * 1.1f
                val px = cx + cos(ang) * dist
                val py = cy + sin(ang) * dist * 0.6f - ts * 0.1f + k * k * ts * 1.6f
                paint.color = (fade shl 24) or (col and 0xFFFFFF)
                canvas.drawRect(px - ts * 0.03f, py - ts * 0.03f, px + ts * 0.03f, py + ts * 0.03f, paint)
                if (t.feature == Feature.TREE && n % 2 == 0) {
                    paint.color = (fade shl 24) or 0x4F9A3F
                    canvas.drawCircle(px, py - ts * 0.2f, ts * 0.03f, paint)
                }
            }
            if (t.cell.solid) {
                paint.color = ((1f - k / 0.35f) * 70f).toInt().coerceIn(0, 255) shl 24 or 0xFFFFFF
                canvas.drawRect(sx(ix(i).toFloat()), sy(iy(i).toFloat()), sx(ix(i) + 1f), sy(iy(i) + 1f), paint)
            }
        }

        for (p in w.dead) {
            if (p.z != lv) continue
            val cx = sx(p.x); val cy = sy(p.y)
            if (cx < -ts || cx > width + ts || cy < -ts || cy > height + ts) continue
            paint.color = 0xFF555555.toInt()
            rect.set(cx - ts * 0.35f, cy - ts * 0.1f, cx + ts * 0.25f, cy + ts * 0.15f)
            canvas.drawRoundRect(rect, ts * 0.1f, ts * 0.1f, paint)
            paint.color = 0xFF9A9A9A.toInt()
            canvas.drawCircle(cx + ts * 0.32f, cy + ts * 0.02f, ts * 0.12f, paint)
        }

        val levelBase = (lv + GROUND) * LEVEL_TILES
        for (i in levelBase until levelBase + LEVEL_TILES) {
            val cc = w.tiles[i].carcass ?: continue
            val cx = sx(ix(i) + 0.5f); val cy = sy(iy(i) + 0.5f)
            if (cx < -ts || cx > width + ts || cy < -ts || cy > height + ts) continue
            drawCarcass(canvas, cc.species, cx, cy, ts, Decay.carcassStage(w, cc))
        }
        val alpha = host.frameAlpha
        if (lv == 0) for (a in w.animals) drawAnimal(canvas, a, alpha, ts)
        drawFestivalSpot(canvas, w, lv, ts)
        for (p in w.people) if (p.z == lv) drawPerson(canvas, w, p, alpha, p.id == host.selectedId, ts)
        drawGhosts(canvas, w, lv, ts, now)

        updateRoofs(w, now, buildView)
        if (lv >= 0 && host.showRoofs) drawRoofs(canvas, w, x0, y0, x1, y1, ts)
        drawAir(canvas, w, lv, ts)
        if (pixelMode) {
            canvas.restore()
            val bmp = lowBmp!!
            upRect.set(shiftX, shiftY, shiftX + bmp.width * pk, shiftY + bmp.height * pk)
            screen.drawBitmap(bmp, null, upRect, upPaint)
            canvas = screen
            layerOn = false
            paint.isAntiAlias = true
            Icons.crisp(false)
            if (deferred.isNotEmpty()) {
                screen.save(); screen.translate(shiftX, shiftY)
                for (op in deferred) op(screen)
                screen.restore()
                deferred.clear()
            }
        }
        run {
            val ff = w.festival
            val key = if (ff != null && w.tick >= ff.startTick) ff.startTick else -1L
            if (key != festShown) {
                val msg = if (key >= 0 && ff != null) "The ${ff.name} begins at the camp." else if (festShown >= 0) "The celebration is over." else null
                if (msg != null) post { host.onToast(msg) }
                festShown = key
            }
        }
        // Room labels while building
        if (buildView && zoom > 0.6f) for (room in w.rooms.values) {
            val cxT = room.tiles.map { ix(it) }.average().toFloat() + 0.5f
            val cyT = room.tiles.map { iy(it) }.average().toFloat() + 0.5f
            text.textSize = max(context.dp(10f), ts * 0.32f)
            text.color = 0xEEFFFFFF.toInt()
            canvas.drawText("${room.role} · ${room.quality}", sx(cxT), sy(cyT), text)
        }

        // Drag preview
        if (dragging && dragStart >= 0) {
            val tiles = previewTiles()
            if (host.tool == Tool.ROOM) {
                for ((i, s) in roomPlan(tiles)) {
                    val cx = sx(ix(i) + 0.5f); val cy = sy(iy(i) + 0.5f)
                    paint.color = if (w.canPlace(i, s) == null || w.tiles[i].structure == s) 0x6640C080 else 0x66E05A4F
                    canvas.drawRect(cx - ts / 2, cy - ts / 2, cx + ts / 2, cy + ts / 2, paint)
                    if (!s.isFloor) Icons.draw(canvas, Icon.forStructure(s), cx, cy, ts * 0.55f, Color.WHITE)
                }
            } else for (i in tiles) {
                val cx = sx(ix(i) + 0.5f); val cy = sy(iy(i) + 0.5f)
                paint.color = if (valid(i)) 0x6640C080 else 0x40E05A4F
                canvas.drawRect(cx - ts / 2, cy - ts / 2, cx + ts / 2, cy + ts / 2, paint)
                if (host.tool == Tool.BUILD && valid(i)) Icons.draw(canvas, Icon.forStructure(host.buildKind), cx, cy, ts * 0.55f, Color.WHITE)
            }
            if (tiles.size > 1) {
                text.textSize = context.dp(13f); text.color = Color.WHITE
                val last = tiles.last()
                canvas.drawText("${tiles.size}", sx(ix(last) + 0.5f), sy(iy(last) - 0.3f), text)
            }
        }

        // Order marker
        if (orderMarkTile >= 0 && iz(orderMarkTile) == lv && now - orderMarkTime < 900) {
            val k = (now - orderMarkTime) / 900f
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.08f
            paint.color = Color.argb(((1 - k) * 255).toInt(), 255, 220, 90)
            canvas.drawCircle(sx(ix(orderMarkTile) + 0.5f), sy(iy(orderMarkTile) + 0.5f), ts * (0.2f + 0.4f * k), paint)
            paint.style = Paint.Style.FILL
        }

        // Selected person's path
        val sel = w.person(host.selectedId)
        val path = sel?.path
        if (sel != null && path != null && sel.pathPos < path.size && sel.z == lv) {
            paint.color = 0x99FFE08A.toInt()
            var px = sx(sel.x); var py = sy(sel.y)
            for (k in sel.pathPos until path.size) {
                if (iz(path[k]) != lv) break
                val nx = sx(ix(path[k]) + 0.5f); val ny = sy(iy(path[k]) + 0.5f)
                canvas.drawCircle(nx, ny, ts * 0.045f, paint)
                px = nx; py = ny
            }
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.04f
            canvas.drawCircle(px, py, ts * 0.25f, paint)
            paint.style = Paint.Style.FILL
        }

        lighting.update(w, now, alpha, { id -> roofAlpha[id] ?: 1f })
        lighting.draw(canvas, w, sx(0f), sy(0f), sx(MAP_W.toFloat()), sy(MAP_H.toFloat()), width.toFloat(), height.toFloat())
        if (lv >= 0) drawWeather(canvas, w, now)
        bubbleCount = 0
        if (showThoughts && zoom >= 0.5f) {
            for (p in w.people) if (p.id != host.selectedId && p.z == lv) drawThought(canvas, w, p, alpha, false, ts, now)
            w.person(host.selectedId)?.let { if (it.z == lv) drawThought(canvas, w, it, alpha, true, ts, now) }
            if (bubbles.size > w.people.size + 8) bubbles.keys.retainAll(w.people.map { it.id }.toSet())
        }
        drawWorkBars(canvas, w, lv, ts)
        drawFloaters(canvas, w, ts)
    }

    /** A thin bar above whatever someone is working on: the table they research, craft or cook at, the tree, the rock, the build. */
    private fun drawWorkBars(c: Canvas, w: World, lv: Int, ts: Float) {
        if (zoom < 0.5f) return
        val bh = max(context.dp(4f), ts * 0.1f)
        val bw = ts * 0.86f
        val seen = HashSet<Int>()
        for (p in w.people) {
            if (p.z != lv || p.body.dead) continue
            val a = p.action ?: continue
            val f = com.averythin.world.sim.Progress.of(w, p) ?: continue
            val onTile = a.type != com.averythin.world.sim.ActionType.TREAT && a.target >= 0 && iz(a.target) == lv
            val key = if (onTile) a.target else -1 - p.id
            if (!seen.add(key)) continue
            val cx = if (onTile) sx(ix(a.target) + 0.5f) else sx(p.x)
            val top = (if (onTile) sy(iy(a.target).toFloat()) - bh * 1.6f else sy(p.y) - ts * 0.75f)
            val col = when (a.type) {
                com.averythin.world.sim.ActionType.RESEARCH -> 0xFF7FD4FF.toInt()
                com.averythin.world.sim.ActionType.CRAFT, com.averythin.world.sim.ActionType.COOK -> 0xFFFFC857.toInt()
                com.averythin.world.sim.ActionType.BUILD -> 0xFF9AD66B.toInt()
                else -> 0xFFF2994A.toInt()
            }
            rect.set(cx - bw / 2f - 1f, top - 1f, cx + bw / 2f + 1f, top + bh + 1f)
            paint.color = 0xAA000000.toInt(); c.drawRoundRect(rect, bh, bh, paint)
            rect.set(cx - bw / 2f, top, cx - bw / 2f + bw * f.coerceIn(0.03f, 1f), top + bh)
            paint.color = col; c.drawRoundRect(rect, bh / 2f, bh / 2f, paint)
            if (a.type == com.averythin.world.sim.ActionType.RESEARCH && zoom >= 0.8f) {
                val name = com.averythin.world.sim.Research.current(w)?.label ?: ""
                text.textSize = max(context.dp(9f), ts * 0.26f)
                text.color = 0xFFFFFFFF.toInt()
                c.drawText("$name ${(f * 100).toInt()}%", cx, top - bh * 0.5f, text)
            }
        }
        // Jobs someone walked away from keep their progress: a dim bar shows how far along they are.
        w.workSaved?.values?.let { saved ->
            for (s in saved) {
                if (iz(s.tile) != lv || s.f < 0.03f || w.tick - s.tick > 2L * TICKS_PER_DAY || s.tile in seen) continue
                if (w.people.any { it.action?.target == s.tile && it.action?.type == s.type }) continue
                val cx = sx(ix(s.tile) + 0.5f)
                val top = sy(iy(s.tile).toFloat()) - bh * 1.6f
                if (cx < -ts || cx > width + ts || top < -ts || top > height + ts) continue
                rect.set(cx - bw / 2f - 1f, top - 1f, cx + bw / 2f + 1f, top + bh + 1f)
                paint.color = 0x66000000; c.drawRoundRect(rect, bh, bh, paint)
                rect.set(cx - bw / 2f, top, cx - bw / 2f + bw * s.f.coerceIn(0.03f, 1f), top + bh)
                paint.color = 0x88F2994A.toInt(); c.drawRoundRect(rect, bh / 2f, bh / 2f, paint)
            }
        }
    }

    /** What a person is thinking, popping up over their head as the thought changes (and now and then again). */
    private fun drawThought(c: Canvas, w: World, p: Person, alpha: Float, selected: Boolean, ts: Float, now: Long) {
        if (p.body.dead || p.asleep || p.thought.isEmpty()) return
        if (roofAt(w, p.tile) > 0.5f) return
        if (p.speechUntil > w.tick && p.speech.isNotEmpty()) return
        val b = bubbles.getOrPut(p.id) { Bubble() }
        val ms = 4200L + p.thought.length * 40L
        if (b.text != p.thought) {
            b.text = p.thought
            b.start = max(now, lastPop + 500L)
            lastPop = b.start
            b.until = b.start + ms
            b.nextPop = b.until + 24000L + (p.id * 3700L) % 16000L
        } else if (now >= b.nextPop) {
            b.start = max(now, lastPop + 500L)
            lastPop = b.start
            b.until = b.start + ms
            b.nextPop = b.until + 26000L + (p.id * 3700L) % 16000L
        }
        var a = 1f
        if (!selected) {
            if (now < b.start || now > b.until) return
            a = min(1f, min((now - b.start) / 250f, (b.until - now) / 500f))
        }
        val px = p.prevX + (p.x - p.prevX) * alpha
        val py = p.prevY + (p.y - p.prevY) * alpha
        val cx = sx(px); val cy = sy(py)
        if (cx < -ts * 2 || cx > width + ts * 2 || cy < -ts * 2 || cy > height + ts * 2) return
        if (!selected) { if (bubbleCount >= 4) return; bubbleCount++ }
        val k = when { p.age < 1 -> 0.5f; p.age < 3 -> 0.62f; p.age < 13 -> 0.62f + 0.03f * (p.age - 3); p.age < 18 -> 0.96f; else -> 1f }
        val size = max(context.dp(10.5f), ts * 0.26f)
        thoughtPaint.textSize = size
        val maxW = min(ts * 3.6f, width * 0.62f).coerceAtLeast(context.dp(120f))
        val lines = ArrayList<String>()
        var cur = ""
        for (word in b.text.split(' ')) {
            val t = if (cur.isEmpty()) word else "$cur $word"
            if (thoughtPaint.measureText(t) > maxW && cur.isNotEmpty()) { lines.add(cur); cur = word } else cur = t
        }
        if (cur.isNotEmpty()) lines.add(cur)
        while (lines.size > 3) lines.removeAt(lines.size - 1)
        var tw = 0f
        for (l in lines) tw = max(tw, thoughtPaint.measureText(l))
        val padX = size * 0.8f; val padY = size * 0.55f
        val lh = size * 1.18f
        val bw = tw + padX * 2f; val bh = lines.size * lh + padY * 2f - (lh - size) * 0.2f
        val tailTop = cy - ts * 0.72f * k
        val bottom = tailTop - size * 1.5f
        var left = cx - bw / 2f
        left = left.coerceIn(context.dp(6f), max(context.dp(6f), width - bw - context.dp(6f)))
        val ai = (a * 235).toInt()
        paint.color = (ai shl 24) or 0x00FFFFFF
        rect.set(left, bottom - bh, left + bw, bottom)
        c.drawRoundRect(rect, size * 1.1f, size * 1.1f, paint)
        // Trail of little bubbles down to the head.
        c.drawCircle(cx - size * 0.1f, bottom + size * 0.45f, size * 0.42f, paint)
        c.drawCircle(cx + size * 0.05f, bottom + size * 1.05f, size * 0.26f, paint)
        c.drawCircle(cx + size * 0.12f, bottom + size * 1.5f, size * 0.15f, paint)
        thoughtPaint.color = ((a * 255).toInt() shl 24) or 0x002B2F36
        var ty = bottom - bh + padY + size
        for (l in lines) { c.drawText(l, left + bw / 2f, ty, thoughtPaint); ty += lh }
    }

    /** Combat and injury text that rises and fades over the map. */
    private fun drawFloaters(c: Canvas, w: World, ts: Float) {
        val list = w.floaters
        list.removeAll { it.until <= w.tick }
        text.textSize = max(context.dp(11f), ts * 0.34f)
        for (f in list) {
            val left = (f.until - w.tick).toFloat() / 30f
            val x = sx(f.x); val y = sy(f.y - (1f - left) * 0.8f)
            val a = (255 * left.coerceIn(0f, 1f)).toInt()
            text.color = Color.argb(a, 0, 0, 0)
            c.drawText(f.text, x + 1.5f, y + 1.5f, text)
            text.color = Color.argb(a, Color.red(f.color), Color.green(f.color), Color.blue(f.color))
            c.drawText(f.text, x, y, text)
        }
    }

    private fun speciesColor(sp: Species): Int = when (sp) {
        Species.RABBIT -> 0xFFC9B79C.toInt()
        Species.DEER -> 0xFFB98A57.toInt()
        Species.BOAR -> 0xFF5E4B3F.toInt()
        Species.WOLF -> 0xFF8F959C.toInt()
        Species.BEAR -> 0xFF4A3628.toInt()
    }

    private fun speciesSize(sp: Species): Float = when (sp) {
        Species.RABBIT -> 0.42f
        Species.DEER -> 0.95f
        Species.BOAR -> 0.8f
        Species.WOLF -> 0.8f
        Species.BEAR -> 1.2f
    }

    private fun drawCarcass(c: Canvas, sp: Species, cx: Float, cy: Float, ts: Float, stage: Int = 0) {
        val s = speciesSize(sp) * ts
        if (stage >= 3) { drawBones(c, cx, cy, s * 1.3f, true); return }
        paint.color = 0x55000000
        rect.set(cx - s * 0.5f, cy + s * 0.02f, cx + s * 0.5f, cy + s * 0.22f)
        c.drawOval(rect, paint)
        paint.color = speciesColor(sp)
        rect.set(cx - s * 0.44f, cy - s * 0.14f, cx + s * 0.34f, cy + s * 0.14f)
        c.drawOval(rect, paint)
        c.drawCircle(cx + s * 0.42f, cy - s * 0.02f, s * 0.12f, paint)
        paint.color = 0xFFB3413B.toInt()
        c.drawCircle(cx - s * 0.05f, cy, s * 0.07f, paint)
        paint.color = 0xFF2A1F1A.toInt()
        paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.03f
        c.drawLine(cx + s * 0.36f - s * 0.04f, cy - s * 0.06f, cx + s * 0.36f + s * 0.04f, cy + s * 0.02f, paint)
        c.drawLine(cx + s * 0.36f + s * 0.04f, cy - s * 0.06f, cx + s * 0.36f - s * 0.04f, cy + s * 0.02f, paint)
        paint.style = Paint.Style.FILL
        if (stage >= 1) {
            paint.color = if (stage == 1) 0x3A8FA05A else 0x66586B2E
            rect.set(cx - s * 0.44f, cy - s * 0.14f, cx + s * 0.34f, cy + s * 0.14f); c.drawOval(rect, paint)
        }
    }

    /** A little pile of bones: a skull, a spine and a few ribs. */
    private fun drawBones(c: Canvas, cx: Float, cy: Float, size: Float, animal: Boolean) {
        val bone = 0xFFE6E0CC.toInt(); val shade = 0xFFB9B29A.toInt()
        paint.style = Paint.Style.STROKE; paint.strokeCap = Paint.Cap.ROUND
        paint.strokeWidth = size * 0.06f; paint.color = bone
        c.drawLine(cx - size * 0.3f, cy, cx + size * 0.22f, cy, paint)
        for (k in 0 until 3) {
            val x = cx - size * 0.18f + k * size * 0.14f
            c.drawLine(x, cy - size * 0.13f, x, cy + size * 0.13f, paint)
        }
        if (!animal) {
            c.drawLine(cx - size * 0.34f, cy - size * 0.1f, cx - size * 0.1f, cy + size * 0.12f, paint)
            c.drawLine(cx + size * 0.1f, cy + size * 0.14f, cx + size * 0.34f, cy + size * 0.2f, paint)
        } else {
            paint.strokeWidth = size * 0.045f
            c.drawLine(cx - size * 0.3f, cy, cx - size * 0.36f, cy + size * 0.16f, paint)
            c.drawLine(cx + size * 0.2f, cy, cx + size * 0.24f, cy + size * 0.16f, paint)
        }
        paint.style = Paint.Style.FILL
        paint.color = bone
        c.drawCircle(cx + size * 0.32f, cy - size * 0.02f, size * 0.1f, paint)
        paint.color = shade
        c.drawCircle(cx + size * 0.34f, cy - size * 0.04f, size * 0.025f, paint)
        c.drawCircle(cx + size * 0.30f, cy - size * 0.04f, size * 0.025f, paint)
    }

    /** A plot of ground: an open pit, or a mound with its marker, border and flowers. */
    private fun drawGrave(c: Canvas, w: World, g: com.averythin.world.sim.Grave, cx: Float, cy: Float, ts: Float, now: Long) {
        val half = ts * 0.44f
        if (!g.occupied) {
            paint.color = 0xFF3B2A1C.toInt()
            rect.set(cx - half * 0.8f, cy - half * 0.8f, cx + half * 0.8f, cy + half * 0.8f); c.drawRoundRect(rect, ts * 0.08f, ts * 0.08f, paint)
            paint.color = 0xFF241810.toInt()
            rect.set(cx - half * 0.6f, cy - half * 0.6f, cx + half * 0.6f, cy + half * 0.55f); c.drawRoundRect(rect, ts * 0.06f, ts * 0.06f, paint)
        } else {
            paint.color = 0xFF6B4E34.toInt()
            rect.set(cx - half * 0.7f, cy - half * 0.35f, cx + half * 0.7f, cy + half * 0.85f); c.drawOval(rect, paint)
            paint.color = 0xFF85633F.toInt()
            rect.set(cx - half * 0.55f, cy - half * 0.3f, cx + half * 0.5f, cy + half * 0.5f); c.drawOval(rect, paint)
        }
        if (g.border != com.averythin.world.sim.CarryKind.NONE) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.07f
            paint.color = if (g.border == com.averythin.world.sim.CarryKind.BORDER_STONE) 0xFF9A9A94.toInt() else 0xFF8A6238.toInt()
            rect.set(cx - half, cy - half, cx + half, cy + half); c.drawRect(rect, paint)
            paint.style = Paint.Style.FILL
        }
        if (g.occupied && Graves.flowersFresh(w, g)) {
            val cols = intArrayOf(0xFFE8567A.toInt(), 0xFFF2C94C.toInt(), 0xFFF5F5F5.toInt(), 0xFFB07AE0.toInt())
            for (k in 0 until 5) {
                paint.color = cols[k % cols.size]
                c.drawCircle(cx - half * 0.5f + k * half * 0.26f, cy + half * 0.55f - (k % 2) * half * 0.18f, ts * 0.045f, paint)
            }
        }
        when (g.marker) {
            com.averythin.world.sim.CarryKind.TOMBSTONE -> {
                paint.color = 0xFF55555A.toInt()
                rect.set(cx - ts * 0.15f, cy - ts * 0.34f, cx + ts * 0.18f, cy + ts * 0.02f); c.drawRoundRect(rect, ts * 0.12f, ts * 0.12f, paint)
                paint.color = 0xFF8D8E94.toInt()
                rect.set(cx - ts * 0.17f, cy - ts * 0.37f, cx + ts * 0.14f, cy - ts * 0.01f); c.drawRoundRect(rect, ts * 0.12f, ts * 0.12f, paint)
                paint.color = 0x55303034
                rect.set(cx - ts * 0.03f, cy - ts * 0.28f, cx + ts * 0.0f, cy - ts * 0.1f); c.drawRect(rect, paint)
                rect.set(cx - ts * 0.08f, cy - ts * 0.22f, cx + ts * 0.05f, cy - ts * 0.19f); c.drawRect(rect, paint)
            }
            com.averythin.world.sim.CarryKind.CROSS -> {
                paint.color = 0xFF6E4A28.toInt()
                rect.set(cx - ts * 0.03f, cy - ts * 0.36f, cx + ts * 0.03f, cy + ts * 0.02f); c.drawRect(rect, paint)
                rect.set(cx - ts * 0.13f, cy - ts * 0.26f, cx + ts * 0.13f, cy - ts * 0.2f); c.drawRect(rect, paint)
            }
            else -> {}
        }
    }

    private fun drawGhosts(c: Canvas, w: World, lv: Int, ts: Float, now: Long) {
        val gl = w.ghosts ?: return
        val night = w.isNight
        for (gh in gl) {
            if (gh.z != lv) continue
            val cx = sx(gh.x); val cy = sy(gh.y) - ts * 0.15f + sin(now / 500f + gh.who) * ts * 0.04f
            if (cx < -ts || cx > width + ts || cy < -ts || cy > height + ts) continue
            val a = if (night) 150 else 70
            paint.color = (a shl 24) or 0xDCE8FF
            val r = ts * 0.2f
            rect.set(cx - r, cy - r, cx + r, cy + r); c.drawArc(rect, 180f, 180f, true, paint)
            rect.set(cx - r, cy - r * 0.1f, cx + r, cy + r * 1.1f); c.drawRect(cx - r, cy, cx + r, cy + r * 1.0f, paint)
            for (k in 0 until 3) c.drawCircle(cx - r * 0.66f + k * r * 0.66f, cy + r * 1.0f, r * 0.34f, paint)
            paint.color = (a + 70).coerceAtMost(255) shl 24
            c.drawCircle(cx - r * 0.35f, cy - r * 0.1f, r * 0.14f, paint)
            c.drawCircle(cx + r * 0.35f, cy - r * 0.1f, r * 0.14f, paint)
            c.drawOval(RectF(cx - r * 0.12f, cy + r * 0.25f, cx + r * 0.12f, cy + r * 0.55f), paint)
        }
    }

    private fun drawAnimal(c: Canvas, a: Animal, alpha: Float, ts: Float) {
        val ax = a.prevX + (a.x - a.prevX) * alpha
        val ay = a.prevY + (a.y - a.prevY) * alpha
        val cx = sx(ax); val cy = sy(ay)
        if (cx < -ts * 2 || cx > width + ts * 2 || cy < -ts * 2 || cy > height + ts * 2) return
        val sp = a.species
        val s = speciesSize(sp) * ts
        val face = when {
            a.x - a.prevX > 0.002f -> 1f
            a.x - a.prevX < -0.002f -> -1f
            a.destX < a.x - 0.05f -> -1f
            else -> 1f
        }
        val resting = a.state == AState.REST
        val fierce = a.state == AState.ATTACK || a.state == AState.STALK
        // shadow
        paint.color = 0x44000000
        rect.set(cx - s * 0.48f, cy + s * 0.12f, cx + s * 0.48f, cy + s * 0.3f)
        c.drawOval(rect, paint)
        if (a.marked) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.05f; paint.color = Palette.ACCENT
            c.drawCircle(cx, cy, s * 0.62f, paint)
            paint.style = Paint.Style.FILL
        } else if (a.hostile) {
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.04f; paint.color = 0xAAE05A4F.toInt()
            c.drawCircle(cx, cy, s * 0.6f, paint)
            paint.style = Paint.Style.FILL
        }
        val lift = if (resting) s * 0.1f else 0f
        val col = speciesColor(sp)
        // legs
        paint.color = Color.rgb(Color.red(col) * 3 / 4, Color.green(col) * 3 / 4, Color.blue(col) * 3 / 4)
        if (!resting) {
            val kick = if (a.state == AState.FLEE || fierce) 0.14f else 0.05f
            val ph = (SystemClock.uptimeMillis() / (if (a.state == AState.FLEE) 70.0 else 160.0)).toFloat() + a.id
            val sw = if (abs(a.x - a.prevX) + abs(a.y - a.prevY) > 0.001f || a.state == AState.FLEE) sin(ph) * s * kick else 0f
            for (k in 0..1) {
                val lx = cx + s * (if (k == 0) -0.28f else 0.24f)
                c.drawRect(lx - s * 0.05f + sw * (if (k == 0) 1 else -1), cy + s * 0.05f, lx + s * 0.05f + sw * (if (k == 0) 1 else -1), cy + s * 0.3f, paint)
            }
        }
        // body
        paint.color = col
        rect.set(cx - s * 0.46f, cy - s * 0.2f + lift, cx + s * 0.4f, cy + s * 0.14f + lift)
        c.drawOval(rect, paint)
        // head
        val hx = cx + face * s * 0.42f
        val hy = cy - s * (if (resting) 0.02f else 0.12f) + lift
        c.drawCircle(hx, hy, s * (if (sp == Species.BEAR) 0.19f else 0.15f), paint)
        // snout
        paint.color = Color.rgb(Color.red(col) * 4 / 5, Color.green(col) * 4 / 5, Color.blue(col) * 4 / 5)
        c.drawCircle(hx + face * s * 0.13f, hy + s * 0.03f, s * 0.07f, paint)
        // tail and species marks
        paint.color = col
        when (sp) {
            Species.RABBIT -> {
                rect.set(hx - s * 0.1f, hy - s * 0.42f, hx + s * 0.0f, hy - s * 0.08f); c.drawOval(rect, paint)
                paint.color = 0xFFF2EFEA.toInt(); c.drawCircle(cx - face * s * 0.44f, cy - s * 0.05f, s * 0.08f, paint)
            }
            Species.DEER -> {
                paint.color = 0xFFD8C7A0.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.035f
                c.drawLine(hx, hy - s * 0.12f, hx - face * s * 0.05f, hy - s * 0.4f, paint)
                c.drawLine(hx - face * s * 0.05f, hy - s * 0.4f, hx + face * s * 0.08f, hy - s * 0.5f, paint)
                c.drawLine(hx - face * s * 0.05f, hy - s * 0.4f, hx - face * s * 0.12f, hy - s * 0.52f, paint)
                paint.style = Paint.Style.FILL
            }
            Species.BOAR -> {
                paint.color = 0xFFEDE6D2.toInt(); paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.035f
                c.drawLine(hx + face * s * 0.1f, hy + s * 0.07f, hx + face * s * 0.2f, hy - s * 0.04f, paint)
                paint.style = Paint.Style.FILL
            }
            Species.WOLF -> {
                paint.color = col; paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.06f
                c.drawLine(cx - face * s * 0.44f, cy - s * 0.06f, cx - face * s * 0.62f, cy + s * 0.08f, paint)
                paint.style = Paint.Style.FILL
                path2.reset(); path2.moveTo(hx - s * 0.1f, hy - s * 0.1f); path2.lineTo(hx - s * 0.04f, hy - s * 0.28f); path2.lineTo(hx + s * 0.04f, hy - s * 0.1f); path2.close()
                c.drawPath(path2, paint)
            }
            Species.BEAR -> {
                c.drawCircle(hx - s * 0.1f, hy - s * 0.15f, s * 0.06f, paint); c.drawCircle(hx + s * 0.1f, hy - s * 0.15f, s * 0.06f, paint)
            }
        }
        // eye
        paint.color = if (fierce) 0xFFFF4D3D.toInt() else 0xFF14110E.toInt()
        c.drawCircle(hx + face * s * 0.05f, hy - s * 0.04f, s * (if (fierce) 0.04f else 0.03f), paint)
        // health bar once hurt
        if (a.health < 0.97f) {
            val bw = s * 0.8f
            paint.color = 0xAA000000.toInt()
            rect.set(cx - bw / 2f, cy - s * 0.58f, cx + bw / 2f, cy - s * 0.58f + ts * 0.07f)
            c.drawRect(rect, paint)
            paint.color = if (a.health > 0.5f) 0xFF8FD694.toInt() else if (a.health > 0.25f) 0xFFF2C94C.toInt() else 0xFFE05A4F.toInt()
            rect.set(cx - bw / 2f, cy - s * 0.58f, cx - bw / 2f + bw * a.health, cy - s * 0.58f + ts * 0.07f)
            c.drawRect(rect, paint)
        }
        if (a.marked && zoom > 0.6f) Icons.draw(c, Icon.HUNT, cx, cy - s * 0.78f, ts * 0.38f, Palette.ACCENT)
        if (a.tame && zoom > 0.6f) {
            Icons.draw(c, Icon.HEART, cx, cy - s * 0.78f, ts * 0.34f, 0xFFFF7A9A.toInt())
            val nm = a.petName
            if (nm.isNotEmpty() && zoom > 0.9f) later(c) { cc -> text.textSize = max(context.dp(9f), ts * 0.26f); text.color = 0xFFFFE6EC.toInt(); cc.drawText(nm, cx, cy + s * 0.62f, text) }
        }
        if (fierce && zoom > 0.6f) {
            text.textSize = ts * 0.4f; text.color = 0xFFFF6B5E.toInt()
            c.drawText("!", cx, cy - s * 0.66f, text)
        }
    }

    private val path2 = android.graphics.Path()

    private fun drawTree(c: Canvas, cx: Float, cy: Float, ts: Float, season: Season, i: Int) {
        val u = pa.u
        pa.ellipse(c, cx, cy + ts * 0.32f, ts * 0.36f, ts * 0.11f, 0x33000000)
        val trunkH = max(2, (ts * 0.34f / u).toInt())
        pa.dot(c, cx - u, cy + ts * 0.02f, 0xFF5A3A22.toInt(), 2, trunkH)
        pa.dot(c, cx + u, cy + ts * 0.02f, 0xFF3F2816.toInt(), 1, trunkH)
        pa.dot(c, cx - u * 2, cy + ts * 0.02f + (trunkH - 1) * u, 0xFF3F2816.toInt(), 1, 1)
        val base = when (season) {
            Season.AUTUMN -> 0xFFB86B2E.toInt()
            Season.WINTER -> 0xFF4E6B5C.toInt()
            else -> 0xFF2F6230.toInt()
        }
        pa.disc(c, cx, cy - ts * 0.02f, ts * 0.42f, pa.shade(base, 0.62f))
        pa.disc(c, cx - u, cy - ts * 0.07f, ts * 0.38f, base)
        pa.disc(c, cx - ts * 0.12f, cy - ts * 0.2f, ts * 0.17f, pa.shade(base, 1.28f))
        for (k in 0 until 9) {
            val g = pa.hs(i * 29 + k * 5)
            val ox = ((g % 15) - 7) * ts * 0.05f; val oy = (((g ushr 8) % 13) - 8) * ts * 0.05f
            if (ox * ox + oy * oy > ts * ts * 0.12f) continue
            pa.dot(c, cx + ox, cy + oy, if (k % 3 == 0) pa.shade(base, 1.5f) else pa.shade(base, 0.5f), if (k % 2 == 0) 2 else 1, 1)
        }
        if (season == Season.WINTER) pa.disc(c, cx - u * 2, cy - ts * 0.3f, ts * 0.14f, 0x77FFFFFF)
    }

    /** How far open a door is, 0..1: it swings open as someone comes up to it and shuts behind them. */
    private fun doorOpenness(w: World, i: Int, mode: Int): Float {
        val dx = ix(i) + 0.5f; val dy = iy(i) + 0.5f; val z = iz(i)
        val target = when (mode) {
            1 -> 0f
            2 -> 1f
            else -> if (w.people.any { !it.body.dead && it.z == z && kotlin.math.abs(it.x - dx) < 1.1f && kotlin.math.abs(it.y - dy) < 1.1f } ||
                (z == 0 && w.animals.any { kotlin.math.abs(it.x - dx) < 1.0f && kotlin.math.abs(it.y - dy) < 1.0f })) 1f else 0f
        }
        val cur = doorAnim[i] ?: target
        val next = if (cur < target) min(target, cur + frameDt * 5f) else max(target, cur - frameDt * 3f)
        doorAnim[i] = next
        return next
    }

    /** Walls, other doors and solid rock all hem a doorway in. */
    private fun hemmedAt(w: World, x: Int, y: Int, z: Int): Boolean = inMap(x, y) && w.tiles[idx(x, y, z)].let { it.isWallLike || it.cell.solid }
    private fun openAt(w: World, x: Int, y: Int, z: Int): Boolean = inMap(x, y) && w.tiles[idx(x, y, z)].let { !it.isWallLike && !it.cell.solid && (it.passable || it.terrain != Terrain.AIR) }

    /** True when the door's leaf lies east-west: the wall runs east-west and people pass north-south. Works from the surroundings, so it is right however the door was placed. */
    private fun doorAcross(w: World, x: Int, y: Int, z: Int): Boolean {
        val ew = (if (hemmedAt(w, x - 1, y, z)) 1 else 0) + (if (hemmedAt(w, x + 1, y, z)) 1 else 0)
        val ns = (if (hemmedAt(w, x, y - 1, z)) 1 else 0) + (if (hemmedAt(w, x, y + 1, z)) 1 else 0)
        if (ew != ns) return ew > ns
        val openNS = openAt(w, x, y - 1, z) || openAt(w, x, y + 1, z)
        val openEW = openAt(w, x - 1, y, z) || openAt(w, x + 1, y, z)
        return openNS && !openEW
    }

    private fun wallAt(w: World, x: Int, y: Int, z: Int): Boolean = inMap(x, y) && w.tiles[idx(x, y, z)].isWallLike

    private fun drawStructure(c: Canvas, w: World, i: Int, s: Structure, cx: Float, cy: Float, ts: Float, now: Long) {
        val h = ts / 2f
        when (s) {
            Structure.WALL_WOOD, Structure.WALL_STONE -> {
                val x = ix(i); val y = iy(i)
                val stone = s == Structure.WALL_STONE
                val z = iz(i)
                val nN = wallAt(w, x, y - 1, z); val nS = wallAt(w, x, y + 1, z); val nE = wallAt(w, x + 1, y, z); val nW = wallAt(w, x - 1, y, z)
                val front = if (stone) 0xFF6A6F76.toInt() else 0xFF6B4427.toInt()
                val rim = if (stone) 0xFF8D9298.toInt() else 0xFF8C5C35.toInt()
                val top = if (stone) 0xFFAEB3B9.toInt() else 0xFFB07A45.toInt()
                val fh = ts * 0.2f
                val l = cx - h; val r = cx + h + 0.5f
                val tTop = cy - h
                val tBot = if (nS) cy + h + 0.5f else cy + h - fh
                // South face: only where no wall continues below, so a vertical run reads as one long wall.
                if (!nS) { paint.color = front; c.drawRect(l, cy + h - fh, r, cy + h + 0.5f, paint) }
                // The darker rim shows only on edges that face open ground; joined edges flow straight into the next wall.
                paint.color = rim; c.drawRect(l, tTop, r, tBot, paint)
                val e = ts * 0.07f
                paint.color = top
                c.drawRect(if (nW) l else l + e, if (nN) tTop else tTop + e, if (nE) r else r - e, if (nS) tBot else tBot - e, paint)
                pa.wall(c, if (nW) l else l + e, if (nN) tTop else tTop + e, if (nE) r else r - e, if (nS) tBot else tBot - e, stone, hash(x * 31 + y * 17))
                // Grain or masonry that runs along the wall and carries across tile boundaries.
                val vertical = (nN || nS) && !(nE || nW)
                if (!stone) {
                    paint.color = 0x16000000
                    if (vertical) { c.drawRect(cx - h * 0.34f, tTop, cx - h * 0.34f + ts * 0.02f, tBot, paint); c.drawRect(cx + h * 0.34f, tTop, cx + h * 0.34f + ts * 0.02f, tBot, paint) }
                    else if (nE || nW) { c.drawRect(l, cy - h * 0.34f, r, cy - h * 0.34f + ts * 0.02f, paint); c.drawRect(l, cy + h * 0.2f, r, cy + h * 0.2f + ts * 0.02f, paint) }
                } else {
                    paint.color = 0x1C000000
                    val hs = hash(x * 31 + y * 17)
                    if (vertical) {
                        c.drawRect(l, cy, r, cy + ts * 0.02f, paint)
                        val jx = cx - h + ts * (if ((hs and 1) == 0) 0.3f else 0.65f)
                        c.drawRect(jx, tTop, jx + ts * 0.02f, cy, paint)
                    } else {
                        c.drawRect(cx - h * 0.0f, tTop + e, cx + ts * 0.02f, tBot - e, paint)
                        c.drawRect(l, cy - ts * 0.02f, r, cy, paint)
                    }
                }
            }
            Structure.DOOR -> {
                val x = ix(i); val y = iy(i); val z = iz(i)
                val horiz = doorAcross(w, x, y, z)
                val mode = w.tiles[i].doorMode
                val open = doorOpenness(w, i, mode)
                // The doorway: a dark threshold with a frame post at each end.
                paint.color = 0xFF4A3220.toInt(); c.drawRect(cx - h, cy - h, cx + h, cy + h, paint)
                paint.color = 0xFF8C5C35.toInt()
                val post = ts * 0.14f
                if (horiz) { c.drawRect(cx - h, cy - h, cx - h + post, cy + h, paint); c.drawRect(cx + h - post, cy - h, cx + h, cy + h, paint) }
                else { c.drawRect(cx - h, cy - h, cx + h, cy - h + post, paint); c.drawRect(cx - h, cy + h - post, cx + h, cy + h, paint) }
                // The leaf swings on a hinge at one end of the doorway.
                val th = ts * 0.2f
                val len = ts * 0.84f
                val hx = if (horiz) cx - h + post * 0.6f else cx
                val hy = if (horiz) cy else cy - h + post * 0.6f
                c.save()
                c.rotate(-90f * open, hx, hy)
                val leaf = if (mode == 1) 0xFF9A5C48.toInt() else 0xFFB07A45.toInt()
                if (horiz) {
                    paint.color = leaf; c.drawRect(hx, hy - th / 2f, hx + len, hy + th / 2f, paint)
                    paint.color = 0x33000000; c.drawRect(hx, hy + th * 0.15f, hx + len, hy + th / 2f, paint)
                    paint.color = 0x22FFFFFF; c.drawRect(hx, hy - th / 2f, hx + len, hy - th * 0.3f, paint)
                    paint.color = 0xFFFFD166.toInt(); c.drawRect(hx + len - ts * 0.14f, hy - ts * 0.03f, hx + len - ts * 0.08f, hy + ts * 0.04f, paint)
                } else {
                    paint.color = leaf; c.drawRect(hx - th / 2f, hy, hx + th / 2f, hy + len, paint)
                    paint.color = 0x33000000; c.drawRect(hx + th * 0.15f, hy, hx + th / 2f, hy + len, paint)
                    paint.color = 0x22FFFFFF; c.drawRect(hx - th / 2f, hy, hx - th * 0.3f, hy + len, paint)
                    paint.color = 0xFFFFD166.toInt(); c.drawRect(hx - ts * 0.03f, hy + len - ts * 0.14f, hx + ts * 0.04f, hy + len - ts * 0.08f, paint)
                }
                c.restore()
                if (mode == 1) { // a padlock on the closed door
                    paint.color = 0xFFE05A4F.toInt(); c.drawRect(cx - ts * 0.09f, cy - ts * 0.04f, cx + ts * 0.09f, cy + ts * 0.12f, paint)
                    paint.color = 0xFFFFFFFF.toInt(); c.drawRect(cx - ts * 0.05f, cy - ts * 0.12f, cx - ts * 0.025f, cy - ts * 0.03f, paint); c.drawRect(cx + ts * 0.025f, cy - ts * 0.12f, cx + ts * 0.05f, cy - ts * 0.03f, paint)
                    c.drawRect(cx - ts * 0.05f, cy - ts * 0.13f, cx + ts * 0.05f, cy - ts * 0.09f, paint)
                }
            }
            Structure.TORCH -> {
                val lit = lighting.torchLit(w)
                paint.color = 0x33000000; rect.set(cx - ts * 0.14f, cy + ts * 0.3f, cx + ts * 0.14f, cy + ts * 0.42f); c.drawOval(rect, paint)
                paint.color = 0xFF6B4A2E.toInt(); c.drawRect(cx - ts * 0.045f, cy - ts * 0.12f, cx + ts * 0.045f, cy + ts * 0.38f, paint)
                paint.color = 0xFF3A2A1C.toInt(); c.drawRect(cx - ts * 0.09f, cy - ts * 0.2f, cx + ts * 0.09f, cy - ts * 0.1f, paint)
                if (lit) {
                    val f = 1f + 0.18f * sin(now / 90.0 + i).toFloat()
                    paint.color = 0xFFF2994A.toInt(); c.drawCircle(cx, cy - ts * 0.3f, ts * 0.13f * f, paint)
                    paint.color = 0xFFFFD166.toInt(); c.drawCircle(cx, cy - ts * 0.28f, ts * 0.07f * f, paint)
                }
            }
            Structure.STAIRS -> {
                val up = w.tiles[i].link >= 0 && iz(w.tiles[i].link) > iz(i)
                paint.color = 0xFF5A4630.toInt(); c.drawRect(cx - h * 0.85f, cy - h * 0.9f, cx + h * 0.85f, cy + h * 0.9f, paint)
                for (k in 0 until 5) {
                    val yy = cy - h * 0.8f + k * h * 0.34f
                    paint.color = if (up) Color.argb(255, 150 + k * 18, 110 + k * 14, 70 + k * 10) else Color.argb(255, 240 - k * 22, 190 - k * 18, 130 - k * 14)
                    c.drawRect(cx - h * 0.75f, yy, cx + h * 0.75f, yy + h * 0.28f, paint)
                }
                Icons.draw(c, if (up) Icon.LEVEL_UP else Icon.LEVEL_DOWN, cx, cy, ts * 0.5f, 0xE0FFFFFF.toInt())
            }
            Structure.LADDER -> {
                val up = w.tiles[i].link >= 0 && iz(w.tiles[i].link) > iz(i)
                paint.color = 0xFF8C5C35.toInt()
                c.drawRect(cx - h * 0.5f, cy - h * 0.95f, cx - h * 0.34f, cy + h * 0.95f, paint)
                c.drawRect(cx + h * 0.34f, cy - h * 0.95f, cx + h * 0.5f, cy + h * 0.95f, paint)
                paint.color = 0xFFB07A45.toInt()
                for (k in 0 until 5) { val yy = cy - h * 0.8f + k * h * 0.4f; c.drawRect(cx - h * 0.5f, yy, cx + h * 0.5f, yy + h * 0.1f, paint) }
                Icons.draw(c, if (up) Icon.LEVEL_UP else Icon.LEVEL_DOWN, cx + h * 0.0f, cy, ts * 0.38f, 0xCCFFFFFF.toInt())
            }
            Structure.CHIMNEY -> drawChimney(c, w, i, cx, cy, ts, now)
            Structure.CART -> drawCart(c, w, i, cx, cy, ts)
            Structure.CRATE -> { if (!ThingArt.draw(c, pa, paint, "CRATE", cx, cy, ts * 0.85f)) Icons.draw(c, Icon.forStructure(s), cx, cy, ts * 0.95f, Color.WHITE) }
            Structure.BED -> {
                val owner = w.person(w.tiles[i].owner)
                paint.color = 0xFF6B4A2E.toInt(); rect.set(cx - h * 0.8f, cy - h * 0.95f, cx + h * 0.8f, cy + h * 0.95f); c.drawRoundRect(rect, ts * 0.08f, ts * 0.08f, paint)
                paint.color = 0xFFF2F2F2.toInt(); rect.set(cx - h * 0.6f, cy - h * 0.8f, cx + h * 0.6f, cy - h * 0.35f); c.drawRoundRect(rect, ts * 0.06f, ts * 0.06f, paint)
                paint.color = owner?.color ?: 0xFF5B8DD6.toInt(); rect.set(cx - h * 0.7f, cy - h * 0.25f, cx + h * 0.7f, cy + h * 0.85f); c.drawRoundRect(rect, ts * 0.06f, ts * 0.06f, paint)
            }
            else -> Icons.draw(c, Icon.forStructure(s), cx, cy, ts * 0.95f, Color.WHITE)
        }
    }

    private fun drawField(c: Canvas, crop: Crop, g: Float, l: Float, tp: Float, ts: Float, season: Season, i: Int) {
        paint.color = 0xFF6E4F33.toInt(); c.drawRect(l, tp, l + ts + 1, tp + ts + 1, paint)
        val np = pa.grid(ts)
        for (k in 0 until 4) pa.px(c, l, tp, 0, (k * np) / 4 + np / 8, 0x3A000000, np, 1)
        for (k in 0 until 6) { val h = pa.hs(i * 7 + k); pa.px(c, l, tp, h % np, (h ushr 8) % np, if (k % 2 == 0) 0x22000000 else 0x1CFFFFFF) }
        if (g < 0f) return
        val ripe = g >= 1f
        val hp = 1 + (g * 5f).toInt()
        val col = when (crop) {
            Crop.GRAIN -> if (ripe) 0xFFE6C15A.toInt() else 0xFF8DBE4E.toInt()
            Crop.TOBACCO -> if (ripe) 0xFF7BA350.toInt() else 0xFF5E9A45.toInt()
            Crop.FLAX -> if (ripe) 0xFF7DA6F0.toInt() else 0xFF6CA05A.toInt()
            Crop.ROOTS -> if (ripe) 0xFFB5733C.toInt() else 0xFF5FA050.toInt()
            Crop.POPPY -> if (ripe) 0xFFD9506A.toInt() else 0xFF7FB06A.toInt()
            Crop.COCA -> if (ripe) 0xFF3E8F3E.toInt() else 0xFF5FA85A.toInt()
            Crop.HEMP -> if (ripe) 0xFF6E9C3A.toInt() else 0xFF7DB84A.toInt()
        }
        for (a in 0..2) for (b in 0..1) {
            val gx = np / 6 + a * (np / 3) ; val gy = np * 2 / 5 + b * (np * 2 / 5)
            when (crop) {
                Crop.TOBACCO, Crop.COCA -> { // broad leaves
                    pa.px(c, l, tp, gx, gy - hp, col, 1, hp + 1)
                    pa.px(c, l, tp, gx - 1, gy - hp + 1, pa.shade(col, 0.8f), 3, 1)
                    if (hp > 3) pa.px(c, l, tp, gx - 1, gy - hp + 3, pa.shade(col, 1.15f), 3, 1)
                }
                Crop.ROOTS -> { // leafy tops, a pale root showing when ripe
                    pa.px(c, l, tp, gx - 1, gy - hp / 2, col, 3, 1 + hp / 2)
                    pa.px(c, l, tp, gx, gy - hp / 2 - 1, pa.shade(col, 1.2f), 1, 1)
                    if (ripe) pa.px(c, l, tp, gx, gy + 1, 0xFFD9A066.toInt(), 1, 1)
                }
                else -> { // stalks
                    pa.px(c, l, tp, gx, gy - hp, col, 1, hp + 1)
                    if (hp > 2) pa.px(c, l, tp, gx - 1, gy - hp + 2, pa.shade(col, 0.85f), 1, 1)
                    if (ripe) { pa.px(c, l, tp, gx - 1, gy - hp - 1, pa.shade(col, 1.2f), 3, 2) }
                }
            }
        }
    }

    private fun thingIcon(k: com.averythin.world.sim.ThingKind): Icon = when (k) {
        com.averythin.world.sim.ThingKind.AXE -> Icon.AXE
        com.averythin.world.sim.ThingKind.PICKAXE -> Icon.PICK
        com.averythin.world.sim.ThingKind.HAMMER -> Icon.HAMMER
        com.averythin.world.sim.ThingKind.GLASS_VASE, com.averythin.world.sim.ThingKind.GOBLET -> Icon.GLASS
        com.averythin.world.sim.ThingKind.STATUETTE -> Icon.STONE
        com.averythin.world.sim.ThingKind.SHIRT, com.averythin.world.sim.ThingKind.TROUSERS, com.averythin.world.sim.ThingKind.SHOES,
        com.averythin.world.sim.ThingKind.HAT, com.averythin.world.sim.ThingKind.COAT -> Icon.CLOTH
        com.averythin.world.sim.ThingKind.BOW -> Icon.BOW
        com.averythin.world.sim.ThingKind.BALL, com.averythin.world.sim.ThingKind.TOY_HORSE -> Icon.TOY
        com.averythin.world.sim.ThingKind.DICE, com.averythin.world.sim.ThingKind.GAME_BOARD -> Icon.GAME
        com.averythin.world.sim.ThingKind.FLUTE, com.averythin.world.sim.ThingKind.DRUM, com.averythin.world.sim.ThingKind.LUTE -> Icon.MUSIC
        com.averythin.world.sim.ThingKind.LEATHER_JERKIN, com.averythin.world.sim.ThingKind.FUR_MANTLE,
        com.averythin.world.sim.ThingKind.LEATHER_CAP, com.averythin.world.sim.ThingKind.LEATHER_BOOTS -> Icon.LEATHER
        else -> Icon.ITEM
    }

    private fun drawThing(c: Canvas, th: com.averythin.world.sim.Thing, cx: Float, cy: Float, ts: Float) {
        val tint = when (th.rank) {
            "Awful", "Poor" -> 0xFFB0A090.toInt()
            "Ordinary" -> Color.WHITE
            "Good" -> 0xFF9BE08A.toInt()
            "Excellent" -> 0xFF8EC5FF.toInt()
            else -> 0xFFFFD166.toInt()
        }
        if (!ThingArt.draw(c, pa, paint, th.kind.name, cx, cy, ts * if (th.placed) 0.7f else 0.56f)) {
            val ic = thingIcon(th.kind)
            Icons.draw(c, ic, cx, cy, ts * if (th.placed) 0.62f else 0.5f, if (ic == Icon.ITEM) tint else Color.WHITE)
        }
        if (th.quality >= 0.7f) { paint.color = tint; c.drawCircle(cx + ts * 0.3f, cy - ts * 0.3f, ts * 0.07f, paint) }
    }

    private fun drawStack(c: Canvas, k: CarryKind, n: Int, cx: Float, cy: Float, ts: Float) {
        if (k == CarryKind.NONE) return
        val icon = Icon.forCarry(k)
        Icons.draw(c, icon, cx, cy - ts * 0.05f, ts * 0.7f, Color.WHITE)
        if (zoom > 0.7f) later(c) { d ->
            text.textSize = ts * 0.28f
            val tw = text.measureText("$n") + ts * 0.12f
            paint.color = 0xCC15181C.toInt()
            rect.set(cx + ts * 0.42f - tw, cy + ts * 0.12f, cx + ts * 0.44f, cy + ts * 0.44f)
            d.drawRoundRect(rect, ts * 0.1f, ts * 0.1f, paint)
            text.color = Color.WHITE
            d.drawText("$n", cx + ts * 0.43f - tw / 2f, cy + ts * 0.38f, text)
        }
    }

    /** A stone chimney: courses of grey stone laid in mortar. The top tile shows the capped, sooty flue; the lower one the stack through the room. */
    /** A parked cart: planks, two wheels, a pole to pull it by, and a heap of goods when it is loaded. */
    private fun drawCart(c: Canvas, w: World, i: Int, cx: Float, cy: Float, ts: Float) {
        val l = cx - ts / 2f; val tp = cy - ts / 2f
        val np = pa.grid(ts)
        val a = np / 8f
        fun g(v: Float) = (v * a).toInt()
        val wood = 0xFF8C5C35.toInt(); val dark = 0xFF5A3A20.toInt(); val light = 0xFFB07A45.toInt()
        // Wheels, behind the bed.
        pa.px(c, l, tp, g(1.2f), g(5.6f), 0xFF2E2118.toInt(), g(1.6f), g(2f))
        pa.px(c, l, tp, g(5.2f), g(5.6f), 0xFF2E2118.toInt(), g(1.6f), g(2f))
        pa.px(c, l, tp, g(1.4f), g(5.9f), 0xFF7A5430.toInt(), max(1, g(1.2f)), max(1, g(1.4f)))
        pa.px(c, l, tp, g(5.4f), g(5.9f), 0xFF7A5430.toInt(), max(1, g(1.2f)), max(1, g(1.4f)))
        // The bed and its side rail.
        pa.px(c, l, tp, g(0.8f), g(2.6f), dark, g(6.4f), g(3.2f))
        pa.px(c, l, tp, g(1f), g(2.8f), wood, g(6f), g(2.8f))
        pa.px(c, l, tp, g(1f), g(2.8f), light, g(6f), max(1, g(0.5f)))
        pa.px(c, l, tp, g(1f), g(4.4f), dark, g(6f), max(1, g(0.4f)))
        // The pole it is pulled by.
        pa.px(c, l, tp, g(7f), g(4f), dark, max(1, g(1f)), max(1, g(0.5f)))
        val loaded = Caravans.at(w, i)?.loaded ?: 0
        if (loaded > 0) {
            val h = (1 + (loaded * 3f / Caravans.CAPACITY)).coerceAtMost(3.6f)
            pa.px(c, l, tp, g(1.6f), g(2.6f - h), 0xFFC9B27C.toInt(), g(2.4f), g(h))
            pa.px(c, l, tp, g(4.2f), g(2.6f - h * 0.7f), 0xFFA88A55.toInt(), g(2.2f), g(h * 0.7f))
            pa.px(c, l, tp, g(1.6f), g(2.6f - h), 0xFFE0CF9F.toInt(), g(2.4f), max(1, g(0.4f)))
        }
    }

    private fun drawChimney(c: Canvas, w: World, i: Int, cx: Float, cy: Float, ts: Float, now: Long) {
        val l = cx - ts / 2f; val tp = cy - ts / 2f
        val np = pa.grid(ts)
        val link = w.tiles[i].link
        val top = link >= 0 && iz(link) < iz(i)
        // Mortar, then the stones on top of it.
        pa.px(c, l, tp, 0, 0, 0xFF4B4944.toInt(), np, np)
        var gy = 1; var row = 0
        val rh = 3
        while (gy < np - 1) {
            val h = min(rh, np - 1 - gy)
            var bx = 1 - (if (row % 2 == 0) 0 else 2)
            var k = 0
            while (bx < np - 1) {
                val x0 = max(1, bx); val x1 = min(np - 1, bx + 5)
                if (x1 - x0 > 1) {
                    val f = 0.82f + 0.3f * ((pa.hs(i * 31 + row * 17 + k * 7) % 7) / 7f)
                    pa.px(c, l, tp, x0, gy, pa.shade(0xFF8E8B84.toInt(), f), x1 - x0 - 1, max(1, h - 1))
                    pa.px(c, l, tp, x0, gy, pa.shade(0xFFB5B2AA.toInt(), f), x1 - x0 - 1, 1)
                }
                bx += 5; k++
            }
            gy += rh; row++
        }
        if (top) {
            // A capping slab round a dark, sooty flue.
            val r = max(2, np / 5)
            pa.px(c, l, tp, 1, 1, 0xFFA7A49C.toInt(), np - 2, 2)
            pa.px(c, l, tp, 1, np - 3, 0xFF6F6C66.toInt(), np - 2, 2)
            pa.px(c, l, tp, 1, 1, 0xFF9B988F.toInt(), 2, np - 2)
            pa.px(c, l, tp, np - 3, 1, 0xFF6F6C66.toInt(), 2, np - 2)
            pa.px(c, l, tp, r + 1, r + 1, 0xFF2A2825.toInt(), np - 2 * r - 2, np - 2 * r - 2)
            pa.px(c, l, tp, r + 2, r + 2, 0xFF121110.toInt(), np - 2 * r - 4, np - 2 * r - 4)
            pa.px(c, l, tp, r + 1, r + 1, 0xFF4A4743.toInt(), np - 2 * r - 2, 1)
            if ((w.airField?.smoke?.get(i) ?: 0f) > 0.02f) drawPuffs(c, cx, cy, ts, now, i, 0.9f)
        } else {
            // The stack through the room: a lighter top edge and a dark fireplace mouth at the foot.
            pa.px(c, l, tp, 0, 0, 0xFFC4C1B8.toInt(), np, 1)
            pa.px(c, l, tp, 0, 0, 0xFFB0ADA5.toInt(), 1, np)
            pa.px(c, l, tp, np - 1, 0, 0xFF3A3834.toInt(), 1, np)
            pa.px(c, l, tp, 0, np - 1, 0xFF3A3834.toInt(), np, 1)
            val mw = max(4, np / 2); val mx = (np - mw) / 2; val mh = max(3, np / 3)
            pa.px(c, l, tp, mx - 1, np - 1 - mh - 1, 0xFF3A3834.toInt(), mw + 2, mh + 1)
            pa.px(c, l, tp, mx, np - 1 - mh, 0xFF161412.toInt(), mw, mh)
            pa.px(c, l, tp, mx + 1, np - 2 - mh, 0xFF161412.toInt(), mw - 2, 1)
            val s = w.airField?.smoke?.get(i) ?: 0f
            if (s > 0.03f) pa.px(c, l, tp, mx, np - 1 - mh, (min(120, (s * 200f).toInt()) shl 24) or 0x888888, mw, mh)
        }
    }

    /** Grey puffs that drift up and thin out above a flame. */
    private fun drawPuffs(c: Canvas, cx: Float, cy: Float, ts: Float, now: Long, seed: Int, amount: Float) {
        for (k in 0 until 3) {
            val ph = (((now / 14L + seed * 37L + k * 330L) % 1000L).toFloat()) / 1000f
            val rise = ph * ts * 1.1f
            val sway = kotlin.math.sin(now / 400.0 + seed + k * 2).toFloat() * ts * 0.12f * ph
            val r = ts * (0.07f + 0.16f * ph) * (0.6f + 0.4f * amount)
            val al = ((1f - ph) * 0.55f * amount * 255f).toInt().coerceIn(0, 255)
            paint.color = (al shl 24) or 0x6A6A6E
            c.drawCircle(cx + sway + (k - 1) * ts * 0.06f, cy - rise, r, paint)
        }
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

    /**
     * True when [p] is in the middle of chopping, mining, digging, taking apart or building something right next to them.
     * Sets [wkTile] to the target and [wkPhase] to where they are in the swing (0..1).
     */
    private fun workOf(w: World, p: Person, alpha: Float): Boolean {
        val a = p.action ?: return false
        val ty = a.type
        if (ty != ActionType.CHOP && ty != ActionType.MINE && ty != ActionType.DIG && ty != ActionType.DECONSTRUCT && ty != ActionType.BUILD && ty != ActionType.CLEAN) return false
        if (a.target < 0 || iz(a.target) != p.z) return false
        val working = if (ty == ActionType.BUILD) a.stage >= 3 else a.stage == 1
        if (!working) return false
        if (hypot(ix(a.target) + 0.5f - p.x, iy(a.target) + 0.5f - p.y) > 1.9f) return false
        wkTile = a.target
        wkPhase = (((w.tick + p.id * 3) % 8).toFloat() + alpha) / Anim.WORK_CYCLE
        return true
    }

    private fun drawPerson(c: Canvas, w: World, p: Person, alpha: Float, selected: Boolean, ts: Float) {
        val px = p.prevX + (p.x - p.prevX) * alpha
        val py = p.prevY + (p.y - p.prevY) * alpha
        val cx = sx(px)
        val dance = Festival.dancing(w, p)
        val cy = sy(py) - (if (dance) Math.abs(Math.sin(SystemClock.uptimeMillis() / 150.0 + p.id * 1.7)).toFloat() * ts * 0.1f else 0f)
        if (cx < -ts * 2 || cx > width + ts * 2 || cy < -ts * 2 || cy > height + ts * 2) return
        val lying = p.asleep || p.body.downed || (p.action?.type == ActionType.RECOVER && p.action?.stage == 1) || p.carriedBy != 0
        if (selected) {
            paint.color = 0x40FFC857
            c.drawCircle(cx, cy + ts * 0.1f, ts * 0.5f, paint)
            paint.style = Paint.Style.STROKE; paint.strokeWidth = ts * 0.05f; paint.color = Palette.ACCENT
            c.drawCircle(cx, cy + ts * 0.1f, ts * 0.5f, paint); paint.style = Paint.Style.FILL
        }
        // Size follows age: babies are small, children grow up toward the adults' height.
        val k = when { p.age < 1 -> 0.5f; p.age < 3 -> 0.62f; p.age < 13 -> 0.62f + 0.03f * (p.age - 3); p.age < 18 -> 0.96f; else -> 1f }
        val baseY = cy + ts * 0.28f
        fun yy(v: Float) = baseY - (baseY - (cy + ts * v)) * k
        fun xx(v: Float) = cx + ts * v * k
        val hairCol = Life.hairShade(p)
        // Breathing: when standing still the chest and head rise and settle (one art pixel at a time in the pixel view).
        val still = hypot(p.x - p.prevX, p.y - p.prevY) < 0.002f && !dance
        val breath = if (!still || lying) 0f else {
            val ph = Math.sin(SystemClock.uptimeMillis() / 1000.0 * 1.75 + p.id * 1.3).toFloat()
            if (layerOn) (if (ph > 0.1f) pa.u else 0f) * k else (ph * 0.5f + 0.5f) * ts * 0.02f * k
        }
        paint.color = 0x44000000
        rect.set(cx - ts * 0.3f * k, yy(0.18f), cx + ts * 0.3f * k, yy(0.32f)); c.drawOval(rect, paint)
        if (lying) {
            Figure.drawLying(c, p, paint, cx, yy(0.06f), ts * k, hairCol)
            if (p.body.downed) {
                text.textSize = ts * 0.35f
                text.color = Palette.BAD
                c.drawText("!", xx(0.35f), yy(-0.2f), text)
            } else {
                // Three Zs float up and away from the sleeper, growing and fading as they go.
                val t = SystemClock.uptimeMillis()
                for (i in 0..2) {
                    val ph = ((t / 2400f) + i / 3f + p.id * 0.173f) % 1f
                    val zx = xx(0.3f) + ph * ts * 0.24f * k + Math.sin(ph * 9.4).toFloat() * ts * 0.03f
                    val zy = yy(-0.12f) - ph * ts * 0.6f * k
                    val za = (min(1f, ph * 5f) * min(1f, (1f - ph) * 2.2f) * 255).toInt().coerceIn(0, 255)
                    val zs = max(context.dp(8f), ts * (0.2f + 0.22f * ph) * (0.75f + 0.25f * k))
                    val zc = if (i == 1) "Z" else "z"
                    later(c) { d ->
                        text.textSize = zs
                        text.color = (za shl 24) or 0x00B8C7FF
                        d.drawText(zc, zx, zy, text)
                    }
                }
            }
        } else {
            // Long hair hangs behind the body: drawn first so the shoulders and chest cover it.
            run {
                val hx0 = cx; val hy0 = yy(-0.26f) - breath; val hr0 = ts * 0.17f * k
                if (p.hair > 8f) {
                    paint.color = hairCol
                    val len = min(1f, p.hair / 30f) * ts * 0.34f * k
                    rect.set(hx0 - hr0 * 1.1f, hy0 - hr0 * 0.2f, hx0 + hr0 * 1.1f, hy0 + len); c.drawRoundRect(rect, hr0 * 0.6f, hr0 * 0.6f, paint)
                }
            }
            Figure.drawStanding(c, p, paint, cx, yy(-0.12f) - breath * 0.6f, yy(0.28f), ts * k)
            val preg = p.pregnancy
            if (preg != null && preg.progress(w) > 0.3f) {
                paint.color = p.color
                val bump = ts * 0.1f * k * (0.5f + preg.progress(w))
                rect.set(xx(-0.05f), yy(0.02f), xx(0.05f) + bump, yy(0.26f)); c.drawOval(rect, paint)
            }
            val hx = cx; val hy = yy(-0.26f) - breath; val hr = ts * 0.17f * k
            val hsx = Figure.headScaleX(p)
            paint.color = p.skin
            rect.set(hx - hr * hsx, hy - hr, hx + hr * hsx, hy + hr); c.drawOval(rect, paint)
            if (p.hair > 0.8f) {
                paint.color = hairCol
                val cap = if (p.hair < 3f) 150f else 190f
                rect.set(hx - hr * 1.05f * hsx, hy - hr * 1.05f, hx + hr * 1.05f * hsx, hy + hr * 1.05f)
                c.drawArc(rect, 180f - (cap - 180f) / 2f, cap, true, paint)
            }
            if (p.beard > 0.3f && !p.female && p.age >= 15) {
                paint.color = hairCol
                val bl = min(1f, p.beard / 8f) * hr * 0.55f
                val y0 = hy + hr * 0.5f
                val bh = (hy + hr * 1.05f + bl) - y0
                rect.set(hx - hr * 0.9f * hsx, y0 - bh, hx + hr * 0.9f * hsx, y0 + bh); c.drawArc(rect, 0f, 180f, true, paint)
            }
            if (zoom > 0.55f && p.age >= 3) {
                Gear.worn(w, p, Slot.NECK)?.let { n ->
                    val gem = n.kind == ThingKind.GEM_PENDANT
                    val ny = hy + hr * 1.12f
                    paint.color = if (gem) 0xFFD9C9A3.toInt() else 0xFF4FC3D9.toInt()
                    for (b in -2..2) c.drawCircle(hx + b * hr * 0.3f, ny + (2 - Math.abs(b)) * 0.0f + Math.abs(b) * hr * -0.0f + (2 - Math.abs(b)) * hr * 0.08f, ts * 0.022f * k, paint)
                    if (gem) { paint.color = 0xFFE5334F.toInt(); c.drawCircle(hx, ny + hr * 0.35f, ts * 0.04f * k, paint) }
                    else { paint.color = 0xFFF2C14E.toInt(); c.drawCircle(hx - hr * 0.3f, ny + hr * 0.16f, ts * 0.02f * k, paint) }
                }
                if (Gear.worn(w, p, Slot.EARS) != null) {
                    paint.color = 0xFFC9CED6.toInt()
                    c.drawCircle(hx - hr * hsx * 1.0f, hy + hr * 0.35f, ts * 0.028f * k, paint)
                    c.drawCircle(hx + hr * hsx * 1.0f, hy + hr * 0.35f, ts * 0.028f * k, paint)
                }
            }
            if (p.sweat > 0.45f) {
                paint.color = 0xFF7FD0FF.toInt()
                c.drawCircle(hx + hr * 1.15f, hy - hr * 0.3f, ts * 0.035f, paint)
                c.drawCircle(hx - hr * 1.2f, hy + hr * 0.1f, ts * 0.03f, paint)
            }
            // Hands (people have no arms on screen), swinging tools and weapons or loosing arrows.
            run {
                var mode = Anim.MODE_IDLE; var kind = 0; var tt = 0f
                var aimX = cx; var aimY = cy + ts; var held: ThingKind? = null
                val age = (w.tick - p.swingTick) + alpha
                val dur = Anim.duration(p.swingKind)
                if (p.swingKind > 0 && age >= 0f && age < dur) {
                    mode = Anim.MODE_SWING; kind = p.swingKind; tt = age / dur
                    aimX = sx(p.swingX); aimY = sy(p.swingY)
                    held = if (p.swingThing >= 0) ThingKind.values()[p.swingThing] else null
                } else if (workOf(w, p, alpha)) {
                    mode = Anim.MODE_WORK; tt = wkPhase
                    aimX = sx(ix(wkTile) + 0.5f); aimY = sy(iy(wkTile) + 0.5f)
                    if (p.action?.type == ActionType.CLEAN) {
                        mode = Anim.MODE_MOP
                        held = ToolNeed.held(w, p, ThingKind.MOP)?.kind
                    } else {
                        val skill = when (p.action?.type) { ActionType.CHOP -> Skill.WOODCUTTING; ActionType.BUILD, ActionType.DECONSTRUCT -> Skill.CONSTRUCTION; else -> Skill.MINING }
                        held = Gear.tool(w, p, skill)?.kind
                    }
                }
                val moving = hypot(p.x - p.prevX, p.y - p.prevY) > 0.002f
                Anim.drawLimbs(c, paint, p, cx, yy(-0.12f) - breath * 0.6f, yy(0.28f), ts * k, animClock + p.id * 1.7f, moving, mode, kind, tt, aimX, aimY, held)
            }
            if (p.carryBody != 0) {
                Care.anyPerson(w, p.carryBody - 1)?.let { dead -> Figure.drawLying(c, dead, paint, cx + ts * 0.05f * k, yy(-0.05f), ts * k * 0.9f, Life.hairShade(dead)) }
            }
            if (p.carry != CarryKind.NONE) {
                val icon = Icon.forCarry(p.carry)
                Icons.draw(c, icon, cx + ts * 0.3f, cy + ts * 0.05f, ts * 0.4f, Color.WHITE)
            }
            if (p.action?.type == ActionType.FIGHT || p.action?.type == ActionType.FIGHT_BEAST) {
                text.textSize = ts * 0.3f; text.color = Palette.BAD
                c.drawText("✶", cx - ts * 0.35f, cy - ts * 0.3f, text)
            }
            if (p.action?.type == ActionType.TEND_CHILD || p.action?.type == ActionType.LABOUR) {
                text.textSize = ts * 0.3f; text.color = 0xFFE88AB4.toInt()
                c.drawText("♥", cx + ts * 0.3f, cy - ts * 0.4f, text)
            }
        }
        if (p.illness != null) {
            paint.color = 0xFF9BD05C.toInt()
            c.drawCircle(cx, cy - ts * 0.62f * k - ts * 0.08f, ts * 0.06f, paint)
        }
        paint.color = Palette.mood(p.mood)
        c.drawCircle(cx + ts * 0.22f, cy - ts * 0.42f, ts * 0.065f, paint)
        if (p.body.bleedingPerHour() > 0.003f) {
            paint.color = 0xFFFF2020.toInt()
            c.drawCircle(cx - ts * 0.22f, cy - ts * 0.42f, ts * 0.065f, paint)
        }
        if (zoom > 0.6f && roofAt(w, p.tile) < 0.6f) later(c) { d ->
            text.textSize = max(context.dp(9f), ts * 0.28f)
            text.color = 0xAA000000.toInt()
            d.drawText(p.name, cx + 1, cy + ts * 0.62f + 1, text)
            text.color = if (selected) Palette.ACCENT else Color.WHITE
            d.drawText(p.name, cx, cy + ts * 0.62f, text)
        }
        val doing = p.emote
        if (doing != null && p.emoteUntil > w.tick && doing.isNotEmpty()) {
            val speaking = p.speechUntil > w.tick && p.speech.isNotEmpty()
            val shown = "*$doing*"
            later(c) { d ->
                text.textSize = max(context.dp(10f), ts * 0.32f)
                val tw = text.measureText(shown) + ts * 0.34f
                val bx = cx; val by = cy - ts * 0.85f - (if (speaking) text.textSize * 1.75f else 0f)
                rect.set(bx - tw / 2, by - text.textSize, bx + tw / 2, by + text.textSize * 0.35f)
                paint.color = 0xF22F6FDB.toInt()
                d.drawRoundRect(rect, ts * 0.15f, ts * 0.15f, paint)
                text.color = Color.WHITE
                d.drawText(shown, bx, by, text)
            }
        }
        if (p.speechUntil > w.tick && p.speech.isNotEmpty()) {
            val said = p.speech
            later(c) { d ->
                text.textSize = max(context.dp(10f), ts * 0.32f)
                val tw = text.measureText(said) + ts * 0.3f
                val bx = cx; val by = cy - ts * 0.85f
                rect.set(bx - tw / 2, by - text.textSize, bx + tw / 2, by + text.textSize * 0.35f)
                paint.color = 0xF2FFFFFF.toInt()
                d.drawRoundRect(rect, ts * 0.15f, ts * 0.15f, paint)
                text.color = 0xFF222222.toInt()
                d.drawText(said, bx, by, text)
            }
        }
    }

    // ------------------------------------------------------------------ roofs

    /** Rooms are roofed automatically once walls and doors close them in. The roof lifts off the room you are looking at. */
    private fun updateRoofs(w: World, now: Long, buildView: Boolean) {
        val dt = if (roofT == 0L) 0f else ((now - roofT) / 1000f).coerceIn(0f, 0.2f)
        roofT = now
        val openIds = HashSet<Int>()
        w.person(host.selectedId)?.let { val r = w.tiles[it.tile].room; if (r >= 0) openIds.add(r) }
        w.person(host.followId)?.let { val r = w.tiles[it.tile].room; if (r >= 0) openIds.add(r) }
        if (peekRoom >= 0 && now < peekUntil) openIds.add(peekRoom)
        // A roof over people is see-through, so you can watch them at home; empty rooms stay roofed.
        val occupied = HashSet<Int>()
        for (p in w.people) if (!p.body.dead && p.z == lv) { val r = w.tiles[p.tile].room; if (r >= 0) occupied.add(r) }
        for (id in w.rooms.keys) {
            val cur = roofAlpha[id] ?: 1f
            val target = if (buildView || id in openIds) 0f else if (id in occupied) 0.28f else 1f
            roofAlpha[id] = if (cur < target) min(target, cur + dt / 0.35f) else max(target, cur - dt / 0.35f)
        }
        if (roofAlpha.size > w.rooms.size) roofAlpha.keys.retainAll(w.rooms.keys)
    }

    private fun roofAt(w: World, tile: Int): Float {
        val r = w.tiles[tile].room
        return if (r < 0 || !host.showRoofs) 0f else roofAlpha[r] ?: 1f
    }

    /** Bunting and a glowing bonfire marking where the celebration is held. */
    private fun drawFestivalSpot(c: Canvas, w: World, lv: Int, ts: Float) {
        val f = w.festival ?: return
        if (iz(f.spot) != lv) return
        val cx = sx(ix(f.spot) + 0.5f); val cy = sy(iy(f.spot) + 0.5f)
        if (cx < -ts * 6 || cx > width + ts * 6 || cy < -ts * 6 || cy > height + ts * 6) return
        val on = w.tick >= f.startTick
        val cols = intArrayOf(0xFFE5524B.toInt(), 0xFFF2C14E.toInt(), 0xFF4FA3D9.toInt(), 0xFF6CBF5B.toInt())
        // A ring of small flags on poles around the gathering spot.
        val r = ts * 4.4f
        for (n in 0 until 12) {
            val ang = n / 12f * 6.2832f
            val fx = cx + Math.cos(ang.toDouble()).toFloat() * r; val fy = cy + Math.sin(ang.toDouble()).toFloat() * r * 0.85f
            paint.color = 0xFF6B4F33.toInt()
            c.drawRect(fx - ts * 0.02f, fy - ts * 0.36f, fx + ts * 0.02f, fy + ts * 0.04f, paint)
            paint.color = cols[n % 4]
            val wave = if (on) Math.sin(SystemClock.uptimeMillis() / 260.0 + n).toFloat() * ts * 0.03f else 0f
            val path = flagPath; path.reset()
            path.moveTo(fx + ts * 0.02f, fy - ts * 0.36f); path.lineTo(fx + ts * 0.22f, fy - ts * 0.30f + wave); path.lineTo(fx + ts * 0.02f, fy - ts * 0.22f)
            path.close(); c.drawPath(path, paint)
        }
        if (on) {
            // Warm glow and a little fire in the middle.
            val pulse = 0.85f + 0.15f * Math.sin(SystemClock.uptimeMillis() / 120.0).toFloat()
            paint.color = 0x22FFB347; c.drawCircle(cx, cy, ts * 2.4f * pulse, paint)
            paint.color = 0x33FFB347; c.drawCircle(cx, cy, ts * 1.4f * pulse, paint)
            paint.color = 0xFF5A3D24.toInt(); c.drawRect(cx - ts * 0.22f, cy + ts * 0.02f, cx + ts * 0.22f, cy + ts * 0.1f, paint)
            paint.color = 0xFFFF8A3D.toInt(); c.drawCircle(cx, cy - ts * 0.04f, ts * 0.16f * pulse, paint)
            paint.color = 0xFFFFD36B.toInt(); c.drawCircle(cx, cy - ts * 0.02f, ts * 0.08f * pulse, paint)
        }
    }
    private val flagPath = android.graphics.Path()
    private var festShown = -1L

    /** The room whose roof covers this tile: a room tile itself, or a wall or door tile that closes one in. */
    private fun roofRoom(w: World, x: Int, y: Int): Int {
        if (!inMap(x, y)) return -1
        val t = w.tiles[idx(x, y, lv)]
        if (t.room >= 0) return t.room
        if (!t.isWallLike) return -1
        for (dy in -1..1) for (dx in -1..1) {
            if (dx == 0 && dy == 0) continue
            val nx = x + dx; val ny = y + dy
            if (!inMap(nx, ny)) continue
            val r = w.tiles[idx(nx, ny, lv)].room
            if (r >= 0) return r
        }
        return -1
    }

    /** Smoke (grey) tints the tiles it fills; thin air (blue-violet) and firedamp (sickly green) show only in the air view. */
    private fun drawAir(c: Canvas, w: World, lv: Int, ts: Float) {
        val a = w.airField ?: return
        val base = (lv + GROUND) * LEVEL_TILES
        val end = base + LEVEL_TILES
        fun tint(map: HashMap<Int, Float>, rgb: Int, k: Float, floor: Float, cap: Float) {
            for ((i, v) in map) {
                if (i < base || i >= end || v < floor) continue
                val x = ix(i); val y = iy(i)
                val l = sx(x.toFloat()); val tp = sy(y.toFloat())
                if (l < -ts || l > width + ts || tp < -ts || tp > height + ts) continue
                val al = (min(cap, v * k) * 255f).toInt().coerceIn(0, 255)
                paint.color = (al shl 24) or rgb
                c.drawRect(l, tp, l + ts + 1f, tp + ts + 1f, paint)
            }
        }
        // Smoke always shows. Thin air and firedamp are invisible unless the air view is switched on: people can only smell them.
        if (host.showGas) {
            tint(a.low, 0x5A4FD0, 0.55f, 0.05f, 0.42f)
            tint(a.damp, 0x9ACD32, 0.9f, 0.02f, 0.5f)
        }
        tint(a.smoke, 0x3A3A3E, 0.6f, 0.03f, 0.78f)
    }

    private fun drawRoofs(c: Canvas, w: World, x0: Int, y0: Int, x1: Int, y1: Int, ts: Float) {
        val np = pa.grid(ts)
        for (y in y0..y1) for (x in x0..x1) {
            val rid = roofRoom(w, x, y)
            if (rid < 0) continue
            val a = roofAlpha[rid] ?: 1f
            if (a <= 0.01f) continue
            val room = w.rooms[rid] ?: continue
            val stone = room.stoneShare > 0.5f
            val al = (a * 0xF4).toInt()
            val l = sx(x.toFloat()); val tp = sy(y.toFloat())
            paint.color = ((al shl 24) or (if (stone) 0x6C7078 else 0x7B5334))
            c.drawRect(l, tp, l + ts + 1f, tp + ts + 1f, paint)
            // Overlapping shingles: courses of short tiles, each row shifted half a tile, with a shadow under every course.
            val shadow = ((a * 0x46).toInt() shl 24)
            val edge = ((a * 0x30).toInt() shl 24)
            val light = ((a * 0x1C).toInt() shl 24) or 0xFFFFFF
            val dark = ((a * 0x1C).toInt() shl 24)
            var gy = 0
            while (gy < np) {
                val rowG = y * np + gy
                val course = rowG / 4
                val inCourse = 4 - rowG % 4
                val h = min(inCourse, np - gy)
                val shift = if (course % 2 == 0) 0 else 3
                var gx = 0
                while (gx < np) {
                    val col = x * np + gx + shift
                    val seg = min(6 - col % 6, np - gx)
                    val shingle = col / 6
                    val hv = pa.hs(course * 7919 + shingle * 104729) % 4
                    if (hv == 0) pa.px(c, l, tp, gx, gy, light, seg, h) else if (hv == 1) pa.px(c, l, tp, gx, gy, dark, seg, h)
                    if (col % 6 == 0) pa.px(c, l, tp, gx, gy, edge, 1, h)
                    gx += seg
                }
                if (rowG % 4 + h == 4) pa.px(c, l, tp, 0, gy + h - 1, shadow, np, 1)
                gy += h
            }
            // A darker eave on every edge where the roof ends.
            val eave = ((a * 0x55).toInt() shl 24)
            paint.color = eave
            val e = ts * 0.1f
            if (roofRoom(w, x, y - 1) != rid) c.drawRect(l, tp, l + ts, tp + e, paint)
            if (roofRoom(w, x, y + 1) != rid) c.drawRect(l, tp + ts - e, l + ts, tp + ts, paint)
            if (roofRoom(w, x - 1, y) != rid) c.drawRect(l, tp, l + e, tp + ts, paint)
            if (roofRoom(w, x + 1, y) != rid) c.drawRect(l + ts - e, tp, l + ts, tp + ts, paint)
        }
    }

    private fun drawWeather(c: Canvas, w: World, now: Long) {
        when (w.weather) {
            Weather.RAIN, Weather.STORM -> {
                paint.color = 0x55B8D0FF; paint.strokeWidth = context.dp(1.2f)
                val n = if (w.weather == Weather.STORM) 140 else 80
                for (k in 0 until n) {
                    val h = hash(k * 7919)
                    val x = ((h and 0xFFFF) / 65535f * width + now * 0.05f) % width
                    val y = (((h ushr 16) and 0xFFFF) / 65535f * height + now * 0.9f) % height
                    c.drawLine(x, y, x - context.dp(3f), y + context.dp(12f), paint)
                }
                if (w.weather == Weather.STORM && (now / 97) % 61 == 0L) {
                    paint.color = 0x55FFFFFF; c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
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
