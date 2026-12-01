package com.averythin.world.sim

/** Blow-by-blow fighting with a written account of every exchange. */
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

    /** One attack by [att] on [def]. Writes the outcome to the log and over the map. Returns damage dealt. */
    fun attack(world: World, att: Person, def: Person, fight: Fight): Float {
        val rng = world.rng
        if (att.body.downed || att.body.dead) return 0f
        val moves = Move.values().filter { m ->
            when (m) {
                Move.KICK -> att.body.moving > 0.4f
                Move.PUNCH, Move.ELBOW -> att.body.manipulation > 0.2f
                else -> true
            }
        }
        val move = moves[rng.nextInt(moves.size)]
        val part = move.targets.filter { !def.body.isMissing(it) }.let { if (it.isEmpty()) BodyPart.TORSO else it[rng.nextInt(it.size)] }
        val partName = part.label
        val ath = att.skill(Skill.ATHLETICS).level - def.skill(Skill.ATHLETICS).level
        val hitChance = clamp(0.5f + 0.025f * ath + 0.2f * (att.body.sight - 1f) - 0.2f * (1f - att.body.manipulation) +
            0.25f * (1f - def.body.moving) + (if (def.asleep) 0.4f else 0f), 0.12f, 0.9f)
        att.gainXp(world, Skill.ATHLETICS, 2f)
        val opener = "${att.name} ${move.attempt} ${def.name}'s $partName"

        if (rng.nextFloat() > hitChance) {
            // Missed: dodged or blocked.
            val canBlock = def.body.manipulation > 0.4f && move != Move.SHOVE
            if (canBlock && rng.nextFloat() < 0.4f) {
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

        var dmg = (2f + rng.nextFloat() * 4f) * move.power * (1f + 0.04f * att.skill(Skill.ATHLETICS).level) * (0.3f + 0.7f * att.body.manipulation)
        if (move == Move.SHOVE) {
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
        val kind = if (rng.nextFloat() < 0.12f) InjuryType.CUT else InjuryType.BRUISE
        val beforeFract = def.body.fractured(part)
        val wasMissing = def.body.missing.toSet()
        val res = def.body.hit(rng, kind, dmg, "${move.noun} from ${att.name} in a fight ${fight.reason}", part)
        hurtBy(world, def, att)
        if (move == Move.HEADBUTT && rng.nextFloat() < 0.4f) att.body.hit(rng, InjuryType.BRUISE, 1f + rng.nextFloat() * 2f, "headbutting ${def.name}", BodyPart.HEAD)

        val lost = def.body.missing - wasMissing
        val (outcome, short) = when {
            def.body.dead -> "${def.name} falls and does not get up." to "Killed"
            lost.isNotEmpty() -> "${def.name}'s ${lost.first().label} is ruined!" to "Lost ${lost.first().label}"
            !beforeFract && def.body.fractured(part) -> "there's a crack: ${def.name}'s ${part.boneName()} ${if (part == BodyPart.TORSO) "break" else "breaks"}!" to "Broken ${part.boneName()}!"
            part.internal || res.text.contains("punctured") -> "something tears inside ${def.name}." to "Internal injury!"
            kind == InjuryType.CUT -> "it splits the skin and draws blood." to "Cut ${part.label}"
            dmg < 3.5f -> "a glancing blow." to "Graze"
            else -> "a solid hit that will leave a bruise." to "Bruised ${part.label}"
        }
        log(world, fight, "${att.name} ${move.landed} ${def.name} in the $partName — $outcome")
        world.floater(def.x, def.y - 0.6f, short, CMB)
        if (def.body.downed && !def.body.dead) log(world, fight, "${def.name} collapses and can't fight on.")
        if (res.severe || def.body.dead) fight.wounds.add("${def.name}: ${res.text.replace("their", pos(def))}")
        return dmg
    }

    private fun hurtBy(world: World, victim: Person, by: Person) {
        victim.lastHurtBy = by.id
        victim.lastHurtTick = world.tick
        victim.say(world, "Oof!", 10)
    }

    private fun log(world: World, fight: Fight, line: String) {
        world.log(line, LogKind.COMBAT)
        fight.lines.add(line)
        while (fight.lines.size > 60) fight.lines.removeAt(0)
    }
}
