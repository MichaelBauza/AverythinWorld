package com.averythin.world.sim

import kotlin.math.max
import kotlin.math.min

/** Blow-by-blow fighting with a written account of every exchange. What a fighter carries is what they fight with. */
object Combat {

    enum class Move(val attempt: String, val landed: String, val noun: String, val power: Float, val targets: List<BodyPart>) {
        PUNCH("throws a punch at", "punches", "a punch", 1f, listOf(BodyPart.HEAD, BodyPart.HEAD, BodyPart.TORSO, BodyPart.TORSO, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.NECK)),
        KICK("kicks at", "kicks", "a kick", 1.25f, listOf(BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.TORSO, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT)),
        ELBOW("swings an elbow at", "elbows", "an elbow", 1.15f, listOf(BodyPart.HEAD, BodyPart.TORSO)),
        SHOVE("shoves", "shoves", "a shove", 0.5f, listOf(BodyPart.TORSO)),
        HEADBUTT("lunges with a headbutt at", "headbutts", "a headbutt", 1.2f, listOf(BodyPart.HEAD))
    }

    private val CMB = 0xFFFF7A6B.toInt()
    private val MISS = 0xFFD7DEE6.toInt()

    private fun pos(p: Person) = if (p.female) "her" else "his"

    private class Mv(val attempt: String, val landed: String, val noun: String, val power: Float, val targets: List<BodyPart>,
                     val injury: InjuryType? = null, val shove: Boolean = false, val weapon: Thing? = null)

    private val bladeTargets = listOf(BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.TORSO, BodyPart.TORSO, BodyPart.HEAD, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.NECK, BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND)
    private val pointTargets = listOf(BodyPart.TORSO, BodyPart.TORSO, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.HEAD)
    private val bluntTargets = listOf(BodyPart.HEAD, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.TORSO, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND)

    fun skill(p: Person): Int = p.skill(Skill.ATHLETICS).level

    private fun isA(fight: Fight, p: Person) = p.id == fight.a

    /** The weapon a fighter holds right now, if any. */
    fun wielded(world: World, fight: Fight, p: Person): Thing? {
        val armed = if (isA(fight, p)) fight.armedA else fight.armedB
        val dropped = if (isA(fight, p)) fight.droppedA else fight.droppedB
        if (!armed || dropped || p.body.manipulation < 0.3f) return null
        return Gear.weapon(world, p)
    }

    private fun setDropped(fight: Fight, p: Person, v: Boolean) { if (isA(fight, p)) fight.droppedA = v else fight.droppedB = v }

    private fun word(part: BodyPart, kind: InjuryType?): String = when (part) {
        BodyPart.HEAD -> if (kind == InjuryType.CUT || kind == InjuryType.STAB || kind == InjuryType.BRUISE) "face" else "head"
        BodyPart.NECK -> "throat"
        BodyPart.TORSO -> "chest"
        BodyPart.PRIVATES -> "groin"
        else -> part.label
    }

    private fun lostWord(part: BodyPart): String = when {
        part.severable -> "severed"
        part == BodyPart.LEFT_EYE || part == BodyPart.RIGHT_EYE -> "destroyed"
        part == BodyPart.NOSE || part == BodyPart.LEFT_EAR || part == BodyPart.RIGHT_EAR -> "sliced away"
        else -> "ruined"
    }

    // ---------------------------------------------------------------- armour

    private fun armourPieces(world: World, p: Person, part: BodyPart): List<Thing> =
        Gear.slotsFor(part).mapNotNull { Gear.worn(world, p, it) }.filter { it.kind.armor >= 0.05f }

    /** Armour takes its share of the blow, wears, and may be destroyed. Returns damage that gets through. */
    private fun armourTakes(world: World, fight: Fight, def: Person, part: BodyPart, dmg: Float, edged: Boolean): Float {
        val prot = Gear.protection(world, def, part)
        if (prot <= 0.02f) return dmg
        val taken = dmg * prot * (if (edged) 1f else 0.85f)
        for (t in armourPieces(world, def, part)) {
            val before = t.wear
            t.wear += 0.02f * taken / max(0.2f, t.kind.armor)
            if (t.wear >= 1f) {
                log(world, fight, "${def.name}'s ${t.kind.label} is hacked to pieces and falls away — ${pos(def)} ${part.label} is exposed!")
                world.floater(def.x, def.y - 0.9f, "Armour destroyed", CMB)
                world.destroyThing(t)
            } else if (before < 0.5f && t.wear >= 0.5f) {
                log(world, fight, "${def.name}'s ${t.kind.label} is torn and dented.")
            } else if (before < 0.8f && t.wear >= 0.8f) {
                log(world, fight, "${def.name}'s ${t.kind.label} is hanging by threads.")
            }
        }
        return dmg - taken
    }

