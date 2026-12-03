package com.averythin.world.sim

import java.io.Serializable
import java.util.Random
import kotlin.math.max
import kotlin.math.min

enum class BodyPart(
    val label: String,
    val maxHp: Float,
    val parent: BodyPart?,
    val coverage: Float,      // chance an outside hit lands here (outer parts only)
    val vital: Boolean,       // destroyed = death
    val internal: Boolean,    // only reachable through its parent
    val bone: Boolean         // can fracture
) {
    TORSO("torso", 40f, null, 0.30f, true, false, true),
    NECK("neck", 20f, TORSO, 0.04f, true, false, true),
    HEAD("head", 25f, NECK, 0.10f, true, false, true),
    BRAIN("brain", 10f, HEAD, 0f, true, true, false),
    LEFT_EYE("left eye", 8f, HEAD, 0f, false, true, false),
    RIGHT_EYE("right eye", 8f, HEAD, 0f, false, true, false),
    HEART("heart", 15f, TORSO, 0f, true, true, false),
    LEFT_LUNG("left lung", 15f, TORSO, 0f, false, true, false),
    RIGHT_LUNG("right lung", 15f, TORSO, 0f, false, true, false),
    LIVER("liver", 15f, TORSO, 0f, true, true, false),
    STOMACH("stomach", 15f, TORSO, 0f, false, true, false),
    LEFT_ARM("left arm", 30f, TORSO, 0.09f, false, false, true),
    LEFT_HAND("left hand", 15f, LEFT_ARM, 0.04f, false, false, true),
    RIGHT_ARM("right arm", 30f, TORSO, 0.09f, false, false, true),
    RIGHT_HAND("right hand", 15f, RIGHT_ARM, 0.04f, false, false, true),
    LEFT_LEG("left leg", 35f, TORSO, 0.10f, false, false, true),
    LEFT_FOOT("left foot", 15f, LEFT_LEG, 0.05f, false, false, true),
    RIGHT_LEG("right leg", 35f, TORSO, 0.10f, false, false, true),
    RIGHT_FOOT("right foot", 15f, RIGHT_LEG, 0.05f, false, false, true),
    NOSE("nose", 6f, HEAD, 0f, false, false, false),
    LEFT_EAR("left ear", 6f, HEAD, 0f, false, false, false),
    RIGHT_EAR("right ear", 6f, HEAD, 0f, false, false, false),
    PRIVATES("privates", 8f, TORSO, 0f, false, false, false);

    val severable: Boolean get() = this in setOf(LEFT_ARM, RIGHT_ARM, LEFT_HAND, RIGHT_HAND, LEFT_LEG, RIGHT_LEG, LEFT_FOOT, RIGHT_FOOT)

    fun boneName(): String = when (this) {
        TORSO -> "ribs"
        HEAD -> "skull"
        NECK -> "neck"
        else -> label
    }

    companion object {
        val outer: List<BodyPart> = values().filter { !it.internal }
    }
}

enum class InjuryType(
    val label: String,
    val bleeds: Float,     // bleeding per point of severity
    val pain: Float,       // pain per point of severity
    val healPerDay: Float  // severity healed per day under normal conditions
) {
    BRUISE("Bruise", 0f, 1.0f, 8f),
    CUT("Cut", 0.06f, 1.2f, 4f),
    STAB("Puncture wound", 0.10f, 1.5f, 3f),
    FRACTURE("Broken", 0f, 2.0f, 1.0f),
    CRUSH("Crushed", 0.04f, 1.8f, 2f),
    BURN("Burn", 0f, 1.6f, 2f),
    FROSTBITE("Frostbite", 0f, 1.4f, 1.5f),
    STUMP("Stump", 0.30f, 1.5f, 3f),
    CHRONIC("Lasting damage", 0f, 0.15f, 0f),
    INHALATION("Smoke damage", 0f, 1.1f, 2f)
}

class Injury(val part: BodyPart, val type: InjuryType, var severity: Float, val cause: String) : Serializable {
    var peak = severity           // how bad it was at its worst (old saves read 0: fall back on severity)
    var bleedFactor = 1f
    var tended = false
    var tendQuality = 0f
    var stitched = false
    var boneSet = false

    fun bleeding(): Float = if (type.bleeds == 0f) 0f else severity * type.bleeds * bleedFactor
    val bleedsNow: Boolean get() = bleeding() > 0.05f

