package com.averythin.world.sim

import kotlin.math.max
import kotlin.math.min

// ==================================================================== dirt, blood, spills and fire
//
// Feet carry mud indoors, wounds leave trails, cups spill, and all of it stays until someone cleans it.
// Wet floors trip people; spilled drink soaks in through bare feet; spilled spirits burn if a flame reaches them.

enum class Liquid(val label: String, val flammable: Boolean, val dryPerHour: Float) {
    NONE("", false, 1f), WATER("water", false, 0.12f), ALE("spilled ale", true, 0.025f), LAUDANUM("spilled laudanum", false, 0.04f)
}

object Grime {
    private val wooden = setOf(Structure.WALL_WOOD, Structure.DOOR, Structure.BED, Structure.TABLE, Structure.STOOL, Structure.LADDER,
        Structure.WORKBENCH, Structure.LOOM, Structure.BREWERY, Structure.CURING_RACK, Structure.TANNING_RACK, Structure.RESEARCH_TABLE, Structure.DRUG_STATION)

    private fun indoors(t: Tile) = t.room >= 0 || t.floored

    fun mark(w: World, i: Int) { w.grimySet().add(i) }

    // ------------------------------------------------------------ making a mess

    /** Pour [amount] of a liquid on a tile. A bigger puddle of something else replaces a small one. */
    fun spill(w: World, i: Int, liquid: Liquid, amount: Float) {
        if (i < 0 || liquid == Liquid.NONE) return
        val t = w.tiles[i]
        if (t.water || t.cell.solid) return
        if (t.liq == liquid.ordinal || t.wet < 0.05f) { t.liq = liquid.ordinal; t.wet = min(1f, t.wet + amount) }
        else if (amount > t.wet) { t.liq = liquid.ordinal; t.wet = min(1f, amount) }
        else t.wet = min(1f, t.wet + amount * 0.3f)
        mark(w, i)
    }

    fun bleed(w: World, i: Int, amount: Float) {
        val t = w.tiles[i]
        if (t.water || t.cell.solid) return
        t.gore = min(1f, t.gore + amount)
        mark(w, i)
    }

    /** A person stepped onto a new tile. */
    fun step(w: World, p: Person) {
        val i = p.tile
        if (i == p.lastGrimeTile) return
        p.lastGrimeTile = i
        val t = w.tiles[i]
        if (t.water) return
        val inside = indoors(t)
        if (inside) {
            if (p.footDirt > 0.02f) { t.filth = min(1f, t.filth + p.footDirt * 0.2f); p.footDirt *= 0.6f }
            else t.filth = min(1f, t.filth + (if (t.floored) 0.005f else 0.003f))      // plain traffic
            mark(w, i)
        } else {
            val mud = when (t.terrain) {
                Terrain.DIRT -> 1f
                Terrain.SAND -> 0.5f
                Terrain.GRASS -> if (w.weather.wet || w.season == Season.WINTER) 0.55f else 0.05f
                else -> 0f
            }
            if (mud > 0f) p.footDirt = min(1f, p.footDirt + 0.04f * mud)
        }
        // Wounds leave a trail until they are bandaged.
        val bleeding = p.body.bleedingPerHour()
        if (bleeding > 0.003f && !p.body.dead) bleed(w, i, min(0.5f, 0.12f + bleeding * 14f))
        if (p.footGore > 0.03f) { bleed(w, i, p.footGore * 0.25f); p.footGore *= 0.5f }
        if (t.gore > 0.25f) {
            p.footGore = max(p.footGore, t.gore * 0.35f)
            if (p.footGore > 0.3f && w.rng.nextFloat() < 0.04f) p.remember(w, MemoryKind.STEPPED_IN, what = "blood")
        }
        // Liquids underfoot.
        if (t.wet > 0.05f) liquidUnderfoot(w, p, t, i, true)
        if (t.fire > 0) burnIn(w, p)
    }

    private fun barefoot(w: World, p: Person) = Gear.worn(w, p, Slot.FEET) == null