    // ---------------------------------------------------------------- weapons

    private fun knockOut(world: World, fight: Fight, victim: Person, why: String) {
        val w = Gear.weapon(world, victim) ?: return
        if (isA(fight, victim)) { if (!fight.armedA || fight.droppedA) return } else { if (!fight.armedB || fight.droppedB) return }
        setDropped(fight, victim, true)
        victim.gear.remove(w.id)
        world.dropThingNear(w, victim.tile)
        log(world, fight, "$why ${victim.name}'s ${w.kind.label} flies from ${pos(victim)} hand and clatters to the ground!")
        world.floater(victim.x, victim.y - 0.9f, "Disarmed", CMB)
    }

    private fun breakWeapon(world: World, fight: Fight, holder: Person, w: Thing) {
        log(world, fight, "${holder.name}'s ${w.kind.label} ${if (w.kind == ThingKind.CLUB || w.kind == ThingKind.SPEAR) "splinters" else "snaps"} in ${pos(holder)} hand!")
        world.floater(holder.x, holder.y - 0.9f, "Weapon broken", CMB)
        world.destroyThing(w)
        if (isA(fight, holder)) fight.armedA = false else fight.armedB = false
    }

    /** A disarmed fighter who is still on their feet snatches a weapon back off the ground. */
    private fun regrab(world: World, fight: Fight, p: Person) {
        val dropped = if (isA(fight, p)) fight.droppedA else fight.droppedB
        if (!dropped || p.body.downed || p.body.manipulation < 0.35f || world.rng.nextFloat() > 0.3f) return
        val w = world.things.values.filter { it.owner < 0 && it.tile >= 0 && it.kind.cat == ThingCat.WEAPON && !it.kind.ranged &&
            kotlin.math.abs(ix(it.tile) - p.tileX) <= 2 && kotlin.math.abs(iy(it.tile) - p.tileY) <= 2 && iz(it.tile) == p.z }.maxByOrNull { it.kind.power } ?: return
        world.pickUpThing(w, p)
        p.gear.add(w.id)
        setDropped(fight, p, false)
        log(world, fight, "${p.name} dives for the ${w.kind.label} and snatches it up.")
    }

    // ---------------------------------------------------------------- one attack

