package com.averythin.world.sim

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

object Social {

    fun newRelation(world: World, a: Person, b: Person): Relation {
        val pa = a.personality; val pb = b.personality
        var compat = 6f * (pb.agreeableness) - 7f * abs(pa.openness - pb.openness) - 4f * abs(pa.extraversion - pb.extraversion) + 4f
        if (b.has(Quirk.ABRASIVE) && !a.has(Quirk.THICK_SKINNED)) compat -= 8f
        if (b.has(Quirk.KIND)) compat += 6f
        if (b.has(Quirk.SUNNY)) compat += 3f
        if (b.has(Quirk.GLOOMY)) compat -= 2f
        // Chemistry is symmetric: derive it from both ids.
        val lo = minOf(a.id, b.id); val hi = maxOf(a.id, b.id)
        val r = java.util.Random(world.seed * 31 + lo * 977 + hi * 131)
        var chem = r.nextFloat()
        if (a.has(Quirk.ROMANTIC)) chem = (chem + 0.25f).coerceAtMost(1f)
        val opinion = compat + world.rng.nextGaussian().toFloat() * 6f
        return Relation(b.id, clamp(opinion, -100f, 100f), 0.05f + world.rng.nextFloat() * 0.2f, chem, compat)
    }

    fun dist(a: Person, b: Person) = hypot(a.x - b.x, a.y - b.y) + 5f * kotlin.math.abs(a.z - b.z)

    /** How close two people stand to talk. */
    const val TALK_RANGE = 1.7f

    /** Both people stop where they are and face each other for a little while after talking. */
    fun hold(world: World, a: Person, b: Person) {
        if (dist(a, b) > TALK_RANGE + 0.6f) return
        fun busy(p: Person) = p.asleep || p.body.downed || p.action?.ordered == true || p.action?.type.let {
            it == ActionType.FIGHT || it == ActionType.FIGHT_BEAST || it == ActionType.TREAT || it == ActionType.BEING_TREATED || it == ActionType.LABOUR || it == ActionType.TALK
        }
        if (busy(b)) return
        val ticks = 28 + world.rng.nextInt(30)
        for ((p, o) in listOf(a to b, b to a)) {
            if (p.asleep || p.body.downed || p.action?.type == ActionType.FIGHT || p.action?.type == ActionType.FIGHT_BEAST) continue
            world.cancelAction(p)
            p.action = Action(ActionType.TALK, person = o.id).also { it.duration = ticks }
        }
    }

    private fun canTalk(p: Person) = !p.asleep && !p.body.downed && p.action?.type != ActionType.FIGHT && p.action?.type != ActionType.FIGHT_BEAST &&
        p.action?.type != ActionType.BEING_TREATED && p.action?.type != ActionType.TREAT

    /** Every 10 ticks: people near each other get to know each other; campfire chatter. */
    fun ambient(world: World) {
        val ps = world.people
        for (a in ps) {
            if (a.socialCooldown > 0) a.socialCooldown -= 10
            if (!canTalk(a)) continue
            for (b in ps) {
                if (a === b || !canTalk(b)) continue
                val d = dist(a, b)
                if (d < 3.5f) {
                    val r = a.relations[b.id] ?: continue
                    r.familiarity = clamp(r.familiarity + 0.0003f, 0f, 1f)
                    a.addNeed(Need.SOCIAL, 0.004f)
                }
            }
            // Spontaneous talk when relaxing near others.
            val relaxing = a.action?.type == ActionType.RELAX_FIRE || a.action?.type == ActionType.IDLE
            if (relaxing && a.socialCooldown <= 0 && world.rng.nextFloat() < 0.08f + 0.05f * a.personality.extraversion) {
                val b = ps.filter { it !== a && canTalk(it) && it.action?.type != ActionType.TALK && dist(a, it) < 4f && (a.relations[it.id]?.opinion ?: 0f) > -40f }
                    .maxByOrNull { (a.relations[it.id]?.opinion ?: 0f) + world.rng.nextFloat() * 60f }
                if (b != null) {
                    // Talk face to face: close the gap first, then both stop to chat.
                    if (dist(a, b) < TALK_RANGE) { interact(world, a, b); hold(world, a, b) }
                    else { world.cancelAction(a); a.action = Action(ActionType.SOCIALIZE, person = b.id) }
                }
            }
        }
    }

