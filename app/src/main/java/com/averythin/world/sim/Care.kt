package com.averythin.world.sim

import kotlin.math.abs

/** Tending the badly hurt, laying out the dead, rubbish, and the tools work calls for. */
object Care {
    private fun load(b: Body): Double = b.injuries.sumOf { it.severity.toDouble() }

    /** Hurt enough that the only sensible thing is bed rest. */
    fun severe(p: Person): Boolean {
        val b = p.body
        if (b.dead) return false
        if (b.blood < 0.62f || b.consciousness < 0.55f) return true
        if (b.pain > 0.5f) return true
        if (b.moving < 0.4f && b.injuries.isNotEmpty()) return true
        if (load(b) > 22.0) return true
        return b.injuries.any { (it.type == InjuryType.FRACTURE && !it.boneSet && it.part.severable) || (it.part.internal && it.severity > 4f && it.type == InjuryType.STAB) }
    }

    /** Mended enough to get up. */
    fun recovered(p: Person): Boolean {
        val b = p.body
        return b.blood > 0.74f && b.pain < 0.3f && b.consciousness > 0.8f && b.moving > 0.55f && !b.needsTending() && load(b) < 15.0
    }

    /** Where a wounded person should lie: a free medical bed, their own bed, or nowhere (-1). */
    fun bedFor(w: World, p: Person): Int {
        val med = Zones.freeMedicalBed(w, p)
        if (med >= 0) return med
        val own = w.bedOf(p)
        if (own >= 0 && w.dist(own, p.tile) < 60f) return own
        return -1
    }

    /** A collapsed person who someone should carry to a bed. */
    fun rescueTarget(w: World, p: Person): Person? {
        for (pt in w.people) {
            if (pt === p || !pt.body.downed || pt.body.dead || pt.carriedBy != 0) continue
            if (w.fights.any { it.a == pt.id || it.b == pt.id }) continue
            if (w.tiles[pt.tile].structure == Structure.BED) continue
            if (pt.body.bleedingPerHour() < 0.003f && !severe(pt)) continue
            if (w.people.any { it.action?.type == ActionType.CARRY && it.action?.person == pt.id }) continue
            if (w.dist(p.tile, pt.tile) > 70f) continue
            if (bedFor(w, pt) < 0) continue
            return pt
        }
        return null
    }

    // ---------------------------------------------------------------- the dead

    fun anyPerson(w: World, id: Int): Person? = w.person(id) ?: w.dead.firstOrNull { it.id == id } ?: Caravans.awayPerson(w, id)

    fun layBody(w: World, p: Person) {
        p.deathTick = w.tick
        var i = p.tile
        if (w.tiles[i].corpse != 0 || w.tiles[i].carcass != null) {
            var found = -1
            loop@ for (r in 1..4) for (dy in -r..r) for (dx in -r..r) {
                val x = p.tileX + dx; val y = p.tileY + dy
                if (!inMap(x, y) || maxOf(abs(dx), abs(dy)) != r) continue
                val j = idx(x, y, p.z)
                if (w.tiles[j].passable && w.tiles[j].corpse == 0 && w.tiles[j].carcass == null) { found = j; break@loop }
            }
            if (found >= 0) i = found
        }
        w.tiles[i].corpse = p.id + 1
    }

    fun dropBody(w: World, p: Person) {
        if (p.carryBody == 0) return
        var i = p.tile
        if (w.tiles[i].corpse != 0 || w.tiles[i].carcass != null) {
            loop@ for (r in 1..4) for (dy in -r..r) for (dx in -r..r) {
                val x = p.tileX + dx; val y = p.tileY + dy
                if (!inMap(x, y) || maxOf(abs(dx), abs(dy)) != r) continue
                val j = idx(x, y, p.z)
                if (w.tiles[j].passable && w.tiles[j].corpse == 0 && w.tiles[j].carcass == null) { i = j; break@loop }
            }
        }
        w.tiles[i].corpse = p.carryBody
        p.carryBody = 0
    }

