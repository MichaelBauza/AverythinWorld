package com.averythin.world.sim

object Medicine {

    fun canDo(doc: Person, proc: Procedure): Boolean =
        doc.skill(Skill.MEDICINE).level >= proc.minSkill && doc.body.manipulation > 0.3f && doc.body.sight > 0.2f &&
            !doc.body.downed && !doc.asleep && !doc.sulking

    /** The procedure this healer would do on their own for [patient], if any. */
    fun autoProcedure(doc: Person, patient: Person): Pair<Procedure, BodyPart?>? {
        val b = patient.body
        if (b.dead) return null
        if (b.needsStitches() && canDo(doc, Procedure.STITCH)) return Procedure.STITCH to null
        if (b.needsTending()) return Procedure.TEND to null
        val frac = b.unsetFracture()
        if (frac != null && canDo(doc, Procedure.SET_BONE)) return Procedure.SET_BONE to frac
        return null
    }

    /** What the player can plan for this patient (shown in the Health tab). */
    fun options(patient: Person): List<Pair<Procedure, BodyPart?>> {
        val b = patient.body
        val out = ArrayList<Pair<Procedure, BodyPart?>>()
        if (b.needsTending()) out.add(Procedure.TEND to null)
        if (b.needsStitches()) out.add(Procedure.STITCH to null)
        b.injuries.filter { it.type == InjuryType.FRACTURE && !it.boneSet }.map { it.part }.distinct().forEach { out.add(Procedure.SET_BONE to it) }
        b.injuries.filter { it.part.internal && it.type == InjuryType.STAB }.map { it.part }.distinct().forEach { out.add(Procedure.SURGERY to it) }
        b.ruinedLimbs().forEach { out.add(Procedure.AMPUTATE to it) }
        return out
    }

    fun quality(doc: Person, self: Boolean): Float {
        var q = 0.25f + 0.05f * doc.skill(Skill.MEDICINE).level + 0.25f * (doc.body.manipulation - 1f) +
            0.15f * (doc.body.sight - 1f) + doc.mood / 500f
        if (self) q *= 0.7f
        return clamp(q, 0.05f, 1f)
    }

    /** Carry out [proc]. Writes memories and logs; may hurt or even kill on failure. */
    fun perform(world: World, doc: Person, patient: Person, proc: Procedure, part: BodyPart?) {
        val rng = world.rng
        val self = doc === patient
        val q = quality(doc, self)
        val lvl = doc.skill(Skill.MEDICINE).level
        val chance = clamp(0.6f + 0.06f * lvl - proc.difficulty * 1.2f + 0.3f * (doc.body.manipulation - 1f) +
            (if (proc == Procedure.TEND) 0.25f else 0f) - (if (self) 0.15f else 0f), 0.05f, 0.98f)
        val success = rng.nextFloat() < chance
        val awake = patient.body.consciousness > 0.5f
        doc.gainXp(world, Skill.MEDICINE, 25f + 40f * proc.difficulty)

        val what = proc.label.lowercase() + (part?.let { " (${it.label})" } ?: "")
        if (success) {
            when (proc) {
                Procedure.TEND -> patient.body.tend(q)
                Procedure.STITCH -> patient.body.stitch(q)
                Procedure.SET_BONE -> if (part != null) patient.body.setBone(part)
                Procedure.SURGERY -> if (part != null) patient.body.repairOrgan(part, q)
                Procedure.AMPUTATE -> if (part != null) {
                    patient.body.amputate(part, q)
                    patient.remember(world, MemoryKind.LOST_LIMB, what = "my ${part.label}")
                }
            }
            if (!self) {
                if (proc == Procedure.SURGERY || (proc == Procedure.STITCH && patient.body.blood < 0.55f)) {
                    patient.remember(world, MemoryKind.SAVED_BY, doc.id)
                    doc.remember(world, MemoryKind.SAVED_LIFE, patient.id)
                    world.log("${doc.name} saved ${patient.name}'s life ($what).", LogKind.BODY)
                    world.chronicle("${doc.name} saved ${patient.name}'s life with ${what.substringBefore(" (")}.", 2, listOf(doc, patient))
                } else {
                    patient.remember(world, MemoryKind.TENDED_BY, doc.id)
                    if (!proc.auto) world.log("${doc.name} succeeded: $what on ${patient.name}.")
                }
            }
        } else {
            val target = part ?: patient.body.injuries.maxByOrNull { it.severity }?.part ?: BodyPart.TORSO
            val mild = proc == Procedure.TEND || proc == Procedure.STITCH || rng.nextFloat() < 0.5f
            if (mild) {
                // Didn't help much.
                if (proc == Procedure.TEND || proc == Procedure.STITCH) patient.body.tend(q * 0.4f)
                world.log("${doc.name} fumbled: $what on ${patient.name}.")
            } else {
                val res = patient.body.botch(rng, target, "a botched ${proc.label.lowercase()}")
                val pp = if (patient.female) "her" else "his"
                world.log("${doc.name} botched $what on ${patient.name}: ${patient.name} ${res.text.replace("their", pp)}." +
                    if (lvl < proc.minSkill + 2) " ${doc.name} was out of ${if (doc.female) "her" else "his"} depth (Medicine $lvl)." else "", LogKind.BODY)
                world.chronicle("${doc.name} botched ${what.substringBefore(" (")} on ${patient.name}, who ${res.text.replace("their", pp)}.", 2, listOf(doc, patient))
                if (!self) patient.remember(world, MemoryKind.BOTCHED_BY, doc.id)
                if (patient.body.dead && !self) doc.remember(world, MemoryKind.LOST_PATIENT, patient.id)
            }
        }
        if (awake && (proc == Procedure.SURGERY || proc == Procedure.AMPUTATE)) patient.remember(world, MemoryKind.SURGERY_AWAKE)
        patient.body.recompute()
    }
}
