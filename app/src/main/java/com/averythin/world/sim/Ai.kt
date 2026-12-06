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
        if (p.theftNoticeTick > 0L) Interact.noticeTheft(world, p)

        // Babies and toddlers wait to be looked after.
        if (p.age < 3) {
            p.asleep = world.isNight && p.need(Need.HUNGER) > 0.2f
            p.action = null
            return
        }
        // When her time comes she goes to her bed, or gives birth where she falls.
        val preg = p.pregnancy
        if (preg != null && world.tick >= preg.dueTick && p.action?.type != ActionType.LABOUR) {
            if (body.downed) { Life.giveBirth(world, p); return }
            world.cancelAction(p)
            p.asleep = false
            p.action = Action(ActionType.LABOUR, Life.birthSpot(world, p))
            world.log("${p.name} has gone into labour.", LogKind.BODY)
        }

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
        if (cur != null && cur.type == ActionType.FIGHT_BEAST) { Beasts.personTurn(world, p, cur); return }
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
        if (a != null) { execute(world, p, a); Resume.after(world, p, a) }
    }

    private fun needsTick(world: World, p: Person) {
        val per = p.personality
        val bedRest = p.action?.type == ActionType.RECOVER && p.action?.stage == 1
        val resting = p.asleep || p.body.downed || bedRest
        val working = p.action?.type?.let { it.skill != null && it != ActionType.SOCIALIZE && it != ActionType.FIGHT } == true

        var hunger = if (p.has(Quirk.GLUTTON)) 1f / 1300f else 1f / 1700f
        if (p.age < 3) hunger = 1f / 1050f
        else if (p.age < 13) hunger *= 1.15f
        if (p.pregnancy != null) hunger *= 1.25f
        else if (p.age >= 16 && world.tick - p.lastBirthTick < 36L * TICKS_PER_DAY) hunger *= 1.12f
        if (resting) hunger *= 0.6f
        p.addNeed(Need.HUNGER, -hunger)
        Physique.tick(p, hunger)

        if (p.asleep) p.addNeed(Need.ENERGY, (1f / 420f) * (if (world.nearFire(p)) 1.15f else 1f))
        else if (p.body.downed) p.addNeed(Need.ENERGY, 1f / 1200f)
        else if (bedRest) p.addNeed(Need.ENERGY, 1f / 700f)
        else p.addNeed(Need.ENERGY, -(1f / 1000f) * (if (working) 1.2f else 1f) * (if (p.body.pain > 0.3f) 1.3f else 1f))

        var social = (1f / 900f) * (1f + 0.4f * per.extraversion)
        if (p.has(Quirk.CHATTERBOX)) social *= 1.3f
        if (p.has(Quirk.LONER)) social *= 0.5f
        if (resting) social *= 0.3f
        p.addNeed(Need.SOCIAL, -social)

        var boredom = 1f / 1300f
        if (p.has(Quirk.IDLER)) boredom *= 1.3f
        if (resting) boredom *= 0.3f
        p.addNeed(Need.FUN, -boredom)

        val target = Life.vitals(world, p, working)
        p.setNeed(Need.WARMTH, p.need(Need.WARMTH) + (target - p.need(Need.WARMTH)) / 150f)

        p.addNeed(Need.HYGIENE, -(1f / 2600f) * (if (working) 1.5f else 1f) * (if (p.age < 3) 1.8f else 1f))
    }

    /** The person's own timetable says it is time to sleep. */
    private fun isSleepHour(world: World, p: Person): Boolean = Routines.slotNow(world, p) == Duty.SLEEP

    private fun isWakeHour(world: World, p: Person): Boolean = !isSleepHour(world, p)

    private val keepDoing = setOf(ActionType.EAT_STORE, ActionType.EAT_BUSH, ActionType.TREAT, ActionType.LABOUR, ActionType.TEND_CHILD,
        ActionType.DRINK_WATER, ActionType.DELIVER, ActionType.WASH, ActionType.SLEEP, ActionType.BEING_TREATED, ActionType.FESTIVAL, ActionType.EAT_PACK, ActionType.TALK, ActionType.DETAINED, ActionType.THERAPY, ActionType.HYSTERIA, ActionType.ENFORCE, ActionType.PASSED_OUT, ActionType.RECOVER, ActionType.CARRY, ActionType.INTERVENE, ActionType.EVACUATE, ActionType.BURY, ActionType.HAUL_CARCASS, ActionType.CARAVAN)

    private fun sleepTick(world: World, p: Person) {
        val e = p.need(Need.ENERGY)
        val sick = (p.illness?.severity ?: 0f) > 0.3f
        val wake = e >= 0.99f || (e > 0.7f && isWakeHour(world, p) && !sick) || p.need(Need.HUNGER) < 0.08f ||
            p.need(Need.WARMTH) < 0.1f || p.body.pain > 0.5f || p.hydration < 0.08f || Life.babyCalls(world, p)
        if (wake) {
            p.asleep = false
            sleepMemories(world, p)
            if (p.drinksSinceSleep >= 3) {
                p.remember(world, MemoryKind.HANGOVER, scale = 0.6f + 0.25f * p.drinksSinceSleep)
                p.addNeed(Need.ENERGY, -0.12f)
            }
            p.drinksSinceSleep = 0
            p.action = null
        }
    }

    private fun sleepMemories(world: World, p: Person) {
        val t = world.tiles[p.tile]
        val room = world.roomAt(p.tile)
        if (t.structure == Structure.BED) {
            p.remember(world, MemoryKind.SLEPT_IN_BED)
            if (room != null && room.role == "Bedroom") p.remember(world, MemoryKind.SLEPT_OWN_ROOM, scale = 0.7f + room.score / 60f)
            else if (room != null && room.beds >= 2 && p.personality.extraversion < 0.4f && !p.has(Quirk.CHATTERBOX))
                p.remember(world, MemoryKind.SLEPT_SHARED, scale = if (p.has(Quirk.LONER)) 2f else 1f)
            val partner = world.person(p.partnerId())
            if (partner != null && Social.dist(p, partner) < 4f) p.remember(world, MemoryKind.SLEPT_BESIDE, partner.id)
        } else if (room != null) p.remember(world, MemoryKind.SLEPT_FLOOR)
        else p.remember(world, if (p.sleptByFire) MemoryKind.SLEPT_BY_FIRE else MemoryKind.SLEPT_GROUND)
    }

    private fun shouldReconsider(world: World, p: Person, a: Action): Boolean {
        if (a.ordered) return false
        if (p.routine.forced >= 0) {
            // Forced work is only broken off for hunger or exhaustion.
            return (world.tick + p.id * 7) % 30 == 0L && (p.need(Need.HUNGER) < 0.08f || p.need(Need.ENERGY) < 0.04f) &&
                a.type !in setOf(ActionType.EAT_BUSH, ActionType.EAT_STORE, ActionType.SLEEP)
        }
        val half = (world.tick + p.id * 7) % 30 == 0L
        if (half) {
            val slot = Routines.slotNow(world, p)
            val job = WorkType.of(a.type) != null && a.type != ActionType.TREAT && a.type != ActionType.TEND_CHILD
            if (slot == Duty.SLEEP && a.type !in keepDoing && p.need(Need.ENERGY) < 0.92f) return true
            if (slot == Duty.FREE && job) return true
            if (slot == Duty.WORK && a.type in setOf(ActionType.IDLE, ActionType.WANDER, ActionType.EXPLORE, ActionType.RELAX_FIRE)) return true
        }
        val phase = (world.tick + p.id * 7) % 60 == 0L
        if (phase && a.type in setOf(ActionType.IDLE, ActionType.WANDER, ActionType.EXPLORE, ActionType.RELAX_FIRE, ActionType.SULK)) return true
        val urgent = p.need(Need.HUNGER) < 0.1f || p.need(Need.ENERGY) < 0.06f
        if (urgent && phase && a.type !in setOf(ActionType.EAT_BUSH, ActionType.EAT_STORE, ActionType.SLEEP, ActionType.TREAT, ActionType.LABOUR, ActionType.TEND_CHILD)) return true
        if ((world.tick + p.id) % 30 == 0L && a.type != ActionType.TREAT && a.type != ActionType.EAT_STORE && a.type != ActionType.LABOUR &&
            a.type != ActionType.EAT_BUSH && Medicine.canDo(p, Procedure.TEND) && p.routine.level(WorkType.MEDICINE) > 0 && emergency(world, p) != null) return true
        if (a.type != ActionType.INTERVENE && a.type != ActionType.CARRY && a.type != ActionType.RECOVER && a.type != ActionType.TREAT && a.type != ActionType.LABOUR && (world.tick + p.id) % 20 == 0L) {
            if (world.fights.isNotEmpty() && Combat.interveneTarget(world, p) != null) return true
            if (Care.rescueTarget(world, p) != null && !p.sulking && p.age >= 14) return true
        }
        if (p.sulking && a.type in setOf(ActionType.HARVEST, ActionType.CHOP, ActionType.MINE, ActionType.BUILD,
                ActionType.DECONSTRUCT, ActionType.HAUL, ActionType.COOK, ActionType.CRAFT, ActionType.SOW, ActionType.REAP, ActionType.DIG, ActionType.DECORATE, ActionType.RESEARCH, ActionType.CLEAN)) return true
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

        // Someone who has fallen apart does nothing but flail about until they are brought back.
        if (p.action?.type == ActionType.PASSED_OUT && !p.body.dead) return
        if (Bonds.hysteric(world, p) && !p.asleep) { if (p.action?.type != ActionType.HYSTERIA) p.action = Action(ActionType.HYSTERIA); return }
        // A held person stays held.
        if (Roles.isDetained(world, p)) { p.action = Action(ActionType.DETAINED); return }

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

        // Forced work overrides the timetable, the priorities and the mood, but not starvation or exhaustion.
        val fw = p.routine.forcedType
        if (fw != null && !p.body.downed && p.age >= 13) {
            if (h >= 0.1f && e >= 0.05f && (p.carry == CarryKind.NONE && p.carryThing < 0)) {
                val job = forcedAction(world, p, fw)
                if (job != null) {
                    p.action = job
                    p.routine.forcedJobs++
                    if (p.routine.forcedJobs == 1) p.say(world, "If I must.")
                    return
                }
                world.log("${p.name} has run out of ${fw.label.lowercase()} to do and goes back to their own routine.", LogKind.WORK)
                p.routine.forced = -1
            } else if (p.carry != CarryKind.NONE || p.carryThing >= 0) {
                p.action = Action(ActionType.DELIVER)
                return
            }
        }

        if (p.carry != CarryKind.NONE || p.carryThing >= 0) opts.add(Option(95f, "deliver") { Action(ActionType.DELIVER) })
        if (p.caravan != 0) Caravans.gatherAction(world, p)?.let { ga -> opts.add(Option(130f, "caravan") { ga }) }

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
        } else {
            val sc = sq(1 - f) * 50f + (if (world.hour in 18..21) 10f else 0f)
            opts.add(Option(sc, "relax") { Action(ActionType.RELAX_FIRE, relaxSpot(world, p)) })
        }

        run {
            var sc = sq(1 - f) * 45f * (1f + 0.6f * per.openness) + (if (p.activeAmbition(AmbitionKind.EXPLORE) != null) 18f else 0f)
            if (world.isNight && !p.has(Quirk.NIGHT_OWL)) sc -= 25f * (0.5f + per.neuroticism)
            if (p.body.moving < 0.5f) sc *= 0.3f
            opts.add(Option(sc, "explore") { exploreAction(world, p) })
        }

        if (hy < 0.55f) opts.add(Option(sq(1 - hy) * 60f, "wash") { waterAction(world, p, ActionType.WASH) })
        if (p.hydration < 0.6f) {
            val th = 1 - p.hydration
            opts.add(Option(th * th * 160f + (if (p.hydration < 0.35f) 50f else 0f) + (if (p.hydration < 0.15f) 80f else 0f), "drink water") { waterAction(world, p, ActionType.DRINK_WATER) })
        }
        val sickness = p.illness?.severity ?: 0f
        if (sickness > 0.3f && e < 0.97f) opts.add(Option(40f + 80f * sickness, "rest ill") { Action(ActionType.SLEEP, sleepSpot(world, p)) })

        if (p.age >= 13 && p.body.manipulation > 0.3f) {
            // A little one's hunger doesn't wait for anyone's mood.
            val cl = p.routine.level(WorkType.CHILDCARE)
            if (cl > 0) Life.childToTend(world, p)?.let { (kid, u) -> opts.add(Option(u + (3 - cl) * 12f, "tend child") { Action(ActionType.TEND_CHILD, person = kid.id) }) }
            if (!p.sulking) groomOption(world, p)?.let { opts.add(it) }
        }

        if (p.age >= 13 && p.body.manipulation > 0.2f) {
            val job = bestJob(world, p)
            if (job != null) opts.add(Option(job.first, "work") { withTool(world, p, job.second) })
        }

        val hl = p.routine.level(WorkType.HUNTING)
        if (p.age >= 16 && !p.sulking && hl > 0) Beasts.huntChoice(world, p)?.let { hh -> opts.add(Option(hh.first + (3 - hl) * 12f, "hunt") { hh.second }) }

        // Healing others (or yourself).
        val ml = p.routine.level(WorkType.MEDICINE)
        val med = if (p.age >= 16 && ml > 0) medicalTask(world, p) else null
        if (med != null) opts.add(Option(med.first + (3 - ml) * 10f, "heal") { med.second })

        // Getting dressed, picking up tools, setting out decorations, a drink or a smoke.
        if (p.age >= 8 && !p.sulking && p.body.manipulation > 0.2f) {
            val want = Gear.wanted(world, p)
            if (want != null) {
                val cold = 1f - p.need(Need.WARMTH)
                val sc = (if (want.kind.cat == ThingCat.CLOTHING && Gear.bareSlots(world, p) > 0) 62f else 34f) + cold * 25f
                opts.add(Option(sc, "equip") { reserve(world, p, Action(ActionType.EQUIP, want.tile)) })
            }
            if (p.age >= 13) decorTask(world, p)?.let { act -> opts.add(Option(30f, "decorate") { reserve(world, p, act) }) }
        }
        playOption(world, p, f, s)?.let { opts.add(it) }
        Interact.animalOption(world, p, f)?.let { r -> opts.add(Option(r.first, "animal") { r.second }) }
        Bonds.helpOption(world, p)?.let { r -> opts.add(Option(r.first, "social") { r.second }) }
        Bonds.lashOption(world, p)?.let { r -> opts.add(Option(r.first, "lash") { r.second }) }
        Roles.option(world, p)?.let { r -> opts.add(Option(r.first, "role") { r.second }) }
        if (Festival.wants(world, p)) opts.add(Option(Festival.score(world, p), "festival") { Action(ActionType.FESTIVAL, Festival.place(world, p)) })
        indulgeOption(world, p, false)?.let { opts.add(it) }
        indulgeOption(world, p, true)?.let { opts.add(it) }
        for (cls in DrugClass.values()) doseOption(world, p, cls)?.let { opts.add(it) }
        if (p.age >= 10 && p.routine.level(WorkType.CLEANING) > 0 && !p.body.downed) Grime.fireNear(world, p)?.let { ft ->
            opts.add(Option(130f, "fire") { world.tiles[ft].reservedBy = p.id; Action(ActionType.CLEAN, ft) })
        }

        if (!p.body.dead && Care.severe(p) && p.age >= 3 && (world.tick - p.recoverEnd > 300L || p.body.blood < 0.5f || p.body.consciousness < 0.4f)) {
            opts.add(Option(118f, "recover") { Action(ActionType.RECOVER, Care.bedFor(world, p)) })
        }
        if (p.age >= 14 && !p.sulking && p.body.manipulation > 0.3f && p.body.moving > 0.5f && !p.body.downed)
            Care.rescueTarget(world, p)?.let { pt -> opts.add(Option(104f, "carry") { Action(ActionType.CARRY, person = pt.id) }) }
        Combat.interveneTarget(world, p)?.let { (sc, f) -> opts.add(Option(sc, "intervene") { Action(ActionType.INTERVENE, person = f.a) }) }

        if (p.sulking) {
            // Even the sulking will fetch wood when the fire is dead and the camp is freezing.
            val desperate = (!world.fireLit && world.wood < 2 && p.need(Need.WARMTH) < 0.45f) || (world.food < world.people.size * 2 && p.need(Need.HUNGER) < 0.7f)
            opts.removeAll { (it.label == "work" && !desperate) || it.label == "social" }
            opts.add(Option(50f, "sulk") { Action(ActionType.SULK, randomNear(world, world.campX, world.campY, 6, 11)) })
        }

        opts.add(Option(6f, "idle") { Action(ActionType.IDLE) })

        // The player's timetable for this hour.
        val slot = Routines.slotNow(world, p)
        if (slot != Duty.ANY) {
            val hungry = world.food < world.people.size * 2 && h < 0.7f
            val leisure = setOf("social", "fire", "relax", "explore", "animal", "play")
            val adj = ArrayList<Option>()
            for (o in opts) {
                val isWork = o.label == "work" || o.label == "hunt" || o.label == "role"
                var sc = o.score
                when (slot) {
                    Duty.SLEEP -> {
                        if (isWork && !hungry) continue
                        if (o.label == "sleep" && e < 0.92f) sc = max(sc, 78f)
                    }
                    Duty.WORK -> {
                        if (isWork) sc += 26f
                        if (o.label == "festival") sc += 30f
                        if (o.label in leisure) sc *= 0.6f
                    }
                    Duty.FREE -> {
                        if (isWork && !hungry) continue
                        if (o.label in leisure) sc *= 1.25f
                    }
                    else -> {}
                }
                adj.add(if (sc == o.score) o else Option(sc, o.label, o.make))
            }
            opts.clear(); opts.addAll(adj)
        }

        val sorted = opts.sortedByDescending { it.score * (0.9f + rng.nextFloat() * 0.2f) }
        for (opt in sorted) {
            val act = opt.make() ?: continue
            p.action = act
            return
        }
    }

    /** The next job of the kind someone has been forced onto, or null when there is none left. */
    private fun forcedAction(world: World, p: Person, w: WorkType): Action? = when (w) {
        WorkType.HUNTING -> Beasts.huntChoice(world, p, true)?.second ?: bestJob(world, p, w)?.second?.let { reserve(world, p, it) }
        WorkType.MEDICINE -> medicalTask(world, p)?.second
        WorkType.CHILDCARE -> Life.childToTend(world, p)?.let { Action(ActionType.TEND_CHILD, person = it.first.id) }
        else -> bestJob(world, p, w)?.second?.let { reserve(world, p, it) }
    }

    private fun orderAction(world: World, p: Person, o: Order): Action? {
        val t = world.tiles[o.tile]
        return when (o.type) {
            OrderType.MOVE -> Action(ActionType.GO_TO, o.tile, ordered = true)
            OrderType.WORK -> {
                val type = when {
                    t.blueprint != null -> ActionType.BUILD
                    t.designation == Designation.DECONSTRUCT -> ActionType.DECONSTRUCT
                    t.feature == Feature.TREE -> ActionType.CHOP
                    t.feature == Feature.BUSH -> ActionType.HARVEST
                    t.feature == Feature.BOULDER -> ActionType.MINE
                    t.structure == Structure.STOVE -> ActionType.COOK
                    t.structure == Structure.RESEARCH_TABLE && Research.wanted(world) -> ActionType.RESEARCH
                    t.structure?.isBench == true -> ActionType.CRAFT
                    t.crop != null && t.cropGrowth >= 1f -> ActionType.REAP
                    t.crop != null && t.cropGrowth < 0f && Farming.worthSowing(world, t.crop!!) -> ActionType.SOW
                    t.designation == Designation.DIG || t.designation == Designation.DIG_DOWN -> ActionType.DIG
                    t.grimy && Grime.needsCleaning(world, t) -> ActionType.CLEAN
                    t.cell.mineable -> ActionType.MINE
                    t.itemCount > 0 && t.itemMisplaced() -> ActionType.HAUL
                    t.thing >= 0 && (!t.stockpile || !t.takesThings()) -> ActionType.HAUL
                    t.corpse != 0 && t.zone != ZoneType.MORGUE.ordinal && Zones.tiles(world, ZoneType.MORGUE).isNotEmpty() -> ActionType.HAUL_CORPSE
                    else -> return null
                }
                if (type == ActionType.BUILD) {
                    val (mw, ms) = world.materialsMissing(o.tile)
                    if (mw > world.wood || ms > world.stone) { p.say(world, "No materials"); world.log("Not enough materials to build that."); return null }
                }
                if (type == ActionType.COOK && world.berries < 1) { p.say(world, "No berries"); return null }
                var recipe = ""
                if (type == ActionType.CRAFT) {
                    val bill = Craft.nextBill(world, t.structure!!, p)
                    if (bill == null) { p.say(world, "Nothing to make"); world.log("There is nothing to make at that ${t.structure!!.label.lowercase()}: add an order, or check materials and skill."); return null }
                    recipe = bill.recipe
                }
                if (t.reservedBy >= 0 && t.reservedBy != p.id) world.person(t.reservedBy)?.let { world.cancelAction(it) }
                t.reservedBy = p.id
                Action(type, o.tile, ordered = true).also { it.recipe = recipe }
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
        // Food in the pack is handy when the stores are far off.
        if (Inventory.count(p, CarryKind.MEAL) + Inventory.count(p, CarryKind.FOOD) > 0) {
            val nm = world.nearestStack(p.tile, CarryKind.MEAL); val nf = world.nearestStack(p.tile, CarryKind.FOOD)
            val d = min(if (nm >= 0) world.dist(p.tile, nm) else 999f, if (nf >= 0) world.dist(p.tile, nf) else 999f)
            if (d > 22f || p.need(Need.HUNGER) < 0.2f && d > 6f) return Action(ActionType.EAT_PACK)
        }
        val meal = world.nearestStack(p.tile, CarryKind.MEAL)
        if (meal >= 0 && !p.failedTargets.containsKey(meal)) return Action(ActionType.EAT_STORE, meal)
        val ber = world.nearestStack(p.tile, CarryKind.FOOD)
        if (ber >= 0 && !p.failedTargets.containsKey(ber)) return Action(ActionType.EAT_STORE, ber)
        if (p.need(Need.HUNGER) < 0.5f) {
            val raw = world.nearestStack(p.tile, CarryKind.MEAT)
            if (raw >= 0 && !p.failedTargets.containsKey(raw)) return Action(ActionType.EAT_STORE, raw)
        }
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
            if (o === p || o.asleep || o.body.downed || (o.action?.type == ActionType.FIGHT || o.action?.type == ActionType.FIGHT_BEAST)) continue
            val r = p.relations[o.id] ?: continue
            val d = Social.dist(p, o)
            if (d > 30f) continue
            var wgt = (r.opinion + 50f) / 100f * (1f + r.familiarity) - d / 40f
            if (r.partner) wgt += 1.5f
            if (Bonds.circleOf(world, p)?.let { c -> o.id in c.members } == true) wgt += 0.6f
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

    private fun sleepSpot(world: World, p: Person): Int {
        val bed = world.claimBed(p)
        if (bed >= 0 && world.dist(bed, p.tile) < 45f && !p.failedTargets.containsKey(bed) && !Atmosphere.foul(world, bed)) return bed
        if (Atmosphere.foul(world, p.tile)) return freeSpotAround(world, world.campX, world.campY, 1.4f, 3.6f, p)
        return if (world.fireLit && world.distToFire(p.x, p.y) < 30f) freeSpotAround(world, world.campX, world.campY, 1.4f, 3.6f, p) else p.tile
    }

    private fun fireSpot(world: World, p: Person): Int = freeSpotAround(world, world.campX, world.campY, 1.4f, 3.2f, p)

    /** Somewhere pleasant to unwind when there's no fire: a stool, a nice room, or near camp. */
    private fun relaxSpot(world: World, p: Person): Int {
        var best = -1; var bestS = -Float.MAX_VALUE
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            if (t.room < 0 || !t.passable || world.people.any { it !== p && it.action?.target == i }) continue
            val room = world.roomAt(i)
            var s = 15f * world.seatAt(i) + (room?.score ?: -100f)
            if (s < -50f) continue
            s -= world.dist(i, p.tile) * 0.3f
            if (s > bestS) { bestS = s; best = i }
        }
        return if (best >= 0) best else freeSpotAround(world, world.campX, world.campY, 1.4f, 4f, p)
    }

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
            if (p.age < 13 && hypot((x - world.campX).toFloat(), (y - world.campY).toFloat()) > 15f) return@repeat
            val i = idx(x, y)
            if (p.failedTargets.containsKey(i)) return@repeat
            if (!p.explored.get(i)) return Action(ActionType.EXPLORE, i)
            if (fallback < 0) fallback = i
        }
        return if (fallback >= 0) Action(ActionType.WANDER, fallback) else null
    }

    private fun groomOption(world: World, p: Person): Option? {
        if (Life.scissors(world, p) == null || p.body.manipulation < 0.5f) return null
        var best: Person? = null; var bestV = 0f
        for (o in world.people) {
            if (o.asleep || o.body.downed || o.body.dead) continue
            val need = Life.groomNeed(o)
            if (need <= 0f) continue
            if (o !== p) {
                val r = p.relations[o.id]
                if (r != null && r.opinion < -25f) continue
                if (Social.dist(p, o) > 30f) continue
            }
            val v = need - Social.dist(p, o) / 90f + (if (o === p) 0.15f else 0f)
            if (v > bestV) { bestV = v; best = o }
        }
        val t = best ?: return null
        val sc = 18f + 28f * min(1f, Life.groomNeed(t)) + (if (t === p) 4f else 0f)
        return Option(sc, "groom") { Action(ActionType.GROOM, person = t.id) }
    }

    private fun waterAction(world: World, p: Person, type: ActionType): Action? {
        var best = -1; var bestD = Float.MAX_VALUE
        val r = if (type == ActionType.DRINK_WATER) 63 else 25
        for (y in max(0, p.tileY - r) until min(MAP_H, p.tileY + r + 1)) for (x in max(0, p.tileX - r) until min(MAP_W, p.tileX + r + 1)) {
            if (world.tile(x, y).terrain != Terrain.WATER) continue
            val d = hypot(x + 0.5f - p.x, y + 0.5f - p.y)
            if (d < bestD && !p.failedTargets.containsKey(idx(x, y))) { bestD = d; best = idx(x, y) }
        }
        return if (best >= 0) Action(type, best) else null
    }

    private val teenJobs = setOf(ActionType.HARVEST, ActionType.HAUL, ActionType.COOK, ActionType.SOW, ActionType.REAP, ActionType.CRAFT, ActionType.BUILD, ActionType.DIG, ActionType.CLEAN)

    private fun bestJob(world: World, p: Person, only: WorkType? = null): Pair<Float, Action>? {
        val per = p.personality
        val ppl = world.people.size
        // Lay food by while the bushes bear: a deep larder before the winter, and extra for little mouths.
        val larder = when (world.season) { Season.WINTER -> 3; Season.AUTUMN -> 9; Season.SUMMER -> 6; Season.SPRING -> 4 }
        val autoFood = world.food < ppl * larder + 3 * world.people.count { it.age < 3 }
        val woodWanted = world.tiles.sumOf { t -> t.blueprint?.let { maxOf(0, it.wood - t.matWood) } ?: 0 }
        val autoWood = world.wood < (if (world.season == Season.AUTUMN || world.season == Season.WINTER) 16 else 8) + minOf(woodWanted, 30)
        val needMeals = world.meals < ppl * 2 && world.berries + world.total(CarryKind.MEAT) >= 3
        val woodAvail = world.wood - (if (world.season == Season.WINTER || world.season == Season.AUTUMN) 8 else 5)
        val stoneAvail = world.stone
        fun sq(v: Float) = v * v
        val ironWanted = world.tiles.any { it.structure == Structure.FORGE } && world.total(CarryKind.ORE) < 9 && world.total(CarryKind.IRON) < 10
        val sandWanted = world.tiles.any { it.structure == Structure.KILN } && world.total(CarryKind.SAND) < 9 && world.total(CarryKind.GLASS) < 6
        val benchBill = HashMap<Structure, Bill?>()
        var bestRecipe = ""
        val sps = world.stockpileTiles()
        val thingStore = sps.any { world.canHoldThing(it) }
        val storable = BooleanArray(CarryKind.values().size)
        for (k in CarryKind.values()) storable[k.ordinal] = k != CarryKind.NONE && sps.any { world.canHold(it, k) }
        storable[CarryKind.GARBAGE.ordinal] = Zones.garbageSpot(world, p.tile) >= 0
        val morgue = Zones.tiles(world, ZoneType.MORGUE).isNotEmpty()
        val graveNeed = Graves.needs(world)
        val openGrave = Graves.hasOpenGrave(world)
        // Work is chosen by priority first (1 before 2 before 3 before 4), then by how suitable the job is.
        val lvScore = FloatArray(5) { -Float.MAX_VALUE }; val lvAct = arrayOfNulls<Action>(5); val lvRecipe = arrayOfNulls<String>(5)
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            if (t.designation == Designation.NONE && t.blueprint == null && t.feature == Feature.NONE && t.structure == null && t.itemCount == 0 &&
                t.crop == null && t.carcass == null && t.thing < 0 && t.terrain != Terrain.SAND && !t.grimy && t.corpse == 0 && !graveNeed.containsKey(i)) continue
            if (t.reservedBy >= 0 && t.reservedBy != p.id) continue
            if (t.designation == Designation.HAUL && !world.haulPending(i)) { t.designation = Designation.NONE; continue }
            if (p.failedTargets.containsKey(i)) continue
            if (Atmosphere.foul(world, i) && t.fire <= 0) continue
            val dCamp = hypot((ix(i) - world.campX).toFloat(), (iy(i) - world.campY).toFloat())
            val type: ActionType = when {
                t.blueprint != null -> {
                    val (mw, ms) = world.materialsMissing(i)
                    if (mw <= woodAvail && ms <= stoneAvail) ActionType.BUILD else continue
                }
                t.carcass != null -> {
                    if (Decay.carcassStage(world, t.carcass!!) >= 2) continue
                    if (!t.stockpile && Graves.carcassSpot(world, i) >= 0) ActionType.HAUL_CARCASS else ActionType.BUTCHER
                }
                t.designation == Designation.GRAVE && Graves.canMark(world, i) -> ActionType.DIG_GRAVE
                graveNeed.containsKey(i) -> ActionType.TEND_GRAVE
                t.designation == Designation.DECONSTRUCT && (t.structure != null || t.floored) -> ActionType.DECONSTRUCT
                t.structure == Structure.STOVE && (needMeals || (only == WorkType.COOKING && world.berries + world.total(CarryKind.MEAT) >= 1)) -> ActionType.COOK
                t.structure == Structure.RESEARCH_TABLE && Research.wanted(world) && p.age >= 14 -> ActionType.RESEARCH
                t.structure?.isBench == true && benchBill.getOrPut(t.structure!!) { Craft.nextBill(world, t.structure!!, p) } != null -> ActionType.CRAFT
                t.crop != null && t.cropGrowth >= 1f -> ActionType.REAP
                t.crop != null && t.cropGrowth < 0f && Farming.worthSowing(world, t.crop!!) -> ActionType.SOW
                t.designation == Designation.DIG_DOWN -> {
                    if (world.canDigDown(i) == null && (t.floodOk || Levels.waterRisk(world, onLevel(i, iz(i) - 1)) < 3)) ActionType.DIG else continue
                }
                t.designation == Designation.MINE && t.cell.mineable -> {
                    if (t.structure == null && (t.floodOk || Levels.waterRisk(world, i) < 3)) ActionType.MINE else continue
                }
                t.terrain == Terrain.SAND && t.cell == Cell.AIR && t.feature == Feature.NONE && t.structure == null && t.blueprint == null && t.crop == null &&
                    (t.designation == Designation.DIG || ((sandWanted || only == WorkType.MINING) && dCamp < 32f)) -> ActionType.DIG
                t.feature == Feature.TREE && (t.designation == Designation.CHOP || ((autoWood || only == WorkType.WOOD) && dCamp < (if (world.fireLit) 20f else 32f))) -> ActionType.CHOP
                t.feature == Feature.BUSH && t.berries > 0 && (t.designation == Designation.HARVEST || ((autoFood || only == WorkType.FORAGE) && dCamp < 22f)) -> ActionType.HARVEST
                t.feature == Feature.BOULDER && (t.designation == Designation.MINE || (t.vein && ironWanted && dCamp < 34f) || (only == WorkType.MINING && dCamp < 34f)) -> ActionType.MINE
                t.itemCount > 0 && t.itemMisplaced() && t.blueprint == null && storable[t.item.ordinal] -> ActionType.HAUL
                t.corpse != 0 && openGrave -> ActionType.BURY
                t.corpse != 0 && t.zone != ZoneType.MORGUE.ordinal && morgue -> ActionType.HAUL_CORPSE
                t.grimy && Grime.needsCleaning(world, t) && (t.fire > 0 || dCamp < 40f) -> ActionType.CLEAN
                t.thing >= 0 && (!t.stockpile || !t.takesThings()) && thingStore && world.thing(t.thing)?.let { it.placed || it.owner >= 0 } == false -> ActionType.HAUL
                else -> continue
            }
            val wt = WorkType.of(type)
            if (only != null && wt != only) continue
            val lvl = if (wt != null) p.routine.level(wt) else 3
            if (only == null && lvl == 0) continue
            if (p.age < 18 && type !in teenJobs) continue
            var sc = 32f + 22f * per.conscientiousness + p.mood / 10f - sq(1 - p.need(Need.FUN)) * 25f - sq(1 - p.need(Need.SOCIAL)) * 15f
            if (p.has(Quirk.WORKHORSE)) sc += 15f
            if (p.has(Quirk.IDLER)) sc -= 15f
            if (world.isNight && !p.has(Quirk.NIGHT_OWL)) sc -= 25f
            if (t.designation != Designation.NONE) sc += 10f
            if (t.designation == Designation.HAUL && (type == ActionType.HAUL || type == ActionType.HAUL_CORPSE || type == ActionType.BURY || type == ActionType.HAUL_CARCASS)) sc += 45f
            val recipeHere = if (type == ActionType.CRAFT) benchBill[t.structure]?.recipe else null
            val skill = if (type == ActionType.CRAFT) Recipes.get(recipeHere ?: "")?.skill else type.skill
            if (skill != null) {
                val st = p.skill(skill)
                sc += when (st.passion) { Passion.PASSIONATE -> 8f; Passion.INTERESTED -> 4f; Passion.NONE -> 0f }
                sc += st.level * 0.6f
                val amb = p.activeAmbition(AmbitionKind.MASTER_SKILL)
                if (amb != null && amb.skill == skill) sc += 15f
                if (p.need(Need.FUN) < 0.3f && st.passion == Passion.NONE) sc -= 10f
            }
            when (type) {
                ActionType.HARVEST -> {
                    if (world.food < ppl) sc += 20f
                    if (p.activeAmbition(AmbitionKind.PROVIDE) != null) sc += 15f
                }
                ActionType.CHOP -> {
                    if (!world.fireLit) sc += 30f + 40f * (1f - p.need(Need.WARMTH))
                    if (world.wood < 4) sc += 15f
                    if (world.wood < 7 && (world.season == Season.AUTUMN || world.season == Season.WINTER)) sc += 22f
                }
                ActionType.BUILD -> {
                    sc += 6f
                    if (t.urgent) sc += 400f
                    if (p.activeAmbition(AmbitionKind.OWN_ROOM) != null && t.blueprint == Structure.BED) sc += 10f
                }
                ActionType.COOK -> sc += if (world.meals == 0) 15f else 5f
                ActionType.BUTCHER -> sc += 14f + (if (world.food < ppl * 3) 10f else 0f)
                ActionType.CRAFT -> { sc += 4f; if (benchBill[t.structure]?.auto == false) sc += 10f }
                ActionType.RESEARCH -> sc += 8f + (if (p.skill(Skill.SCIENCE).level >= 2) 4f else 0f)
                ActionType.REAP -> sc += 6f
                ActionType.SOW -> sc += 2f
                ActionType.CLEAN -> {
                    val sev = Grime.severity(t)
                    sc += -6f + 22f * min(sev, 2f) + (if (p.has(Quirk.NEAT_FREAK)) 14f else 0f) - (if (p.has(Quirk.SLOB)) 10f else 0f)
                    if (t.fire > 0) sc += 70f
                }
                ActionType.DIG -> if (t.designation == Designation.NONE) sc -= 6f
                ActionType.HAUL -> sc -= if (t.item == CarryKind.GARBAGE) 6f else 12f
                ActionType.HAUL_CORPSE -> sc += 16f
                ActionType.BURY -> sc += 20f
                ActionType.DIG_GRAVE -> sc += 12f
                ActionType.TEND_GRAVE -> sc += 16f
                ActionType.HAUL_CARCASS -> sc += 15f + (if (world.food < ppl * 3) 8f else 0f)
                else -> {}
            }
            val d = hypot(ix(i) + 0.5f - p.x, iy(i) + 0.5f - p.y) + 5f * abs(iz(i) - p.z)
            sc -= d * 0.35f
            val slot = if (only != null) 3 else lvl.coerceIn(1, 4)
            if (sc > lvScore[slot]) { lvScore[slot] = sc; lvAct[slot] = Action(type, i); lvRecipe[slot] = recipeHere ?: "" }
        }
        for (lv in 1..4) {
            val b = lvAct[lv] ?: continue
            b.recipe = lvRecipe[lv] ?: ""
            return lvScore[lv] to b
        }
        return null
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
            ActionType.EVACUATE -> {
                val i = p.tile
                if (Atmosphere.smokeAt(world, i) < 0.04f && Atmosphere.breathable(world, i) > 0.92f && Atmosphere.dampAt(world, i) < 0.02f && world.tiles[i].fire <= 0) {
                    p.action = null
                } else if (walkTo(world, p, a, a.target, false)) p.action = null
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
            ActionType.EAT_STORE -> eat(world, p, a)
            ActionType.EAT_BUSH -> {
                val t = world.tiles[a.target]
                if (t.feature != Feature.BUSH || t.berries <= 0) { world.cancelAction(p); return }
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = 20 } }
                else if (++a.timer >= a.duration) {
                    val eat = min(2, t.berries)
                    t.berries -= eat
                    if (t.berries == 0) t.regrow = 3 * TICKS_PER_DAY
                    val h0 = p.need(Need.HUNGER)
                    p.addNeed(Need.HUNGER, 0.2f * eat)
                    Physique.ate(p, Physique.BERRY, p.need(Need.HUNGER) - h0)
                    p.remember(world, MemoryKind.ATE_RAW)
                    world.cancelAction(p)
                }
            }
            ActionType.RELAX_FIRE -> {
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = 90 + world.rng.nextInt(60) } }
                else {
                    val t = world.tiles[p.tile]
                    val bonus = (if (world.nearFire(p)) 1f else 0.6f) + 0.25f * world.seatAt(p.tile) +
                        ((world.roomAt(p.tile)?.score ?: 0f) / 200f)
                    p.addNeed(Need.FUN, bonus / 280f)
                    if (++a.timer >= a.duration) p.action = null
                }
            }
            ActionType.WASH -> {
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.duration = 30 } }
                else if (++a.timer >= a.duration) {
                    p.setNeed(Need.HYGIENE, 1f)
                    p.hydration = min(1f, p.hydration + 0.15f)
                    if (world.rng.nextFloat() < 0.35f) Grime.spill(world, p.tile, Liquid.WATER, 0.15f + world.rng.nextFloat() * 0.2f)
                    p.footDirt = 0f
                    p.remember(world, MemoryKind.WASHED)
                    p.action = null
                }
            }
            ActionType.SOCIALIZE -> {
                val t = world.person(a.person)
                if (t == null || t.asleep || t.body.downed || t.action?.type == ActionType.FIGHT || ++a.timer > 400) { world.cancelAction(p); return }
                if (Social.dist(p, t) < Social.TALK_RANGE) {
                    Social.interact(world, p, t)
                    world.cancelAction(p)
                    Social.hold(world, p, t)
                    return
                }
                if (a.dest != t.tile && a.timer % 15 == 1) p.path = null
                walkTo(world, p, a, t.tile, true)
            }
            ActionType.HARVEST, ActionType.CHOP, ActionType.MINE -> work(world, p, a)
            ActionType.DELIVER -> deliver(world, p, a)
            ActionType.HAUL -> haul(world, p, a)
            ActionType.BUILD -> build(world, p, a)
            ActionType.DECONSTRUCT -> takeApart(world, p, a)
            ActionType.COOK -> cook(world, p, a)
            ActionType.HUNT -> Beasts.hunt(world, p, a)
            ActionType.BUTCHER -> Beasts.butcher(world, p, a)
            ActionType.FIGHT_BEAST -> Beasts.personTurn(world, p, a)
            ActionType.CRAFT -> craft(world, p, a)
            ActionType.RESEARCH -> research(world, p, a)
            ActionType.CLEAN -> clean(world, p, a)
            ActionType.SOW, ActionType.REAP -> farm(world, p, a)
            ActionType.DIG -> dig(world, p, a)
            ActionType.EQUIP -> equip(world, p, a)
            ActionType.DECORATE -> decorate(world, p, a)
            ActionType.DRINK, ActionType.SMOKE -> indulge(world, p, a)
            ActionType.PLAY -> play(world, p, a)
            ActionType.ORGANIZE -> Roles.organize(world, p, a)
            ActionType.ENFORCE -> Roles.enforce(world, p, a)
            ActionType.DETAINED -> Roles.detained(world, p, a)
            ActionType.THERAPY -> Roles.therapy(world, p, a)
            ActionType.HYSTERIA -> Bonds.hysteriaStep(world, p, a)
            ActionType.PASSED_OUT -> Substances.passedOut(world, p, a)
            ActionType.TALK -> {
                val t = world.person(a.person)
                if (a.duration == 0) a.duration = 30
                if (t == null || t.asleep || t.body.downed || t.action?.type == ActionType.FIGHT || Social.dist(p, t) > Social.TALK_RANGE + 1.2f || ++a.timer >= a.duration) {
                    p.action = null
                } else {
                    p.addNeed(Need.SOCIAL, 0.0015f)
                }
            }
            ActionType.INTERACT -> Interact.act(world, p, a)
            ActionType.INTERACT_ANIMAL -> Interact.animalAct(world, p, a)
            ActionType.EAT_PACK -> eatPack(world, p, a)
            ActionType.FESTIVAL -> if (a.stage == 2) Festival.drift(world, p, a) else Festival.act(world, p, a)
            ActionType.TREAT -> treat(world, p, a)
            ActionType.DRINK_WATER -> {
                if (a.stage == 0) { if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.duration = 14 } }
                else if (++a.timer >= a.duration) {
                    p.hydration = min(1f, p.hydration + 0.8f)
                    if (world.rng.nextFloat() < 0.06f) Grime.spill(world, p.tile, Liquid.WATER, 0.15f)
                    p.action = null
                }
            }
            ActionType.GROOM -> {
                val t = world.person(a.person)
                if (t == null || t.body.dead || t.asleep || t.body.downed || Life.groomNeed(t) <= 0f) { world.cancelAction(p); return }
                if (a.stage == 0) {
                    if (t === p || Social.dist(p, t) < 1.8f || walkTo(world, p, a, t.tile, true)) { a.stage = 1; a.duration = 45 }
                } else if (t !== p && Social.dist(p, t) > 3f) { a.stage = 0; a.timer = 0 }
                else if (++a.timer >= a.duration) { Life.groom(world, p, t); p.action = null }
            }
            ActionType.TEND_CHILD -> {
                val c = world.person(a.person)
                if (c == null || c.body.dead || (c.age >= 3 && !c.body.downed)) { world.cancelAction(p); return }
                if (a.stage == 0) { if (Social.dist(p, c) < 1.8f || walkTo(world, p, a, c.tile, true)) { a.stage = 1; a.duration = 35 } }
                else if (++a.timer >= a.duration) { Life.tend(world, p, c); p.action = null }
            }
            ActionType.LABOUR -> {
                if (a.stage == 0) { if (a.target < 0 || walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = 150 } }
                else {
                    p.body.pain = max(p.body.pain, 0.3f)
                    if (++a.timer >= a.duration) { p.action = null; Life.giveBirth(world, p) }
                }
            }
            ActionType.FIGHT, ActionType.BEING_TREATED, ActionType.DOWNED -> {}
            ActionType.RECOVER -> recover(world, p, a)
            ActionType.CARRY -> carryPatient(world, p, a)
            ActionType.HAUL_CORPSE -> haulCorpse(world, p, a)
            ActionType.DIG_GRAVE -> digGrave(world, p, a)
            ActionType.BURY -> bury(world, p, a)
            ActionType.TEND_GRAVE -> tendGrave(world, p, a)
            ActionType.HAUL_CARCASS -> haulCarcass(world, p, a)
            ActionType.CARAVAN -> {
                val cv = Caravans.of(world, p)
                if (cv == null || cv.state != CState.GATHERING) { p.caravan = 0; world.cancelAction(p) }
                else if (walkTo(world, p, a, a.target, true)) cv.ready.add(p.id)
            }
            ActionType.INTERVENE -> stepIn(world, p, a)
        }
    }

    private fun workDuration(world: World, p: Person, type: ActionType, s: Structure? = null): Int {
        val base = when (type) {
            ActionType.HARVEST -> 50f
            ActionType.CHOP -> 140f
            ActionType.BUILD -> (s?.work ?: 100).toFloat()
            ActionType.DECONSTRUCT -> 60f
            ActionType.COOK -> 70f
            else -> 180f
        }
        return dur(world, p, type.skill!!, base)
    }

    /** Ticks a job takes: faster with skill and a good tool, slower when hurt. */
    private fun dur(world: World, p: Person, skill: Skill, base: Float): Int {
        var d = base / (1f + 0.08f * p.skill(skill).level) / Gear.speed(world, p, skill) / Roles.speed(world, p, skill)
        if (p.has(Quirk.WORKHORSE)) d *= 0.8f
        if (p.has(Quirk.IDLER)) d *= 1.2f
        if (p.tipsy(world)) d *= 1.25f
        d /= max(0.25f, p.body.manipulation)
        d /= Substances.workBoost(p)
        if (skill == Skill.WOODCUTTING || skill == Skill.MINING || skill == Skill.CONSTRUCTION) d /= Physique.strength(p)
        return d.toInt().coerceAtLeast(10)
    }

    /** Mine out a solid cell: rock, ore, coal, sand, soil or gems. */
    private fun mineRock(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (!t.cell.mineable || t.structure != null) { t.designation = Designation.NONE; world.cancelAction(p); return }
        if (!t.floodOk && Levels.waterRisk(world, a.target) >= 3) {
            if (a.ordered) { p.say(world, "Water behind that"); world.log("${p.name} won't dig there: water is right behind the wall. Mark it again to confirm.") }
            t.designation = Designation.NONE; world.cancelAction(p); return
        }
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.duration = dur(world, p, Skill.MINING, digWork(t.cell)) }
            return
        }
        val st = p.skill(Skill.MINING)
        p.gainXp(world, Skill.MINING, 1f)
        if (st.passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 600f)
        accidentDuringWork(world, p, ActionType.MINE)
        if (p.body.dead || p.body.downed) return
        if (++a.timer < a.duration) return
        val (kind, n) = yieldOf(t.cell, st.level)
        val cell = t.cell
        val q = clamp(0.35f + 0.03f * st.level + world.rng.nextFloat() * 0.2f, 0.1f, 1f)
        world.openCell(a.target, p)
        // What the rock held falls where it was cut, to be hauled away like anything else lying about.
        if (kind != CarryKind.NONE) world.dropNear(a.target, kind, n, q)
        if (cell == Cell.GEMS) world.log("${p.name} dug out ${if (n > 1) "$n gems" else "a gem"}.", LogKind.WORK)
        Gear.wearTool(world, p, Skill.MINING, 0.005f)
        if (st.passion == Passion.PASSIONATE || p.has(Quirk.WORKHORSE)) p.remember(world, MemoryKind.GOOD_WORK)
        world.cancelAction(p)
    }

    private fun digDownJob(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        val below = onLevel(a.target, iz(a.target) - 1)
        if (world.canDigDown(a.target) != null) { t.designation = Designation.NONE; world.cancelAction(p); return }
        if (!t.floodOk && world.tiles[below].cell.mineable && Levels.waterRisk(world, below) >= 3) {
            if (a.ordered) { p.say(world, "Water below"); world.log("${p.name} won't dig down there: water is right below. Mark it again to confirm.") }
            t.designation = Designation.NONE; world.cancelAction(p); return
        }
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = dur(world, p, Skill.MINING, digWork(world.tiles[below].cell) + 40f) }
            return
        }
        val st = p.skill(Skill.MINING)
        p.gainXp(world, Skill.MINING, 1f)
        accidentDuringWork(world, p, ActionType.MINE)
        if (p.body.dead || p.body.downed) return
        if (++a.timer < a.duration) return
        val (kind, n) = yieldOf(world.tiles[below].cell, st.level)
        val q = clamp(0.35f + 0.03f * st.level + world.rng.nextFloat() * 0.2f, 0.1f, 1f)
        world.digDown(a.target, p)
        if (kind != CarryKind.NONE) world.dropNear(onLevel(a.target, iz(a.target) - 1), kind, n, q)
        Gear.wearTool(world, p, Skill.MINING, 0.005f)
        p.remember(world, MemoryKind.BUILT_SOMETHING, what = "a stair down")
        world.cancelAction(p)
    }

    private fun work(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (a.type == ActionType.MINE && t.cell.mineable) { mineRock(world, p, a); return }
        val wanted = when (a.type) { ActionType.CHOP -> Feature.TREE; ActionType.HARVEST -> Feature.BUSH; else -> Feature.BOULDER }
        if (t.feature != wanted || (a.type == ActionType.HARVEST && t.berries <= 0)) { world.cancelAction(p); return }
        val adjacent = wanted != Feature.BUSH
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, adjacent)) { a.stage = 1; a.duration = workDuration(world, p, a.type) }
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
                p.carry = CarryKind.WOOD; p.carryAmount = 7 + lvl / 3
                t.feature = Feature.NONE
                Gear.wearTool(world, p, Skill.WOODCUTTING, 0.004f)
                accidentOnFinish(world, p, a.type)
            }
            else -> {
                // A broken boulder leaves its stone or ore lying where it stood, like cut rock.
                val q = clamp(0.35f + 0.03f * lvl + world.rng.nextFloat() * 0.2f, 0.1f, 1f)
                t.feature = Feature.NONE
                if (t.vein) { t.vein = false; world.dropNear(a.target, CarryKind.ORE, 5 + lvl / 3, q) }
                else world.dropNear(a.target, CarryKind.STONE, 3 + lvl / 5, q)
                Gear.wearTool(world, p, Skill.MINING, 0.005f)
                accidentOnFinish(world, p, a.type)
            }
        }
        if (a.type == ActionType.HARVEST) Gear.wearTool(world, p, Skill.FORAGING, 0.002f)
        t.designation = Designation.NONE
        if (st.passion == Passion.PASSIONATE || p.has(Quirk.WORKHORSE)) p.remember(world, MemoryKind.GOOD_WORK)
        world.cancelAction(p)
    }

    fun dropAll(world: World, p: Person) = dropCarry(world, p)

    private fun dropCarry(world: World, p: Person) {
        if (p.carry != CarryKind.NONE && p.carryAmount > 0) world.dropNear(p.tile, p.carry, p.carryAmount, p.carryQuality)
        p.carry = CarryKind.NONE; p.carryAmount = 0
        world.thing(p.carryThing)?.let { world.dropThingNear(it, p.tile) }
        p.carryThing = -1
    }

    /** Eat from the pack: no walking to the stores. */
    private fun eatPack(world: World, p: Person, a: Action) {
        if (a.stage == 0) {
            val k = if (Inventory.count(p, CarryKind.MEAL) > 0 && (p.need(Need.HUNGER) < 0.5f || Inventory.count(p, CarryKind.FOOD) == 0)) CarryKind.MEAL else CarryKind.FOOD
            val (n, q) = Inventory.take(p, k, 1)
            if (n == 0) { world.cancelAction(p); return }
            a.auxF = q; a.timer = if (k == CarryKind.MEAL) 1 else 0; a.duration = 20; a.stage = 1
            return
        }
        if (--a.duration > 0) return
        val h0 = p.need(Need.HUNGER)
        if (a.timer == 1) {
            p.addNeed(Need.HUNGER, 0.8f); Physique.ate(p, Physique.MEAL, p.need(Need.HUNGER) - h0, a.auxF)
            p.remember(world, if (a.auxF > 0.7f) MemoryKind.ATE_FINE else MemoryKind.ATE_COOKED)
        } else {
            p.addNeed(Need.HUNGER, 0.5f); Physique.ate(p, Physique.BERRY, p.need(Need.HUNGER) - h0)
            p.remember(world, MemoryKind.ATE_MEAL)
        }
        p.action = null
    }

    private fun eat(world: World, p: Person, a: Action) {
        when (a.stage) {
            0 -> {
                val t = world.tiles[a.target]
                if (t.itemCount <= 0 || (t.item != CarryKind.FOOD && t.item != CarryKind.MEAL && t.item != CarryKind.MEAT)) { world.cancelAction(p); return }
                if (!walkTo(world, p, a, a.target, false)) return
                val kind = t.item
                a.auxF = t.itemQuality
                val qLeft = t.itemQuality
                if (world.takeItemAt(a.target, kind, 1) == 0) { world.cancelAction(p); return }
                // Plenty in store: tuck a little away for later.
                if ((kind == CarryKind.FOOD || kind == CarryKind.MEAL) && p.age >= 8 && world.food > world.people.size * 3 + 3 &&
                    Inventory.count(p, CarryKind.MEAL) + Inventory.count(p, CarryKind.FOOD) < 2 && Inventory.free(world, p) > 0) {
                    val more = world.takeItemAt(a.target, kind, 2)
                    if (more > 0) Inventory.add(world, p, kind, more, qLeft)
                }
                a.timer = if (kind == CarryKind.MEAL) 1 else 0     // remembers what they're holding
                if (kind == CarryKind.MEAT) a.auxF = -1f
                a.aux = world.tableSeat(p.tile, 14f, p)
                if (a.aux >= 0 && Pathfinder.find(world, p.tile, a.aux, false) == null) a.aux = -1
                p.path = null
                a.stage = 1
            }
            1 -> {
                if (a.aux < 0 || walkTo(world, p, a, a.aux, false)) { a.stage = 2; a.duration = 25 + a.timer * 1000 }
            }
            else -> {
                val meal = a.duration >= 1000
                val left = (a.duration % 1000) - 1
                a.duration = 1000 * (if (meal) 1 else 0) + left
                if (left > 0) return
                if (meal) {
                    val h0 = p.need(Need.HUNGER)
                    p.addNeed(Need.HUNGER, 0.8f)
                    Physique.ate(p, Physique.MEAL, p.need(Need.HUNGER) - h0, a.auxF)
                    p.remember(world, if (a.auxF > 0.7f) MemoryKind.ATE_FINE else MemoryKind.ATE_COOKED)
                } else if (a.auxF < 0f) {
                    val h0 = p.need(Need.HUNGER)
                    p.addNeed(Need.HUNGER, 0.45f)
                    Physique.ate(p, Physique.MEAT, p.need(Need.HUNGER) - h0)
                    p.remember(world, MemoryKind.ATE_RAW)
                    if (world.rng.nextFloat() < 0.12f) Life.poison(world, p)
                } else {
                    val h0 = p.need(Need.HUNGER)
                    p.addNeed(Need.HUNGER, 0.5f)
                    Physique.ate(p, Physique.BERRY, p.need(Need.HUNGER) - h0)
                    p.remember(world, MemoryKind.ATE_MEAL)
                }
                if (a.aux >= 0 && world.neighbours(p.tile).any { world.tiles[it].structure == Structure.TABLE }) p.remember(world, MemoryKind.ATE_AT_TABLE)
                p.action = null
            }
        }
    }

    private fun deliverThing(world: World, p: Person, a: Action) {
        val th = world.thing(p.carryThing)
        if (th == null) { p.carryThing = -1; p.action = null; return }
        if (a.aux == -1) a.aux = world.thingSpot(p.tile, true).let { if (it < 0) -2 else it }
        val toCamp = a.aux < 0
        val goal = if (toCamp) world.campTile() else a.aux
        if (!walkTo(world, p, a, goal, toCamp)) return
        if (toCamp) world.dropThingNear(th, p.tile)
        else if (world.canHoldThing(goal)) { world.seatThing(goal, th); th.owner = -1 }
        else { a.aux = -1; p.path = null; return }
        p.carryThing = -1
        p.action = null
    }

    private fun deliver(world: World, p: Person, a: Action) {
        if (p.carryThing >= 0 && p.carry == CarryKind.NONE) { deliverThing(world, p, a); return }
        if (p.carry == CarryKind.NONE || p.carryAmount <= 0) { p.carry = CarryKind.NONE; p.carryAmount = 0; p.action = null; return }
        if (a.aux == -1) a.aux = world.storageSpot(p.tile, p.carry).let { if (it < 0) -2 else it }
        val toCamp = a.aux < 0
        val goal = if (toCamp) world.campTile() else a.aux
        if (!walkTo(world, p, a, goal, toCamp)) return
        val before = p.carryAmount
        val left = if (toCamp) { world.dropNear(p.tile, p.carry, p.carryAmount, p.carryQuality); 0 }
            else world.addItemAt(goal, p.carry, p.carryAmount, p.carryQuality)
        if (p.carry == CarryKind.FOOD) p.foodDelivered += before - left
        p.carryAmount = left
        if (left <= 0) { p.carry = CarryKind.NONE; p.action = null } else { a.aux = -1; p.path = null }
    }

    private fun haulThing(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        val th = world.thing(t.thing)
        if (th == null || (t.stockpile && t.takesThings()) || th.placed || th.owner >= 0) { world.cancelAction(p); return }
        if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
        if (!walkTo(world, p, a, a.target, false)) return
        world.pickUpThing(th, p)
        p.carryThing = th.id
        world.cancelAction(p)
    }

    private fun haul(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (t.itemCount <= 0 && t.thing >= 0) { haulThing(world, p, a); return }
        if (t.itemCount <= 0 || !t.itemMisplaced()) { world.cancelAction(p); return }
        if (p.carry != CarryKind.NONE) { dropCarry(world, p); return }
        if (!walkTo(world, p, a, a.target, false)) return
        val k = t.item; val q = t.itemQuality
        val got = world.takeItemAt(a.target, k, k.stackMax)
        p.carry = k; p.carryAmount = got; p.carryQuality = q
        world.cancelAction(p)
    }

    private fun build(world: World, p: Person, a: Action) {
        val i = a.target
        val t = world.tiles[i]
        val s = t.blueprint
        if (s == null) { world.cancelAction(p); return }
        t.reservedBy = p.id
        val (mw, ms) = world.materialsMissing(i)
        val kind = if (mw > 0) CarryKind.WOOD else CarryKind.STONE
        val need = if (mw > 0) mw else ms
        when (a.stage) {
            0 -> {
                if (need <= 0) { a.stage = 3; return }
                if (p.carry == kind && p.carryAmount > 0) { a.stage = 2; return }
                if (p.carry != CarryKind.NONE) { dropCarry(world, p); return }
                val src = world.nearestStack(p.tile, kind)
                if (src < 0) {
                    p.failedTargets[i] = world.tick + 2 * TICKS_PER_HOUR
                    if (a.ordered) p.say(world, "No ${kind.label}")
                    world.cancelAction(p); return
                }
                a.aux = src; a.stage = 1
            }
            1 -> {
                if (!walkTo(world, p, a, a.aux, false)) return
                val got = world.takeItemAt(a.aux, kind, min(need, 25))
                if (got > 0) { p.carry = kind; p.carryAmount = got; a.stage = 2 } else a.stage = 0
            }
            2 -> {
                if (!walkTo(world, p, a, i, true)) return
                if (p.carry == CarryKind.WOOD) { val put = min(p.carryAmount, mw); t.matWood += put; p.carryAmount -= put }
                else if (p.carry == CarryKind.STONE) { val put = min(p.carryAmount, ms); t.matStone += put; p.carryAmount -= put }
                if (p.carryAmount <= 0) { p.carry = CarryKind.NONE; p.carryAmount = 0 } else dropCarry(world, p)
                a.stage = 0
            }
            else -> {
                if (need > 0) { a.stage = 0; return }
                if (!walkTo(world, p, a, i, true)) return
                if (a.duration == 0) a.duration = workDuration(world, p, ActionType.BUILD, s)
                p.gainXp(world, Skill.CONSTRUCTION, 1f)
                if (p.skill(Skill.CONSTRUCTION).passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 600f)
                accidentDuringWork(world, p, ActionType.BUILD)
                if (p.body.dead || p.body.downed) return
                t.buildProgress += 1f / a.duration
                if (t.buildProgress >= 1f) {
                    world.completeBlueprint(i, p)
                    Gear.wearTool(world, p, Skill.CONSTRUCTION, 0.003f)
                    if (!s.isFloor && s != Structure.WALL_WOOD && s != Structure.WALL_STONE) p.remember(world, MemoryKind.BUILT_SOMETHING, what = s.label.lowercase())
                    if (s == Structure.BED || s == Structure.STOVE || s == Structure.HEARTH || s == Structure.TABLE) world.log("${p.name} built a ${s.label.lowercase()}.")
                    world.cancelAction(p)
                }
            }
        }
    }

    private fun takeApart(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (t.designation != Designation.DECONSTRUCT || (t.structure == null && !t.floored)) { t.designation = Designation.NONE; world.cancelAction(p); return }
        if (a.stage == 0) { if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.duration = workDuration(world, p, ActionType.DECONSTRUCT) }; return }
        p.gainXp(world, Skill.CONSTRUCTION, 0.6f)
        if (++a.timer < a.duration) return
        world.deconstruct(a.target)
        world.cancelAction(p)
    }

    private fun cook(world: World, p: Person, a: Action) {
        val stove = world.tiles[a.target]
        if (stove.structure != Structure.STOVE) { world.cancelAction(p); return }
        stove.reservedBy = p.id
        when (a.stage) {
            0 -> {
                if ((p.carry == CarryKind.FOOD || p.carry == CarryKind.MEAT) && p.carryAmount >= 1) { a.stage = 2; return }
                if (p.carry != CarryKind.NONE) { dropCarry(world, p); return }
                val meat = world.nearestStack(p.tile, CarryKind.MEAT)
                val src = if (meat >= 0 && !p.failedTargets.containsKey(meat)) meat else world.nearestStack(p.tile, CarryKind.FOOD)
                if (src < 0) { world.cancelAction(p); return }
                a.aux = src; a.stage = 1; a.recipe = if (src == meat) "meat" else "food"
            }
            1 -> {
                if (!walkTo(world, p, a, a.aux, false)) return
                val ck = if (a.recipe == "meat") CarryKind.MEAT else CarryKind.FOOD
                val got = world.takeItemAt(a.aux, ck, 3)
                if (got > 0) { p.carry = ck; p.carryAmount = got; a.stage = 2 } else a.stage = 0
            }
            2 -> if (walkTo(world, p, a, a.target, true)) { a.stage = 3; a.duration = workDuration(world, p, ActionType.COOK) }
            else -> {
                p.gainXp(world, Skill.COOKING, 1f)
                if (p.skill(Skill.COOKING).passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 500f)
                accidentDuringWork(world, p, ActionType.COOK)
                if (p.body.dead || p.body.downed) return
                if (++a.timer < a.duration) return
                val lvl = p.skill(Skill.COOKING).level
                Gear.wearTool(world, p, Skill.COOKING, 0.003f)
                val made = if (p.carry == CarryKind.MEAT) max(1, p.carryAmount + lvl / 5) else max(1, p.carryAmount * 2 / 3 + lvl / 6)
                p.carryQuality = clamp(0.3f + 0.035f * lvl + world.rng.nextFloat() * 0.25f, 0.05f, 1f)
                p.carry = CarryKind.MEAL; p.carryAmount = made
                if (p.skill(Skill.COOKING).passion == Passion.PASSIONATE) p.remember(world, MemoryKind.GOOD_WORK)
                world.cancelAction(p)
            }
        }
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
            a.duration = (plan.procedure.ticks / (1f + 0.05f * doc.skill(Skill.MEDICINE).level) / Roles.speed(world, doc, Skill.MEDICINE)).toInt()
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

    // ================================================================ making things

    private fun article(s: String) = if (s.isNotEmpty() && s[0].lowercaseChar() in "aeiou") "an $s" else "a $s"

    private fun craft(world: World, p: Person, a: Action) {
        val bench = world.tiles[a.target]
        val r = Recipes.get(a.recipe)
        if (r == null || bench.structure != r.bench) { world.cancelAction(p); return }
        bench.reservedBy = p.id
        var got = a.fetched
        if (got == null) { got = IntArray(r.inputs.size); a.fetched = got }
        when (a.stage) {
            0 -> {
                val mi = r.inputs.indices.firstOrNull { got[it] < r.inputs[it].second }
                if (mi == null) { a.stage = 2; return }
                if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
                val kind = r.inputs[mi].first
                val src = world.nearestStack(p.tile, kind)
                if (src < 0) {
                    p.failedTargets[a.target] = world.tick + 3 * TICKS_PER_HOUR
                    if (a.ordered) p.say(world, "No ${kind.label}")
                    world.cancelAction(p); return
                }
                a.aux = src; a.timer = mi; a.stage = 1
            }
            1 -> {
                if (!walkTo(world, p, a, a.aux, false)) return
                val mi = a.timer
                val n = world.takeItemAt(a.aux, r.inputs[mi].first, r.inputs[mi].second - got[mi])
                got[mi] += n
                a.stage = 0
            }
            2 -> if (walkTo(world, p, a, a.target, true)) { a.stage = 3; a.timer = 0; a.duration = dur(world, p, r.skill, r.work.toFloat()) }
            else -> {
                p.gainXp(world, r.skill, 1f)
                if (p.skill(r.skill).passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 500f)
                accidentDuringWork(world, p, ActionType.CRAFT, r.skill, r.bench)
                if (p.body.dead || p.body.downed) return
                if (++a.timer < a.duration) return
                a.fetched = null   // the materials are used up
                finishCraft(world, p, a, r, bench)
                world.cancelAction(p)
            }
        }
    }

    private fun clean(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (!Grime.needsCleaning(world, t)) { world.cancelAction(p); return }
        t.reservedBy = p.id
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, t.fire > 0)) {
                a.stage = 1; a.timer = 0
                a.duration = (Grime.cleanTicks(p, t) / (if (t.fire > 0) 1f else ToolNeed.speed(world, p, ThingKind.MOP))).toInt().coerceAtLeast(4)
            }
            return
        }
        if (t.fire > 0) { p.say(world, "Put it out!", 20) }
        if (++a.timer >= a.duration) { Grime.cleaned(world, p, t, a.target); if (t.fire <= 0) ToolNeed.wear(world, p, ThingKind.MOP, 0.01f); world.cancelAction(p) }
    }

    // ================================================================ wounded, bodies, tools, fights

    /** Before a job that needs a tool: fetch one if the worker has none and the colony has one. */
    private fun withTool(world: World, p: Person, act: Action): Action? {
        val kind = ToolNeed.kindFor(world, act.type, act.target) ?: return reserve(world, p, act)
        if (ToolNeed.held(world, p, kind) != null) return reserve(world, p, act)
        val src = ToolNeed.source(world, p, kind)
        if (src != null && Inventory.canTake(world, p, src)) {
            p.say(world, "Need a ${kind.label}.", 30)
            return reserve(world, p, Action(ActionType.EQUIP, src.tile))
        }
        if (src == null) {
            Notices.post(world, NoticeKind.TOOL, "No ${kind.label} in stock: ${p.name} has to ${ToolNeed.verb(kind)} bare-handed", p.tile, key = "tool-${kind.name}", lifetime = 1500)
        }
        return reserve(world, p, act)
    }

    /** Lying in a bed, usually in the medical bay, until well enough to get up. */
    private fun recover(world: World, p: Person, a: Action) {
        if (a.stage == 0) {
            if (a.target >= 0 && !walkTo(world, p, a, a.target, false)) return
            a.stage = 1; a.timer = 0
            p.path = null
            return
        }
        a.timer++
        p.path = null
        if (Care.recovered(p) || a.timer > 4 * TICKS_PER_DAY) {
            if (a.timer > 240 && a.target >= 0 && world.tiles[a.target].zone == ZoneType.MEDICAL.ordinal) p.remember(world, MemoryKind.NURSED)
            if (Care.recovered(p)) world.log("${p.name} is well enough to get up.", LogKind.BODY)
            p.recoverEnd = world.tick
            world.cancelAction(p)
        }
    }

    /** Carry a collapsed person to a bed. */
    private fun carryPatient(world: World, p: Person, a: Action) {
        val pt = world.person(a.person)
        if (pt == null || pt.body.dead || (a.stage == 0 && !pt.body.downed)) { world.cancelAction(p); return }
        if (a.stage == 0) {
            if (!walkTo(world, p, a, pt.tile, true)) return
            val bed = Care.bedFor(world, pt)
            if (bed < 0) { world.cancelAction(p); return }
            a.aux = bed; pt.carriedBy = p.id + 1; a.stage = 1; p.path = null
            p.say(world, "I've got you.", 30)
            return
        }
        if (pt.carriedBy != p.id + 1) { world.cancelAction(p); return }
        pt.x = p.x + 0.12f; pt.y = p.y; pt.z = p.z; pt.prevX = pt.x; pt.prevY = pt.y
        if (!walkTo(world, p, a, a.aux, false)) return
        pt.x = ix(a.aux) + 0.5f; pt.y = iy(a.aux) + 0.5f; pt.z = iz(a.aux); pt.prevX = pt.x; pt.prevY = pt.y
        pt.carriedBy = 0
        world.log("${p.name} laid ${pt.name} on ${if (world.tiles[a.aux].zone == ZoneType.MEDICAL.ordinal) "a bed in the medical bay" else "a bed"}.", LogKind.BODY)
        world.cancelAction(p)
    }

    /** Move a dead body to the morgue. */
    private fun haulCorpse(world: World, p: Person, a: Action) {
        if (a.stage == 0) {
            val t = world.tiles[a.target]
            if (t.corpse == 0) { world.cancelAction(p); return }
            t.reservedBy = p.id
            if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
            if (!walkTo(world, p, a, a.target, false)) return
            val spot = Zones.morgueSpot(world, p.tile)
            if (spot < 0) { world.cancelAction(p); return }
            p.carryBody = t.corpse; t.corpse = 0
            a.aux = spot; a.stage = 1; p.path = null
            p.remember(world, MemoryKind.SAW_BODY, scale = 0.5f)
            return
        }
        if (p.carryBody == 0) { world.cancelAction(p); return }
        if (!walkTo(world, p, a, a.aux, false)) return
        val t = world.tiles[a.aux]
        if (t.corpse != 0 || t.zone != ZoneType.MORGUE.ordinal) {
            val spot = Zones.morgueSpot(world, p.tile)
            if (spot < 0) { world.cancelAction(p); return }
            a.aux = spot; p.path = null; return
        }
        t.corpse = p.carryBody; p.carryBody = 0
        world.cancelAction(p)
    }

    /** Dig a grave in the cemetery. */
    private fun digGrave(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (t.designation != Designation.GRAVE) { world.cancelAction(p); return }
        t.reservedBy = p.id
        if (a.stage == 0) {
            if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
            if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = dur(world, p, Skill.MINING, 110f) }
            return
        }
        p.gainXp(world, Skill.MINING, 0.6f)
        accidentDuringWork(world, p, ActionType.DIG, Skill.MINING, null)
        if (p.body.dead || p.body.downed) return
        if (++a.timer < a.duration) return
        Graves.dug(world, a.target)
        t.reservedBy = -1
        world.cancelAction(p)
    }

    /** Carry a body to an open grave and bury it. */
    private fun bury(world: World, p: Person, a: Action) {
        if (a.stage == 0) {
            val t = world.tiles[a.target]
            if (t.corpse == 0) { world.cancelAction(p); return }
            t.reservedBy = p.id
            if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
            if (!walkTo(world, p, a, a.target, false)) return
            val grave = Graves.openGrave(world, p.tile)
            if (grave < 0) { world.cancelAction(p); return }
            p.carryBody = t.corpse; t.corpse = 0
            world.tiles[grave].reservedBy = p.id
            a.aux = grave; a.stage = 1; p.path = null
            p.remember(world, MemoryKind.SAW_BODY, scale = 0.3f)
            return
        }
        if (p.carryBody == 0) { world.cancelAction(p); return }
        val g = Graves.at(world, a.aux)
        if (g == null || g.occupied) {
            val ng = Graves.openGrave(world, p.tile)
            if (ng < 0) { world.cancelAction(p); return }
            world.tiles[ng].reservedBy = p.id
            a.aux = ng; p.path = null; return
        }
        world.tiles[a.aux].reservedBy = p.id
        if (a.stage == 1) {
            if (!walkTo(world, p, a, a.aux, false)) return
            a.stage = 2; a.timer = 0
            return
        }
        if (++a.timer < 60) return
        val id = p.carryBody - 1
        Graves.bury(world, a.aux, id)
        p.carryBody = 0
        world.tiles[a.aux].reservedBy = -1
        world.log("${p.name} buried ${Care.anyPerson(world, id)?.name ?: "the dead"}.", LogKind.BODY)
        p.remember(world, MemoryKind.BURIED_DEAD)
        world.cancelAction(p)
    }

    /** Fetch a tombstone, cross, flowers or a border from storage and set it on a grave. */
    private fun tendGrave(world: World, p: Person, a: Action) {
        val g = Graves.at(world, a.target)
        if (g == null || !g.occupied) { world.cancelAction(p); return }
        val t = world.tiles[a.target]
        t.reservedBy = p.id
        when (a.stage) {
            0 -> {
                val want = Graves.nextNeed(world, g)
                val holding = Graves.isGraveGood(p.carry) && p.carryAmount > 0
                val kind = if (holding) p.carry else want
                if (kind == null) { world.cancelAction(p); return }
                a.recipe = kind.name
                if (holding) { a.stage = 2; return }
                if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
                val src = world.nearestStack(p.tile, kind)
                if (src < 0) { p.failedTargets[a.target] = world.tick + 3 * TICKS_PER_HOUR; world.cancelAction(p); return }
                a.aux = src; a.stage = 1
            }
            1 -> {
                if (!walkTo(world, p, a, a.aux, false)) return
                val kind = CarryKind.valueOf(a.recipe)
                val got = world.takeItemAt(a.aux, kind, 1)
                if (got > 0) { p.carry = kind; p.carryAmount = got; a.stage = 2 } else a.stage = 0
            }
            2 -> {
                if (!walkTo(world, p, a, a.target, true)) return
                a.stage = 3; a.timer = 0; a.duration = 40
            }
            else -> {
                if (++a.timer < a.duration) return
                val kind = CarryKind.valueOf(a.recipe)
                Graves.place(world, a.target, kind)
                p.carry = CarryKind.NONE; p.carryAmount = 0
                if (kind == CarryKind.FLOWERS) p.remember(world, MemoryKind.BURIED_DEAD, scale = 0.5f)
                world.cancelAction(p)
            }
        }
    }

    /** Carry a dead animal to a storage spot so it can be butchered there. */
    private fun haulCarcass(world: World, p: Person, a: Action) {
        if (a.stage == 0) {
            val t = world.tiles[a.target]
            val c = t.carcass
            if (c == null) { world.cancelAction(p); return }
            t.reservedBy = p.id
            if (p.carry != CarryKind.NONE || p.carryThing >= 0) { dropCarry(world, p); return }
            if (!walkTo(world, p, a, a.target, false)) return
            val spot = Graves.carcassSpot(world, p.tile)
            if (spot < 0) { world.cancelAction(p); return }
            p.carryCarcass = c; t.carcass = null
            world.tiles[spot].reservedBy = p.id
            a.aux = spot; a.stage = 1; p.path = null
            return
        }
        val c = p.carryCarcass
        if (c == null) { world.cancelAction(p); return }
        val st = world.tiles[a.aux]
        if (st.carcass != null) {
            val ns = Graves.carcassSpot(world, p.tile)
            if (ns < 0) { world.cancelAction(p); return }
            world.tiles[ns].reservedBy = p.id
            a.aux = ns; p.path = null; return
        }
        if (!walkTo(world, p, a, a.aux, false)) return
        st.carcass = c; p.carryCarcass = null; st.reservedBy = -1
        world.cancelAction(p)
    }

    /** Run to a fight and try to break it up. */
    private fun stepIn(world: World, p: Person, a: Action) {
        val f = world.fights.firstOrNull { it.a == a.person || it.b == a.person }
        val tgt = world.person(a.person)
        if (f == null || tgt == null || ++a.timer > 260) { world.cancelAction(p); return }
        if (Social.dist(p, tgt) > 1.9f) { walkTo(world, p, a, tgt.tile, true); return }
        a.stage++
        if (a.stage % 12 == 1) {
            if (Combat.intervene(world, p, f) || a.stage > 40) world.cancelAction(p)
        }
    }

    private fun research(world: World, p: Person, a: Action) {
        val table = world.tiles[a.target]
        if (table.structure != Structure.RESEARCH_TABLE || !Research.wanted(world)) { world.cancelAction(p); return }
        table.reservedBy = p.id
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, true)) { a.stage = 1; a.timer = 0; a.duration = 3 * TICKS_PER_HOUR }
            return
        }
        if (p.skill(Skill.SCIENCE).passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 500f)
        if (Research.work(world, p)) { world.cancelAction(p); return }
        if (++a.timer >= a.duration) world.cancelAction(p)
    }

    private fun finishCraft(world: World, p: Person, a: Action, r: Recipe, bench: Tile) {
        val q = Craft.quality(world, p, r)
        val lvl = p.skill(r.skill).level
        p.madeCount++
        val fine = q >= 0.7f
        if (r.thing != null) {
            val th = world.newThing(r.thing, q, p)
            world.dropThingNear(th, a.target)
            val realm = world.realm
            val fig = realm.fig(p.figureId)
            if (fig != null) {
                val art = realm.makeArtifact(r.thing, th, fig, world.year, realm.colony(realm.playerColony), important = q >= 0.86f)
                th.artifact = art.id
                if (q >= 0.86f) {
                    val e = realm.events.last()
                    for (o in world.people) if (o === p || (!o.asleep && Social.dist(o, p) < 10f)) o.knows.add(e.id)
                }
            }
            val line = "${p.name} made ${th.indefinite()}."
            world.log(line, LogKind.WORK)
            if (q >= 0.86f) world.log("${p.name}'s work on that ${th.kind.label} is a ${th.rank.lowercase()}!", LogKind.WORK)
            if (fine) p.remember(world, MemoryKind.MADE_FINE, what = th.indefinite(), scale = 0.6f + q)
            else if (q < 0.15f) p.remember(world, MemoryKind.MADE_POORLY, what = th.indefinite())
        } else {
            val kind = r.outKind!!
            val n = r.outN + (if (kind == CarryKind.ALE || kind == CarryKind.CIGARETTE) lvl / 10 else lvl / 8) +
                (if (r.id == "smelt" && Research.has(world, Tech.METALLURGY)) 1 else 0)
            p.carry = kind; p.carryAmount = n; p.carryQuality = q
            world.log("${p.name} finished ${if (kind == CarryKind.ALE) "a batch of ale" else "$n ${kind.label}"}.", LogKind.WORK)
            if (fine && (kind == CarryKind.ALE || kind == CarryKind.CIGAR)) p.remember(world, MemoryKind.MADE_FINE, what = "a ${qualityRank(q).lowercase()} batch of ${kind.label}")
        }
        if (p.skill(r.skill).passion == Passion.PASSIONATE) p.remember(world, MemoryKind.GOOD_WORK)
        Gear.wearTool(world, p, r.skill, 0.004f)
        // Tick off the order it was made for.
        val bill = world.bills.firstOrNull { it.recipe == r.id && !it.paused }
        if (bill != null) {
            bill.made++
            if (!bill.keep && bill.made >= bill.count) world.bills.remove(bill)
        }
    }

    private fun farm(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        val sow = a.type == ActionType.SOW
        val crop = t.crop
        if (crop == null || (sow && t.cropGrowth >= 0f) || (!sow && t.cropGrowth < 1f)) { world.cancelAction(p); return }
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = dur(world, p, Skill.FARMING, if (sow) 35f else 55f) }
            return
        }
        p.gainXp(world, Skill.FARMING, 0.8f)
        if (p.skill(Skill.FARMING).passion == Passion.PASSIONATE) p.addNeed(Need.FUN, 1f / 700f)
        if (!sow) accidentDuringWork(world, p, ActionType.REAP, Skill.FARMING, null)
        if (p.body.dead || p.body.downed) return
        if (++a.timer < a.duration) return
        if (sow) {
            t.cropGrowth = 0f
        } else {
            val lvl = p.skill(Skill.FARMING).level
            p.carry = crop.yields
            p.carryAmount = crop.perPlot + lvl / 4
            p.carryQuality = clamp(0.3f + 0.03f * lvl + world.rng.nextFloat() * 0.25f, 0.1f, 1f)
            t.cropGrowth = -1f
            Gear.wearTool(world, p, Skill.FARMING, 0.003f)
            if (p.skill(Skill.FARMING).passion == Passion.PASSIONATE) p.remember(world, MemoryKind.GOOD_WORK)
        }
        world.cancelAction(p)
    }

    private fun dig(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        if (t.designation == Designation.DIG_DOWN) { digDownJob(world, p, a); return }
        if (t.terrain != Terrain.SAND || t.feature != Feature.NONE || t.structure != null) { t.designation = Designation.NONE; world.cancelAction(p); return }
        if (a.stage == 0) {
            if (walkTo(world, p, a, a.target, false)) { a.stage = 1; a.duration = dur(world, p, Skill.MINING, 45f) }
            return
        }
        p.gainXp(world, Skill.MINING, 0.5f)
        accidentDuringWork(world, p, ActionType.DIG, Skill.MINING, null)
        if (p.body.dead || p.body.downed) return
        if (++a.timer < a.duration) return
        p.carry = CarryKind.SAND
        p.carryAmount = 8 + p.skill(Skill.MINING).level / 3
        p.carryQuality = 0.5f
        t.designation = Designation.NONE
        world.cancelAction(p)
    }

    private fun equip(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        val th = world.thing(t.thing)
        if (th == null || th.owner >= 0 || th.placed) { world.cancelAction(p); return }
        if (!walkTo(world, p, a, a.target, false)) return
        val wasBare = th.kind.slot != null && Gear.worn(world, p, th.kind.slot) == null
        world.pickUpThing(th, p)
        p.gear.add(th.id)
        // Put aside whatever this replaces.
        val dupes = p.gear.mapNotNull { world.thing(it) }.filter { it !== th && it.kind.cat == th.kind.cat &&
            (if (th.kind.cat == ThingCat.CLOTHING) it.kind.slot == th.kind.slot else it.kind == th.kind) }
        for (old in dupes) {
            if (old.effective >= th.effective && th.kind.cat != ThingCat.CLOTHING) { p.gear.remove(th.id); world.dropThingNear(th, p.tile); break }
            p.gear.remove(old.id); world.dropThingNear(old, p.tile)
        }
        Inventory.enforce(world, p)
        if (th.owner == p.id) {
            val verb = when (th.kind.cat) { ThingCat.CLOTHING, ThingCat.JEWELRY -> "put on"; else -> "took" }
            world.log("${p.name} $verb ${th.indefinite()}${if (th.makerName.isNotEmpty()) ", made by ${th.makerName}" else ""}.", LogKind.WORK)
            if (wasBare) p.remember(world, MemoryKind.WORE_FINE, scale = 0.6f)
        }
        world.cancelAction(p)
    }

    /** A decoration lying about, and a good room tile to put it on. */
    private fun decorTask(world: World, p: Person): Action? {
        if (world.tick % 5L != p.id.toLong() % 5L) return null
        val d = world.things.values.filter { (it.kind.cat == ThingCat.DECOR || it.kind.cat == ThingCat.FURNITURE) && it.owner < 0 && it.tile >= 0 && !it.placed && world.tiles[it.tile].reservedBy < 0 }
            .minByOrNull { world.dist(p.tile, it.tile) } ?: return null
        val spot = decorSpot(world, d) ?: return null
        return Action(ActionType.DECORATE, d.tile).also { it.aux = spot }
    }

    private fun decorSpot(world: World, d: Thing): Int? {
        var best = -1; var bestV = -Float.MAX_VALUE
        for (room in world.rooms.values) {
            if (room.tiles.size < 5 || room.role == "Workshop" || room.role == "Storeroom") continue
            val decor = room.tiles.count { world.thing(world.tiles[it].thing)?.placed == true }
            if (decor >= 1 + room.tiles.size / 10) continue
            val base = (if (room.role.contains("room") || room.role == "Kitchen") 6f else 0f) - decor * 4f + (if (room.tiles.any { world.tiles[it].structure == Structure.TABLE }) 3f else 0f)
            for (i in room.tiles) {
                if (!world.canHoldThing(i) || world.tiles[i].stockpile || world.tiles[i].structure != null) continue
                val v = base - world.dist(d.tile, i) * 0.1f + world.rng.nextFloat()
                if (v > bestV) { bestV = v; best = i }
            }
        }
        return if (best >= 0) best else null
    }

    private fun decorate(world: World, p: Person, a: Action) {
        val th: Thing?
        if (p.carryThing < 0) {
            val t = world.tiles[a.target]
            th = world.thing(t.thing)
            if (th == null || th.owner >= 0 || th.placed) { world.cancelAction(p); return }
            if (p.carry != CarryKind.NONE) { dropCarry(world, p); return }
            if (!walkTo(world, p, a, a.target, false)) return
            world.pickUpThing(th, p); p.carryThing = th.id
            a.stage = 1; p.path = null
            if (a.aux < 0 || !world.canHoldThing(a.aux)) a.aux = decorSpot(world, th) ?: -1
            return
        }
        th = world.thing(p.carryThing)
        if (th == null || a.aux < 0) { dropCarry(world, p); world.cancelAction(p); return }
        if (!world.canHoldThing(a.aux)) { a.aux = decorSpot(world, th) ?: -1; return }
        if (!walkTo(world, p, a, a.aux, false)) return
        world.tiles[a.aux].thing = th.id
        th.tile = a.aux; th.owner = -1; th.placed = true
        p.carryThing = -1
        world.roomsDirty = true
        val room = world.roomAt(a.aux)
        world.log("${p.name} set ${th.indefinite()} in the ${room?.role?.lowercase() ?: "camp"}.", LogKind.WORK)
        world.cancelAction(p)
    }

    // ================================================================ toys, games and music

    /** Whoever is at [th] right now, playing with it. */
    private fun playersAt(world: World, th: Thing, except: Person?): Int =
        world.people.count { it !== except && it.action?.type == ActionType.PLAY && it.action?.aux == th.id }

    private fun playOption(world: World, p: Person, f: Float, s: Float): Option? {
        if (p.sulking || p.body.moving < 0.4f || p.body.downed || world.tick % 3L != p.id.toLong() % 3L) return null
        var best: Thing? = null; var bestSc = 0f
        for (th in world.things.values) {
            val k = th.kind
            if (k.cat != ThingCat.TOY || th.owner >= 0 || th.tile < 0 || p.age < k.minAge) continue
            if (p.failedTargets.containsKey(th.tile) || iz(th.tile) != p.z) continue
            val d = world.dist(p.tile, th.tile)
            if (d > 45f) continue
            val crowd = playersAt(world, th, p)
            if (crowd >= max(2, k.players + 1)) continue
            val company = world.people.count { it !== p && !it.asleep && !it.body.downed && Social.dist(it, p) < 5f }
            var sc = (1 - f) * (1 - f) * 52f * k.joy + (if (p.age < 13) 22f else 0f)
            sc += th.effective * 6f - d * 0.25f
            if (k.players >= 2) sc += if (company > 0 || crowd > 0) 12f else -14f
            if (k.music) sc += 4f + 10f * max(0f, p.personality.openness)
            sc += 8f * (1 - s) * (if (company > 0 || crowd > 0) 1f else 0f)
            if (p.age < 13) sc += 8f * (1 - f)
            if (world.hour < 7 || world.hour > 22) sc -= 25f
            if (sc > bestSc) { bestSc = sc; best = th }
        }
        // A toy or instrument of their own can be played anywhere.
        for (th in Inventory.things(world, p)) {
            val k = th.kind
            if (k.cat != ThingCat.TOY || p.age < k.minAge) continue
            val sc = (1 - f) * (1 - f) * 52f * k.joy + (if (p.age < 13) 22f else 0f) + th.effective * 6f + (if (k.music) 4f + 10f * max(0f, p.personality.openness) else 0f) - (if (world.hour < 7 || world.hour > 22) 25f else 0f)
            if (sc > bestSc) { bestSc = sc; best = th }
        }
        val th = best ?: return null
        if (bestSc < 16f) return null
        val own = th.owner == p.id
        return Option(bestSc, "play") { Action(ActionType.PLAY, if (own) p.tile else th.tile).also { it.aux = th.id } }
    }

    private fun play(world: World, p: Person, a: Action) {
        val th = world.thing(a.aux)
        val own = th != null && th.owner == p.id
        if (th == null || (th.owner >= 0 && !own) || (!own && th.tile < 0)) { world.cancelAction(p); return }
        if (a.stage == 0) {
            if (own || walkTo(world, p, a, th.tile, true)) { a.stage = 1; a.timer = 0; a.duration = 40 + world.rng.nextInt(40); p.path = null }
            return
        }
        val k = th.kind
        val friends = world.people.filter { it !== p && !it.asleep && !it.body.downed && Social.dist(it, p) < 5f }
        // A bit of fun every few minutes, more with company and craftsmanship.
        val per = (0.012f + 0.01f * k.joy) * (0.8f + 0.5f * th.effective) * (if (k.players >= 2 && (friends.isNotEmpty() || playersAt(world, th, p) > 0)) 1.5f else 1f)
        p.addNeed(Need.FUN, per)
        if (friends.isNotEmpty()) p.addNeed(Need.SOCIAL, 0.004f + 0.004f * friends.size.coerceAtMost(3))
        if (k.music && a.timer % 10 == 0) {
            for (o in friends) if (o.action?.type != ActionType.SLEEP) {
                o.addNeed(Need.FUN, 0.02f)
                if (a.timer == 0 || o.memories.none { it.kind == MemoryKind.HEARD_MUSIC && world.tick - it.tick < 3L * TICKS_PER_HOUR }) o.remember(world, MemoryKind.HEARD_MUSIC, what = k.title, scale = 0.6f + 0.5f * th.effective)
            }
        }
        th.wear = min(1f, th.wear + 0.00004f * (if (k.players >= 2) 2f else 1f))
        if (++a.timer >= a.duration) {
            p.remember(world, MemoryKind.PLAYED_TOY, what = k.title, scale = 0.7f + 0.5f * th.effective + (if (friends.isNotEmpty()) 0.3f else 0f))
            if (friends.isNotEmpty() && world.rng.nextInt(3) == 0) world.log("${p.name} played ${k.title} with ${friends.first().name}.", LogKind.SOCIAL)
            p.action = null
        }
    }

    // ================================================================ drink and smoke

    private fun indulgeOption(world: World, p: Person, smoke: Boolean): Option? {
        if (p.age < 16) return null
        if (p.pregnancy != null && (if (smoke) p.tobaccoHabit else p.alcoholHabit) < 0.6f) return null
        val f = p.need(Need.FUN)
        val per = p.personality
        val now = world.tick
        val kind: CarryKind
        var sc: Float
        if (!smoke) {
            if (world.total(CarryKind.ALE) <= 0) return null
            kind = CarryKind.ALE
            sc = (1 - f) * (1 - f) * 28f + (if (world.hour in 18..23) 12f + (if (p.drinksSinceSleep == 0) 4f else 0f) else 0f) +
                p.alcoholHabit * 45f * (if (now - p.lastDrink > 6L * TICKS_PER_HOUR) 1f else 0.3f)
            if (world.hour < 11 && p.alcoholHabit < 0.5f) sc -= 25f
            // Drinking to cope: low spirits and a dependent body both push for more, and a dependent drinker stops later.
            sc += max(0f, 50f - p.composure) * 0.45f * (0.5f + p.alcoholHabit)
            val restraint = 1f - 0.9f * p.alcoholHabit
            if (p.drinksSinceSleep >= 2) sc -= 25f * restraint
            if (p.drinksSinceSleep >= 4) sc -= 60f * restraint
            if (Substances.intox(p) > 4f) sc -= 70f
            if (now - p.lastDrink < 3L * TICKS_PER_HOUR) sc -= 40f
            if (p.tipsy(world)) sc -= 18f
            if (p.body.pain > 0.3f) sc += 10f
            sc -= 16f * max(0f, per.conscientiousness)
            sc += 8f * max(0f, per.neuroticism) + 4f * per.extraversion
        } else {
            val cig = world.total(CarryKind.CIGARETTE); val cigar = world.total(CarryKind.CIGAR)
            if (cig + cigar <= 0) return null
            kind = if (cigar > 0 && (world.hour >= 17 || cig == 0)) CarryKind.CIGAR else if (cig > 0) CarryKind.CIGARETTE else CarryKind.CIGAR
            sc = (1 - f) * (1 - f) * 28f + (if (world.hour in 17..23) 18f else 0f) + p.tobaccoHabit * 45f * (if (now - p.lastSmoke > 5L * TICKS_PER_HOUR) 1f else 0.3f)
            if (now - p.lastSmoke < 3L * TICKS_PER_HOUR) sc -= 40f
            sc -= 10f * max(0f, per.conscientiousness)
            sc += 6f * max(0f, per.neuroticism)
            sc += max(0f, 55f - p.composure) * 0.4f      // it settles the nerves, which is why tense people light up
        }
        if (p.sulking) sc += 5f
        if (sc < 14f) return null
        return Option(sc, if (smoke) "smoke" else "drink") {
            val src = world.nearestStack(p.tile, kind)
            if (src < 0 || p.failedTargets.containsKey(src)) null
            else Action(if (smoke) ActionType.SMOKE else ActionType.DRINK, src).also { it.recipe = kind.name }
        }
    }

    private fun doseOption(world: World, p: Person, cls: DrugClass): Option? {
        val drug = Drugs.best(world, cls) ?: return null
        val sc = Substances.want(world, p, cls)
        if (sc < 20f) return null
        return Option(sc, "take ${drug.kind.label}") {
            val src = world.nearestStack(p.tile, drug.kind)
            if (src < 0 || p.failedTargets.containsKey(src)) null else Action(ActionType.DRINK, src).also { it.recipe = drug.kind.name }
        }
    }

    private fun indulge(world: World, p: Person, a: Action) {
        val kind = CarryKind.valueOf(a.recipe)
        when (a.stage) {
            0 -> {
                val t = world.tiles[a.target]
                if (t.item != kind || t.itemCount <= 0) { world.cancelAction(p); return }
                if (!walkTo(world, p, a, a.target, false)) return
                a.auxF = t.itemQuality
                if (world.takeItemAt(a.target, kind, 1) == 0) { world.cancelAction(p); return }
                a.aux = if (kind == CarryKind.ALE) world.tableSeat(p.tile, 14f, p).let { if (it >= 0 && Pathfinder.find(world, p.tile, it, false) == null) -1 else it } else -1
                p.path = null
                a.stage = 1
            }
            1 -> if (a.aux < 0 || walkTo(world, p, a, a.aux, false)) { a.stage = 2; a.timer = 0; a.duration = when (kind) { CarryKind.CIGAR -> 45; CarryKind.CIGARETTE -> 22; else -> Drugs.of(kind)?.let { if (it.processed) 8 else 16 } ?: 28 } }
            else -> {
                if (++a.timer < a.duration) return
                val q = a.auxF
                val company = world.people.count { it !== p && !it.asleep && Social.dist(it, p) < 4f }
                val drug = Drugs.of(kind)
                val clumsy = Substances.intox(p)
                if (world.rng.nextFloat() < 0.03f + 0.05f * clumsy) {
                    val spilt = if (kind == CarryKind.ALE) Liquid.ALE else if (kind == CarryKind.LAUDANUM) Liquid.LAUDANUM else Liquid.NONE
                    if (spilt != Liquid.NONE) {
                        Grime.spill(world, p.tile, spilt, 0.25f + world.rng.nextFloat() * 0.35f)
                        if (spilt == Liquid.ALE) world.log("${p.name} spills ale on the floor.", LogKind.WORLD)
                    }
                }
                if (drug != null) {
                    Substances.take(world, p, drug)
                    p.addNeed(Need.FUN, 0.1f * (0.4f + 0.6f * drug.potency))
                } else if (kind == CarryKind.ALE) {
                    p.addNeed(Need.FUN, 0.16f + 0.12f * q)
                    p.addNeed(Need.SOCIAL, if (company > 0) 0.12f else 0.02f)
                    p.addNeed(Need.HUNGER, 0.02f)
                    Physique.drank(p)
                    p.remember(world, MemoryKind.HAD_DRINK, scale = 0.7f + q + (if (company > 0) 0.3f else 0f))
                    p.drinksSinceSleep++
                    Substances.drank(world, p, q)
                    // Drinking to feel better is what makes a habit: relief teaches the body to ask for it.
                    p.alcoholHabit = min(1f, p.alcoholHabit + 0.014f + (if (p.mood < -10f || p.composure < 45f) 0.016f else 0f))
                    p.pregnancy?.let { it.harm += 1f }
                    p.memories.removeAll { it.kind == MemoryKind.CRAVING && it.what == "a drink" }
                } else {
                    p.addNeed(Need.FUN, if (kind == CarryKind.CIGAR) 0.22f else 0.1f)
                    p.addNeed(Need.SOCIAL, if (company > 0) 0.05f else 0f)
                    p.remember(world, MemoryKind.HAD_SMOKE, scale = (if (kind == CarryKind.CIGAR) 1.2f else 0.7f) + q * 0.4f)
                    p.tobaccoHabit = min(1f, p.tobaccoHabit + 0.016f + (if (p.composure < 45f) 0.01f else 0f))
                    p.lastSmoke = world.tick
                    Substances.smoked(world, p, kind == CarryKind.CIGAR)
                    p.pregnancy?.let { it.harm += 0.6f }
                    p.memories.removeAll { it.kind == MemoryKind.CRAVING && it.what == "a smoke" }
                }
                p.action = null
            }
        }
    }

    // ================================================================ movement

    /** Walk toward [goal]; returns true once there. Handles path failures. */
    fun walkTo(world: World, p: Person, a: Action, goal: Int, adjacent: Boolean): Boolean {
        if (goal < 0) return true
        val atGoal = if (adjacent) max(abs(p.tileX - ix(goal)), abs(p.tileY - iy(goal))) <= 1 && p.z == iz(goal) else p.tile == goal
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
        if (p.carryCarcass != null) speed *= 0.75f
        speed *= Physique.pace(p)
        if (p.age < 13) speed *= 0.75f + 0.02f * p.age
        if (world.weather == Weather.SNOW && world.tiles[next].room < 0) speed *= 0.85f
        else if (world.weather.wet && world.tiles[next].terrain == Terrain.DIRT) speed *= 0.9f
        speed /= world.tiles[next].terrainCost()
        if (world.tiles[p.tile].structure == Structure.LADDER && iz(next) != p.z) speed *= 0.6f
        val tx = ix(next) + 0.5f; val ty = iy(next) + 0.5f
        val dx = tx - p.x; val dy = ty - p.y
        val d = sqrt(dx * dx + dy * dy)
        if (iz(next) != p.z) {
            if (world.tiles[p.tile].link == next) {
                // Up or down stairs or a ladder: arrive on the new level straight away.
                p.x = tx; p.y = ty; p.z = iz(next)
                p.pathPos++
                onEnterTile(world, p)
                p.gainXp(world, Skill.ATHLETICS, 0.3f)
                return
            }
            // Walking up or down a slope: the level changes only on arrival, so a half-finished step never leaves them hanging over air.
        }
        if (d <= speed) {
            p.x = tx; p.y = ty
            p.z = iz(next)
            p.pathPos++
            onEnterTile(world, p)
        } else {
            p.x += dx / d * speed; p.y += dy / d * speed
            // The level changes the moment they cross into the next column, so wherever they stop they are never left over air or inside rock.
            if (iz(next) != p.z && p.tileX == ix(next) && p.tileY == iy(next)) p.z = iz(next)
        }
        p.gainXp(world, Skill.ATHLETICS, 0.15f)
    }

    fun markExplored(world: World, p: Person) {
        val r = 4
        for (y in p.tileY - r..p.tileY + r) for (x in p.tileX - r..p.tileX + r) {
            if (!inMap(x, y)) continue
            if ((x - p.tileX) * (x - p.tileX) + (y - p.tileY) * (y - p.tileY) > r * r) continue
            val i = idx(x, y, p.z)
            if (!p.explored.get(i)) {
                p.explored.set(i)
                if (world.tiles[i].passable) { p.exploredCount++; p.exploredThisHour++ }
            }
        }
    }

    private fun onEnterTile(world: World, p: Person) {
        markExplored(world, p)
        Grime.step(world, p)
        val t = world.tiles[p.tile]
        var chance = 0.0004f
        if (t.terrain == Terrain.ROCKY) chance *= 3f
        if (world.daylight < 0.3f && !world.nearFire(p)) chance *= 2.5f
        chance *= 2f - p.body.sight
        chance *= 1f + (1f - p.body.moving) * 3f
        chance *= max(0.3f, 1f - 0.03f * p.skill(Skill.ATHLETICS).level)
        if (p.body.pain > 0.3f) chance *= 1.5f
        if (p.tipsy(world)) chance *= 2.2f
        if (world.rng.nextFloat() < chance) fall(world, p)
    }

    // ================================================================ accidents

    private val limbs = listOf(BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND,
        BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT)

    private fun pos(p: Person) = if (p.female) "her" else "his"
    private fun subj(p: Person) = if (p.female) "She" else "He"

    /** How experience shaped an accident, in words. Empty for the competent. */
    private fun experience(p: Person, s: Skill): String {
        val lvl = p.skill(s).level
        return when {
            lvl <= 1 -> "${subj(p)} had hardly any experience with ${s.label.lowercase()} (${s.label} $lvl)."
            lvl <= 3 -> "${subj(p)} is still learning ${s.label.lowercase()} (${s.label} $lvl)."
            lvl >= 10 -> "It happens even to the best (${s.label} $lvl)."
            else -> ""
        }
    }

    /** Skill makes accidents much rarer: a beginner is about ten times as likely as a master to get hurt. */
    private fun skillRisk(p: Person, s: Skill): Float = max(0.2f, 2.2f - 0.2f * p.skill(s).level)

    /**
     * Hurt [p] and record why. [cause] goes on the injury itself ("an axe slip while chopping"),
     * [story] is the sentence for the log ("slipped with the axe while chopping a tree"), [why] adds context.
     */
    private fun hurt(world: World, p: Person, kind: InjuryType, dmg: Float, cause: String, part: BodyPart?, story: String, why: String = "") {
        val res = p.body.hit(world.rng, kind, dmg, cause, part)
        p.say(world, "Ow!", 20)
        val result = res.text.replace("their", pos(p))
        world.floater(p.x, p.y - 0.6f, result.replaceFirstChar { it.uppercase() }.take(28), 0xFFFF7A6B.toInt())
        val line = "${p.name} $story and $result." + (if (why.isNotEmpty()) " $why" else "")
        if (res.severe || p.body.dead) {
            p.remember(world, MemoryKind.HURT, what = res.text.replace("their", "my"))
            world.log(line, LogKind.BODY)
            world.chronicle(line, 2, listOf(p))
        } else world.log(line, LogKind.BODY)
        res.lostPart?.let { p.remember(world, MemoryKind.LOST_LIMB, what = "my ${it.label}") }
        p.body.recompute()
    }

    internal fun fall(world: World, p: Person, cause: String? = null) {
        val rng = world.rng
        val t = world.tiles[p.tile]
        val why = ArrayList<String>()
        if (t.terrain == Terrain.ROCKY) why.add("on rocky ground")
        if (world.daylight < 0.3f && !world.nearFire(p)) why.add("in the dark")
        if (p.body.sight < 0.6f) why.add("half blind")
        if (p.body.moving < 0.7f) why.add("on an injured leg")
        if (p.body.pain > 0.3f) why.add("while in pain")
        if (p.tipsy(world)) why.add("the worse for drink")
        if (world.weather.wet) why.add("on wet ground")
        if (cause != null) why.add(0, cause)
        val how = if (why.isEmpty()) "tripping" else "tripping " + why.joinToString(" ")
        val r = rng.nextFloat()
        when {
            r < 0.70f -> hurt(world, p, InjuryType.BRUISE, 1.5f + rng.nextFloat() * 3.5f, how, null, "tripped${if (why.isEmpty()) "" else " " + why.joinToString(" ")}")
            r < 0.92f -> hurt(world, p, InjuryType.BRUISE, 6f + rng.nextFloat() * 7f, "a bad fall, $how", limbs[rng.nextInt(limbs.size)], "fell badly${if (why.isEmpty()) "" else " " + why.joinToString(" ")}")
            r < 0.98f -> hurt(world, p, InjuryType.BRUISE, 5f + rng.nextFloat() * 6f, "a fall, $how", BodyPart.HEAD, "fell${if (why.isEmpty()) "" else " " + why.joinToString(" ")}, hitting ${pos(p)} head,")
            else -> hurt(world, p, InjuryType.CRUSH, 12f + rng.nextFloat() * 6f, "a terrible fall, $how",
                if (rng.nextBoolean()) BodyPart.LEFT_LEG else BodyPart.RIGHT_LEG, "took a terrible fall${if (why.isEmpty()) "" else " " + why.joinToString(" ")}")
        }
    }

    private fun accidentDuringWork(world: World, p: Person, type: ActionType, skillOverride: Skill? = null, bench: Structure? = null) {
        val rng = world.rng
        val skill = skillOverride ?: type.skill!!
        var chance = 0.0001f * skillRisk(p, skill) * (2f - p.body.sight) * (1f + (1f - p.body.manipulation))
        if (world.daylight < 0.3f) chance *= 1.5f
        if (p.body.pain > 0.3f) chance *= 1.5f
        if (p.tipsy(world)) chance *= 2.2f
        if (rng.nextFloat() >= chance) return
        val xp = experience(p, skill)
        val dark = if (world.daylight < 0.3f) " in poor light" else ""
        val drunk = if (p.tipsy(world)) ", still tipsy from the drink" else ""
        val hand = if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND
        when (type) {
            ActionType.CRAFT -> when (bench) {
                Structure.FORGE -> hurt(world, p, InjuryType.BURN, 2f + rng.nextFloat() * 6f, "hot iron at the forge$drunk", hand, "grabbed hot iron without the tongs$drunk", xp)
                Structure.KILN -> hurt(world, p, InjuryType.BURN, 2f + rng.nextFloat() * 5f, "molten glass$drunk", hand, "touched the glowing glass$drunk", xp)
                Structure.WORKBENCH -> hurt(world, p, InjuryType.CUT, 2f + rng.nextFloat() * 6f, "a slipped chisel$drunk", hand, "let the chisel slip$drunk", xp)
                Structure.LOOM -> hurt(world, p, InjuryType.CUT, 0.5f + rng.nextFloat() * 1.5f, "a needle through the finger$drunk", hand, "drove the needle into ${pos(p)} finger$drunk", xp)
                Structure.BREWERY -> hurt(world, p, InjuryType.BURN, 1.5f + rng.nextFloat() * 3f, "scalding mash$drunk", hand, "splashed hot mash on ${pos(p)} hand$drunk", xp)
                else -> hurt(world, p, InjuryType.CUT, 0.5f + rng.nextFloat() * 1.5f, "a slipped knife$drunk", hand, "slipped with the curing knife$drunk", xp)
            }
            ActionType.DIG -> hurt(world, p, InjuryType.BRUISE, 3f + rng.nextFloat() * 5f, "a wrenched back from shovelling sand$drunk", BodyPart.TORSO, "strained ${pos(p)} back shovelling sand$drunk", xp)
            ActionType.REAP -> hurt(world, p, InjuryType.CUT, 1f + rng.nextFloat() * 4f, "a sickle slipping while reaping$drunk", hand, "caught ${pos(p)} hand with the sickle$drunk", xp)
            ActionType.CHOP -> {
                if (rng.nextFloat() < 0.04f) {
                    hurt(world, p, InjuryType.CUT, 15f + rng.nextFloat() * 6f, "an axe slip while chopping$dark",
                        if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND, "brought the axe down on ${pos(p)} own hand while chopping$dark", xp)
                } else {
                    val part = listOf(BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG)[rng.nextInt(6)]
                    hurt(world, p, InjuryType.CUT, 3f + rng.nextFloat() * 7f, "an axe glancing off the trunk$dark", part, "let the axe glance off the trunk$dark", xp)
                }
            }
            ActionType.MINE -> {
                val eye = rng.nextFloat() < 0.15f
                hurt(world, p, InjuryType.CUT, 2f + rng.nextFloat() * 4f, "rock chips flying from a careless strike",
                    if (eye) (if (rng.nextBoolean()) BodyPart.LEFT_EYE else BodyPart.RIGHT_EYE) else null,
                    if (eye) "struck the boulder at a bad angle and caught a chip in the eye" else "struck the boulder at a bad angle and was hit by flying chips", xp)
            }
            ActionType.BUILD -> {
                if (rng.nextFloat() < 0.15f) hurt(world, p, InjuryType.BRUISE, 5f + rng.nextFloat() * 7f, "a fall from a half-built wall", null, "lost ${pos(p)} footing on a half-built wall and fell", xp)
                else hurt(world, p, InjuryType.BRUISE, 2f + rng.nextFloat() * 4f, "a missed hammer stroke",
                    if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND, "missed the peg and hit ${pos(p)} own hand with the hammer", xp)
            }
            ActionType.COOK -> hurt(world, p, InjuryType.BURN, 1.5f + rng.nextFloat() * 4f, "touching the hot stove",
                if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND, "grabbed the hot pot without a cloth", xp)
            else -> hurt(world, p, InjuryType.CUT, 0.5f + rng.nextFloat() * 1.5f, "thorns while picking berries",
                if (rng.nextBoolean()) BodyPart.LEFT_HAND else BodyPart.RIGHT_HAND, "reached into the thorny bush carelessly", xp)
        }
    }

    private fun accidentOnFinish(world: World, p: Person, type: ActionType) {
        val rng = world.rng
        val skill = type.skill!!
        if (rng.nextFloat() >= 0.015f * skillRisk(p, skill)) return
        val xp = experience(p, skill)
        if (type == ActionType.CHOP) hurt(world, p, InjuryType.CRUSH, 8f + rng.nextFloat() * 14f, "a tree falling the wrong way", null,
            "misjudged which way the tree would fall and was caught under it", xp)
        else hurt(world, p, InjuryType.CRUSH, 10f + rng.nextFloat() * 8f, "a boulder rolling loose", limbs[rng.nextInt(limbs.size)],
            "split the boulder without bracing it, and it rolled onto ${if (p.female) "her" else "him"}", xp)
    }
}