    fun garbage(w: World, tile: Int, n: Int) {
        if (n > 0) w.dropNear(tile, CarryKind.GARBAGE, n)
    }

    /** Hourly: unattended bodies disturb people; old remains are gone. */
    fun hourly(w: World) {
        val bodies = ArrayList<Int>()
        for (i in w.tiles.indices) if (w.tiles[i].corpse != 0) bodies.add(i)
        for (i in bodies) {
            val t = w.tiles[i]
            val dead = w.dead.firstOrNull { it.id == t.corpse - 1 }
            val age = if (dead == null) Long.MAX_VALUE else w.tick - dead.deathTick
            val inMorgue = t.zone == ZoneType.MORGUE.ordinal
            val stage = Decay.bodyStage(w, i)
            if (age > Graves.BONES_GONE_DAYS * TICKS_PER_DAY) {
                t.corpse = 0
                w.log("The bones of ${dead?.name ?: "the dead"} crumbled to dust.", LogKind.BODY)
                continue
            }
            if (!inMorgue) {
                val scale = when (stage) { 0 -> 0.6f; 1 -> 0.8f; 2 -> 1f; else -> 0.15f }
                for (o in w.people) if (!o.asleep && o.z == iz(i) && abs(o.tileX - ix(i)) < 9 && abs(o.tileY - iy(i)) < 9) o.remember(w, MemoryKind.SAW_BODY, scale = scale)
                if (Zones.tiles(w, ZoneType.MORGUE).isEmpty() && !Graves.hasOpenGrave(w) && Roles.holder(w, Role.ORGANIZER) == null)
                    Notices.post(w, NoticeKind.ZONE, "${dead?.name ?: "A body"} lies where it fell: mark a cemetery and dig a grave, or a morgue zone", i, key = "body-$i", lifetime = 1500)
            }
        }
    }

    /** Hourly: the wounded who cannot get a bed are noted, and badly hurt people are flagged to the player. */
    fun woundWatch(w: World) {
        for (p in w.people) {
            if (!severe(p)) continue
            Notices.post(w, NoticeKind.WOUND, "${p.name} is badly hurt", p.tile, person = p.id, key = "wound-${p.id}", lifetime = 600)
            val a = p.action
            if ((a == null || a.type != ActionType.RECOVER || a.target < 0) && bedFor(w, p) < 0 && !p.body.downed)
                p.remember(w, MemoryKind.TREATED_BADLY, scale = 0.7f)
        }
    }
}

/** Tools the work needs, found in storage when a worker has none. */
object ToolNeed {
    fun kindFor(w: World, type: ActionType, tile: Int): ThingKind? = when (type) {
        ActionType.CHOP -> ThingKind.AXE
        ActionType.MINE -> ThingKind.PICKAXE
        ActionType.CLEAN -> if (tile >= 0 && w.tiles[tile].fire > 0) null else ThingKind.MOP
        else -> null
    }

    fun held(w: World, p: Person, kind: ThingKind): Thing? =
        Gear.things(w, p).filter { it.kind == kind && it.wear < 0.97f }.maxByOrNull { it.effective }

    /** The nearest one lying free, in storage or not. */
    fun source(w: World, p: Person, kind: ThingKind): Thing? =
        w.things.values.filter { it.kind == kind && it.owner < 0 && it.tile >= 0 && !it.placed && it.wear < 0.9f && w.tiles[it.tile].reservedBy < 0 }
            .minByOrNull { w.dist(p.tile, it.tile) }

    fun speed(w: World, p: Person, kind: ThingKind): Float {
        val t = held(w, p, kind) ?: return if (kind == ThingKind.MOP) 0.45f else 0.4f
        return 0.9f + 0.4f * t.effective
    }

    fun wear(w: World, p: Person, kind: ThingKind, amount: Float) {
        val t = held(w, p, kind) ?: return
        t.wear += amount
        if (t.wear >= 1f) Gear.breakThing(w, p, t)
    }

    fun verb(kind: ThingKind): String = when (kind) { ThingKind.AXE -> "chop"; ThingKind.PICKAXE -> "mine"; else -> "clean" }
}