    private fun liquidUnderfoot(w: World, p: Person, t: Tile, i: Int, entering: Boolean) {
        val liq = t.liquid
        if (liq == Liquid.NONE) return
        val bare = barefoot(w, p)
        if (entering && !p.asleep && !p.body.downed && p.action?.type != ActionType.PASSED_OUT) {
            var chance = 0.05f * t.wet
            if (Substances.intox(p) > 1.5f) chance *= 2.2f
            if (p.body.moving < 0.7f) chance *= 1.8f
            chance *= max(0.4f, 1f - 0.03f * p.skill(Skill.ATHLETICS).level)
            if (liq == Liquid.ALE) chance *= 1.3f
            if (w.rng.nextFloat() < chance) {
                p.remember(w, MemoryKind.SLIPPED)
                Ai.fall(w, p, "slipping on ${liq.label}")
                return
            }
        }
        if (bare) absorb(w, p, liq, t.wet * (if (entering) 1f else 0.4f))
    }

    /** What soaks in through bare skin. */
    private fun absorb(w: World, p: Person, liq: Liquid, amount: Float) {
        when (liq) {
            Liquid.WATER -> p.hydration = min(1f, p.hydration + 0.01f * amount)
            Liquid.ALE -> { p.gut += 0.12f * amount; p.lastDrink = max(p.lastDrink, w.tick - 30) }
            Liquid.LAUDANUM -> {
                if (p.opioid < 1.2f) p.opioid += 0.14f * amount
                if (!p.softWarnedLaud && p.opioid > 0.3f) { p.softWarnedLaud = true; w.log("${p.name} feels woozy: spilled laudanum is soaking in through bare feet.", LogKind.BODY) }
            }
            Liquid.NONE -> {}
        }
    }

    /** Every 10 ticks: pools of blood under the bleeding, and what standing in a puddle does. */
    fun pool(w: World, p: Person) {
        if (p.body.dead || p.age < 1) return
        val t = w.tiles[p.tile]
        val bleeding = p.body.bleedingPerHour()
        if (bleeding > 0.004f) bleed(w, p.tile, min(0.2f, 0.01f + bleeding * 4f))
        if (t.wet > 0.05f && barefoot(w, p)) absorb(w, p, t.liquid, t.wet * 0.25f)
        if (t.fire > 0) burnIn(w, p)
    }

    /** A person stands in the flames. */
    private fun burnIn(w: World, p: Person) {
        if (p.body.dead) return
        if (w.rng.nextFloat() < 0.55f) {
            val part = listOf(BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG)[w.rng.nextInt(4)]
            val res = p.body.hit(w.rng, InjuryType.BURN, 1.5f + w.rng.nextFloat() * 3.5f, "standing in burning spirit", part)
            w.floater(p.x, p.y - 0.6f, "Burned!", 0xFFFF7A6B.toInt())
            w.log("${p.name} is caught in the flames and ${res.text.replace("their", if (p.female) "her" else "his")}.", LogKind.BODY)
            p.body.recompute()
        }
        p.remember(w, MemoryKind.SAW_FIRE)
        p.emotions[Emotion.FEAR.ordinal] = min(40f, p.emotions[Emotion.FEAR.ordinal] + 6f)
        // Run for the nearest tile that is not on fire.
        val x = p.tileX; val y = p.tileY
        for (r in 1..2) for (dy in -r..r) for (dx in -r..r) {
            if (!inMap(x + dx, y + dy)) continue
            val j = idx(x + dx, y + dy, p.z)
            val n = w.tiles[j]
            if (n.passable && n.fire <= 0) {
                w.cancelAction(p)
                p.action = Action(ActionType.GO_TO, j)
                p.say(w, "Fire!", 40)
                return
            }
        }
    }

    // ------------------------------------------------------------ cleaning

    /** The nearest burning tile on this level that nobody is already fighting. */
    fun fireNear(w: World, p: Person): Int? {
        var best = -1; var bd = 16f * 16f
        for (i in w.fireSet()) {
            if (iz(i) != p.z) continue
            val t = w.tiles[i]
            if (t.fire <= 0 || (t.reservedBy >= 0 && t.reservedBy != p.id)) continue
            val dx = (ix(i) - p.tileX).toFloat(); val dy = (iy(i) - p.tileY).toFloat()
            val d = dx * dx + dy * dy
            if (d < bd) { bd = d; best = i }
        }
        return if (best >= 0) best else null
    }

    /** 0..: how badly a tile needs cleaning, for the work list. */
    fun severity(t: Tile): Float {
        var s = 0f
        if (t.fire > 0) return 3f
        val inside = indoors(t)
        if (t.filth > 0.22f && inside) s = max(s, t.filth * 0.8f)
        if (t.gore > 0.12f) s = max(s, (0.35f + t.gore) * (if (inside) 1f else 0.7f))
        if (t.wet > 0.1f && (t.liquid != Liquid.WATER || inside)) s = max(s, 0.2f + t.wet * 0.9f)
        return s
    }