    private fun <T> List<T>.randomOrNullR(world: World): T? = if (isEmpty()) null else this[world.rng.nextInt(size)]

    enum class Kind { CHAT, JOKE, DEEP_TALK, TIPS, COMPLIMENT, COMFORT, GOSSIP, INSULT, ARGUE, FLIRT }

    /** One social interaction initiated by [a] toward [b]. */
    fun interact(world: World, a: Person, b: Person, force: Kind? = null) {
        val rng = world.rng
        if (force == null && Interact.spontaneous(world, a, b)) return
        val rab = a.relations[b.id] ?: return
        val rba = b.relations[a.id] ?: return
        val pa = a.personality
        val anger = a.emotions[Emotion.ANGER.ordinal]
        val opts = ArrayList<Pair<Float, Kind>>()
        opts.add(10f to Kind.CHAT)
        val loose = if (a.tipsy(world)) 1.6f else 1f   // a drink loosens the tongue
        opts.add(max(0.5f, 4f + 4f * pa.extraversion) * loose to Kind.JOKE)
        if (rab.familiarity > 0.3f && rab.opinion > 0) opts.add((4f + 4f * pa.openness) * loose to Kind.DEEP_TALK)
        val tipSkill = Skill.values().filter { it != Skill.SOCIAL && a.skill(it).level >= b.skill(it).level + 3 }.randomOrNullR(world)
        if (tipSkill != null) opts.add((3f + 2f * pa.agreeableness) to Kind.TIPS)
        if (rab.opinion > 0) opts.add(max(0.3f, 2f + 4f * pa.agreeableness + (if (a.has(Quirk.KIND)) 5f else 0f)) to Kind.COMPLIMENT)
        if (b.emotions[Emotion.SADNESS.ordinal] > 15f && rab.opinion > -10 && (a.has(Quirk.KIND) || pa.agreeableness > 0.2f))
            opts.add(10f to Kind.COMFORT)
        if (world.people.size > 2 && a.relations.values.any { it.other != b.id && abs(it.opinion) > 30 })
            opts.add(4f to Kind.GOSSIP)
        var insultW = 0f
        if (a.has(Quirk.ABRASIVE)) insultW += 3f
        if (rab.opinion < -30) insultW += 2f
        if (rab.opinion < 0) insultW += max(0f, -pa.agreeableness) * 1f
        insultW *= 1f + anger / 20f
        if (a.has(Quirk.KIND)) insultW = 0f
        insultW *= loose
        if (insultW > 0) opts.add(insultW to Kind.INSULT)
        if (rab.opinion < -20 && anger > (if (loose > 1f) 4f else 10f) && a.age >= 8) opts.add(4f * loose to Kind.ARGUE)
        val partnerId = a.partnerId()
        if (a.age >= 18 && b.age >= 18 && rab.chemistry > 0.55f && rab.opinion > 35 && rab.familiarity > 0.25f &&
            (partnerId < 0 || partnerId == b.id))
            opts.add((5f + (if (a.has(Quirk.ROMANTIC)) 5f else 0f)) * loose to Kind.FLIRT)

        var roll = rng.nextFloat() * opts.sumOf { it.first.toDouble() }.toFloat()
        var kind = Kind.CHAT
        for (o in opts) { roll -= o.first; if (roll <= 0f) { kind = o.second; break } }
        if (force != null) kind = force

        // Will it land well?
        val chance = clamp(0.55f + 0.03f * a.skill(Skill.SOCIAL).level + 0.003f * rba.opinion +
            0.1f * b.personality.agreeableness + b.mood / 400f, 0.1f, 0.95f)
        val success = rng.nextFloat() < chance
        a.emote(world, when (kind) {
            Kind.CHAT -> "chats with ${b.name}"
            Kind.JOKE -> "tells ${b.name} a joke"
            Kind.DEEP_TALK -> "talks deeply with ${b.name}"
            Kind.TIPS -> "shows ${b.name} a tip"
            Kind.COMPLIMENT -> "compliments ${b.name}"
            Kind.COMFORT -> "comforts ${b.name}"
            Kind.GOSSIP -> "gossips with ${b.name}"
            Kind.INSULT -> "insults ${b.name}"
            Kind.ARGUE -> "argues with ${b.name}"
            Kind.FLIRT -> "flirts with ${b.name}"
        })

        rab.familiarity = clamp(rab.familiarity + 0.025f, 0f, 1f)
        rba.familiarity = clamp(rba.familiarity + 0.025f, 0f, 1f)
        a.addNeed(Need.SOCIAL, 0.22f); b.addNeed(Need.SOCIAL, 0.18f)
        a.addNeed(Need.FUN, 0.04f); b.addNeed(Need.FUN, 0.03f)
        a.gainXp(world, Skill.SOCIAL, 12f); b.gainXp(world, Skill.SOCIAL, 6f)
        a.socialCooldown = 90 + rng.nextInt(90)
        b.socialCooldown = 60 + rng.nextInt(60)

        when (kind) {
            Kind.CHAT -> {
                a.say(world, "…"); b.say(world, "…")
                if (success) {
                    a.remember(world, MemoryKind.NICE_CHAT, b.id); b.remember(world, MemoryKind.NICE_CHAT, a.id)
                    Talk.converse(world, a, b, false)
                }
            }
            Kind.JOKE -> {
                a.say(world, "Ha!")
                if (success) { b.say(world, "Haha!"); b.remember(world, MemoryKind.LAUGHED, a.id); a.remember(world, MemoryKind.NICE_CHAT, b.id) }
                else a.remember(world, MemoryKind.JOKE_FLOPPED, b.id)
            }
            Kind.DEEP_TALK -> {
                a.say(world, "…"); b.say(world, "…")
                if (success) {
                    a.remember(world, MemoryKind.DEEP_TALK, b.id); b.remember(world, MemoryKind.DEEP_TALK, a.id)
                    Talk.converse(world, a, b, true)
                }
                else a.remember(world, MemoryKind.REBUFFED, b.id)
            }
            Kind.TIPS -> {
                val s = tipSkill ?: Skill.FORAGING
                a.say(world, "Try this")
                b.gainXp(world, s, 40f + 8f * a.skill(s).level)
                b.remember(world, MemoryKind.GOT_TIPS, a.id); a.remember(world, MemoryKind.GAVE_TIPS, b.id)
            }
            Kind.COMPLIMENT -> {
                a.say(world, "Nice!")
                if (success) b.remember(world, MemoryKind.COMPLIMENTED, a.id) else a.remember(world, MemoryKind.REBUFFED, b.id)
            }
            Kind.COMFORT -> {
                a.say(world, "There, there")
                if (success) b.remember(world, MemoryKind.COMFORTED, a.id) else a.remember(world, MemoryKind.REBUFFED, b.id)
            }
            Kind.GOSSIP -> gossip(world, a, b)
            Kind.INSULT -> {
                a.say(world, "Hmph!")
                b.remember(world, MemoryKind.INSULTED, a.id)
                world.log("${a.name} insulted ${b.name}.")
                if (b.emotions[Emotion.ANGER.ordinal] > 12f || b.has(Quirk.ABRASIVE) || rng.nextFloat() < 0.25f) argue(world, a, b)
            }
            Kind.ARGUE -> argue(world, a, b)
            Kind.FLIRT -> {
                a.say(world, "♥")
                val receptive = rba.opinion > 30 && rba.chemistry > 0.45f && (b.partnerId() < 0 || b.partnerId() == a.id)
                if (receptive && success) {
                    b.say(world, "♥")
                    a.remember(world, MemoryKind.FLIRTED, b.id); b.remember(world, MemoryKind.FLIRTED, a.id)
                    rab.flirts++; rba.flirts++
                    if (!rab.partner && rab.flirts >= 3 && rab.opinion > 55 && rba.opinion > 55 && rab.familiarity > 0.45f) {
                        rab.partner = true; rba.partner = true
                        rab.partnerSince = world.tick; rba.partnerSince = world.tick
                        a.remember(world, MemoryKind.FELL_IN_LOVE, b.id); b.remember(world, MemoryKind.FELL_IN_LOVE, a.id)
                        world.log("${a.name} and ${b.name} have fallen in love!", LogKind.SOCIAL)
                        world.chronicle("${a.name} and ${b.name} fell in love.", 2, listOf(a, b), 4f)
                    }
                } else if (!rab.partner) {
                    a.remember(world, MemoryKind.REJECTED, b.id)
                    rab.flirts = 0
                    world.log("${b.name} turned down ${a.name}'s advances.")
                }
            }
        }
        checkBond(world, a, b)
        checkBond(world, b, a)
    }

