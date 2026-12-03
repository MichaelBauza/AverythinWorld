package com.averythin.world.sim

import kotlin.math.max
import kotlin.math.min

// ==================================================================== state of mind, drink, smoke and laudanum
//
// Why people reach for these, and what they cost:
//  - Alcohol: in small amounts it loosens the shoulders, eases worry and makes company warmer. Taken for relief it
//    needs more each time (tolerance), the body comes to depend on it, withdrawal brings shaking, fear and in the
//    worst cases delirium; the liver is wrecked slowly; too much at once stops the breath.
//  - Tobacco: nicotine settles the nerves and gives a small lift, which is why people light up when tense. It hooks
//    quickly, the craving itself is a stress, and years of smoke scar the lungs and can begin a cancer.
//  - Laudanum (opium in strong drink): a true painkiller that also lifts the spirits and helps sleep. It is the most
//    habit-forming of the three, withdrawal is wretched, and an overdose (worse with drink) stops the breath.

object Composure {
    fun init(p: Person) { if (!p.composureInit) { p.composure = 70f; p.composureInit = true } }

    fun label(p: Person): String = when {
        p.composure >= 75f -> "Steady"
        p.composure >= 50f -> "Holding up"
        p.composure >= 30f -> "Strained"
        p.composure >= 15f -> "Fraying"
        p.composure >= 6f -> "On the edge"
        else -> "Breaking"
    }

    fun add(p: Person, v: Float) { init(p); p.composure = (p.composure + v).coerceIn(0f, 100f) }

    /** Once an hour: bad things wear it down, good things build it up. It only gives way after a long run of misery. */
    fun hourly(w: World, p: Person) {
        init(p)
        if (p.age < 8) return
        val pe = p.personality
        if (Bonds.hysteric(w, p)) {
            // A breakdown burns itself out, unless drink or drugs keep feeding it.
            p.composure = (p.composure + (if (Substances.intox(p) > 2f) -0.5f else 2.2f)).coerceIn(0f, 100f)
            return
        }
        var down = 0f; var up = 0f
        val mood = p.mood.coerceIn(-100f, 100f)
        if (mood < 0f) down += -mood / 100f * 1.1f else up += mood / 100f * 1.0f
        down += (p.emotions[Emotion.ANGER.ordinal] + p.emotions[Emotion.STRESS.ordinal]) / 140f
        up += p.emotions[Emotion.JOY.ordinal] / 110f
        // Wants that go unmet.
        var unmet = 0
        for (n in Need.values()) if (p.need(n) < 0.15f) unmet++
        if (p.hydration < 0.12f) unmet++
        down += 0.3f * unmet
        // Arguments wound; kindness mends.
        var arg = 0; var kind = 0
        for (m in p.memories) {
            if (!m.kind.social) continue
            if (w.tick - m.tick > TICKS_PER_DAY) continue
            if (m.strength < 0f) arg++ else kind++
        }
        down += min(1.2f, 0.25f * arg)
        up += min(0.9f, 0.18f * kind)
        if (p.companyMood > 0f) up += p.companyMood / 14f * 0.4f else down += -p.companyMood / 14f * 0.4f
        if (p.asleep) up += 0.35f
        if (p.counselledUntil > w.tick) up += 0.3f
        if (Bonds.hostile(w, p)) down += 0.25f
        if (p.body.pain > 0.5f) down += 0.4f * p.body.pain
        down *= 0.85f + 0.3f * pe.neuroticism
        up *= 0.92f - 0.1f * pe.neuroticism
        var d = up - down
        d += (62f - p.composure) * 0.012f       // resilience: left alone, people drift back toward the middle
        p.composure = (p.composure + d).coerceIn(0f, 100f)
    }
}

enum class DrugClass { OPIOID, STIMULANT, CALMING }

/**
 * A plant drug. Raw plant material is a weak dose ([potency] about 0.4); processed at the drug station it is a full dose (1.0).
 * [processed] doses can be laced with an additive: see [Additives].
 */
class Drug(val kind: CarryKind, val cls: DrugClass, val potency: Float, val processed: Boolean, val verb: String)