    /** One attack by [att] on [def]. Writes the outcome to the log and over the map. Returns damage dealt. */
    fun attack(world: World, att: Person, def: Person, fight: Fight): Float {
        val rng = world.rng
        if (att.body.downed || att.body.dead) return 0f
        regrab(world, fight, att)
        val weapon = wielded(world, fight, att)
        val attSkill = skill(att); val defSkill = skill(def)
        val d = attSkill - defSkill
        val mv: Mv = if (weapon != null && rng.nextFloat() < 0.88f) {
            val k = weapon.kind
            Mv(k.swing, k.strike, "a ${k.label} blow", k.power * (0.7f + 0.6f * weapon.effective), when (k.injury) {
                InjuryType.CUT -> bladeTargets; InjuryType.STAB -> pointTargets; else -> bluntTargets }, k.injury, false, weapon)
        } else {
            val moves = Move.values().filter { m ->
                when (m) {
                    Move.KICK -> att.body.moving > 0.4f
                    Move.PUNCH, Move.ELBOW -> att.body.manipulation > 0.2f
                    else -> true
                }
            }
            val m = moves[rng.nextInt(moves.size)]
            Mv(m.attempt, m.landed, m.noun, m.power, m.targets, null, m == Move.SHOVE)
        }
        att.swing(world, if (mv.weapon == null) 1 else if (mv.weapon.kind == ThingKind.SPEAR || mv.weapon.kind == ThingKind.DAGGER) 3 else 2, def.x, def.y, mv.weapon?.kind)

        // Where it is aimed: practised fighters go for what is least protected.
        val open = mv.targets.filter { !def.body.isMissing(it) }.ifEmpty { listOf(BodyPart.TORSO) }
        var part = if (rng.nextFloat() < min(0.7f, 0.06f * attSkill) && !mv.shove) open.minByOrNull { Gear.protection(world, def, it) + rng.nextFloat() * 0.1f }!! else open[rng.nextInt(open.size)]
        val sharp = mv.injury == InjuryType.CUT || mv.injury == InjuryType.STAB
        // Fine targets on the head and low blows.
        if (!mv.shove) {
            if (part == BodyPart.HEAD && rng.nextFloat() < (if (sharp) 0.24f else 0.07f)) {
                val fine = listOf(BodyPart.LEFT_EYE, BodyPart.RIGHT_EYE, BodyPart.NOSE, BodyPart.LEFT_EAR, BodyPart.RIGHT_EAR).filter { !def.body.isMissing(it) }
                if (fine.isNotEmpty()) part = fine[rng.nextInt(fine.size)]
            } else if (part == BodyPart.TORSO && mv.noun == "a kick" && rng.nextFloat() < 0.12f && !def.body.isMissing(BodyPart.PRIVATES)) part = BodyPart.PRIVATES
            else if (part == BodyPart.TORSO && sharp && rng.nextFloat() < 0.03f && !def.body.isMissing(BodyPart.PRIVATES)) part = BodyPart.PRIVATES
        }
        val partName = word(part, mv.injury)

        val defWeapon = wielded(world, fight, def)
        val tired = if (att.need(Need.ENERGY) < 0.3f) 0.1f else 0f
        val hitChance = clamp(0.5f + 0.04f * d + 0.2f * (att.body.sight - 1f) - 0.2f * (1f - att.body.manipulation) - tired +
            0.25f * (1f - def.body.moving) + (if (def.asleep) 0.4f else 0f) - (if (att.tipsy(world)) 0.12f else 0f) +
            (if (def.tipsy(world)) 0.08f else 0f) + (if (mv.weapon != null) 0.08f * (mv.weapon.effective - 0.4f) + 0.06f else 0f) - (if (defWeapon != null) 0.06f else 0f) -
            0.025f * min(attSkill, defSkill).coerceAtLeast(0), 0.08f, 0.93f)
        att.gainXp(world, Skill.ATHLETICS, 2f)
        att.addNeed(Need.ENERGY, -0.004f)
        val opener = "${att.name} ${mv.attempt} ${def.name}'s $partName"

        if (rng.nextFloat() > hitChance) {
            val canBlock = def.body.manipulation > 0.4f && !mv.shove
            if (defWeapon != null && rng.nextFloat() < 0.35f + 0.02f * max(0, defSkill)) {
                log(world, fight, "$opener; ${def.name} parries with ${pos(def)} ${defWeapon.kind.label}.")
                world.floater(def.x, def.y - 0.6f, "Parried", MISS)
                // Steel rings on steel: a better swordsman can wrench the weapon away; blades chip.
                if (mv.weapon != null) {
                    if (rng.nextFloat() < 0.05f + 0.035f * max(0, -d)) knockOut(world, fight, att, "A twist of the wrist and")
                    else {
                        mv.weapon.wear += 0.02f; defWeapon.wear += 0.02f
                        if (mv.weapon.wear >= 1f) breakWeapon(world, fight, att, mv.weapon)
                        else if (defWeapon.wear >= 1f) breakWeapon(world, fight, def, defWeapon)
                    }
                }
            } else if (canBlock && rng.nextFloat() < 0.4f) {
                val arm = if (rng.nextBoolean()) BodyPart.LEFT_ARM else BodyPart.RIGHT_ARM
                if (!def.body.isMissing(arm)) def.body.hit(rng, InjuryType.BRUISE, 0.5f + rng.nextFloat(), "blocking a blow from ${att.name}", arm)
                log(world, fight, "$opener; ${def.name} blocks it with ${pos(def)} forearm.")
                world.floater(def.x, def.y - 0.6f, "Blocked", MISS)
            } else {
                val how = listOf("ducks", "sidesteps it", "jerks back", "twists away").let { it[rng.nextInt(it.size)] }
                log(world, fight, "$opener; ${def.name} $how. Miss.")
                world.floater(def.x, def.y - 0.6f, "Miss", MISS)
            }
            return 0f
        }

        var dmg = (2f + rng.nextFloat() * 4f) * mv.power * (1f + 0.05f * attSkill) * (0.3f + 0.7f * att.body.manipulation) * Physique.punch(att)
        if (mv.weapon == null) dmg *= (1f - 0.03f * defSkill.coerceIn(0, 12))   // a trained body rolls with a punch
        if (mv.weapon != null) { dmg *= 0.95f; mv.weapon.wear += 0.012f; if (mv.weapon.wear >= 1f) breakWeapon(world, fight, att, mv.weapon) }
        if (mv.shove) {
            val down = rng.nextFloat() < 0.35f
            if (down) {
                val landOn = listOf(BodyPart.TORSO, BodyPart.HEAD, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM)[rng.nextInt(4)]
                val res = def.body.hit(rng, InjuryType.BRUISE, 2f + rng.nextFloat() * 4f, "being shoved to the ground by ${att.name} in a fight ${fight.reason}", landOn)
                log(world, fight, "${att.name} shoves ${def.name} to the ground; ${def.name} lands hard and ${res.text.replace("their", pos(def))}.")
                world.floater(def.x, def.y - 0.6f, "Knocked down", CMB)
                hurtBy(world, def, att)
                return 3f
            }
            log(world, fight, "${att.name} shoves ${def.name}, who stumbles back but keeps ${pos(def)} feet.")
            world.floater(def.x, def.y - 0.6f, "Shoved", MISS)
            return 0f
        }
        val kind = mv.injury ?: if (rng.nextFloat() < 0.12f) InjuryType.CUT else InjuryType.BRUISE
        val edged = kind == InjuryType.CUT || kind == InjuryType.STAB
        // What is worn takes the blow first.
        val through = armourTakes(world, fight, def, part, dmg, edged)
        if (mv.weapon != null && dmg - through >= 3f && mv.weapon.kind.injury != InjuryType.CRUSH) {
            mv.weapon.wear += 0.012f
            if (mv.weapon.wear >= 1f) breakWeapon(world, fight, att, mv.weapon)
        }
        val beforeFract = def.body.fractured(part)
        val wasMissing = def.body.missing.toSet()
        val wasInj = def.body.injuries.size
        val tool = mv.weapon?.let { " ${pos(att)} ${it.kind.label}" } ?: ""
        // Fists and elbows in a scrap that is not meant to kill can knock a man senseless, but never batter a head, neck or chest to destruction.
        val dealt = if (!fight.deadly && mv.weapon == null && part.vital) min(through, max(0.3f, def.body.hp(part) - 0.3f * part.maxHp)) else through
        val res = def.body.hit(rng, kind, max(0.3f, dealt), "${mv.noun} from ${att.name}${if (mv.weapon != null) " with${tool}" else ""} in a fight ${fight.reason}", part)
        hurtBy(world, def, att)
        if (mv.noun == "a headbutt" && rng.nextFloat() < 0.4f) att.body.hit(rng, InjuryType.BRUISE, 1f + rng.nextFloat() * 2f, "headbutting ${def.name}", BodyPart.HEAD)
        // A blow to the hands can knock a weapon loose; edged blows can take fingers and toes.
        if (!def.body.dead && (part == BodyPart.LEFT_HAND || part == BodyPart.RIGHT_HAND || part == BodyPart.LEFT_ARM || part == BodyPart.RIGHT_ARM) && through >= 3.5f && rng.nextFloat() < 0.28f)
            knockOut(world, fight, def, "The blow numbs ${pos(def)} arm and")
        val digits = if (!def.body.dead && (edged || kind == InjuryType.CRUSH) && through >= 3f) def.body.loseDigits(rng, part, through) else null

        val lost = def.body.missing - wasMissing
        val inj = if (def.body.injuries.size > wasInj) def.body.injuries.lastOrNull() else null
        val note = if (dmg - through >= 2.5f && through < dmg * 0.75f) " ${pos(def).replaceFirstChar { it.uppercase() }} armour takes the worst of it." else ""
        val (outcome, short) = when {
            def.body.dead && res.text == "was decapitated" -> "the blade takes ${def.name}'s head clean off!" to "Decapitated!"
            def.body.dead -> "${def.name} falls and does not get up." to "Killed"
            lost.isNotEmpty() -> "${def.name}'s ${lost.first().label} is ${lostWord(lost.first())}!" to "Lost ${lost.first().label}"
            !beforeFract && def.body.fractured(part) -> "there's a crack: ${def.name}'s ${part.boneName()} ${if (part == BodyPart.TORSO) "break" else "breaks"}!" to "Broken ${part.boneName()}!"
            part.internal || res.text.contains("punctured") -> "something tears inside ${def.name}." to "Internal injury!"
            kind == InjuryType.CUT && inj != null -> (if (inj.deep) "${def.name}'s ${partName} is cut open (deep): it will need stitching." else "${def.name}'s ${partName} is cut (minor).") to (if (inj.deep) "Deep cut" else "Minor cut")
            kind == InjuryType.STAB -> "the point goes in and draws blood." to "Stabbed ${partName}"
            dmg < 3.5f -> "a glancing blow." to "Graze"
            else -> "a solid hit that will leave a bruise." to "Bruised ${partName}"
        }
        log(world, fight, "${att.name} ${mv.landed} ${def.name}${if (mv.weapon != null) " with${tool}" else ""} in the $partName — $outcome${if (digits != null) " It takes $digits." else ""}$note")
        world.floater(def.x, def.y - 0.6f, short, CMB)
        if (def.body.downed && !def.body.dead) log(world, fight, "${def.name} collapses and can't fight on.")
        if (res.severe || def.body.dead || digits != null) fight.wounds.add("${def.name}: ${res.text.replace("their", pos(def))}${if (digits != null) ", lost $digits" else ""}")
        if (lost.isNotEmpty() && !def.body.dead) def.remember(world, MemoryKind.LOST_PART, what = "the ${lost.first().label}", scale = 1f)
        return dmg
    }

