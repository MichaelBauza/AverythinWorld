package com.averythin.world.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.averythin.world.sim.Designation
import com.averythin.world.sim.Feature
import com.averythin.world.sim.Person
import com.averythin.world.sim.Structure
import com.averythin.world.sim.Terrain
import com.averythin.world.sim.World
import com.averythin.world.sim.cancelBlueprint
import com.averythin.world.sim.materialsMissing
import com.averythin.world.sim.roomAt
import com.averythin.world.sim.setStockpile

/** Round portrait for the inspector header. */
class AvatarView(context: Context, private val sizeDp: Float = 46f) : View(context) {
    var person: Person? = null
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val clip = Path()

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(context.dpi(sizeDp), context.dpi(sizeDp))
    }

    override fun onDraw(c: Canvas) {
        val who = person ?: return
        val cx = width / 2f; val cy = height / 2f; val rad = width / 2f - context.dp(3f)
        clip.reset(); clip.addCircle(cx, cy, rad, Path.Direction.CW)
        c.save(); c.clipPath(clip)
        p.style = Paint.Style.FILL; p.color = 0xFF2E3640.toInt(); c.drawCircle(cx, cy, rad, p)
        p.color = who.color; r.set(cx - rad * 0.8f, cy + rad * 0.25f, cx + rad * 0.8f, cy + rad * 1.6f); c.drawOval(r, p)
        p.color = who.skin; c.drawCircle(cx, cy - rad * 0.12f, rad * 0.42f, p)
        c.restore()
        p.style = Paint.Style.STROKE; p.strokeWidth = context.dp(2.5f); p.color = Palette.mood(who.mood)
        c.drawCircle(cx, cy, rad + context.dp(1f), p)
    }
}

class TileAction(val label: String, val icon: Icon, val run: () -> Unit)
class TileInfo(val title: String, val lines: List<String>, val actions: List<TileAction>, val icon: Icon?)

/** Plain-language description of a tile, and what the player can do with it. */
fun describeTile(w: World, i: Int): TileInfo {
    val t = w.tiles[i]
    val lines = ArrayList<String>()
    val actions = ArrayList<TileAction>()
    var title: String
    var icon: Icon? = null

    val bp = t.blueprint
    val s = t.structure
    when {
        bp != null -> {
            title = "Planned: ${bp.label.lowercase()}"
            icon = Icon.forStructure(bp)
            val (mw, ms) = w.materialsMissing(i)
            lines.add("${(t.buildProgress * 100).toInt()}% built" + (if (mw + ms > 0) " · still needs " + listOfNotNull(
                if (mw > 0) "$mw wood" else null, if (ms > 0) "$ms stone" else null).joinToString(" + ") else " · materials ready"))
            if (mw > w.wood || ms > w.stone) lines.add("Not enough in storage yet. Chop trees or mine boulders.")
            lines.add(bp.desc)
            actions.add(TileAction("Cancel plan", Icon.CANCEL) { w.cancelBlueprint(i) })
        }
        s != null -> {
            title = s.label
            icon = Icon.forStructure(s)
            lines.add(s.desc)
            if (s == Structure.BED) lines.add(w.person(t.owner)?.let { "Belongs to ${it.name}." } ?: "Not claimed yet.")
            if (t.designation == Designation.DECONSTRUCT) {
                lines.add("Marked to be taken apart.")
                actions.add(TileAction("Keep it", Icon.CANCEL) { t.designation = Designation.NONE })
            } else actions.add(TileAction("Take apart", Icon.REMOVE) { w.designate(i, Designation.DECONSTRUCT) })
        }
        t.feature == Feature.TREE -> {
            title = "Tree"; icon = Icon.WOOD
            lines.add("Chopping gives about 7 wood. Wood fuels the fire and builds things.")
            if (t.designation == Designation.CHOP) actions.add(TileAction("Unmark", Icon.CANCEL) { t.designation = Designation.NONE })
            else actions.add(TileAction("Mark to chop", Icon.AXE) { w.designate(i, Designation.CHOP) })
        }
        t.feature == Feature.BUSH -> {
            title = "Berry bush"; icon = Icon.BERRY
            lines.add(if (t.berries > 0) "${t.berries} ripe berries." else if (w.season.name == "WINTER") "Bare for the winter." else "Regrowing berries.")
            if (t.designation == Designation.HARVEST) actions.add(TileAction("Unmark", Icon.CANCEL) { t.designation = Designation.NONE })
            else actions.add(TileAction("Mark to harvest", Icon.BASKET) { w.designate(i, Designation.HARVEST) })
        }
        t.feature == Feature.BOULDER -> {
            title = "Boulder"; icon = Icon.STONE
            lines.add("Mining gives stone for stone walls, stoves and hearths.")
            if (t.designation == Designation.MINE) actions.add(TileAction("Unmark", Icon.CANCEL) { t.designation = Designation.NONE })
            else actions.add(TileAction("Mark to mine", Icon.PICK) { w.designate(i, Designation.MINE) })
        }
        t.feature == Feature.CAMPFIRE -> {
            title = "Campfire"; icon = Icon.HEARTH
            lines.add(if (w.fireLit) "Burning. Warms and lights everyone nearby." else "Out. It relights when there's wood in storage.")
            lines.add("${w.wood} wood in storage.")
        }
        t.terrain == Terrain.WATER -> { title = "Water"; lines.add("People come here to wash.") }
        else -> { title = t.terrain.label; if (t.floored) lines.add("Wood floor.") }
    }
    if (t.itemCount > 0) {
        lines.add("${t.itemCount} ${t.item.label}" + if (t.stockpile) " in storage" else " lying here (someone will carry it to storage)")
    }
    if (t.stockpile) {
        lines.add("Part of a storage area.")
        actions.add(TileAction("Remove storage", Icon.ZONE_OFF) { w.setStockpile(i, false) })
    }
    w.roomAt(i)?.let { room ->
        lines.add("${room.role} · ${room.quality} (${room.tiles.size} tiles, score ${room.score.toInt()})")
    }
    if (t.floored && s == null && bp == null && t.designation != Designation.DECONSTRUCT)
        actions.add(TileAction("Remove floor", Icon.REMOVE) { w.designate(i, Designation.DECONSTRUCT) })
    return TileInfo(title, lines, actions, icon)
}