object Drugs {
    val all = listOf(
        Drug(CarryKind.POPPY, DrugClass.OPIOID, 0.4f, false, "chews raw poppy pods"),
        Drug(CarryKind.LAUDANUM, DrugClass.OPIOID, 1f, true, "takes laudanum"),
        Drug(CarryKind.COCA, DrugClass.STIMULANT, 0.4f, false, "chews coca leaves"),
        Drug(CarryKind.COCAINE, DrugClass.STIMULANT, 1f, true, "snorts cocaine"),
        Drug(CarryKind.HEMP, DrugClass.CALMING, 0.4f, false, "smokes raw hemp"),
        Drug(CarryKind.HASHISH, DrugClass.CALMING, 1f, true, "smokes hashish")
    )
    private val byKind = all.associateBy { it.kind }
    fun of(k: CarryKind): Drug? = byKind[k]
    fun isDrug(k: CarryKind) = byKind.containsKey(k)
    /** The strongest dose of this class the colony has in store. */
    fun best(w: World, cls: DrugClass): Drug? = all.filter { it.cls == cls && w.total(it.kind) > 0 }.maxByOrNull { it.potency }
    fun anyInStore(w: World): Boolean = all.any { w.total(it.kind) > 0 }
}

/**
 * Things a processed dose can be laced with. None exist yet: later stages add them (each one an item with its own effect).
 * A drug station order can name one; [effect] is called when a laced dose is taken.
 */
object Additives {
    class Additive(val id: String, val label: String, val effect: (World, Person, Drug) -> Unit)
    val all: MutableList<Additive> = ArrayList()
    fun get(id: String?): Additive? = if (id == null) null else all.firstOrNull { it.id == id }
}

object Substances {
    private const val PASS_OUT = 6.5f
    private const val DANGER = 10f

    /** How sedated the body is: drink and laudanum add up, and habit blunts them. */
    fun intox(p: Person): Float = p.bac / (1f + p.alcoholHabit) + 1.6f * p.opioid / (1f + 1.5f * p.opioidHabit)

    fun dependent(p: Person) = p.alcoholHabit >= 0.55f
    fun addictedOpioid(p: Person) = p.opioidHabit >= 0.3f
    fun smoker(p: Person) = p.tobaccoHabit >= 0.5f

    fun state(p: Person): String? {
        val s = intox(p)
        val drug = 1.6f * p.opioid / (1f + 1.5f * p.opioidHabit) > p.bac / (1f + p.alcoholHabit)
        return when {
            p.action?.type == ActionType.PASSED_OUT -> "Passed out"
            s < 0.7f -> null
            s < 3f -> if (drug) "Pleasantly drowsy" else "A little drunk"
            s < 5.5f -> if (drug) "Doped" else "Drunk"
            else -> if (drug) "Barely conscious" else "Blind drunk"
        }
    }

    // ------------------------------------------------------------ taking it

    fun drank(w: World, p: Person, quality: Float) {
        p.gut += 1f + 0.25f * quality
        p.lastDrink = w.tick
    }

    fun dosed(w: World, p: Person, pot: Float = 1f) {
        p.opioid += pot
        p.opioidHabit = min(1f, p.opioidHabit + 0.07f * pot * (1f - 0.5f * p.opioidHabit))
        p.lastDose = w.tick
        p.memories.removeAll { it.kind == MemoryKind.WITHDRAWING && it.what == "laudanum" }
        p.remember(w, MemoryKind.DOSED, scale = (0.8f + 0.2f * min(1f, p.body.pain * 3f)) * (0.5f + 0.5f * pot))
    }