    private fun gossip(world: World, a: Person, b: Person) {
        val rng = world.rng
        val pool = a.relations.values.filter { it.other != b.id && world.person(it.other) != null && abs(it.opinion) > 30 }
        if (pool.isEmpty()) return
        val subject = when {
            a.has(Quirk.KIND) -> pool.maxByOrNull { it.opinion }!!
            a.has(Quirk.ABRASIVE) -> pool.minByOrNull { it.opinion }!!
            else -> pool[rng.nextInt(pool.size)]
        }
        if (a.has(Quirk.KIND) && subject.opinion < 0) return
        a.say(world, "Psst…")
        val trust = clamp((b.relations[a.id]!!.opinion + 50f) / 100f, 0.1f, 1f)
        val strength = abs(subject.opinion) / 60f * trust * (0.6f + rng.nextFloat() * 0.8f)
        val kind = if (subject.opinion > 0) MemoryKind.HEARD_PRAISE else MemoryKind.HEARD_BAD
        b.remember(world, kind, subject.other, scale = strength)
    }

    private fun argue(world: World, a: Person, b: Person) {
        a.say(world, "!"); b.say(world, "!")
        a.remember(world, MemoryKind.ARGUED, b.id); b.remember(world, MemoryKind.ARGUED, a.id)
        world.log("${a.name} and ${b.name} are arguing.")
        // Arguments can turn into fist fights.
        val aggrA = (1f - a.personality.agreeableness) / 2f + a.emotions[Emotion.ANGER.ordinal] / 40f + (if (a.has(Quirk.ABRASIVE)) 0.2f else 0f)
        val aggrB = (1f - b.personality.agreeableness) / 2f + b.emotions[Emotion.ANGER.ordinal] / 40f + (if (b.has(Quirk.ABRASIVE)) 0.2f else 0f)
        val hate = (a.relations[b.id]?.opinion ?: 0f) < -30 || (b.relations[a.id]?.opinion ?: 0f) < -30
        val p = 0.22f * max(aggrA, aggrB) * (if (hate) 1.6f else 0.6f)
        if (world.rng.nextFloat() < p && !a.body.downed && !b.body.downed &&
            world.tick - a.lastFightTick > 2 * TICKS_PER_DAY && world.tick - b.lastFightTick > 2 * TICKS_PER_DAY) {
            // Whoever is angrier throws the first punch.
            val (first, second) = if (aggrA >= aggrB) a to b else b to a
            val why = when {
                hate -> "over the bad blood between them"
                first.memories.any { it.kind == MemoryKind.INSULTED && it.about == second.id && world.tick - it.tick < TICKS_PER_DAY } -> "after ${second.name} insulted ${first.name}"
                else -> "after an argument turned ugly"
            }
            startFight(world, first, second, why)
        }
    }