    private fun hurtBy(world: World, victim: Person, by: Person) {
        victim.lastHurtBy = by.id
        victim.lastHurtTick = world.tick
        victim.say(world, "Oof!", 10)
    }

    fun log(world: World, fight: Fight, line: String) {
        world.log(line, LogKind.COMBAT)
        fight.lines.add(line)
        while (fight.lines.size > 80) fight.lines.removeAt(0)
    }

    // ---------------------------------------------------------------- stepping in

    /** A fight this person might run to break up, with how keen they are. */
    fun interveneTarget(world: World, p: Person): Pair<Float, Fight>? {
        if (p.age < 14 || p.sulking || p.asleep || p.body.downed || p.body.moving < 0.4f || world.fights.isEmpty()) return null
        if (world.fights.any { it.a == p.id || it.b == p.id }) return null
        var best: Pair<Float, Fight>? = null
        for (f in world.fights) {
            val a = world.person(f.a) ?: continue; val b = world.person(f.b) ?: continue
            val dd = min(Social.dist(p, a), Social.dist(p, b))
            if (dd > 16f) continue
            if (world.people.any { o -> o !== p && o.action?.type == ActionType.INTERVENE && o.action?.person == f.a } && p.personality.agreeableness < 0.6f) continue
            var s = 0f
            val role = Roles.roleOf(world, p)?.first
            if (role == Role.SHERIFF) s = 100f
            val ra = p.relations[a.id]; val rb = p.relations[b.id]
            if ((ra?.opinion ?: 0f) >= 25f || (rb?.opinion ?: 0f) >= 25f) s = max(s, 90f)
            if (p.has(Quirk.KIND)) s = max(s, 82f)
            if (p.personality.agreeableness > 0.35f) s = max(s, 70f + 10f * p.personality.agreeableness)
            if (s <= 0f) continue
            if (f.deadly) s += 8f
            if (f.deadly && p.personality.neuroticism > 0.4f && role != Role.SHERIFF) s -= 25f
            s -= dd * 0.8f
            if (s > 30f && (best == null || s > best.first)) best = s to f
        }
        return best
    }