    /** Take a dose of any plant drug. [laced] names an additive, when the dose carries one. */
    fun take(w: World, p: Person, d: Drug, laced: String? = null) {
        when (d.cls) {
            DrugClass.OPIOID -> dosed(w, p, d.potency)
            DrugClass.STIMULANT -> {
                p.stim += 1.5f * d.potency
                p.stimHabit = min(1f, p.stimHabit + 0.09f * d.potency * (1f - 0.5f * p.stimHabit))
                p.lastStim = w.tick
                Composure.add(p, 2.5f * d.potency)
                p.addNeed(Need.ENERGY, 0.12f * d.potency)
                p.addNeed(Need.HUNGER, -0.03f * d.potency)
                p.heartStress += 0.03f * d.potency * (1f + p.stimHabit)
                p.memories.removeAll { it.kind == MemoryKind.WITHDRAWING && it.what == "cocaine" }
                p.remember(w, MemoryKind.STIMMED, scale = 0.5f + 0.5f * d.potency)
            }
            DrugClass.CALMING -> {
                p.calm += 1.4f * d.potency
                p.calmHabit = min(1f, p.calmHabit + 0.03f * d.potency * (1f - 0.5f * p.calmHabit))
                p.lastCalm = w.tick
                Composure.add(p, 2f * d.potency)
                Bonds.soothe(p, Emotion.ANGER, 0.85f)
                Bonds.soothe(p, Emotion.STRESS, 0.85f)
                p.addNeed(Need.HUNGER, -0.04f * d.potency)
                p.addNeed(Need.FUN, 0.1f * d.potency)
                p.memories.removeAll { it.kind == MemoryKind.WITHDRAWING && it.what == "hemp" }
                p.remember(w, MemoryKind.CALMED, scale = 0.5f + 0.5f * d.potency)
            }
        }
        if (laced != null) Additives.get(laced)?.effect?.invoke(w, p, d)
    }

    /** Is this person jittery or dulled by drugs right now? Used by work and talk. */
    fun stimulated(p: Person) = p.stim > 0.5f
    fun workBoost(p: Person): Float = 1f + (if (p.stim > 0.5f) 0.18f * min(1.5f, p.stim) / (1f + 0.5f * p.stimHabit) else 0f) -
        (if (p.calmHabit > 0.6f) 0.1f * (p.calmHabit - 0.6f) / 0.4f else 0f)

    fun smoked(w: World, p: Person, cigar: Boolean) {
        Composure.add(p, if (cigar) 1.6f else 1.0f)        // the nerves settle
        Bonds.soothe(p, Emotion.STRESS, 0.88f)
        p.smokeLoad += if (cigar) 1.2f else 0.6f
    }

    // ------------------------------------------------------------ every 10 ticks: absorption, wearing off, passing out

    fun step(w: World, p: Person) {
        if (p.body.dead) return
        // Swallowed drink reaches the blood over the next half hour or so.
        if (p.gut > 0f) { val m = min(p.gut, max(0.08f, p.gut * 0.22f)); p.gut -= m; p.bac += m }
        val liver = max(0.25f, p.body.efficiency(BodyPart.LIVER))
        if (p.bac > 0f) p.bac = max(0f, p.bac - 0.125f * liver)           // about three-quarters of a drink an hour
        if (p.opioid > 0f) p.opioid = max(0f, p.opioid - 0.065f)
        if (p.stim > 0f) {
            p.stim = max(0f, p.stim - 0.09f)
            if (p.stim > 5f && !p.body.dead && w.rng.nextFloat() < 0.004f * (p.stim - 4f) * (1f + p.heartStress)) {
                val cause = "heart failure from cocaine"
                p.body.die(cause)
                w.chronicle("${p.fullName} died of $cause.", 2, listOf(p), 8f)
            }
        }
        if (p.calm > 0f) p.calm = max(0f, p.calm - 0.07f)
        val s = intox(p)
        if (s > 0.8f) p.tipsyUntil = max(p.tipsyUntil, w.tick + 40)
        if (s >= PASS_OUT && p.action?.type != ActionType.PASSED_OUT && !p.asleep) {
            w.cancelAction(p)
            p.action = Action(ActionType.PASSED_OUT)
            p.say(w, "…", 30)
            w.log("${p.name} has passed out${if (p.opioid > 0.5f) " from the drugs" else " drunk"}.", LogKind.BODY)
        }
        if (p.action?.type == ActionType.PASSED_OUT) {
            if (s > DANGER && w.rng.nextFloat() < 0.045f) {
                val watched = w.people.any { it !== p && !it.asleep && !it.body.downed && Social.dist(it, p) < 3f && w.rng.nextFloat() < 0.5f }
                if (!watched) {
                    val cause = if (p.opioid > 0.6f && p.bac > 1f) "an overdose of laudanum and drink" else if (p.opioid > 0.6f) "an overdose of laudanum" else "alcohol poisoning"
                    p.body.die(cause)
                    w.chronicle("${p.fullName} died of $cause.", 2, listOf(p), 8f)
                }
            }
        }
    }