    fun startFight(world: World, a: Person, b: Person, reason: String = "", deadly: Boolean = false) {
        if (world.fights.any { it.a == a.id || it.b == a.id || it.a == b.id || it.b == b.id }) return
        if (a.age < 13 || b.age < 13 || a.pregnancy != null && a.pregnancy!!.progress(world) > 0.7f) return
        world.cancelAction(a); world.cancelAction(b)
        a.action = Action(ActionType.FIGHT, person = b.id)
        b.action = Action(ActionType.FIGHT, person = a.id)
        val fight = Fight(a.id, b.id, if (deadly) 260 else 25 + world.rng.nextInt(30), reason)
        fight.deadly = deadly
        fight.id = world.nextFightId++
        fight.started = world.tick
        fight.nameA = a.name; fight.nameB = b.name
        world.fights.add(fight)
        Notices.post(world, NoticeKind.FIGHT, "${a.name} and ${b.name} are fighting", a.tile, fightId = fight.id, key = "fight-${fight.id}", lifetime = 600)
        // Anyone who owns a weapon may reach for it when tempers are high.
        val wa = Gear.weapon(world, a); val wb = Gear.weapon(world, b)
        fun draws(p: Person, o: Person, other: Thing?): Boolean {
            if (Gear.weapon(world, p) == null) return false
            val bad = (p.relations[o.id]?.opinion ?: 0f) < -45f
            var c = 0.08f + (if (bad) 0.25f else 0f) + (if (p.has(Quirk.ABRASIVE)) 0.1f else 0f) + (if (other != null) 0.35f else 0f) + (if (p.tipsy(world)) 0.1f else 0f)
            c -= 0.12f * max(0f, p.personality.agreeableness)
            return world.rng.nextFloat() < c
        }
        fight.armedA = draws(a, b, wb) || (deadly && wa != null)
        fight.armedB = draws(b, a, wa) || (fight.armedA && wb != null && world.rng.nextFloat() < 0.6f)
        if (fight.armedA) world.log("${a.name} draws ${wa!!.indefinite()}!", LogKind.COMBAT)
        if (fight.armedB) world.log("${b.name} draws ${wb!!.indefinite()}!", LogKind.COMBAT)
        a.lastFightTick = world.tick; b.lastFightTick = world.tick
        world.log("${a.name} attacks ${b.name} $reason!", LogKind.COMBAT)
        world.floater(a.x, a.y - 0.8f, "Fight!", 0xFFFF7A6B.toInt())
        for (o in world.people) if (o !== a && o !== b && !o.asleep && dist(o, a) < 8f) o.remember(world, MemoryKind.SAW_FIGHT)
        Roles.reportFight(world, a, b, reason)
    }

