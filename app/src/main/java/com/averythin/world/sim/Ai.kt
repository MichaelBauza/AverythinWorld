package com.averythin.world.sim

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** Utility-based decisions and action execution for one person per tick. */
object Ai {

    // ================================================================ per tick

    fun step(world: World, p: Person) {
        p.prevX = p.x; p.prevY = p.y
        val body = p.body
        if (body.dead) return
        needsTick(world, p)

        if (body.downed) {
            val t = p.action?.type
            if (t != ActionType.DOWNED) {
                world.cancelAction(p)
                p.asleep = false
                p.action = Action(ActionType.DOWNED)
                world.log("${p.name} collapsed.")
            }
            return
        } else if (p.action?.type == ActionType.DOWNED) {
            p.action = null
            world.log("${p.name} is back on their feet.")
        }

        val cur = p.action
        if (cur != null && cur.type == ActionType.FIGHT) return
        if (cur != null && cur.type == ActionType.BEING_TREATED) {
            cur.timer--
            if (cur.timer <= 0) p.action = null
            return
        }
        if (p.asleep) { sleepTick(world, p); return }

        var a = p.action
        if (a == null || shouldReconsider(world, p, a)) {
            if (a != null) world.cancelAction(p)
            decide(world, p)
            a = p.action
        }
        if (a != null) execute(world, p, a)
    }

    private fun needsTick(world: World, p: Person) {
        val per = p.personality
        val resting = p.asleep || p.body.downed
        val working = p.action?.type?.let { it == ActionType.HARVEST || it == ActionType.CHOP || it == ActionType.MINE } == true

        var hunger = if (p.has(Quirk.GLUTTON)) 1f / 1300f else 1f / 1700f
        if (resting) hunger *= 0.6f
        p.addNeed(Need.HUNGER, -hunger)

        if (p.asleep) p.addNeed(Need.ENERGY, (1f / 420f) * (if (world.nearFire(p)) 1.15f else 1f))
        else if (p.body.downed) p.addNeed(Need.ENERGY, 1f / 1200f)
        else p.addNeed(Need.ENERGY, -(1f / 1000f) * (if (working) 1.2f else 1f) * (if (p.body.pain > 0.3f) 1.3f else 1f))

        var social = (1f / 900f) * (1f + 0.4f * per.extraversion)
        if (p.has(Quirk.CHATTERBOX)) social *= 1.3f
        if (p.has(Quirk.LONER)) social *= 0.5f
        if (resting) social *= 0.3f
        p.addNeed(Need.SOCIAL, -social)

        var boredom = 1f / 800f
        if (p.has(Quirk.IDLER)) boredom *= 1.3f
        if (resting) boredom *= 0.3f
        p.addNeed(Need.FUN, -boredom)

        var felt = world.temperature
        if (world.fireLit) felt += 24f * clamp(1f - (world.distToFire(p.x, p.y) - 1f) / (FIRE_RADIUS + 1f), 0f, 1f)
        if (world.weather.wet && !world.nearFire(p)) felt -= 2f
        val target = clamp((felt + 2f) / 18f, 0f, 1f)
        p.setNeed(Need.WARMTH, p.need(Need.WARMTH) + (target - p.need(Need.WARMTH)) / 150f)

        p.addNeed(Need.HYGIENE, -(1f / 2600f) * (if (working) 1.5f else 1f))
    }

    private fun isSleepHour(world: World, p: Person): Boolean =
        if (p.has(Quirk.NIGHT_OWL)) world.hour in 8..15 else world.hour >= 22 || world.hour < 6

    private fun isWakeHour(world: World, p: Person): Boolean =
        if (p.has(Quirk.NIGHT_OWL)) world.hour in 15..19 else world.hour in 6..10

    private fun sleepTick(world: World, p: Person) {
        val e = p.need(Need.ENERGY)
        val wake = e >= 0.99f || (e > 0.7f && isWakeHour(world, p)) || p.need(Need.HUNGER) < 0.08f ||
            p.need(Need.WARMTH) < 0.1f || p.body.pain > 0.5f
        if (wake) {
            p.asleep = false
            p.remember(world, if (p.sleptByFire) MemoryKind.SLEPT_BY_FIRE else MemoryKind.SLEPT_GROUND)
            p.action = null
        }
    }