    /** A cut that goes deep needs sewing and always scars. */
    val deep: Boolean get() = type == InjuryType.CUT && max(peak, severity) >= 6f

    fun describe(): String = when (type) {
        InjuryType.CUT -> "${if (deep) "Deep cut" else "Minor cut"}, ${part.label}"
        InjuryType.FRACTURE -> "Broken ${part.boneName()}"
        InjuryType.STUMP -> "Stump on the ${part.label}"
        InjuryType.STAB -> if (part.internal) "Punctured ${part.label}" else "Puncture wound, ${part.label}"
        else -> "${type.label}, ${part.label}"
    }

    companion object { private const val serialVersionUID = 2L }
}

/** A permanent mark on one part of the body: a scar, a badly knit bone. */
class Mark(val part: BodyPart, val text: String) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

/** Outcome of one blow, so callers can write logs and memories. */
class HitResult(val text: String, val severe: Boolean, val lostPart: BodyPart?)

class Body : Serializable {
    val injuries = ArrayList<Injury>()
    val missing = HashSet<BodyPart>()
    val scars = ArrayList<String>()
    var markList: ArrayList<Mark>? = null
    var fingersL = 0            // fingers lost, per hand
    var fingersR = 0
    var toesL = 0               // toes lost, per foot
    var toesR = 0
    var blood = 1f
    var dead = false
    var causeOfDeath = ""

    // Capacities, recomputed every few ticks.
    var consciousness = 1f
    var moving = 1f
    var manipulation = 1f
    var sight = 1f
    var breathing = 1f
    var pain = 0f
    var vigor = 1f          // age: how much strength the years leave (or have yet to give)
    var painRelief = 0f     // laudanum and drink dull the pain, 0..1
    var sickness = 0f       // illness and thirst, 0..1, dragging on everything
    // Born that way (all default to zero, so old saves load)
    var congMove = 0f       // share of walking lost to a body that grew wrong
    var congSight = 0f
    var congBreath = 0f
    var congBleed = 0f      // extra bleeding, as a multiple of the usual
    var airLack = 0f        // 0..1: starved of oxygen or poisoned by smoke

    val marks: ArrayList<Mark> get() = markList ?: ArrayList<Mark>().also { markList = it }

    fun addMark(part: BodyPart, text: String) {
        marks.add(Mark(part, text))
        while (marks.size > 40) marks.removeAt(0)
    }

    /** Litres of blood (an adult carries about five). */
    val litres: Float get() = blood * 5f

    fun bloodState(): String = when {
        blood > 0.92f -> "full"
        blood > 0.8f -> "a little low"
        blood > 0.65f -> "low"
        blood > 0.5f -> "dangerously low"
        blood > 0.35f -> "critical"
        else -> "nearly drained"
    }

    fun digitsLost(left: Boolean, hand: Boolean): Int = if (hand) (if (left) fingersL else fingersR) else (if (left) toesL else toesR)

    /** A blade or crushing blow takes fingers or toes. Returns what was lost, in words, or null. */
    fun loseDigits(rng: Random, part: BodyPart, dmg: Float): String? {
        val hand = part == BodyPart.LEFT_HAND || part == BodyPart.RIGHT_HAND
        val foot = part == BodyPart.LEFT_FOOT || part == BodyPart.RIGHT_FOOT
        if ((!hand && !foot) || isMissing(part)) return null
        val left = part == BodyPart.LEFT_HAND || part == BodyPart.LEFT_FOOT
        val have = 5 - digitsLost(left, hand)
        if (have <= 0 || rng.nextFloat() > 0.18f + dmg * 0.025f) return null
        val n = min(have, 1 + (if (dmg > 9f && rng.nextFloat() < 0.5f) 1 else 0) + (if (dmg > 14f && rng.nextFloat() < 0.5f) 1 else 0))
        if (hand) { if (left) fingersL += n else fingersR += n } else { if (left) toesL += n else toesR += n }
        val what = if (hand) (if (n == 1) "finger" else "fingers") else (if (n == 1) "toe" else "toes")
        addMark(part, "missing ${if (n == 1) "a" else n.toString()} $what")
        return "${if (n == 1) "a" else n.toString()} $what"
    }

    fun isMissing(p: BodyPart): Boolean {
        var c: BodyPart? = p
        while (c != null) { if (c in missing) return true; c = c.parent }
        return false
    }