    fun needsCleaning(w: World, t: Tile): Boolean = !t.water && severity(t) > 0f

    fun cleanTicks(p: Person, t: Tile): Int {
        if (t.fire > 0) return 25
        val work = 25f + 55f * t.filth + 60f * t.gore + 35f * t.wet
        return (work / (if (p.has(Quirk.NEAT_FREAK)) 1.2f else 1f) / max(0.4f, p.body.manipulation)).toInt().coerceIn(15, 160)
    }

    fun cleaned(w: World, p: Person, t: Tile, i: Int) {
        if (t.fire > 0) {
            t.fire = 0
            w.log("${p.name} beat out the flames.", LogKind.WORK)
            if (w.rng.nextFloat() < 0.3f) p.body.hit(w.rng, InjuryType.BURN, 1f + w.rng.nextFloat() * 2f, "beating out a fire", if (w.rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND)
            t.filth = min(1f, t.filth + 0.3f)
            return
        }
        t.filth = 0f; t.gore = 0f; t.wet = 0f; t.liq = 0
        p.footGore = 0f
        p.madeCount += 0
        if (p.has(Quirk.NEAT_FREAK)) p.remember(w, MemoryKind.CLEAN_PLACE, scale = 0.5f)
    }

    // ------------------------------------------------------------ the mess around them

    /** How much filth lies in this person's room, or on the tiles close around them. */
    fun messAround(w: World, p: Person): Float {
        val t = w.tiles[p.tile]
        var total = 0f
        if (t.room >= 0) {
            val room = w.rooms[t.room]
            if (room != null) for (j in room.tiles) { val s = w.tiles[j].let { if (it.grimy) severity(it) else 0f }; total += min(1.5f, s) }
            return total / max(4f, room?.tiles?.size?.toFloat() ?: 4f) * 3f + total * 0.15f
        }
        for (dy in -3..3) for (dx in -3..3) {
            val x = p.tileX + dx; val y = p.tileY + dy
            if (!inMap(x, y)) continue
            val n = w.tiles[idx(x, y, p.z)]
            if (n.grimy && (n.gore > 0.1f || n.fire > 0)) total += min(1.5f, severity(n))
        }
        return total * 0.4f
    }

    /** How much mess bothers this person. */
    fun sensitivity(p: Person): Float {
        var s = 0.5f + 0.6f * p.personality.conscientiousness + 0.2f * max(0f, p.personality.neuroticism)
        if (p.has(Quirk.NEAT_FREAK)) s += 1.4f
        if (p.has(Quirk.SLOB)) s -= 0.6f
        return s.coerceIn(0.1f, 2.5f)
    }

    // ------------------------------------------------------------ time passes

    fun hourly(w: World) {
        val set = w.grimySet()
        val it = set.iterator()
        while (it.hasNext()) {
            val i = it.next()
            val t = w.tiles[i]
            if (t.wet > 0f) {
                t.wet -= t.liquid.dryPerHour * (if (w.weather.wet && !indoors(t)) 1.5f else 1f)
                if (t.wet <= 0.01f) { t.wet = 0f; t.liq = 0 }
            }
            if (t.gore > 0f && !indoors(t) && w.weather.wet) t.gore *= 0.85f
            if (t.gore > 0f) { t.gore *= 0.994f; if (t.gore < 0.02f) t.gore = 0f }
            if (t.filth > 0f && !indoors(t)) t.filth = max(0f, t.filth - 0.05f)       // rain and wind take it
            if (!t.grimy) it.remove()
        }
        // How the mess sits with people.
        for (p in w.people) {
            // Soles dry and scuff clean with time, so a trail of blood does not go on for ever.
            if (p.footGore > 0f) { p.footGore *= 0.5f; if (p.footGore < 0.02f) p.footGore = 0f }
            if (p.footDirt > 0f) p.footDirt *= 0.85f
            if (p.body.dead || p.age < 6 || p.asleep) continue
            val mess = messAround(w, p)
            if (mess < 0.3f) continue
            val sens = sensitivity(p)
            val bite = (mess - 0.2f) * sens
            if (bite > 0.35f) {
                Composure.add(p, -min(1.6f, 0.4f * bite))
                if (bite > 0.7f && w.rng.nextFloat() < 0.35f) p.remember(w, MemoryKind.MESSY_PLACE, scale = min(2f, 0.5f + bite * 0.6f))
            }
        }
    }

    // ------------------------------------------------------------ spirits burn

    private fun hot(w: World, j: Int): Boolean {
        val t = w.tiles[j]
        if (t.fire > 0) return true
        return when (t.structure) {
            Structure.HEARTH -> true
            Structure.TORCH -> w.isNight
            Structure.STOVE, Structure.FORGE, Structure.KILN -> w.people.any { it.action?.target == j && (it.action?.type == ActionType.COOK || it.action?.type == ActionType.CRAFT) }
            else -> false
        }
    }

    /** Every 10 ticks: could a flame, a smoker or a campfire set a pool of spirits alight? */
    fun ambient(w: World) {
        val smokers = w.people.filter { it.action?.type == ActionType.SMOKE && !it.body.dead }
        val camp = w.campTile()
        for (i in ArrayList(w.grimySet())) {
            val t = w.tiles[i]
            if (t.fire > 0 || !t.liquid.flammable || t.wet < 0.08f) continue
            var lit = false
            val x = ix(i); val y = iy(i); val z = iz(i)
            loop@ for (dy in -1..1) for (dx in -1..1) {
                if (!inMap(x + dx, y + dy)) continue
                val j = idx(x + dx, y + dy, z)
                if (hot(w, j)) { lit = true; break@loop }
                if (w.fireLit && j == camp) { lit = true; break@loop }
            }
            if (!lit && smokers.any { it.tile == i || (it.z == z && Math.abs(it.tileX - x) <= 1 && Math.abs(it.tileY - y) <= 1) }) lit = true
            if (lit && w.rng.nextFloat() < 0.1f + 0.2f * t.wet) ignite(w, i, "Spilled ale has caught fire!")
        }
    }

    fun ignite(w: World, i: Int, why: String) {
        val t = w.tiles[i]
        if (t.fire > 0) return
        t.fire = 40 + (t.wet * 140f).toInt()
        w.fireSet().add(i)
        mark(w, i)
        w.log(why, LogKind.WORLD)
        Notices.post(w, NoticeKind.FIRE, "Fire! $why", i, key = "fire-${i / 64}", lifetime = 400)
        if (w.tiles[i].room >= 0 || w.people.any { Math.abs(it.tileX - ix(i)) < 8 && Math.abs(it.tileY - iy(i)) < 8 }) w.chronicle(why, 2, emptyList(), 8f)
    }

    /** Every 5 ticks while anything burns. */
    fun fireStep(w: World) {
        val fires = w.fireSet()
        if (fires.isEmpty()) return
        for (i in ArrayList(fires)) {
            val t = w.tiles[i]
            if (t.fire <= 0) { fires.remove(i); continue }
            t.fire -= 5
            if (t.liquid.flammable && t.wet > 0f) { t.wet = max(0f, t.wet - 0.04f); if (t.wet <= 0.01f) { t.wet = 0f; t.liq = 0 } }
            val x = ix(i); val y = iy(i); val z = iz(i)
            // Spread along spilled spirits, and into dry wood.
            for ((dx, dy) in listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)) {
                if (!inMap(x + dx, y + dy)) continue
                val j = idx(x + dx, y + dy, z)
                val n = w.tiles[j]
                if (n.fire > 0) continue
                if (n.liquid.flammable && n.wet > 0.05f && w.rng.nextFloat() < 0.3f) ignite(w, j, "The fire has spread along the spilled ale.")
                else if ((n.structure in wooden || n.floored) && w.rng.nextFloat() < 0.025f) { n.fire = 70; fires.add(j); mark(w, j); w.log("Fire has caught the woodwork!", LogKind.WORLD) }
            }
            // Burning wood is lost.
            if (t.structure in wooden || t.floored) {
                t.burn += 5f
                if (t.burn >= 60f) {
                    val what = t.structure?.label?.lowercase() ?: "wooden floor"
                    if (t.structure in wooden) t.structure = null else t.floored = false
                    t.burn = 0f
                    w.roomsDirty = true
                    w.log("A fire burned away the $what.", LogKind.WORLD)
                    w.chronicle("A fire burned away a $what.", 2, emptyList(), 8f)
                }
            }
            if (t.fire <= 0) {
                t.fire = 0; t.burn = 0f
                t.filth = min(1f, t.filth + 0.35f)
                fires.remove(i)
            }
        }
    }
}