    /** The law steps in and ends a fight. */
    fun breakUp(world: World, f: Fight, by: Person) {
        f.stoppedBy = by.id
        endRecord(world, f, "${by.name} broke it up")
        world.fights.remove(f)
        val a = world.person(f.a); val b = world.person(f.b)
        if (a?.action?.type == ActionType.FIGHT) a.action = null
        if (b?.action?.type == ActionType.FIGHT) b.action = null
        by.say(world, "That's enough!", 30)
        world.log("${by.name} breaks up the fight between ${a?.name ?: "someone"} and ${b?.name ?: "someone"}.", LogKind.COMBAT)
    }

    /** Keep a finished fight where the player can still read it. */
    fun endRecord(world: World, f: Fight, verdict: String) {
        if (f.endTick >= 0) return
        f.endTick = world.tick
        f.verdict = verdict
        val l = world.pastFights ?: ArrayList<Fight>().also { world.pastFights = it }
        if (f !in l) l.add(f)
        while (l.size > 12) l.removeAt(0)
        Notices.post(world, NoticeKind.FIGHT, "${f.nameA} and ${f.nameB}: $verdict", -1, fightId = f.id, key = "fight-${f.id}", lifetime = 900)
    }

    /** Beaten senseless: head, neck or chest down to a third. A scrap is over when someone is like this. */
    private fun battered(p: Person): Boolean =
        listOf(BodyPart.HEAD, BodyPart.NECK, BodyPart.TORSO).any { !p.body.isMissing(it) && p.body.hp(it) < 0.4f * it.maxHp }

