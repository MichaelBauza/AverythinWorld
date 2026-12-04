package com.averythin.world.ui

import com.averythin.world.sim.Atmosphere
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import com.averythin.world.sim.AState
import com.averythin.world.sim.Beasts
import com.averythin.world.sim.Graves
import com.averythin.world.sim.Decay
import com.averythin.world.sim.Cell
import com.averythin.world.sim.Levels
import com.averythin.world.sim.MIN_Z
import com.averythin.world.sim.canDigDown
import com.averythin.world.sim.digWarning
import com.averythin.world.sim.iz
import com.averythin.world.sim.onLevel
import com.averythin.world.sim.yieldOf
import com.averythin.world.sim.Designation
import com.averythin.world.sim.TICKS_PER_HOUR
import com.averythin.world.sim.animalAt
import com.averythin.world.sim.Feature
import com.averythin.world.sim.Person
import com.averythin.world.sim.Structure
import com.averythin.world.sim.CRATE_CAP
import com.averythin.world.sim.boxCount
import com.averythin.world.sim.Crop
import com.averythin.world.sim.setDoorMode
import com.averythin.world.sim.Recipes
import com.averythin.world.sim.Thing
import com.averythin.world.sim.ThingCat
import com.averythin.world.sim.qualityRank
import com.averythin.world.sim.structureValue
import com.averythin.world.sim.thing
import com.averythin.world.sim.Terrain
import com.averythin.world.sim.World
import com.averythin.world.sim.cancelBlueprint
import com.averythin.world.sim.prioritizeBuild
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
        Figure.drawBust(c, who, p, cx, cy, rad)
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
            if (t.urgent) lines.add("Top priority: someone is on their way.")
            actions.add(TileAction("Build now", Icon.CHECK) { w.prioritizeBuild(i) })
            actions.add(TileAction("Cancel plan", Icon.CANCEL) { w.cancelBlueprint(i) })
        }
        s != null -> {
            title = s.label
            icon = Icon.forStructure(s)
            lines.add(s.desc)
            if (t.builtQuality > 0f) lines.add("${qualityRank(t.builtQuality)} work" +
                (if (t.builtBy.isNotEmpty()) " by ${t.builtBy}" else "") + (if (t.builtYear > 0) ", year ${t.builtYear}" else "") +
                " · worth about ${structureValue(s, t.builtQuality)}")
            if (s.isBench) {
                val n = w.bills.count { b -> Recipes.get(b.recipe)?.bench == s }
                lines.add(if (n == 0) "No orders yet. Open Craft to set some." else "$n standing order" + (if (n > 1) "s" else "") + " for this kind of workshop.")
            }
            if (s == Structure.DOOR) {
                val m = t.doorMode
                lines.add(when (m) {
                    1 -> "Locked: nobody can get through."
                    2 -> "Held open: anyone may pass at any time."
                    else -> "Automatic: swings open as people walk through and closes behind them."
                })
                if (m != 0) actions.add(TileAction("Automatic", Icon.DOOR) { w.setDoorMode(i, 0) })
                if (m != 1) actions.add(TileAction("Lock", Icon.CROSS) { w.setDoorMode(i, 1) })
                if (m != 2) actions.add(TileAction("Hold open", Icon.CHECK) { w.setDoorMode(i, 2) })
            }
            if (s == Structure.BED) lines.add(w.person(t.owner)?.let { "Belongs to ${it.name}." } ?: "Not claimed yet.")
            if (s == Structure.CRATE) lines.add("Holds ${w.boxCount(i)} of $CRATE_CAP tools, clothes, weapons and toys.")
            if (t.designation == Designation.DECONSTRUCT) {
                lines.add("Marked to be taken apart.")
                actions.add(TileAction("Keep it", Icon.CANCEL) { t.designation = Designation.NONE })
            } else actions.add(TileAction("Take apart", Icon.REMOVE) { w.designate(i, Designation.DECONSTRUCT) })
        }
        t.crop != null -> {
            val c = t.crop!!
            title = "${c.label} field"; icon = Icon.forCrop(c)
            lines.add(when {
                t.cropGrowth < 0f -> "Bare soil. A farmer will sow it."
                t.cropGrowth >= 1f -> "Ripe: ready to harvest (about ${c.perPlot} ${c.yields.label})."
                else -> "Growing: ${(t.cropGrowth * 100).toInt()}% of the way to harvest."
            })
            lines.add(c.note)
            if (w.season == com.averythin.world.sim.Season.WINTER && c.winter <= 0f) lines.add("Nothing grows in winter.")
            if (c.rate(w.season) > 0f) lines.add("This season: ${(c.rate(w.season) * 100).toInt()}% growth speed.")
            if (w.dryDays >= 5) lines.add(if (com.averythin.world.sim.Farming.irrigated(w, i)) "A dry spell, but water is close by." else "Dry spell: ${w.dryDays} days without rain. Growth is stunted.")
            if (!c.hardy && w.minTempTonight() < 3f && t.cropGrowth in 0f..0.999f) lines.add("Frost is likely tonight and may kill it.")
            actions.add(TileAction("Plough under", Icon.REMOVE) { w.setField(i, null) })
            for (o in Crop.values()) if (o != c) actions.add(TileAction(o.label, Icon.forCrop(o)) { w.setField(i, o) })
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
            lines.add("Mining gives stone for stone walls, stoves and hearths." + if (t.vein) " Flecks of ore show in this one: it will yield iron ore." else "")
            if (t.designation == Designation.MINE) actions.add(TileAction("Unmark", Icon.CANCEL) { t.designation = Designation.NONE })
            else actions.add(TileAction("Mark to mine", Icon.PICK) { w.designate(i, Designation.MINE) })
        }
        t.feature == Feature.CAMPFIRE -> {
            title = "Campfire"; icon = Icon.HEARTH
            lines.add(if (w.fireLit) "Burning. Warms and lights everyone nearby." else "Out. It relights when there's wood in storage.")
            lines.add("${w.wood} wood in storage.")
        }
        t.cell == Cell.WATER -> {
            title = "Underground water"; icon = Icon.DIG_DOWN
            lines.add("Solid water: a river bed, lake bed or buried pool. Do not break into it from below the water line.")
        }
        t.cell.solid -> {
            title = t.cell.label; icon = Icon.PICK
            val (k, n) = yieldOf(t.cell, 0)
            lines.add(when (t.cell) {
                Cell.DIRT -> "Soil. Easy to dig; it yields nothing."
                Cell.ROCK -> "Solid rock. Mining it gives about $n stone and opens the cell as a tunnel."
                Cell.IRON_ORE -> "Iron ore. Mining it gives about $n ore for the forge."
                Cell.COAL -> "Coal. Mining it gives about $n coal."
                Cell.SAND -> "Sand. Digging gives about $n sand for glassmaking."
                Cell.GEMS -> "A seam of gems. Mining it gives a few."
                else -> ""
            })
            val risk = Levels.waterRisk(w, i)
            if (risk > 0) lines.add(Levels.riskText(risk))
            if (t.designation == Designation.MINE) actions.add(TileAction("Unmark", Icon.CANCEL) { t.designation = Designation.NONE })
            else actions.add(TileAction("Mark to mine", Icon.PICK) {
                if (risk >= 3) t.floodOk = false
                w.designate(i, Designation.MINE)
            })
            if (risk >= 3) lines.add("Marking it asks for confirmation from the dig tool; people will not open it until you confirm.")
        }
        t.water -> {
            title = "Flooded"; icon = Icon.DIG_DOWN
            lines.add("Water has flooded this space. Nobody can walk here, and anyone caught in it may drown.")
        }
        t.terrain == Terrain.WATER -> { title = "Water"; lines.add("People come here to wash.") }
        else -> {
            if (t.floored) { title = "Wood floor"; lines.add("Boards laid over the ${t.terrain.label.lowercase()}.") } else title = t.terrain.label
            if (t.terrain == Terrain.SAND) {
                lines.add("Sand can be dug and fired into glass.")
                if (t.designation == Designation.DIG) actions.add(TileAction("Unmark", Icon.CANCEL) { t.designation = Designation.NONE })
                else if (t.thing < 0) actions.add(TileAction("Dig sand", Icon.SHOVEL) { w.designate(i, Designation.DIG) })
            } else if ((t.terrain == Terrain.GRASS || t.terrain == Terrain.DIRT) && t.thing < 0 && t.itemCount == 0)
                actions.add(TileAction("Make field", Icon.FIELD) { w.setField(i, Crop.GRAIN) })
        }
    }
    val z = iz(i)
    if (z != 0) lines.add(0, if (z > 0) "Level +$z, above the ground." else "Level $z, below the ground.")
    if (s == Structure.CHIMNEY) lines.add(if (t.link >= 0 && iz(t.link) > z) "The flue runs up to level ${iz(t.link)}." else "The open top of the flue: smoke leaves here.")
    if (s == Structure.STAIRS || s == Structure.LADDER) {
        val to = if (t.link >= 0) iz(t.link) else null
        if (to != null) lines.add("Leads ${if (to > z) "up" else "down"} to level ${if (to > 0) "+$to" else "$to"}.")
    }
    if (!t.cell.solid && !t.water && w.canDigDown(i) == null) {
        val risk = Levels.waterRisk(w, onLevel(i, z - 1))
        if (risk > 0) lines.add("Below: " + Levels.riskText(risk))
        if (t.designation == Designation.DIG_DOWN) actions.add(TileAction("Unmark dig", Icon.CANCEL) { t.designation = Designation.NONE })
        else actions.add(TileAction("Dig down", Icon.DIG_DOWN) { if (risk < 3) w.designate(i, Designation.DIG_DOWN) })
    }
    if (!t.cell.solid && !t.water && w.moist[i] > 0) lines.add("The ground here is damp.")
    if (t.fire > 0) lines.add("On fire! Someone will beat it out. Keep clear.")
    if (t.wet > 0.05f) lines.add(t.liquid.label.replaceFirstChar { it.uppercase() } + " on the floor" + (if (t.liquid == com.averythin.world.sim.Liquid.ALE) ": it burns if a flame reaches it." else ".") + " Slippery.")
    if (t.gore > 0.08f) lines.add(if (t.gore > 0.5f) "A pool of blood." else "Blood stains the floor.")
    if (t.filth > 0.2f && (t.room >= 0 || t.floored)) lines.add(if (t.filth > 0.6f) "Filthy: tracked in mud and grime." else "Dirty from foot traffic.")
    val bare = s == null && bp == null && t.crop == null && t.feature == Feature.NONE && !t.cell.solid
    w.things[t.thing]?.let { th ->
        if (bare) { title = th.describe().replaceFirstChar { it.uppercase() }; icon = if (th.kind.cat == com.averythin.world.sim.ThingCat.TOY && th.kind.music) Icon.MUSIC else Icon.ITEM }
        icon = icon ?: Icon.ITEM
        lines.add("${th.indefinite().replaceFirstChar { it.uppercase() }} lies here" + if (th.placed) ", set out as decoration." else ".")
        lines.addAll(thingLines(w, th))
    }
    if (t.itemCount > 0) {
        if (bare && t.thing < 0) { title = "${t.itemCount} ${t.item.label}".replaceFirstChar { it.uppercase() }; icon = Icon.forCarry(t.item) }
        lines.add("${t.itemCount} ${t.item.label}" + if (t.stockpile) " in storage" else " lying here (someone will carry it to storage)")
    }
    if (w.haulPending(i) || t.designation == Designation.HAUL) {
        if (t.designation == Designation.HAUL) { lines.add("Marked to be hauled first."); actions.add(TileAction("Cancel haul", Icon.CANCEL) { t.designation = Designation.NONE }) }
        else actions.add(TileAction("Haul now", Icon.CRATE) { w.designate(i, Designation.HAUL) })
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
    w.graves?.get(i)?.let { g ->
        val tomb = g.marker == com.averythin.world.sim.CarryKind.TOMBSTONE; val cross = g.marker == com.averythin.world.sim.CarryKind.CROSS
        if (s == null && bp == null) {
            title = when {
                !g.occupied -> "Open grave"
                tomb -> "Tombstone"
                cross -> "Wooden cross"
                else -> "Unmarked grave"
            }
            icon = if (tomb) Icon.TOMBSTONE else if (cross) Icon.GRAVE_CROSS else Icon.SPADE
        }
        val head = ArrayList<String>()
        if (!g.occupied) head.add("Freshly dug and waiting. Someone will carry the next of the dead here.")
        else if (tomb || cross) {
            head.add(g.name)
            if (g.born.isNotEmpty()) head.add("Born: " + g.born)
            head.add("Died: " + g.died + if (g.ageAtDeath > 0) ", aged ${g.ageAtDeath}" else "")
            head.add("Laid to rest: " + Graves.dateText(w, g.buriedTick))
        } else {
            head.add("Someone lies here, but there is nothing to say who. A tombstone or cross would name them.")
            head.add("Buried: " + Graves.dateText(w, g.buriedTick))
        }
        val fl = Graves.flowersFresh(w, g)
        head.add("Marker: " + when (g.marker) { com.averythin.world.sim.CarryKind.TOMBSTONE -> "stone tombstone"; com.averythin.world.sim.CarryKind.CROSS -> "wooden cross"; else -> "none" } +
            " · Flowers: " + (if (fl) "fresh" else if (g.flowersTick > 0L) "withered" else "none") +
            " · Border: " + when (g.border) { com.averythin.world.sim.CarryKind.BORDER_STONE -> "stone"; com.averythin.world.sim.CarryKind.BORDER_WOOD -> "wooden"; else -> "none" })
        if (g.occupied && !fl) head.add("Without fresh flowers the dead may rise as a ghost and sulk around the colony.")
        lines.addAll(0, head)
        actions.add(0, TileAction("Marker: " + listOf("any", "tombstone", "cross", "none")[g.wantMarker], Icon.TOMBSTONE) { g.wantMarker = (g.wantMarker + 1) % 4 })
        actions.add(1, TileAction("Border: " + listOf("any", "wood", "stone", "none")[g.wantBorder], Icon.GRAVE_BORDER) { g.wantBorder = (g.wantBorder + 1) % 4 })
        actions.add(2, TileAction(if (g.wantFlowers) "Flowers: yes" else "Flowers: no", Icon.FLOWER) { g.wantFlowers = !g.wantFlowers })
    }
    t.carcass?.let { c ->
        if (s == null && bp == null) { title = Beasts.article(c.species.label).replaceFirstChar { it.uppercase() } + " carcass"; icon = Icon.MEAT }
        val hours = ((w.tick - c.tick) / TICKS_PER_HOUR).toInt()
        lines.add(0, "${c.species.label.replaceFirstChar { it.uppercase() }} ${c.how}, " + (if (hours < 1) "just now" else if (hours < 48) "$hours hours ago" else "${hours / 24} days ago") + ".")
        val cs = Decay.carcassStage(w, c)
        lines.add(1, when (cs) {
            0 -> "Fresh. A hunter will carry it to storage, then a butcher cuts the meat" + (if (c.species.hides > 0) ", hides" else "") + (if (c.species.pelts > 0) ", pelts" else "") + "."
            1 -> "Starting to turn. Still fit to butcher, but the meat will be poorer."
            2 -> "Rotting. Too far gone to butcher."
            else -> "Picked clean: only bones are left."
        })
    }
    w.animalAt(i)?.let { an ->
        title = an.species.label.replaceFirstChar { it.uppercase() }
        icon = Icon.HUNT
        val head = ArrayList<String>()
        head.add("${Beasts.describe(w, an)} · ${an.healthWord()}" + if (an.marked) " · marked for the hunters" else "")
        head.add(when (an.species) {
            com.averythin.world.sim.Species.RABBIT -> "Small and quick. Skittish. About ${an.species.meat} meat."
            com.averythin.world.sim.Species.DEER -> "Shy, but kicks and butts when cornered. Good meat and hides."
            com.averythin.world.sim.Species.BOAR -> "Tough and bad-tempered. Gores low, at the legs. Good meat and hides."
            com.averythin.world.sim.Species.WOLF -> "Hunts in packs and takes the lone and the weak. Fears fire. Pelts."
            com.averythin.world.sim.Species.BEAR -> "Enormous strength and endurance. Only the skilled and well armed should try. Pelts and a great deal of meat."
        })
        if (an.tame) {
            val own = w.person(an.ownerId)?.name
            head.add((if (an.petName.isNotEmpty()) "${an.petName} is tame" else "Tame") + (if (own != null) ": follows $own." else "."))
        } else if (an.trust > 0.02f) head.add("Trusts the colony ${(an.trust * 100).toInt()}% — keep feeding and petting it to win it over.")
        else if (an.species != com.averythin.world.sim.Species.BEAR) head.add("Select a person, tap their heart button, then tap this animal to feed or pet it.")
        if (an.kills > 0) head.add("Has killed ${an.kills} ${if (an.kills == 1) "person" else "people"}.")
        else if (an.mauled > 0) head.add("Has hurt ${an.mauled} ${if (an.mauled == 1) "person" else "people"}.")
        if (an.woundNotes.isNotEmpty()) head.add("Wounds: " + an.woundNotes.takeLast(3).joinToString(", ") + ".")
        lines.addAll(0, head)
        actions.add(0, if (an.marked) TileAction("Unmark", Icon.CANCEL) { Beasts.mark(w, an, false) }
            else TileAction("Mark to hunt", Icon.HUNT) { Beasts.mark(w, an, true) })
    }
    Atmosphere.feel(w, i)?.let { lines.add(it) }
    return TileInfo(title, lines, actions, icon)
}