    /** Waking up from passing out. */
    fun passedOut(w: World, p: Person, a: Action) {
        val s = intox(p)
        if (s < 2.5f) {
            p.action = null
            p.remember(w, MemoryKind.NEAR_DEATH, scale = if (s > 0f) 0.6f else 0.4f)
            p.addNeed(Need.ENERGY, 0.15f)
            if (p.bac > 0.5f || p.alcoholHabit > 0.2f) p.hangoverUntil = w.tick + 8L * TICKS_PER_HOUR
            w.log("${p.name} comes round, sick and shaking.", LogKind.BODY)
        }
    }

    // ------------------------------------------------------------ every hour

    fun hourly(w: World, p: Person) {
        if (p.body.dead) return
        val rng = w.rng
        val hoursDrink = (w.tick - p.lastDrink) / TICKS_PER_HOUR
        val hoursDose = (w.tick - p.lastDose) / TICKS_PER_HOUR
        val hoursSmoke = (w.tick - p.lastSmoke) / TICKS_PER_HOUR
        val s = intox(p)
        val opS = 1.6f * p.opioid / (1f + 1.5f * p.opioidHabit)

        // --- while it is in the body
        p.body.painRelief = min(0.85f, 0.5f * p.opioid / (1f + p.opioidHabit) + min(0.2f, p.bac * 0.04f))
        if (s in 0.6f..3.5f) {
            // Just enough: nerves settle, worry eases. Laudanum does more, and warms the spirits too.
            Composure.add(p, 0.5f + 0.5f * min(s, 2f) + (if (opS > 0.5f) 0.9f else 0f))
            Bonds.soothe(p, Emotion.STRESS, 0.94f)
            Bonds.soothe(p, Emotion.FEAR, 0.96f)
            if (opS > 0.5f) Bonds.soothe(p, Emotion.SADNESS, 0.95f)
        } else if (s > 3.5f) {
            // Too much: judgement goes, temper and misery are loosed.
            if (!Bonds.hostile(w, p) && p.emotions[Emotion.ANGER.ordinal] > 8f && p.bac > 3f && rng.nextFloat() < 0.12f) {
                p.hostileUntil = w.tick + 60 + rng.nextInt(90)
                w.log("${p.name} is drunk and spoiling for a fight.", LogKind.SOCIAL)
            }
            if (p.bac > 4.5f && rng.nextFloat() < 0.3f) { p.addNeed(Need.HUNGER, -0.1f); p.addNeed(Need.HYGIENE, -0.08f) }
            if (p.bac > 5f) p.liverStress += 0.012f
        }
        // The morning after (the memory itself is given on waking).
        if (p.hangoverUntil > w.tick) Composure.add(p, -0.5f)

        // --- drink: the liver and the dependence
        if (p.alcoholHabit > 0.4f) p.liverStress += (p.alcoholHabit - 0.35f) * 0.012f
        if (p.liverStress >= 1f) {
            p.liverStress = 0f
            damage(w, p, BodyPart.LIVER, 1.1f, "years of drink")
            val d = p.body.damageOn(BodyPart.LIVER)
            if (d > 3f && !p.liverWarned) {
                p.liverWarned = true
                w.log("${p.name}'s skin has gone sallow: the drink is destroying ${if (p.female) "her" else "his"} liver.", LogKind.BODY)
                w.chronicle("${p.fullName}'s liver is failing from years of drink.", 2, listOf(p), 6f)
            }
            if (p.body.hp(BodyPart.LIVER) <= 0f && !p.body.dead) p.body.die("liver failure from drink")
        }
        if (dependent(p) && hoursDrink > 14 && p.bac < 0.3f) {
            val bad = (p.alcoholHabit - 0.4f).coerceIn(0f, 0.6f)
            Composure.add(p, -1.0f - 1.5f * bad)
            p.remember(w, MemoryKind.WITHDRAWING, what = "drink", scale = 0.5f + bad * 2f)
            if (p.alcoholHabit > 0.8f && hoursDrink > 30 && rng.nextFloat() < 0.02f) {
                w.log("${p.name} is shaking and seeing things: the drink has been taken away too suddenly.", LogKind.BODY)
                Bonds.breakDown(w, p, "in the grip of delirium")
                if (rng.nextFloat() < 0.07f) p.body.die("delirium from drink withdrawal")
            }
        }

        // --- laudanum: tolerance falls slowly; withdrawal is wretched
        if (p.opioidHabit > 0f) p.opioidHabit = max(0f, p.opioidHabit - 0.0035f)
        if (addictedOpioid(p) && hoursDose > 9 && p.opioid < 0.3f) {
            val bad = p.opioidHabit
            Composure.add(p, -1.0f - 2.2f * bad)
            p.remember(w, MemoryKind.WITHDRAWING, what = "laudanum", scale = 0.6f + bad * 2f)
            p.addNeed(Need.ENERGY, -0.02f)
        }

        // --- cocaine: the lift fades into a crash; the heart pays for it over the years
        if (p.stimHabit > 0f) p.stimHabit = max(0f, p.stimHabit - 0.004f)
        if (p.heartStress > 0f) p.heartStress = max(0f, p.heartStress - 0.002f)
        val hoursStim = (w.tick - p.lastStim) / TICKS_PER_HOUR
        if (p.stim > 0.5f) {
            Bonds.soothe(p, Emotion.SADNESS, 0.95f)
            if (p.stim > 3f) p.addNeed(Need.HUNGER, -0.02f)
        } else if (p.stimHabit > 0.2f && hoursStim in 2..30) {
            val bad = p.stimHabit
            Composure.add(p, -0.8f - 1.8f * bad)
            p.addNeed(Need.ENERGY, -0.015f * bad)
            p.remember(w, MemoryKind.WITHDRAWING, what = "cocaine", scale = 0.5f + bad * 1.6f)
        }
        if (p.heartStress > 1f && w.hour == 5) {
            p.heartStress = 0.4f
            damage(w, p, BodyPart.HEART, 0.8f, "years of cocaine")
            if (p.body.hp(BodyPart.HEART) <= 0f && !p.body.dead) p.body.die("heart failure from cocaine")
        }
        // --- hemp: it eases tension; only heavy daily use makes people sluggish and restless without it
        if (p.calmHabit > 0f) p.calmHabit = max(0f, p.calmHabit - 0.003f)
        val hoursCalm = (w.tick - p.lastCalm) / TICKS_PER_HOUR
        if (p.calm > 0.5f) { Bonds.soothe(p, Emotion.STRESS, 0.96f); Bonds.soothe(p, Emotion.ANGER, 0.95f) }
        else if (p.calmHabit > 0.5f && hoursCalm in 12..40) {
            Composure.add(p, -0.35f)
            p.remember(w, MemoryKind.WITHDRAWING, what = "hemp", scale = 0.3f + p.calmHabit)
        }

        // --- tobacco: the craving is its own stress; the smoke does its slow harm
        if (smoker(p) && hoursSmoke > 10) Composure.add(p, -0.35f)
        p.smokeLoad *= 0.99985f
        if (w.hour == 4 && p.smokeLoad > 150f) {
            val wear = (p.smokeLoad - 150f) / 45f                      // hit points of lasting damage the lungs can have taken by now
            val lung = if (rng.nextBoolean()) BodyPart.LEFT_LUNG else BodyPart.RIGHT_LUNG
            if (!p.body.isMissing(lung) && p.body.damageOn(lung) < wear && rng.nextFloat() < 0.3f) {
                damage(w, p, lung, 0.5f, "years of smoke")
                if (!p.coughWarned) { p.coughWarned = true; w.log("${p.name} has a smoker's cough that will not go.", LogKind.BODY) }
            }
            if (p.smokeLoad > 320f && p.cancer <= 0f && rng.nextFloat() < 0.0006f * (p.smokeLoad - 300f) / 100f * 24f) p.cancer = 0.05f
        }
        if (p.cancer > 0f) {
            val doctor = w.people.maxOfOrNull { if (it === p || it.body.dead) 0 else it.skill(Skill.MEDICINE).level } ?: 0
            p.cancer += 0.0007f * (1f - 0.04f * min(8, doctor))
            if (p.cancer > 0.25f && !p.cancerKnown) {
                p.cancerKnown = true
                p.remember(w, MemoryKind.FELL_ILL, what = "lung cancer")
                w.log("${p.name} has been coughing blood: it is cancer of the lungs.", LogKind.BODY)
                w.chronicle("${p.fullName} was found to have lung cancer, after years of smoking.", 2, listOf(p), 8f)
            }
            if (p.cancer > 0.4f && w.hour == 4) damage(w, p, if (rng.nextBoolean()) BodyPart.LEFT_LUNG else BodyPart.RIGHT_LUNG, 0.3f, "the cancer")
            if (p.cancer >= 1f) p.body.die("lung cancer")
        }
    }