    private fun shouldReconsider(world: World, p: Person, a: Action): Boolean {
        if (a.ordered) return false
        val phase = (world.tick + p.id * 7) % 60 == 0L
        if (phase && a.type in setOf(ActionType.IDLE, ActionType.WANDER, ActionType.EXPLORE, ActionType.RELAX_FIRE, ActionType.SULK)) return true
        val urgent = p.need(Need.HUNGER) < 0.1f || p.need(Need.ENERGY) < 0.06f
        if (urgent && phase && a.type !in setOf(ActionType.EAT_BUSH, ActionType.EAT_STORE, ActionType.SLEEP, ActionType.TREAT)) return true
        if ((world.tick + p.id) % 30 == 0L && a.type != ActionType.TREAT && a.type != ActionType.EAT_STORE &&
            a.type != ActionType.EAT_BUSH && Medicine.canDo(p, Procedure.TEND) && emergency(world, p) != null) return true
        if (p.sulking && a.type in setOf(ActionType.HARVEST, ActionType.CHOP, ActionType.MINE)) return true
        return false
    }

    /** Someone bleeding badly and not already being helped. */
    private fun emergency(world: World, doc: Person): Person? = world.people.firstOrNull { pt ->
        pt.body.bleedingPerHour() > 0.012f && pt.body.needsTending() &&
            world.people.none { it.action?.type == ActionType.TREAT && it.action?.person == pt.id } &&
            (pt !== doc || !pt.body.downed)
    }

    // ================================================================ decisions

    private class Option(val score: Float, val label: String, val make: () -> Action?)

    fun decide(world: World, p: Person) {
        val rng = world.rng
        val per = p.personality

        // Player orders come first, if the person is willing.
        val o = p.order
        if (o != null) {
            p.order = null
            val obey = 0.8f + 0.2f * per.conscientiousness + p.mood / 150f - (if (p.sulking) 0.9f else 0f)
            if (rng.nextFloat() < obey) {
                val act = orderAction(world, p, o)
                if (act != null) { p.action = act; p.say(world, "On it!"); return }
            } else {
                p.say(world, "Not now.")
                world.log("${p.name} refused an order.")
            }
        }

        val opts = ArrayList<Option>()
        val h = p.need(Need.HUNGER); val e = p.need(Need.ENERGY); val s = p.need(Need.SOCIAL)
        val f = p.need(Need.FUN); val w = p.need(Need.WARMTH); val hy = p.need(Need.HYGIENE)
        fun sq(v: Float) = v * v

        if (p.carry != CarryKind.NONE) opts.add(Option(95f, "deliver") { Action(ActionType.DELIVER, world.campTile()) })

        if (h < 0.6f) {
            val sc = sq(1 - h) * 110f * (if (p.has(Quirk.GLUTTON)) 1.15f else 1f) + (if (h < 0.15f) 60f else 0f)
            opts.add(Option(sc, "eat") { eatAction(world, p) })
        }

        run {
            var sc = sq(1 - e) * 100f + (if (isSleepHour(world, p)) 35f * (1 - e) + 10f else 0f) + (if (e < 0.12f) 80f else 0f)
            if (e > 0.85f) sc = 0f
            opts.add(Option(sc, "sleep") { Action(ActionType.SLEEP, sleepSpot(world, p)) })
        }

        if (p.socialCooldown <= 0) {
            val target = socialTarget(world, p)
            if (target != null) {
                var sc = sq(1 - s) * 80f * (1f + 0.5f * per.extraversion)
                if (p.has(Quirk.CHATTERBOX)) sc *= 1.3f
                if (p.has(Quirk.LONER)) sc *= 0.5f
                if (p.activeAmbition(AmbitionKind.MAKE_FRIENDS) != null || p.activeAmbition(AmbitionKind.BE_LIKED) != null) sc += 8f
                if (p.activeAmbition(AmbitionKind.FIND_LOVE) != null) sc += 6f
                opts.add(Option(sc, "social") { Action(ActionType.SOCIALIZE, person = target.id) })
            }
        }

        if (world.fireLit) {
            val sc = sq(1 - f) * 55f + sq(1 - w) * 100f + (if (world.hour in 18..21) 12f else 0f)
            opts.add(Option(sc, "fire") { Action(ActionType.RELAX_FIRE, fireSpot(world, p)) })
        }

        run {
            var sc = sq(1 - f) * 45f * (1f + 0.6f * per.openness) + (if (p.activeAmbition(AmbitionKind.EXPLORE) != null) 18f else 0f)
            if (world.isNight && !p.has(Quirk.NIGHT_OWL)) sc -= 25f * (0.5f + per.neuroticism)
            if (p.body.moving < 0.5f) sc *= 0.3f
            opts.add(Option(sc, "explore") { exploreAction(world, p) })
        }

        if (hy < 0.55f) opts.add(Option(sq(1 - hy) * 60f, "wash") { washAction(world, p) })

        if (!p.sulking && p.body.manipulation > 0.2f) {
            val job = bestJob(world, p)
            if (job != null) opts.add(Option(job.first, "work") { reserve(world, p, job.second) })
        }

        // Healing others (or yourself).
        val med = medicalTask(world, p)
        if (med != null) opts.add(Option(med.first, "heal") { med.second })

        if (p.sulking) {
            opts.removeAll { it.label == "work" || it.label == "social" }
            opts.add(Option(50f, "sulk") { Action(ActionType.SULK, randomNear(world, world.campX, world.campY, 6, 11)) })
        }

        opts.add(Option(6f, "idle") { Action(ActionType.IDLE) })

        val sorted = opts.sortedByDescending { it.score * (0.9f + rng.nextFloat() * 0.2f) }
        for (opt in sorted) {
            val act = opt.make() ?: continue
            p.action = act
            return
        }
    }