/** Who made a thing, how good it is, what it is worth, its state. */
fun thingLines(w: World, th: Thing): List<String> {
    val out = ArrayList<String>()
    out.add("Made by ${th.makerName} in year ${th.year}" + (if (th.origin.isNotEmpty()) " (${th.origin})" else "") + ".")
    out.add("${th.rank} quality · worth ${th.value} · ${th.condition}")
    if (th.kind.cat == ThingCat.WEAPON) out.add("Hits for ${(th.kind.power * 100).toInt()}% force" + if (th.kills > 0) " · has killed ${th.kills}" else "")
    if (th.kind.cat == ThingCat.CLOTHING) out.add("Warmth ${(th.kind.warmth * 100).toInt()}% on the ${th.kind.slot?.label?.lowercase() ?: "body"}")
    if (th.kind.cat == ThingCat.DECOR) out.add("Adds beauty to the room it stands in.")
    if (th.kind.cat == ThingCat.FURNITURE) out.add(if (th.kind.crib) "A baby put to sleep here is safer and better cared for." else if (th.kind.throne) "A seat of rule: a king or queen feels better with one standing in the colony." else "A place to sit, and a little beauty for the room.")
    if (th.kind.cat == ThingCat.TOY) out.add((if (th.kind.music) "Played for fun, and the tune cheers everyone nearby." else "Played with for fun.") +
        (if (th.kind.players >= 2) " Better with company." else "") + (if (th.kind.minAge > 0) " For ages ${th.kind.minAge} and up." else ""))
    if (th.kind.armor > 0f) out.add("Turns aside about ${(th.kind.armor * 100).toInt()}% of a blow to the body it covers.")
    if (th.kind.ranged) out.add("Shoots arrows from a distance. Used for hunting.")
    if (th.owner >= 0) w.person(th.owner)?.let { out.add("Held by ${it.name}.") }
    return out
}