    /** Lasting damage to an organ; repeated harm to the same organ adds to one record. */
    private fun damage(w: World, p: Person, part: BodyPart, sev: Float, cause: String) {
        val ex = p.body.injuries.firstOrNull { it.part == part && it.type == InjuryType.CHRONIC }
        if (ex != null) ex.severity += sev else p.body.injuries.add(Injury(part, InjuryType.CHRONIC, sev, cause))
    }

    // ------------------------------------------------------------ wanting it

    /** How badly someone wants a dose of this class of drug right now. */
    fun want(w: World, p: Person, cls: DrugClass): Float {
        if (p.age < 16) return 0f
        return when (cls) {
            DrugClass.OPIOID -> doseWant(w, p)
            DrugClass.STIMULANT -> {
                if (p.stim > 1f || intox(p) > 3f) return 0f
                val hours = (w.tick - p.lastStim) / TICKS_PER_HOUR
                var sc = 0f
                if (p.stimHabit >= 0.2f) sc += 95f * p.stimHabit * (if (hours > 3) 1f else 0.2f)
                sc += max(0f, 35f - p.need(Need.ENERGY) * 100f) * 0.6f * (0.3f + max(0f, p.personality.openness))
                sc += max(0f, (40f - p.composure)) * 0.5f * (0.3f + max(0f, p.personality.neuroticism))
                if (hours < 3) sc -= 60f
                sc -= 28f * max(0f, p.personality.conscientiousness)
                sc
            }
            DrugClass.CALMING -> {
                if (p.calm > 1f || intox(p) > 3f) return 0f
                val hours = (w.tick - p.lastCalm) / TICKS_PER_HOUR
                var sc = 0f
                if (p.calmHabit >= 0.5f) sc += 40f * p.calmHabit * (if (hours > 14) 1f else 0.3f)
                sc += (p.emotions[Emotion.STRESS.ordinal] + p.emotions[Emotion.ANGER.ordinal]) * 0.9f
                sc += max(0f, (55f - p.composure)) * 0.6f * (0.3f + max(0f, p.personality.neuroticism))
                if (hours < 4) sc -= 50f
                sc -= 22f * max(0f, p.personality.conscientiousness)
                sc
            }
        }
    }

    /** How badly someone wants a laudanum dose right now (pain, craving, grief), or 0. */
    fun doseWant(w: World, p: Person): Float {
        if (p.age < 16) return 0f
        if (intox(p) > 3f) return 0f
        var sc = 0f
        val hours = (w.tick - p.lastDose) / TICKS_PER_HOUR
        sc += 70f * p.body.pain * (if (hours < 5) 0.2f else 1f)
        if (addictedOpioid(p)) sc += 90f * p.opioidHabit * (if (hours > 8) 1f else 0.2f)
        sc += max(0f, (45f - p.composure)) * 0.8f * (0.4f + max(0f, p.personality.neuroticism)) * (if (hours < 8) 0.3f else 1f)
        if (hours < 3) sc -= 60f
        sc -= 25f * max(0f, p.personality.conscientiousness)
        return sc
    }
}