    fun damageOn(p: BodyPart): Float = injuries.filter { it.part == p && it.type != InjuryType.STUMP }.sumOf { it.severity.toDouble() }.toFloat()
    fun hp(p: BodyPart): Float = if (isMissing(p)) 0f else max(0f, p.maxHp - damageOn(p))
    fun fractured(p: BodyPart): Boolean = injuries.any { it.part == p && it.type == InjuryType.FRACTURE }

    fun efficiency(p: BodyPart): Float {
        if (isMissing(p)) return 0f
        var e = hp(p) / p.maxHp
        if (fractured(p)) e = min(e, 0.3f)
        return e
    }

    val downed: Boolean get() = !dead && (consciousness < 0.3f || moving < 0.15f)

    fun recompute() {
        pain = min(1f, injuries.sumOf {
            (it.severity * it.type.pain * (if (it.tended) 0.75f else 1f) * (if (it.boneSet) 0.6f else 1f)).toDouble()
        }.toFloat() / 90f) * (1f - painRelief.coerceIn(0f, 0.85f))
        val bloodFactor = clamp((blood - 0.3f) / 0.4f, 0f, 1f)
        breathing = (efficiency(BodyPart.LEFT_LUNG) + efficiency(BodyPart.RIGHT_LUNG)) / 2f * (1f - congBreath)
        val breathFactor = clamp(0.3f + breathing, 0f, 1f)
        consciousness = clamp(efficiency(BodyPart.BRAIN) * (1f - pain * 0.55f) * bloodFactor * breathFactor * (1f - 0.6f * sickness) * (1f - 1.05f * airLack * airLack), 0f, 1f)
        fun leg(l: BodyPart, f: BodyPart): Float = efficiency(l) * (if (isMissing(f)) 0.4f else 0.5f + 0.5f * efficiency(f))
        moving = clamp((leg(BodyPart.LEFT_LEG, BodyPart.LEFT_FOOT) + leg(BodyPart.RIGHT_LEG, BodyPart.RIGHT_FOOT)) / 2f * min(1f, consciousness * 1.4f) * vigor * (1f - 0.35f * sickness) * (1f - congMove) * (1f - 0.45f * airLack), 0f, 1f)
        fun arm(a: BodyPart, h: BodyPart): Float = efficiency(a) * efficiency(h) * (1f - 0.12f * (if (h == BodyPart.LEFT_HAND) fingersL else fingersR))
        manipulation = clamp((arm(BodyPart.LEFT_ARM, BodyPart.LEFT_HAND) + arm(BodyPart.RIGHT_ARM, BodyPart.RIGHT_HAND)) / 2f * min(1f, consciousness * 1.4f) * (0.5f + 0.5f * vigor) * (1f - 0.3f * sickness), 0f, 1f)
        sight = (efficiency(BodyPart.LEFT_EYE) + efficiency(BodyPart.RIGHT_EYE)) / 2f * (1f - congSight)
    }

    /**
     * Apply a blow. [kind] is the injury type; [damage] in hp; [target] null = random outer part.
     * Penetrating blows can pass to organs; enough damage breaks bones or severs limbs.
     */
    fun hit(rng: Random, kind: InjuryType, damage: Float, cause: String, target: BodyPart? = null): HitResult {
        var part = target ?: pickOuter(rng)
        if (isMissing(part)) part = BodyPart.TORSO
        var type = kind
        var dmg = damage

        // A heavy blade at the neck or head can take the head clean off.
        if (type == InjuryType.CUT && (part == BodyPart.NECK || part == BodyPart.HEAD) && dmg >= 11f && rng.nextFloat() < 0.10f + (dmg - 11f) * 0.02f) {
            missing.add(BodyPart.HEAD)
            injuries.removeAll { isMissing(it.part) }
            addMark(BodyPart.NECK, "decapitated")
            die("decapitation, from $cause")
            return HitResult("was decapitated", true, BodyPart.HEAD)
        }
        // Penetration to organs.
        if ((type == InjuryType.STAB || type == InjuryType.CUT && dmg > 8f || type == InjuryType.CRUSH && dmg > 12f) &&
            (part == BodyPart.TORSO || part == BodyPart.HEAD) && rng.nextFloat() < 0.45f) {
            val organs = BodyPart.values().filter { it.parent == part && it.internal && !isMissing(it) }
            if (organs.isNotEmpty()) {
                part = organs[rng.nextInt(organs.size)]
                if (type == InjuryType.CUT) type = InjuryType.STAB
                dmg *= 0.7f
            }
        }
        // Blunt force breaks bones.
        if ((type == InjuryType.BRUISE || type == InjuryType.CRUSH) && part.bone && !fractured(part)) {
            val breakChance = (dmg - 4f) / 14f
            if (rng.nextFloat() < breakChance) {
                injuries.add(Injury(part, InjuryType.FRACTURE, dmg * 0.8f, cause))
                checkPart(part, cause)
                return HitResult("broke their ${part.boneName()}", true, null)
            }
        }
        injuries.add(Injury(part, type, dmg, cause))
        val lost = checkPart(part, cause)
        val text = when {
            dead -> "was killed"
            lost != null -> "lost ${possessive(lost)}"
            type == InjuryType.STAB && part.internal -> "had ${possessive(part)} punctured"
            else -> "${verb(type)} ${possessive(part)}"
        }
        return HitResult(text, dmg >= 8f || lost != null || part.internal, lost)
    }