    /** Try to stop the fight. True when it is over. */
    fun intervene(world: World, p: Person, f: Fight): Boolean {
        val rng = world.rng
        val a = world.person(f.a) ?: return true; val b = world.person(f.b) ?: return true
        val mine = skill(p) + (if (Roles.roleOf(world, p)?.first == Role.SHERIFF) 6 else 0) + (if (p.has(Quirk.KIND)) 1 else 0) + (p.skill(Skill.SOCIAL).level / 3)
        val theirs = max(skill(a), skill(b)) + (if (f.deadly) 5 else 0) + (if (a.body.pain > 0.4f || b.body.pain > 0.4f) -2 else 0)
        val chance = clamp(0.32f + 0.05f * (mine - theirs), 0.1f, 0.9f)
        p.gainXp(world, Skill.ATHLETICS, 3f)
        if (rng.nextFloat() < chance) {
            f.stoppedBy = p.id
            p.say(world, "That's enough!", 30)
            log(world, f, "${p.name} steps between ${a.name} and ${b.name} and forces them apart.")
            return true
        }
        // Thrown off, and perhaps hurt in the scuffle.
        val foe = if (rng.nextBoolean()) a else b
        if (f.deadly && rng.nextFloat() < 0.4f) {
            val armed = wielded(world, f, foe)
            val kind = armed?.kind?.injury ?: InjuryType.BRUISE
            val res = p.body.hit(rng, kind, 2f + rng.nextFloat() * 5f, "stepping into a fight between ${a.name} and ${b.name}")
            log(world, f, "${p.name} grabs for ${foe.name} and takes a blow instead: ${res.text.replace("their", pos(p))}.")
        } else {
            p.body.hit(rng, InjuryType.BRUISE, 1f + rng.nextFloat() * 2f, "being thrown off while stopping a fight")
            log(world, f, "${p.name} grabs at ${foe.name} but is shaken off.")
        }
        return false
    }
}