    private fun orderAction(world: World, p: Person, o: Order): Action? {
        val t = world.tiles[o.tile]
        return when (o.type) {
            OrderType.MOVE -> Action(ActionType.GO_TO, o.tile, ordered = true)
            OrderType.WORK -> {
                val type = when (t.feature) {
                    Feature.TREE -> ActionType.CHOP
                    Feature.BUSH -> ActionType.HARVEST
                    Feature.BOULDER -> ActionType.MINE
                    else -> return null
                }
                if (t.reservedBy >= 0 && t.reservedBy != p.id) world.person(t.reservedBy)?.let { world.cancelAction(it) }
                t.reservedBy = p.id
                Action(type, o.tile, ordered = true)
            }
        }
    }

    private fun reserve(world: World, p: Person, a: Action): Action? {
        val t = world.tiles[a.target]
        if (t.reservedBy >= 0 && t.reservedBy != p.id) return null
        t.reservedBy = p.id
        return a
    }

    private fun eatAction(world: World, p: Person): Action? {
        if (world.food > 0) return Action(ActionType.EAT_STORE, world.campTile())
        var best = -1; var bestD = Float.MAX_VALUE
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            if (t.feature != Feature.BUSH || t.berries <= 0 || (t.reservedBy >= 0 && t.reservedBy != p.id)) continue
            if (p.failedTargets.containsKey(i)) continue
            val d = hypot(ix(i) + 0.5f - p.x, iy(i) + 0.5f - p.y)
            if (d < bestD) { bestD = d; best = i }
        }
        if (best < 0) return null
        return reserve(world, p, Action(ActionType.EAT_BUSH, best))
    }

    private fun socialTarget(world: World, p: Person): Person? {
        var best: Person? = null; var bestW = -Float.MAX_VALUE
        for (o in world.people) {
            if (o === p || o.asleep || o.body.downed || o.action?.type == ActionType.FIGHT) continue
            val r = p.relations[o.id] ?: continue
            val d = Social.dist(p, o)
            if (d > 30f) continue
            var wgt = (r.opinion + 50f) / 100f * (1f + r.familiarity) - d / 40f
            if (r.partner) wgt += 1.5f
            if (r.label() == "Crush") wgt += 1f
            if (p.has(Quirk.ABRASIVE) && r.opinion < -20) wgt += 0.5f
            wgt += world.rng.nextFloat() * 0.4f
            if (wgt > bestW) { bestW = wgt; best = o }
        }
        return best
    }

    private fun freeSpotAround(world: World, cx: Int, cy: Int, rMin: Float, rMax: Float, p: Person): Int {
        repeat(30) {
            val x = cx + world.rng.nextInt(9) - 4
            val y = cy + world.rng.nextInt(9) - 4
            if (!inMap(x, y)) return@repeat
            val d = hypot((x - cx).toFloat(), (y - cy).toFloat())
            if (d < rMin || d > rMax || !world.tile(x, y).passable) return@repeat
            val i = idx(x, y)
            if (world.people.any { it !== p && (it.action?.target == i || (it.tile == i && it.asleep)) }) return@repeat
            return i
        }
        return p.tile
    }

    private fun sleepSpot(world: World, p: Person): Int =
        if (world.fireLit && world.distToFire(p.x, p.y) < 30f) freeSpotAround(world, world.campX, world.campY, 1.4f, 3.6f, p) else p.tile

    private fun fireSpot(world: World, p: Person): Int = freeSpotAround(world, world.campX, world.campY, 1.4f, 3.2f, p)

    private fun randomNear(world: World, cx: Int, cy: Int, rMin: Int, rMax: Int): Int {
        repeat(40) {
            val x = cx + world.rng.nextInt(rMax * 2 + 1) - rMax
            val y = cy + world.rng.nextInt(rMax * 2 + 1) - rMax
            if (!inMap(x, y) || !world.tile(x, y).passable) return@repeat
            val d = hypot((x - cx).toFloat(), (y - cy).toFloat())
            if (d >= rMin && d <= rMax) return idx(x, y)
        }
        return idx(cx, cy + 2).coerceIn(0, MAP_W * MAP_H - 1)
    }

    private fun exploreAction(world: World, p: Person): Action? {
        var fallback = -1
        repeat(50) {
            val x = p.tileX + world.rng.nextInt(41) - 20
            val y = p.tileY + world.rng.nextInt(41) - 20
            if (!inMap(x, y) || !world.tile(x, y).passable) return@repeat
            val i = idx(x, y)
            if (p.failedTargets.containsKey(i)) return@repeat
            if (!p.explored.get(i)) return Action(ActionType.EXPLORE, i)
            if (fallback < 0) fallback = i
        }
        return if (fallback >= 0) Action(ActionType.WANDER, fallback) else null
    }

    private fun washAction(world: World, p: Person): Action? {
        var best = -1; var bestD = Float.MAX_VALUE
        for (y in max(0, p.tileY - 25) until min(MAP_H, p.tileY + 26)) for (x in max(0, p.tileX - 25) until min(MAP_W, p.tileX + 26)) {
            if (world.tile(x, y).terrain != Terrain.WATER) continue
            val d = hypot(x + 0.5f - p.x, y + 0.5f - p.y)
            if (d < bestD && !p.failedTargets.containsKey(idx(x, y))) { bestD = d; best = idx(x, y) }
        }
        return if (best >= 0) Action(ActionType.WASH, best) else null
    }

    private fun bestJob(world: World, p: Person): Pair<Float, Action>? {
        val per = p.personality
        val ppl = world.people.size
        val autoFood = world.food < ppl * 3
        val autoWood = world.wood < (if (world.season == Season.AUTUMN || world.season == Season.WINTER) 16 else 8)
        var bestScore = -Float.MAX_VALUE; var best: Action? = null
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            if (t.feature == Feature.NONE || t.feature == Feature.CAMPFIRE) continue
            if (t.reservedBy >= 0 && t.reservedBy != p.id) continue
            if (p.failedTargets.containsKey(i)) continue
            val dCamp = hypot((ix(i) - world.campX).toFloat(), (iy(i) - world.campY).toFloat())
            val type: ActionType = when {
                t.feature == Feature.TREE && (t.designation == Designation.CHOP || (autoWood && dCamp < (if (world.fireLit) 20f else 32f))) -> ActionType.CHOP
                t.feature == Feature.BUSH && t.berries > 0 && (t.designation == Designation.HARVEST || (autoFood && dCamp < 22f)) -> ActionType.HARVEST
                t.feature == Feature.BOULDER && t.designation == Designation.MINE -> ActionType.MINE
                else -> continue
            }
            val skill = type.skill!!
            val st = p.skill(skill)
            var sc = 32f + 22f * per.conscientiousness + p.mood / 10f
            if (p.has(Quirk.WORKHORSE)) sc += 15f
            if (p.has(Quirk.IDLER)) sc -= 15f
            if (world.isNight && !p.has(Quirk.NIGHT_OWL)) sc -= 25f
            if (t.designation != Designation.NONE) sc += 10f
            if (type == ActionType.HARVEST && world.food < ppl) sc += 20f
            if (type == ActionType.CHOP && !world.fireLit) sc += 30f + 40f * (1f - p.need(Need.WARMTH))
            if (type == ActionType.CHOP && world.wood < 4) sc += 15f
            sc += when (st.passion) { Passion.PASSIONATE -> 8f; Passion.INTERESTED -> 4f; Passion.NONE -> 0f }
            sc += st.level * 0.6f
            val amb = p.activeAmbition(AmbitionKind.MASTER_SKILL)
            if (amb != null && amb.skill == skill) sc += 15f
            if (type == ActionType.HARVEST && p.activeAmbition(AmbitionKind.PROVIDE) != null) sc += 15f
            if (p.need(Need.FUN) < 0.3f && st.passion == Passion.NONE) sc -= 10f
            val d = hypot(ix(i) + 0.5f - p.x, iy(i) + 0.5f - p.y)
            sc -= d * 0.35f
            if (sc > bestScore) { bestScore = sc; best = Action(type, i) }
        }
        val b = best ?: return null
        return bestScore to b
    }

    private fun medicalTask(world: World, doc: Person): Pair<Float, Action>? {
        if (!Medicine.canDo(doc, Procedure.TEND)) return null
        val per = doc.personality
        var bestScore = 0f; var best: Action? = null
        // Planned procedures (surgery, amputation and anything the player queued).
        for (plan in world.procedures) {
            if (plan.doctor >= 0 && plan.doctor != doc.id) continue
            if (!Medicine.canDo(doc, plan.procedure)) continue
            val pt = world.person(plan.patient) ?: continue
            if (pt === doc && (plan.procedure == Procedure.SURGERY || plan.procedure == Procedure.AMPUTATE)) continue
            val sc = 70f + 3f * doc.skill(Skill.MEDICINE).level
            if (sc > bestScore) { bestScore = sc; best = Action(ActionType.TREAT, person = pt.id, plan = plan) }
        }
        // Automatic care.
        for (pt in world.people) {
            if (pt === doc && pt.body.downed) continue
            if (world.people.any { it !== doc && it.action?.type == ActionType.TREAT && it.action?.person == pt.id }) continue
            val auto = Medicine.autoProcedure(doc, pt) ?: continue
            val bleed = pt.body.bleedingPerHour()
            var sc = when {
                bleed > 0.012f -> 120f + bleed * 1000f
                auto.first == Procedure.SET_BONE -> 55f
                else -> 45f
            }
            sc += 10f * per.agreeableness + (if (doc.has(Quirk.KIND)) 10f else 0f)
            sc += 1.5f * doc.skill(Skill.MEDICINE).level
            sc -= Social.dist(doc, pt) * 0.4f
            if (pt === doc) sc -= 10f
            if (pt.body.downed) sc += 20f
            if (sc > bestScore) {
                bestScore = sc
                best = Action(ActionType.TREAT, person = pt.id, plan = PlannedProcedure(pt.id, auto.first, auto.second))
            }
        }
        val b = best ?: return null
        return bestScore to b
    }

    // ================================================================ execution

    private fun execute(world: World, p: Person, a: Action) {
        when (a.type) {
            ActionType.IDLE -> {
                if (a.duration == 0) a.duration = 40 + world.rng.nextInt(40)
                if (++a.timer >= a.duration) p.action = null
            }
            ActionType.GO_TO, ActionType.WANDER, ActionType.EXPLORE -> {
                if (a.type != ActionType.GO_TO) p.addNeed(Need.FUN, (1f / 500f) * (1f + 0.5f * p.personality.openness))
                if (walkTo(world, p, a, a.target, false)) {
                    p.action = if (a.type == ActionType.GO_TO) Action(ActionType.IDLE, ordered = true).also { it.duration = 90 } else null
                }
            }
            ActionType.SULK -> {
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = 120 } }
                else if (++a.timer >= a.duration) p.action = null
            }
            ActionType.SLEEP -> {
                if (a.target < 0 || walkTo(world, p, a, a.target, false)) {
                    p.asleep = true
                    p.sleptByFire = world.nearFire(p)
                    p.action = null
                }
            }
            ActionType.EAT_STORE -> {
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.duration = 25 } }
                else if (++a.timer >= a.duration) {
                    if (world.food > 0) {
                        world.food--
                        p.addNeed(Need.HUNGER, 0.55f)
                        p.remember(world, MemoryKind.ATE_MEAL)
                        if (p.has(Quirk.GLUTTON) && world.food > 0 && p.need(Need.HUNGER) < 0.7f) { world.food--; p.addNeed(Need.HUNGER, 0.4f) }
                    }
                    p.action = null
                }
            }
            ActionType.EAT_BUSH -> {
                val t = world.tiles[a.target]
                if (t.feature != Feature.BUSH || t.berries <= 0) { world.cancelAction(p); return }
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = 20 } }
                else if (++a.timer >= a.duration) {
                    val eat = min(2, t.berries)
                    t.berries -= eat
                    if (t.berries == 0) t.regrow = 3 * TICKS_PER_DAY
                    p.addNeed(Need.HUNGER, 0.2f * eat)
                    p.remember(world, MemoryKind.ATE_RAW)
                    world.cancelAction(p)
                }
            }
            ActionType.RELAX_FIRE -> {
                if (!world.fireLit) { p.action = null; return }
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = 90 + world.rng.nextInt(60) } }
                else {
                    p.addNeed(Need.FUN, 1f / 280f)
                    if (++a.timer >= a.duration) p.action = null
                }
            }
            ActionType.WASH -> {
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.duration = 30 } }
                else if (++a.timer >= a.duration) {
                    p.setNeed(Need.HYGIENE, 1f)
                    p.remember(world, MemoryKind.WASHED)
                    p.action = null
                }
            }
            ActionType.SOCIALIZE -> {
                val t = world.person(a.person)
                if (t == null || t.asleep || t.body.downed || t.action?.type == ActionType.FIGHT || ++a.timer > 400) { world.cancelAction(p); return }
                if (Social.dist(p, t) < 1.7f) {
                    Social.interact(world, p, t)
                    world.cancelAction(p)
                    return
                }
                if (a.dest != t.tile && a.timer % 15 == 1) p.path = null
                walkTo(world, p, a, t.tile, true)
            }
            ActionType.HARVEST, ActionType.CHOP, ActionType.MINE -> work(world, p, a)
            ActionType.DELIVER -> {
                if (walkTo(world, p, a, a.target, true)) {
                    when (p.carry) {
                        CarryKind.FOOD -> { world.food += p.carryAmount; p.foodDelivered += p.carryAmount }
                        CarryKind.WOOD -> world.wood += p.carryAmount
                        CarryKind.STONE -> world.stone += p.carryAmount
                        CarryKind.NONE -> {}
                    }
                    p.carry = CarryKind.NONE; p.carryAmount = 0
                    p.action = null
                }
            }
            ActionType.TREAT -> treat(world, p, a)
            ActionType.FIGHT, ActionType.BEING_TREATED, ActionType.DOWNED -> {}
        }
    }

    private fun workDuration(p: Person, type: ActionType): Int {
        val base = when (type) { ActionType.HARVEST -> 50f; ActionType.CHOP -> 140f; else -> 180f }
        val skill = type.skill!!
        var d = base / (1f + 0.08f * p.skill(skill).level)
        if (p.has(Quirk.WORKHORSE)) d *= 0.8f
        if (p.has(Quirk.IDLER)) d *= 1.2f
        d /= max(0.25f, p.body.manipulation)
        return d.toInt().coerceAtLeast(10)
    }

    private fun work(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        val wanted = when (a.type) { ActionType.CHOP -> Feature.TREE; ActionType.HARVEST -> Feature.BUSH; else -> Feature.BOULDER }
        if (t.feature != wanted || (a.type == ActionType.HARVEST && t.berries <= 0)) { world.cancelAction(p); return }
        val adjacent = wanted != Feature.BUSH
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, adjacent)) { a.stage = 1; a.duration = workDuration(p, a.type) }
            return
        }
        val skill = a.type.skill!!
        val st = p.skill(skill)
        p.gainXp(world, skill, 1f)
        if (st.passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 600f)
        if (world.tick % 10 == 0L) {
            for (o in world.people) if (o !== p && !o.asleep && Social.dist(o, p) < 4f && o.skill(skill).level + 1 < st.level)
                o.gainXp(world, skill, 1.5f)
        }
        accidentDuringWork(world, p, a.type)
        if (p.body.dead || p.body.downed) return
        if (++a.timer < a.duration) return

        // Done.
        val lvl = st.level
        when (a.type) {
            ActionType.HARVEST -> {
                p.carry = CarryKind.FOOD; p.carryAmount = t.berries + lvl / 5
                t.berries = 0; t.regrow = 3 * TICKS_PER_DAY
            }
            ActionType.CHOP -> {
                p.carry = CarryKind.WOOD; p.carryAmount = 5 + lvl / 4
                t.feature = Feature.NONE
                accidentOnFinish(world, p, a.type)
            }
            else -> {
                p.carry = CarryKind.STONE; p.carryAmount = 3 + lvl / 5
                t.feature = Feature.NONE
                accidentOnFinish(world, p, a.type)
            }
        }
        t.designation = Designation.NONE
        if (st.passion == Passion.PASSIONATE || p.has(Quirk.WORKHORSE)) p.remember(world, MemoryKind.GOOD_WORK)
        world.cancelAction(p)
    }

    private fun treat(world: World, doc: Person, a: Action) {
        val plan = a.plan
        val pt = world.person(a.person)
        if (plan == null || pt == null || pt.body.dead) { world.cancelAction(doc); return }
        if (plan.doctor >= 0 && plan.doctor != doc.id) { world.cancelAction(doc); return }
        plan.doctor = doc.id
        if (pt !== doc && a.stage == 0) {
            if (Social.dist(doc, pt) > 1.6f) {
                if (a.dest != pt.tile && a.timer++ % 15 == 0) doc.path = null
                walkTo(world, doc, a, pt.tile, true)
                return
            }
            a.stage = 1
            a.timer = 0
            a.duration = (plan.procedure.ticks / (1f + 0.05f * doc.skill(Skill.MEDICINE).level)).toInt()
            if (!pt.body.downed && !pt.asleep && pt.action?.type != ActionType.FIGHT) {
                world.cancelAction(pt)
                pt.action = Action(ActionType.BEING_TREATED, person = doc.id).also { it.timer = a.duration + 30 }
            }
            doc.say(world, "Hold still")
            return
        }
        if (a.stage == 0) { a.stage = 1; a.timer = 0; a.duration = (plan.procedure.ticks * 1.3f).toInt() }
        if (++a.timer < a.duration) return
        Medicine.perform(world, doc, pt, plan.procedure, plan.part)
        world.procedures.remove(plan)
        if (pt.action?.type == ActionType.BEING_TREATED) pt.action = null
        world.cancelAction(doc)
    }

    // ================================================================ movement

    /** Walk toward [goal]; returns true once there. Handles path failures. */
    private fun walkTo(world: World, p: Person, a: Action, goal: Int, adjacent: Boolean): Boolean {
        if (goal < 0) return true
        val atGoal = if (adjacent) max(abs(p.tileX - ix(goal)), abs(p.tileY - iy(goal))) <= 1 else p.tile == goal
        val path = p.path
        if (atGoal && (path == null || p.pathPos >= path.size)) return true
        if (path == null || a.dest != goal) {
            val np = Pathfinder.find(world, p.tile, goal, adjacent)
            if (np == null) {
                p.failedTargets[goal] = world.tick + 6 * TICKS_PER_HOUR
                if (a.ordered) { p.say(world, "Can't get there"); world.log("${p.name} can't reach that spot.") }
                world.cancelAction(p)
                return false
            }
            p.path = np; p.pathPos = 0; a.dest = goal
            if (np.isEmpty()) return true
        }
        moveStep(world, p)
        val pp = p.path
        return pp != null && p.pathPos >= pp.size
    }

    private fun moveStep(world: World, p: Person) {
        val path = p.path ?: return
        if (p.pathPos >= path.size) return
        val next = path[p.pathPos]
        if (!world.tiles[next].passable) { p.path = null; return }
        var speed = 0.33f * (1f + 0.03f * p.skill(Skill.ATHLETICS).level) * (0.2f + 0.8f * p.body.moving)
        if (p.need(Need.ENERGY) < 0.15f) speed *= 0.75f
        if (p.sulking) speed *= 0.7f
        speed /= world.tiles[next].terrainCost()
        val tx = ix(next) + 0.5f; val ty = iy(next) + 0.5f
        val dx = tx - p.x; val dy = ty - p.y
        val d = sqrt(dx * dx + dy * dy)
        if (d <= speed) {
            p.x = tx; p.y = ty
            p.pathPos++
            onEnterTile(world, p)
        } else {
            p.x += dx / d * speed; p.y += dy / d * speed
        }
        p.gainXp(world, Skill.ATHLETICS, 0.15f)
    }

    fun markExplored(world: World, p: Person) {
        val r = 4
        for (y in p.tileY - r..p.tileY + r) for (x in p.tileX - r..p.tileX + r) {
            if (!inMap(x, y)) continue
            if ((x - p.tileX) * (x - p.tileX) + (y - p.tileY) * (y - p.tileY) > r * r) continue
            val i = idx(x, y)
            if (!p.explored.get(i)) {
                p.explored.set(i)
                if (world.tiles[i].passable) { p.exploredCount++; p.exploredThisHour++ }
            }
        }
    }

    private fun onEnterTile(world: World, p: Person) {
        markExplored(world, p)
        val t = world.tiles[p.tile]
        var chance = 0.0004f
        if (t.terrain == Terrain.ROCKY) chance *= 3f
        if (world.daylight < 0.3f && !world.nearFire(p)) chance *= 2.5f
        chance *= 2f - p.body.sight
        chance *= 1f + (1f - p.body.moving) * 3f
        chance *= max(0.3f, 1f - 0.03f * p.skill(Skill.ATHLETICS).level)
        if (p.body.pain > 0.3f) chance *= 1.5f
        if (world.rng.nextFloat() < chance) fall(world, p)
    }

    // ================================================================ accidents

    private val limbs = listOf(BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND,
        BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT)

    private fun hurt(world: World, p: Person, kind: InjuryType, dmg: Float, cause: String, part: BodyPart?, story: String) {
        val res = p.body.hit(world.rng, kind, dmg, cause, part)
        p.say(world, "Ow!", 20)
        if (res.severe || p.body.dead) {
            p.remember(world, MemoryKind.HURT, what = res.text.replace("their", "my"))
            world.log("${p.name} $story and ${res.text}.")
        }
        res.lostPart?.let { p.remember(world, MemoryKind.LOST_LIMB, what = "my ${it.label}") }
        p.body.recompute()
    }

    private fun fall(world: World, p: Person) {
        val rng = world.rng
        val r = rng.nextFloat()
        when {
            r < 0.70f -> hurt(world, p, InjuryType.BRUISE, 1.5f + rng.nextFloat() * 3.5f, "a fall", null, "fell")
            r < 0.92f -> hurt(world, p, InjuryType.BRUISE, 6f + rng.nextFloat() * 7f, "a bad fall", limbs[rng.nextInt(limbs.size)], "fell badly")
            r < 0.98f -> hurt(world, p, InjuryType.BRUISE, 5f + rng.nextFloat() * 6f, "a fall", BodyPart.HEAD, "fell and hit their head")
            else -> hurt(world, p, InjuryType.CRUSH, 12f + rng.nextFloat() * 6f, "a terrible fall",
                if (rng.nextBoolean()) BodyPart.LEFT_LEG else BodyPart.RIGHT_LEG, "took a terrible fall")
        }
    }

    private fun accidentDuringWork(world: World, p: Person, type: ActionType) {
        val rng = world.rng
        val lvl = p.skill(type.skill!!).level
        var chance = 0.00015f * max(0.2f, 1f - 0.04f * lvl) * (2f - p.body.sight) * (1f + (1f - p.body.manipulation))
        if (world.daylight < 0.3f) chance *= 1.5f
        if (p.body.pain > 0.3f) chance *= 1.5f
        if (rng.nextFloat() >= chance) return
        when (type) {
            ActionType.CHOP -> {
                if (rng.nextFloat() < 0.04f) {
                    hurt(world, p, InjuryType.CUT, 15f + rng.nextFloat() * 6f, "an axe slip",
                        if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND, "slipped with the axe")
                } else {
                    val part = listOf(BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG)[rng.nextInt(6)]
                    hurt(world, p, InjuryType.CUT, 3f + rng.nextFloat() * 7f, "an axe slip", part, "slipped with the axe")
                }
            }
            ActionType.MINE -> {
                val eye = rng.nextFloat() < 0.15f
                hurt(world, p, InjuryType.CUT, 2f + rng.nextFloat() * 4f, "flying rock chips",
                    if (eye) (if (rng.nextBoolean()) BodyPart.LEFT_EYE else BodyPart.RIGHT_EYE) else null,
                    if (eye) "got rock chips in the eye" else "was hit by flying rock chips")
            }
            else -> hurt(world, p, InjuryType.CUT, 0.5f + rng.nextFloat() * 1.5f, "thorns", if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND, "was scratched by thorns")
        }
    }

    private fun accidentOnFinish(world: World, p: Person, type: ActionType) {
        val rng = world.rng
        val lvl = p.skill(type.skill!!).level
        if (rng.nextFloat() >= 0.015f * max(0.2f, 1f - 0.05f * lvl)) return
        if (type == ActionType.CHOP) hurt(world, p, InjuryType.CRUSH, 8f + rng.nextFloat() * 14f, "a falling tree", null, "was caught by the falling tree")
        else hurt(world, p, InjuryType.CRUSH, 10f + rng.nextFloat() * 8f, "a rolling boulder", limbs[rng.nextInt(limbs.size)], "was crushed by a rolling boulder")
    }
}
