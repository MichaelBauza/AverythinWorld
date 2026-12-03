package com.averythin.world.sim

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * What people can smell. Smoke, firedamp, rot, the dead and good or bad cooking carry through the air a person is standing in
 * (their own room, or the open air outdoors). People remark on it, remember it, and keep away from foul air.
 */
object Smell {
    private const val GAS = 0
    private const val SMOKE = 1
    private const val DEATH = 2
    private const val ROT = 3
    private const val FOOD = 4
    private const val BAD_FOOD = 5

    private fun due(w: World, p: Person, k: Int, hours: Float): Boolean {
        var a = p.smellTicks
        if (a == null || a.size < 6) { a = LongArray(6); p.smellTicks = a }
        if (w.tick - a[k] < (hours * TICKS_PER_HOUR).toLong() && a[k] != 0L) return false
        a[k] = w.tick
        return true
    }

    fun step(w: World) {
        val air = w.airField
        for (p in w.people) {
            if (p.body.dead || p.age < 2) continue
            val i0 = p.tile
            val t0 = w.tiles[i0]
            val x0 = ix(i0); val y0 = iy(i0); val z0 = iz(i0)
            var gas = 0f; var smoke = 0f
            var corpse = 99f; var rotMeat = 99f; var junk = 0
            var cooking = 99f; var burnt = 99f; var brewing = 99f; var stink = 99f
            for (dy in -6..6) for (dx in -6..6) {
                val x = x0 + dx; val y = y0 + dy
                if (!inMap(x, y)) continue
                val d = max(abs(dx), abs(dy)).toFloat()
                val i = idx(x, y, z0)
                val t = w.tiles[i]
                // The same air: this room, or the open outdoors. Walls stop a smell.
                if (t.room != t0.room) continue
                if (air != null && d <= 4f) {
                    gas = max(gas, air.damp[i] ?: 0f)
                    smoke = max(smoke, (air.smoke[i] ?: 0f) * (1f - d * 0.12f))
                }
                if (t.corpse != 0 && Decay.bodyStage(w, i) in 1..2) corpse = min(corpse, d)
                val c = t.carcass
                if (c != null && Decay.carcassStage(w, c) in 1..2) rotMeat = min(rotMeat, d)
                if (d <= 4f && t.itemCount >= 3 && t.item == CarryKind.GARBAGE) junk++
                if (t.structure != null) {
                    val s = t.structure
                    if (s == Structure.STOVE || s == Structure.TANNING_RACK || s == Structure.BREWERY) {
                        for (o in w.people) {
                            val a = o.action ?: continue
                            if (a.target != i || (a.type != ActionType.COOK && a.type != ActionType.CRAFT) || a.stage != 3) continue
                            when (s) {
                                Structure.STOVE -> {
                                    if (o.skill(Skill.COOKING).level < 3 && (i + (w.tick / 600L).toInt()) % 5 == 0) burnt = min(burnt, d) else cooking = min(cooking, d)
                                }
                                Structure.TANNING_RACK -> stink = min(stink, d)
                                else -> brewing = min(brewing, d)
                            }
                        }
                    }
                }
            }
            // Gas: unseen, but the nose knows.
            if (gas > 0.015f && due(w, p, GAS, 2f)) {
                p.say(w, if (gas > 0.1f) "Gas! I can smell firedamp!" else "I smell gas...", 70)
                p.remember(w, MemoryKind.SMELLED_GAS)
                if (w.tick - w.lastGasLog > 3L * TICKS_PER_HOUR) {
                    w.lastGasLog = w.tick
                    w.log("${p.name} smells firedamp and warns the others to keep away.", LogKind.WORLD)
                }
            }
            if (smoke > 0.03f && due(w, p, SMOKE, if (smoke > 0.14f) 0.5f else 2f)) {
                if (smoke > 0.14f) p.say(w, "Too much smoke in here!", 70)
                else p.say(w, if (smoke > 0.07f) "It's getting smoky." else "I smell smoke.", 50)
            }
            if (corpse <= 6f && due(w, p, DEATH, 8f)) {
                p.say(w, "I smell death...", 60)
                p.remember(w, MemoryKind.SMELLED_DEATH, scale = if (corpse <= 2f) 1.2f else 0.7f)
            } else if ((rotMeat <= 5f || junk >= 2) && due(w, p, ROT, 6f)) {
                p.say(w, if (rotMeat <= 5f) "Something's rotting." else "That rubbish stinks.", 60)
                p.remember(w, MemoryKind.SMELLED_ROT, scale = if (rotMeat <= 2f) 1.2f else 0.8f)
            } else if (stink <= 5f && due(w, p, ROT, 6f)) {
                p.say(w, "Ugh, the tanning stink.", 50)
                p.remember(w, MemoryKind.SMELLED_ROT, scale = 0.6f)
            }
            if (cooking <= 7f && due(w, p, FOOD, 3f)) {
                val hungry = 1f - p.need(Need.HUNGER)
                p.say(w, if (hungry > 0.5f) "That smells so good, I'm starving." else "Something smells good.", 60)
                p.remember(w, MemoryKind.SMELLED_FOOD, scale = 0.6f + hungry)
            } else if (brewing <= 6f && due(w, p, FOOD, 4f)) {
                p.say(w, "Mmm, brewing ale.", 50)
                p.remember(w, MemoryKind.SMELLED_FOOD, scale = 0.5f)
            }
            if (burnt <= 7f && due(w, p, BAD_FOOD, 3f)) {
                p.say(w, "Ugh, someone burnt the food.", 60)
                p.remember(w, MemoryKind.SMELLED_BAD_FOOD)
            }
            // Keep away from foul air.
            val a = p.action
            if (a != null && a.target >= 0 && a.type != ActionType.EVACUATE && a.type != ActionType.GO_TO && Atmosphere.foul(w, a.target) && w.tiles[a.target].fire <= 0) {
                p.failedTargets[a.target] = w.tick + 3 * TICKS_PER_HOUR
                w.cancelAction(p)
                if (due(w, p, SMOKE, 1f)) p.say(w, "Not going in there, the air is bad.", 60)
            }
        }
    }
}