    private fun possessive(p: BodyPart) = "their ${p.label}"
    private fun verb(t: InjuryType) = when (t) {
        InjuryType.BRUISE -> "bruised"
        InjuryType.CUT -> "cut"
        InjuryType.STAB -> "punctured"
        InjuryType.FRACTURE -> "broke"
        InjuryType.CRUSH -> "crushed"
        InjuryType.BURN -> "burned"
        InjuryType.FROSTBITE -> "got frostbite on"
        InjuryType.STUMP -> "lost"
        InjuryType.CHRONIC -> "damaged"
        InjuryType.INHALATION -> "scorched"
    }

    private fun pickOuter(rng: Random): BodyPart {
        val opts = BodyPart.outer.filter { !isMissing(it) }
        val total = opts.sumOf { it.coverage.toDouble() }.toFloat()
        var r = rng.nextFloat() * total
        for (p in opts) { r -= p.coverage; if (r <= 0f) return p }
        return BodyPart.TORSO
    }

    /** Destroy the part if its hp is gone. Returns the part if a limb was severed. */
    private fun checkPart(p: BodyPart, cause: String): BodyPart? {
        if (hp(p) > 0f) return null
        if (p.vital) { die("a destroyed ${p.label}, from $cause"); return null }
        if (p == BodyPart.LEFT_LUNG || p == BodyPart.RIGHT_LUNG) {
            missing.add(p)
            injuries.removeAll { it.part == p }
            if (BodyPart.LEFT_LUNG in missing && BodyPart.RIGHT_LUNG in missing) die("both lungs destroyed")
            return null
        }
        missing.add(p)
        val gone = BodyPart.values().filter { isMissing(it) }.toSet()
        injuries.removeAll { it.part in gone }
        val parent = p.parent
        if (p.severable && parent != null) {
            injuries.add(Injury(parent, InjuryType.STUMP, if (p == BodyPart.LEFT_HAND || p == BodyPart.RIGHT_HAND ||
                    p == BodyPart.LEFT_FOOT || p == BodyPart.RIGHT_FOOT) 8f else 14f, cause))
            return p
        }
        return if (p == BodyPart.LEFT_EYE || p == BodyPart.RIGHT_EYE || p == BodyPart.NOSE || p == BodyPart.LEFT_EAR || p == BodyPart.RIGHT_EAR || p == BodyPart.PRIVATES) p else null
    }

    fun die(cause: String) {
        if (dead) return
        dead = true
        causeOfDeath = cause
    }

    fun bleedingPerHour(): Float = injuries.sumOf { it.bleeding().toDouble() }.toFloat() / 60f * (1f + congBleed)