    fun updateFights(world: World) {
        val rng = world.rng
        val it = world.fights.iterator()
        while (it.hasNext()) {
            val f = it.next()
            val a = world.person(f.a); val b = world.person(f.b)
            if (a == null || b == null) { endRecord(world, f, "ended"); it.remove(); continue }
            f.ticksLeft--
            f.round++
            // Two practised fighters settle in for a long, hard contest.
            if (!f.engaged) {
                f.engaged = true
                f.ticksLeft += min(90, 6 * min(Combat.skill(a), Combat.skill(b)))
            }
            if (world.tick % 30 == 0L) Notices.post(world, NoticeKind.FIGHT, "${f.nameA} and ${f.nameB} are fighting", a.tile, fightId = f.id, key = "fight-${f.id}", lifetime = 600)
            if (world.tick % 4 == 0L) {
                f.damageB += Combat.attack(world, a, b, f)
                if (!b.body.downed && !b.body.dead) f.damageA += Combat.attack(world, b, a, f)
            }
            // Someone bent on killing finishes a man who is down.
            if (f.deadly && f.finishing < 7 && world.tick % 4 == 0L && !a.body.downed && !a.body.dead && b.body.downed && !b.body.dead && rng.nextFloat() < 0.5f) {
                f.finishing++
                val armedNow = Combat.wielded(world, f, a) != null
                b.lastHurtBy = a.id; b.lastHurtTick = world.tick
                b.body.hit(rng, if (armedNow) InjuryType.STAB else InjuryType.CRUSH, 14f + rng.nextFloat() * 10f, "a killing blow from ${a.name}", BodyPart.TORSO)
                Combat.log(world, f, "${a.name} goes in for the kill.")
            }
            val yielded = !f.deadly && (a.body.pain > 0.55f || b.body.pain > 0.55f || a.body.blood < 0.5f || b.body.blood < 0.5f) && world.tick % 4 == 0L && f.round > 6
            val stopped = f.stoppedBy >= 0
            val over = if (f.deadly) f.ticksLeft <= 0 || a.body.downed && !a.body.dead || a.body.dead || b.body.dead || f.finishing >= 7 || stopped
                else f.ticksLeft <= 0 || a.body.downed || b.body.downed || a.body.dead || b.body.dead || stopped || yielded || battered(a) || battered(b)
            if (over) {
                it.remove()
                val loser = if (f.damageA > f.damageB) a else b
                val winner = if (loser === a) b else a
                val hurt = if (f.wounds.isEmpty()) "" else "; " + f.wounds.joinToString("; ")
                val stopper = world.person(f.stoppedBy)
                if (yielded && !stopped) Combat.log(world, f, "${loser.name} raises ${if (loser.female) "her" else "his"} hands and yields.")
                val verdict = when {
                    a.body.dead || b.body.dead -> "${(if (a.body.dead) a else b).name} was killed"
                    stopper != null -> "${stopper.name} broke it up"
                    loser.body.downed -> "${winner.name} won; ${loser.name} was left on the ground"
                    yielded -> "${winner.name} won; ${loser.name} yielded"
                    else -> "${winner.name} got the better of it"
                }
                endRecord(world, f, verdict)
                if (a.body.dead || b.body.dead) { val dead = if (a.body.dead) a else b; Bonds.killed(world, if (dead === a) b else a, dead, f.deadly && dead === b) }
                if (stopper != null) world.log("${stopper.name} steps in and breaks up the fight.", LogKind.COMBAT)
                world.chronicle("${a.name} fought ${b.name} ${f.reason}. ${winner.name} got the better of it" +
                    (if (stopper != null) " before ${stopper.name} broke it up" else "") + hurt + ".", 2, listOf(a, b))
                loser.remember(world, MemoryKind.BEATEN_BY, winner.id)
                winner.remember(world, MemoryKind.WON_FIGHT, loser.id)
                winner.remember(world, MemoryKind.FOUGHT, loser.id)
                if (f.wounds.size >= 2) for (o in world.people) if (o !== a && o !== b && !o.asleep && dist(o, a) < 9f) o.remember(world, MemoryKind.SAW_BRAWL)
                if (!loser.body.dead) world.log("${winner.name} got the better of ${loser.name}.", LogKind.COMBAT)
                if (a.action?.type == ActionType.FIGHT) a.action = null
                if (b.action?.type == ActionType.FIGHT) b.action = null
                a.gainXp(world, Skill.ATHLETICS, 20f); b.gainXp(world, Skill.ATHLETICS, 20f)
            }
        }
    }

    /** Detect new friendships and rivalries for the log. */
    private fun checkBond(world: World, a: Person, b: Person) {
        val r = a.relations[b.id] ?: return
        val back = b.relations[a.id] ?: return
        if (!r.friendFlag && r.isFriend && back.isFriend) {
            r.friendFlag = true; back.friendFlag = true
            a.remember(world, MemoryKind.NEW_FRIEND, b.id); b.remember(world, MemoryKind.NEW_FRIEND, a.id)
            world.log("${a.name} and ${b.name} are now friends.", LogKind.SOCIAL)
            world.chronicle("${a.name} and ${b.name} became friends.", 1, listOf(a, b), 4f)
        } else if (r.friendFlag && r.opinion < 10) r.friendFlag = false
        if (!r.rivalFlag && r.isRival) {
            r.rivalFlag = true
            a.remember(world, MemoryKind.NEW_RIVAL, b.id)
            world.log("${a.name} can't stand ${b.name} any more.")
        } else if (r.rivalFlag && r.opinion > -5) r.rivalFlag = false
    }
}