    /** One game hour of bleeding, clotting and healing. */
    fun hourly(resting: Boolean, fed: Boolean) {
        if (dead) return
        blood -= bleedingPerHour()
        if (blood <= 0.22f) { die("blood loss"); return }
        blood = min(1f, blood + if (fed) 0.004f else 0.001f)
        val it = injuries.iterator()
        while (it.hasNext()) {
            val inj = it.next()
            if (inj.type.bleeds > 0f) inj.bleedFactor *= if (inj.type == InjuryType.STUMP) 0.985f else if (inj.type == InjuryType.STAB) 0.975f else 0.96f
            var heal = inj.type.healPerDay / 24f
            if (resting) heal *= 1.5f
            if (inj.tended) heal *= 1.3f + inj.tendQuality
            if (inj.stitched) heal *= 1.3f
            if (inj.type == InjuryType.FRACTURE && inj.boneSet) heal *= 2.5f
            if (!fed) heal *= 0.3f
            if (inj.deep && !inj.stitched) heal *= 0.55f      // a gaping cut knits slowly and badly
            inj.severity -= heal
            if (inj.severity <= 0f) {
                it.remove()
                val part = inj.part.label
                when {
                    inj.deep -> addMark(inj.part, if (inj.stitched) "neat scar across the $part" else "ragged scar across the $part")
                    inj.type == InjuryType.STAB -> addMark(inj.part, "puncture scar, $part")
                    inj.type == InjuryType.STUMP -> addMark(inj.part, "scarred stump on the $part")
                    inj.type == InjuryType.BURN && inj.peak >= 4f -> addMark(inj.part, "burn scar, $part")
                    inj.type == InjuryType.FRACTURE -> addMark(inj.part, "badly knit ${inj.part.boneName()}")
                }
            }
        }
        while (scars.size > 12) scars.removeAt(0)
    }

    /** Extra mending from good nursing, as a share of a day's natural healing per hour. */
    fun extraHeal(f: Float) {
        for (inj in injuries) if (inj.type.healPerDay > 0f) inj.severity -= inj.type.healPerDay / 24f * f
        injuries.removeAll { it.severity <= 0f && it.type != InjuryType.CHRONIC }
    }

    fun needsTending(): Boolean = injuries.any { !it.tended && (it.bleedsNow || it.type == InjuryType.FRACTURE || it.severity > 6f) }
    fun needsStitches(): Boolean = injuries.any { !it.stitched && (it.type == InjuryType.CUT || it.type == InjuryType.STAB || it.type == InjuryType.CRUSH) && ((it.bleedsNow && it.severity > 5f) || it.deep) }
    fun unsetFracture(): BodyPart? = injuries.firstOrNull { it.type == InjuryType.FRACTURE && !it.boneSet }?.part
    fun puncturedOrgan(): BodyPart? = injuries.filter { it.part.internal && it.type == InjuryType.STAB }.maxByOrNull { it.severity }?.part

    /** Limbs so ruined (crushed or nearly destroyed) that removing them is an option. */
    fun ruinedLimbs(): List<BodyPart> = BodyPart.values().filter {
        it.severable && !isMissing(it) && (efficiency(it) < 0.25f || injuries.any { i -> i.part == it && i.type == InjuryType.CRUSH && i.severity > 10f })
    }

    fun tend(quality: Float) {
        for (i in injuries) if (!i.tended) {
            i.tended = true
            i.tendQuality = quality
            i.bleedFactor *= 0.25f - 0.15f * quality
        }
    }

    fun stitch(quality: Float) {
        for (i in injuries) if (!i.stitched && i.type.bleeds > 0f) {
            i.stitched = true
            i.tended = true
            i.tendQuality = max(i.tendQuality, quality)
            i.bleedFactor *= 0.08f
        }
    }

    fun setBone(part: BodyPart) {
        injuries.filter { it.part == part && it.type == InjuryType.FRACTURE }.forEach { it.boneSet = true; it.tended = true }
    }

    /** Repair a punctured organ. Returns false if the organ was destroyed (bad surgery). */
    fun repairOrgan(part: BodyPart, quality: Float) {
        injuries.filter { it.part == part && it.type == InjuryType.STAB }.forEach {
            it.severity *= 0.5f - 0.35f * quality
            it.stitched = true; it.tended = true
            it.bleedFactor *= 0.05f
        }
    }

    /** A botched procedure: more damage to the part. */
    fun botch(rng: Random, part: BodyPart, cause: String): HitResult {
        val type = if (part.internal) InjuryType.STAB else InjuryType.CUT
        return hit(rng, type, 2f + rng.nextFloat() * 5f, cause, part)
    }

    /** Clean surgical removal of a limb: leaves a tended, stitched stump. */
    fun amputate(part: BodyPart, quality: Float) {
        if (isMissing(part)) return
        missing.add(part)
        val gone = BodyPart.values().filter { isMissing(it) }.toSet()
        injuries.removeAll { it.part in gone }
        val parent = part.parent ?: return
        val stump = Injury(parent, InjuryType.STUMP, 8f, "amputation")
        stump.tended = true; stump.stitched = true; stump.tendQuality = quality
        stump.bleedFactor = 0.1f - 0.05f * quality
        injuries.add(stump)
    }

    companion object { private const val serialVersionUID = 2L }
}
