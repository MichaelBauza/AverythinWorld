package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Where someone is in the span of a life. A year is 40 days, so a childhood is long. */
enum class LifeStage(val label: String) {
    BABY("Baby"), TODDLER("Toddler"), CHILD("Child"), TEEN("Teenager"), ADULT("Adult"), ELDER("Elder")
}

enum class IllnessKind(
    val label: String,
    val contagious: Boolean,
    val peak: Float,        // how bad it gets for a healthy adult who is looked after
    val riseHours: Int,     // hours until the worst of it
    val days: Float         // days it runs when cared for
) {
    COLD("a cold", true, 0.32f, 18, 4f),
    FLU("influenza", true, 0.62f, 30, 7f),
    PNEUMONIA("pneumonia", false, 0.85f, 48, 12f),
    HEATSTROKE("heatstroke", false, 0.8f, 6, 2f),
    POISONING("food poisoning", false, 0.45f, 5, 2f),
    WOUND_FEVER("a wound fever", false, 0.55f, 24, 5f)
}

class Illness(val kind: IllnessKind, var severity: Float, val startTick: Long, val cause: String) : Serializable {
    var hours = 0
    var peaked = false
    companion object { private const val serialVersionUID = 1L }
}

class Pregnancy(val startTick: Long, val fatherId: Int, val twins: Boolean) : Serializable {
    var hours = 0
    var goodHours = 0
    var harm = 0f               // drink and smoke while carrying
    var announced = false
    val dueTick: Long get() = startTick + PREGNANCY_DAYS.toLong() * TICKS_PER_DAY
    fun progress(world: World): Float = ((world.tick - startTick).toFloat() / (PREGNANCY_DAYS * TICKS_PER_DAY)).coerceIn(0f, 1f)
    /** Which of the nine months she is in. */
    fun month(world: World): Int = (progress(world) * 9f).toInt().coerceIn(0, 8) + 1
    fun health(): Float = if (hours <= 0) 1f else (goodHours.toFloat() / hours - 0.2f * harm).coerceIn(0f, 1f)
    companion object {
        private const val serialVersionUID = 1L
        const val PREGNANCY_DAYS = 30        // nine months of a forty-day year
    }
}

/** Ageing, hair, heat and thirst, illness, pregnancy and the raising of children. */
object Life {
    const val TICKS_PER_YEAR = TICKS_PER_DAY.toLong() * DAYS_PER_YEAR
    const val HOT = 29f              // above this felt temperature people start to sweat
    const val SCORCH = 38f           // above this the heat itself endangers them

    fun stageOf(age: Int): LifeStage = when {
        age < 1 -> LifeStage.BABY
        age < 3 -> LifeStage.TODDLER
        age < 13 -> LifeStage.CHILD
        age < 18 -> LifeStage.TEEN
        age < 60 -> LifeStage.ADULT
        else -> LifeStage.ELDER
    }

    fun vigorOf(age: Int): Float = when {
        age < 13 -> 0.7f + 0.025f * max(0, age - 3)
        age < 18 -> 0.95f
        age < 60 -> 1f
        else -> max(0.45f, 1f - 0.014f * (age - 60))
    }

    fun anyHair(rng: java.util.Random): Int = hairTones[rng.nextInt(hairTones.size)]

    private val hairTones = intArrayOf(
        0xFF1E1A18.toInt(), 0xFF3B2A1E.toInt(), 0xFF5A3D28.toInt(), 0xFF7A3B22.toInt(), 0xFFC8A860.toInt(), 0xFF9C4A22.toInt()
    )

    /** Hair colour now: the one they were born with, fading to grey as the years pass. */
    fun hairShade(p: Person): Int {
        val g = ((p.age - 35) / 35f).coerceIn(0f, 1f)
        if (g <= 0f) return p.hairColor
        val grey = 0xFFCFCFCF.toInt()
        fun ch(c: Int, s: Int) = (c shr s) and 0xFF
        fun mix(s: Int) = (ch(p.hairColor, s) * (1 - g) + ch(grey, s) * g).toInt()
        return (0xFF shl 24) or (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
    }

    // ================================================================ setting people up

    /** Give someone a birth date, the look of their hair, and the habits of their body. */
    fun setup(world: World, p: Person, motherHair: Int = -1) {
        val rng = world.rng
        p.birthTick = world.tick - p.age * TICKS_PER_YEAR - rng.nextInt(TICKS_PER_YEAR.toInt())
        p.hairColor = if (motherHair != -1 && rng.nextFloat() < 0.7f) motherHair else hairTones[rng.nextInt(hairTones.size)]
        if (p.female) {
            p.hairWish = if (rng.nextFloat() < 0.12f) 2f + rng.nextInt(4) else 8f + rng.nextInt(22)
            p.beardWish = 0f
        } else {
            p.hairWish = if (rng.nextFloat() < 0.12f) 12f + rng.nextInt(14) else 1f + rng.nextInt(7)
            val r = rng.nextFloat()
            p.beardWish = if (r < 0.45f) 0f else if (r < 0.65f) 0.6f else if (r < 0.85f) 2.5f else 6f
        }
        if (p.age < 13) p.hairWish = min(p.hairWish, if (p.female) 14f else 4f)
        p.hair = if (p.age < 1) 0.4f else p.hairWish + rng.nextFloat() * 4f
        p.beard = if (!p.female && p.age >= 15) p.beardWish + rng.nextFloat() * 1.2f else 0f
        p.lastGroomTick = world.tick - rng.nextInt(2 * TICKS_PER_DAY)
        p.hydration = 0.8f + rng.nextFloat() * 0.15f
        p.body.vigor = vigorOf(p.age)
        Routines.setup(p)
        Physique.setup(world, p)
    }

    fun scissors(world: World, p: Person): Thing? =
        p.gear.asSequence().mapNotNull { world.thing(it) }.firstOrNull { it.kind == ThingKind.SCISSORS && it.wear < 0.95f }

    /** 0 = fine; larger = more in need of a cut or a shave. */
    fun groomNeed(p: Person): Float {
        if (p.age < 3) return 0f
        var n = 0f
        val over = p.hair - p.hairWish
        if (over > max(2.5f, p.hairWish * 0.4f)) n += over / (p.hairWish + 3f)
        val bo = p.beard - p.beardWish
        if (!p.female && p.age >= 15 && bo > 1.0f) n += min(1f, bo / 4f)
        return n
    }

    fun hairWords(p: Person): String {
        val h = p.hair
        return when {
            h < 0.8f -> "shaved close"
            h < 3f -> "cropped short"
            h < 8f -> "short"
            h < 16f -> "shoulder-length"
            h < 30f -> "long"
            else -> "very long"
        }
    }

    fun beardWords(p: Person): String? {
        if (p.female || p.age < 15) return null
        val b = p.beard
        return when {
            b < 0.3f -> "clean-shaven"
            b < 1.2f -> "stubbled"
            b < 3.5f -> "a short beard"
            b < 8f -> "a full beard"
            else -> "a long, untrimmed beard"
        }
    }

    // ================================================================ heat, cold, wet, thirst

    /** What the air and ground feel like on this person right now. */
    fun feel(world: World, p: Person): Float {
        val tile = world.tiles[p.tile]
        val indoors = tile.room >= 0
        var f = world.tempAt(p.tile) + 30f * p.insul * (1f - 0.55f * p.wet) - 6f
        if (world.fireLit) {
            // A fire warms you in the cold and only roasts you a little on a warm day.
            val ambient = world.tempAt(p.tile)
            f += 24f * clamp(1f - (world.distToFire(p.x, p.y) - 1f) / (FIRE_RADIUS + 1f), 0f, 1f) * clamp((26f - ambient) / 14f, 0.12f, 1f)
        }
        if (!indoors) {
            if (world.weather == Weather.STORM) f -= 1.5f                     // wind
            else if (world.weather == Weather.SNOW) f -= 0.7f
            if (world.weather.wet && !world.nearFire(p)) f -= 2f
            if (p.asleep && tile.structure != Structure.BED && !tile.floored) f -= 1.5f   // the ground draws the heat out
        }
        if (p.asleep && tile.structure == Structure.BED) f += 1.5f
        f += Physique.warmth(p)                                          // fat holds the heat in
        if (p.age < 3) f += 8f else if (p.age < 13) f += 3f            // little ones are wrapped up and kept close
        if (f < 10f) f -= 5f * p.sweat else f -= 3f * p.sweat * (if (p.hydration > 0.2f) 1f else 0.3f)
        return f
    }

    /** Every tick: wet clothes, sweat, thirst. Returns the target for the warmth need. */
    fun vitals(world: World, p: Person, working: Boolean): Float {
        val tile = world.tiles[p.tile]
        val indoors = tile.room >= 0
        if (world.weather.wet && !indoors) p.wet = min(1f, p.wet + 1f / 240f)
        else p.wet = max(0f, p.wet - (if (world.nearFire(p)) 1f / 90f else if (indoors) 1f / 200f else 1f / 420f))

        p.felt = feel(world, p)
        val hot = p.felt - HOT
        var target = clamp(hot / 9f, 0f, 1f)
        if (working && p.felt > 10f) target = min(1f, target + 0.35f * clamp((p.felt - 8f) / 14f, 0f, 1f))
        if (p.asleep) target *= 0.4f
        p.sweat += (target - p.sweat) * (if (target > p.sweat) 1f / 60f else 1f / 220f)
        p.sweat = clamp(p.sweat, 0f, 1f)

        if (p.age < 3) p.hydration = 1f
        else {
            var loss = 1f / 3600f * (if (p.asleep) 0.6f else 1f) * (1f + 1.8f * p.sweat)
            if (p.illness?.kind == IllnessKind.FLU || p.illness?.kind == IllnessKind.PNEUMONIA) loss *= 1.3f
            p.hydration = clamp(p.hydration - loss, 0f, 1f)
            if (world.weather.wet && !indoors && !p.asleep) p.hydration = min(1f, p.hydration + 0.0004f)
        }
        if (p.sweat > 0.1f) p.addNeed(Need.HYGIENE, -(1f / 2600f) * p.sweat * 1.2f)
        return clamp((p.felt + 2f) / 18f, 0f, 1f)
    }

    // ================================================================ every ten ticks

    fun updateBody(world: World, p: Person) {
        val b = p.body
        var vig = vigorOf(p.age)
        val g = p.pregnancy
        if (g != null) vig *= 1f - 0.22f * max(0f, g.progress(world) - 0.6f) / 0.4f
        b.vigor = vig
        var sick = p.illness?.severity?.times(0.95f) ?: 0f
        if (p.hydration < 0.25f) sick = max(sick, (0.25f - p.hydration) * 3f)
        b.sickness = clamp(sick, 0f, 1f)
    }

    // ================================================================ every hour

    fun hourly(world: World, p: Person) {
        val rng = world.rng
        val awake = !p.asleep && !p.body.downed
        val grow = if (p.age < 3) 0.006f else 0.0156f
        p.hair = min(if (p.age < 3) 5f else 70f, p.hair + grow)
        if (!p.female && p.age >= 15) p.beard = min(25f, p.beard + 0.0125f)
        if (awake && p.age >= 8 && p.hair - p.hairWish > 6f && p.hair > 8f && rng.nextFloat() < 0.04f) p.remember(world, MemoryKind.SHAGGY)

        if (awake) {
            if (p.hydration < 0.22f && rng.nextFloat() < 0.4f) p.remember(world, MemoryKind.PARCHED)
            if (p.sweat > 0.75f && rng.nextFloat() < 0.3f) p.remember(world, MemoryKind.SWEATED)
            if (p.felt < 0f && rng.nextFloat() < 0.3f && world.tiles[p.tile].room < 0) p.remember(world, MemoryKind.CHILLED)
        }
        if (p.hydration <= 0f) {
            p.body.blood -= 0.004f
            if (p.body.blood < 0.25f) p.body.die("thirst")
        }
        if (p.age < 3 && p.need(Need.HUNGER) < 0.05f) {
            p.body.blood -= 0.04f
            if (p.body.blood < 0.25f) p.body.die("hunger, with no one to feed ${if (p.female) "her" else "him"}")
        }
        illnessHour(world, p)
        pregnancyHour(world, p)
        val g = Genetics.of(world, p)
        if (p.age < 3) Cribs.hour(world, p)
        if (g.alleles[Defect.WEAK_HEART.ordinal] >= 1 && p.age > 25 && !p.body.dead) {
            val y = (p.age - 25).toFloat()
            if (rng.nextFloat() < 4e-7f * y * y) p.body.die("a weak heart that gave out")
        }
    }

    private fun vulnerability(world: World, p: Person): Float = (if (p.age < 3 && Cribs.of(world, p) != null) 0.8f else 1f) * when (p.stage) {
        LifeStage.BABY -> 1.9f
        LifeStage.TODDLER -> 1.5f
        LifeStage.CHILD -> 1.15f
        LifeStage.TEEN, LifeStage.ADULT -> 1f
        LifeStage.ELDER -> 1.35f + 0.02f * (p.age - 60)
    } * (if (p.birthWeight < 2.5f && p.age < 3) 1.3f else 1f)

    /** How well someone ill is being looked after, 0..1.2. */
    fun care(world: World, p: Person): Float {
        var c = 0.3f
        val t = world.tiles[p.tile]
        if (p.asleep) c += 0.22f
        if (t.structure == Structure.BED) c += 0.1f
        if (p.need(Need.WARMTH) > 0.5f) c += 0.15f
        if (p.hydration > 0.5f) c += 0.1f
        if (p.need(Need.HUNGER) > 0.4f) c += 0.1f
        if (world.people.any { it !== p && it.skill(Skill.MEDICINE).level >= 3 && !it.asleep && !it.body.downed && Social.dist(it, p) < 8f }) c += 0.2f
        if (p.age < 3 && world.tick - p.tendedTick < 4 * TICKS_PER_HOUR) c += 0.2f
        if (p.age < 3 && Cribs.of(world, p) != null) c += 0.15f
        return min(1.2f, c)
    }

    /** Raw or rotten food: a bad day or two. */
    fun poison(world: World, p: Person) {
        if (p.illness != null) return
        fallIll(world, p, IllnessKind.POISONING, 0.3f, "raw meat")
    }

    fun fallIll(world: World, p: Person, kind: IllnessKind, sev: Float, cause: String) {
        if (p.illness != null) return
        p.illness = Illness(kind, sev, world.tick, cause)
        p.remember(world, MemoryKind.FELL_ILL, what = kind.label.removePrefix("a "))
        world.log("${p.name} has come down with ${kind.label}${if (cause.isNotEmpty()) " ($cause)" else ""}.", LogKind.BODY)
        if (kind == IllnessKind.PNEUMONIA || kind == IllnessKind.HEATSTROKE)
            world.chronicle("${p.fullName} fell gravely ill with ${kind.label}.", 2, listOf(p), 6f)
    }

    private fun illnessHour(world: World, p: Person) {
        val rng = world.rng
        var ill = p.illness
        if (ill == null) {
            if (world.tick < p.immuneUntil) return
            var r = 0.0004f
            r *= 1f + 3f * (1f - p.need(Need.WARMTH))
            if (p.wet > 0.4f) r *= 1.8f
            if (p.need(Need.HYGIENE) < 0.3f) r *= 1.4f
            if (p.hydration < 0.4f) r *= 1.3f
            if (p.need(Need.HUNGER) < 0.25f) r *= 1.4f
            if (world.season == Season.WINTER) r *= 1.6f
            r *= vulnerability(world, p)
            var from = ""
            for (o in world.people) {
                val oi = o.illness ?: continue
                if (o === p || !oi.kind.contagious || Social.dist(o, p) > 4f) continue
                r += 0.012f * (oi.severity + 0.3f) * (if (p.asleep && o.asleep) 1.5f else 1f)
                from = "caught from ${o.name}"
            }
            if (rng.nextFloat() < r) fallIll(world, p, if (rng.nextFloat() < 0.7f) IllnessKind.COLD else IllnessKind.FLU, 0.05f, from)
            else if (p.felt < 0f && p.wet > 0.5f && rng.nextFloat() < 0.004f * vulnerability(world, p)) fallIll(world, p, IllnessKind.PNEUMONIA, 0.1f, "from the cold and wet")
            else if (p.felt > SCORCH && p.hydration < 0.25f && p.sweat > 0.6f && rng.nextFloat() < 0.06f) fallIll(world, p, IllnessKind.HEATSTROKE, 0.3f, "from the heat and thirst")
            return
        }
        ill.hours++
        val care = care(world, p)
        val vul = vulnerability(world, p)
        val ceiling = ill.kind.peak * vul * (1.3f - 0.55f * min(1f, care))
        if (!ill.peaked) {
            ill.severity = min(ceiling, ill.severity + ceiling / ill.kind.riseHours)
            if (ill.hours >= ill.kind.riseHours) ill.peaked = true
        } else {
            val span = ill.kind.days * 24f * 0.5f
            val rate = (ill.kind.peak / span) * (0.35f + 1.1f * care)
            // Lying in the cold with no food or water makes it worse, not better.
            ill.severity += if (care < 0.45f) 0.004f * vul else -rate
            if (care < 0.5f && ill.kind != IllnessKind.PNEUMONIA && ill.kind != IllnessKind.HEATSTROKE && ill.severity > 0.25f &&
                rng.nextFloat() < 0.012f * vul) {
                val sev = ill.severity
                p.illness = Illness(IllnessKind.PNEUMONIA, sev, world.tick, "it settled on the lungs").also { it.hours = 0 }
                world.log("${p.name}'s ${ill.kind.label.removePrefix("a ")} has turned to pneumonia.", LogKind.BODY)
                world.chronicle("${p.fullName}'s illness worsened into pneumonia.", 2, listOf(p), 6f)
                return
            }
        }
        if (ill.severity >= 1f && vul >= 1.3f || ill.severity >= 1.15f) {
            p.body.die(ill.kind.label.removePrefix("a "))
            return
        }
        if (ill.severity <= 0f && ill.peaked) {
            p.illness = null
            p.immuneUntil = world.tick + (6 + rng.nextInt(8)) * TICKS_PER_DAY
            p.remember(world, MemoryKind.RECOVERED, what = ill.kind.label.removePrefix("a "))
            world.log("${p.name} has recovered from ${ill.kind.label}.", LogKind.BODY)
        }
    }

    // ================================================================ pregnancy and birth

    private fun pregnancyHour(world: World, p: Person) {
        val g = p.pregnancy ?: return
        val rng = world.rng
        g.hours++
        if (p.need(Need.HUNGER) >= 0.4f && p.hydration >= 0.4f && p.need(Need.WARMTH) >= 0.25f) g.goodHours++
        if (!g.announced && g.progress(world) > 0.15f) {
            g.announced = true
            p.remember(world, MemoryKind.EXPECTING)
            world.person(g.fatherId)?.remember(world, MemoryKind.EXPECTING, p.id)
            world.log("${p.name} is expecting a baby.", LogKind.SOCIAL)
            world.chronicle("${p.fullName} is expecting a child${world.person(g.fatherId)?.let { " with ${it.fullName}" } ?: ""}.", 2, listOfNotNull(p, world.person(g.fatherId)), 8f)
        }
        // Early on, hunger, thirst, injury and blood loss can cost the pregnancy.
        if (g.progress(world) < 0.7f) {
            var risk = 0.00004f
            if (p.need(Need.HUNGER) < 0.12f) risk += 0.003f
            if (p.hydration < 0.12f) risk += 0.003f
            if (p.body.pain > 0.6f) risk += 0.002f
            if (p.body.blood < 0.5f) risk += 0.003f
            risk += 0.0004f * g.harm
            if (rng.nextFloat() < risk) loseBaby(world, p, "a miscarriage")
        }
    }

    private fun loseBaby(world: World, mother: Person, how: String) {
        val g = mother.pregnancy ?: return
        mother.pregnancy = null
        mother.lastBirthTick = world.tick
        mother.remember(world, MemoryKind.LOST_BABY)
        world.person(g.fatherId)?.remember(world, MemoryKind.LOST_BABY, mother.id, scale = 0.7f)
        world.log("${mother.name} suffered $how and lost the baby.", LogKind.BODY)
        world.chronicle("${mother.fullName} lost a child in $how.", 2, listOfNotNull(mother, world.person(g.fatherId)), 8f)
    }

    fun birthSpot(world: World, mother: Person): Int {
        val bed = world.bedOf(mother)
        return if (bed >= 0) bed else mother.tile
    }

    /** The labour is over: a child is born, or lost, and the mother may be in danger. */
    fun giveBirth(world: World, mother: Person) {
        val g = mother.pregnancy ?: return
        val rng = world.rng
        mother.pregnancy = null
        mother.lastBirthTick = world.tick
        val health = g.health()
        val midwife = world.people.filter { it !== mother && !it.asleep && !it.body.downed && Social.dist(it, mother) < 14f }
            .maxByOrNull { it.skill(Skill.MEDICINE).level }
        val lvl = midwife?.skill(Skill.MEDICINE)?.level ?: 0
        var compl = 0.02f + (1f - health) * 0.3f + (if (mother.age >= 37) 0.06f else 0f) + (if (mother.childrenBorn == 0) 0.015f else 0f)
        compl *= max(0.35f, 1f - 0.06f * lvl)
        val babies = if (g.twins) 2 else 1
        var born = 0
        val father = world.person(g.fatherId)
        val names = ArrayList<String>()
        repeat(babies) {
            val still = 0.008f + (1f - health) * 0.22f
            if (rng.nextFloat() < still) {
                mother.remember(world, MemoryKind.LOST_BABY)
                father?.remember(world, MemoryKind.LOST_BABY, mother.id, scale = 0.8f)
                world.log("${mother.name}'s baby was stillborn.", LogKind.BODY)
                world.chronicle("${mother.fullName}'s child was born still.", 2, listOfNotNull(mother, father), 8f)
            } else {
                names.add(newBaby(world, mother, father, health).name)
                born++
            }
        }
        mother.childrenBorn += born
        mother.addNeed(Need.ENERGY, -0.3f)
        if (born > 0) {
            val what = names.joinToString(" and ")
            mother.remember(world, MemoryKind.HAD_BABY, what = what)
            father?.remember(world, MemoryKind.HAD_BABY, mother.id, what = what)
            world.log("${mother.name} gave birth${if (born > 1) " to twins" else ""}: $what.", LogKind.SOCIAL)
            Notices.post(world, NoticeKind.BIRTH, "${mother.name} gave birth: $what", mother.tile, person = mother.id, key = "birth-${mother.id}", lifetime = 900)
        }
        if (rng.nextFloat() < compl) {
            mother.body.blood -= 0.28f
            world.log("${mother.name} bled badly after the birth.", LogKind.BODY)
            val deadly = 0.3f * max(0.2f, 1f - 0.07f * lvl)
            if (mother.body.blood < 0.3f || rng.nextFloat() < deadly) {
                mother.body.die("complications of childbirth")
                midwife?.remember(world, MemoryKind.LOST_PATIENT, mother.id)
            } else if (midwife != null) {
                mother.remember(world, MemoryKind.SAVED_BY, midwife.id)
                midwife.remember(world, MemoryKind.SAVED_LIFE, mother.id)
            }
        }
    }

    private fun newBaby(world: World, mother: Person, father: Person?, health: Float): Person {
        val rng = world.rng
        val female = rng.nextBoolean()
        var first = Names.first(rng, female)
        var tries = 0
        while (tries++ < 12 && (world.people + world.dead).any { it.name == first }) first = Names.first(rng, female)
        val id = world.nextId++
        val baby = Names.makePerson(world, id, first, female, mother.x, mother.y, 0)
        for (s in Skill.values()) baby.skills[s.ordinal] = SkillState(0, 0f, baby.skill(s).talent, baby.skill(s).passion)
        val realm = world.realm
        val mf = realm.fig(mother.figureId)
        val ff = father?.let { realm.fig(it.figureId) }
        val fig = realm.birthFigure(first, female, world.year, realm.playerColony, mf, ff, world.dayOfYear)
        baby.lastName = fig.last
        baby.figureId = fig.id
        fig.personId = id
        baby.motherId = mother.id
        baby.fatherId = father?.id ?: -1
        setup(world, baby, mother.hairColor)
        Genetics.child(world, baby, mother, father)
        baby.birthTick = world.tick
        baby.birthWeight = 2.2f + 1.4f * health + rng.nextFloat() * 0.3f
        for (n in Need.values()) baby.setNeed(n, 0.8f)
        baby.setNeed(Need.HUNGER, 0.7f)
        baby.tendedTick = world.tick
        world.people.add(baby)
        Genetics.announce(world, baby, mother, father)
        val bornEvent = realm.events.last().id
        for (o in world.people) o.knows.add(bornEvent)
        // Everyone gets to know the child; the parents love them from the start.
        for (o in world.people) if (o !== baby) {
            baby.relations[o.id] = Social.newRelation(world, baby, o)
            val r = Social.newRelation(world, o, baby)
            val kin = o === mother || o === father
            r.opinion = if (kin) 70f else 25f + rng.nextFloat() * 15f
            r.familiarity = if (kin) 0.9f else 0.2f
            o.relations[baby.id] = r
            if (kin) baby.relations[o.id]?.let { it.opinion = 70f; it.familiarity = 0.9f }
        }
        Family.chooseGodparents(world, baby, mother, father)
        for (o in world.people) if (o !== baby && o !== mother && o !== father && !o.asleep && Social.dist(o, mother) < 14f && o.age >= 13)
            o.remember(world, MemoryKind.BABY_WELL, scale = 0.6f)
        return baby
    }

    // ================================================================ children

    /** A little one who needs feeding or changing, and how urgently. */
    fun childToTend(world: World, p: Person): Pair<Person, Float>? {
        var best: Person? = null; var bestU = 0f
        for (c in world.people) {
            if (c === p || c.body.dead) continue
            // Someone too hurt to stand can't feed themselves either.
            val weak = c.age >= 3 && c.body.downed && c.need(Need.HUNGER) < 0.45f
            if (c.age >= 3 && !weak) continue
            val low = if (weak) c.need(Need.HUNGER) else min(c.need(Need.HUNGER), c.need(Need.HYGIENE) + 0.25f)
            if (low > 0.68f) continue
            if (world.tick - c.tendedTick < 90) continue
            if (Social.dist(p, c) > 45f) continue
            val parent = c.motherId == p.id || c.fatherId == p.id || c.guardian == p.id + 1
            val someoneElse = world.people.any { it !== p && it.action?.type == ActionType.TEND_CHILD && it.action?.person == c.id }
            if (someoneElse && !parent) continue
            var u = (1f - low) * (1f - low) * 110f + 40f + (if (parent) 28f else 0f) + (if (c.godparents?.contains(p.id) == true) 10f else 0f) + (if (c.motherId == p.id) 8f else 0f)
            u -= Social.dist(p, c) * 0.4f
            if (u > bestU) { bestU = u; best = c }
        }
        return best?.let { it to bestU }
    }

    /** A feed, a wash and some company for a baby or toddler. */
    fun tend(world: World, who: Person, c: Person) {
        if (c.age >= 3) {
            val got = world.takeNearest(who.tile, CarryKind.MEAL, 1) > 0 || world.takeNearest(who.tile, CarryKind.FOOD, 1) > 0
            if (got) {
                c.addNeed(Need.HUNGER, 0.6f)
                world.log("${who.name} feeds ${c.name}, who is too hurt to stand.", LogKind.BODY)
                who.remember(world, MemoryKind.BABY_WELL, scale = 0.6f)
            }
            c.tendedTick = world.tick
            return
        }
        var fed = false
        if (c.need(Need.HUNGER) < 0.85f) {
            val mother = world.person(c.motherId)
            val nursing = mother != null && c.age < 2 && mother.need(Need.HUNGER) > 0.25f && Social.dist(mother, c) < 3f
            if (who.id == c.motherId && c.age < 2 && who.need(Need.HUNGER) > 0.25f) {
                c.addNeed(Need.HUNGER, 0.6f); who.addNeed(Need.HUNGER, -0.07f); fed = true
            } else if (world.takeNearest(who.tile, CarryKind.MEAL, 1) > 0) { c.addNeed(Need.HUNGER, 0.75f); fed = true }
            else if (world.takeNearest(who.tile, CarryKind.FOOD, 1) > 0) { c.addNeed(Need.HUNGER, 0.45f); fed = true }
            else if (nursing && mother != null) { c.addNeed(Need.HUNGER, 0.6f); mother.addNeed(Need.HUNGER, -0.07f); fed = true }
        }
        c.setNeed(Need.HYGIENE, 1f)
        c.setNeed(Need.ENERGY, 1f)
        c.addNeed(Need.SOCIAL, 0.5f)
        c.addNeed(Need.FUN, 0.3f)
        c.tendedTick = world.tick
        who.addNeed(Need.SOCIAL, 0.15f)
        who.remember(world, MemoryKind.BABY_WELL, scale = if (fed) 1f else 0.6f)
        who.gainXp(world, Skill.SOCIAL, 0.6f)
        if (!fed && c.need(Need.HUNGER) < 0.45f && world.rng.nextFloat() < 0.5f) world.log("${who.name} could find nothing to feed ${c.name}.", LogKind.BODY)
    }

    /** Is a little one of theirs crying for them? (wakes a sleeping parent) */
    fun babyCalls(world: World, p: Person): Boolean {
        if (p.age < 13) return false
        return world.people.any { c -> c.age < 3 && (c.motherId == p.id || c.fatherId == p.id || c.guardian == p.id + 1) && c.need(Need.HUNGER) < 0.25f &&
            world.tick - c.tendedTick > 90 }
    }

    // ================================================================ grooming

    fun groom(world: World, by: Person, who: Person) {
        val cutHair = who.hair - who.hairWish > max(2.5f, who.hairWish * 0.4f)
        val shave = !who.female && who.age >= 15 && who.beard - who.beardWish > 1f
        if (!cutHair && !shave) return
        if (cutHair) who.hair = max(0.3f, who.hairWish + world.rng.nextFloat() * 1.2f - 0.4f)
        if (shave) who.beard = max(0f, who.beardWish + world.rng.nextFloat() * 0.4f)
        who.lastGroomTick = world.tick
        scissors(world, by)?.let { it.wear += 0.004f }
        val about = if (by === who) -1 else by.id
        if (cutHair) who.remember(world, MemoryKind.FRESH_CUT, about)
        if (shave) who.remember(world, MemoryKind.FRESH_SHAVE, about)
        by.gainXp(world, Skill.TAILORING, 0.4f)
        if (by !== who) { by.addNeed(Need.SOCIAL, 0.12f); who.addNeed(Need.SOCIAL, 0.12f) }
    }

    // ================================================================ every day

    fun daily(world: World) {
        val rng = world.rng
        for (p in ArrayList(world.people)) {
            // Birthdays.
            val years = ((world.tick - p.birthTick) / TICKS_PER_YEAR).toInt()
            while (p.age < years) {
                p.age++
                val before = stageOf(p.age - 1); val now = stageOf(p.age)
                p.remember(world, MemoryKind.BIRTHDAY, what = p.age.toString(), scale = if (p.age % 10 == 0) 1.6f else 1f)
                if (now != before) {
                    p.ageNote = "${now.label} since year ${world.year}"
                    when (now) {
                        LifeStage.TEEN -> { Routines.setup(p); world.chronicle("${p.fullName} turned thirteen.", 1, listOf(p), 8f) }
                        LifeStage.ADULT -> {
                            world.log("${p.name} is a grown ${if (p.female) "woman" else "man"} now.", LogKind.SOCIAL)
                            world.chronicle("${p.fullName} came of age.", 2, listOf(p), 10f)
                            for (o in world.people) if (o.id == p.motherId || o.id == p.fatherId) o.remember(world, MemoryKind.GREW_UP, p.id)
                        }
                        LifeStage.ELDER -> world.chronicle("${p.fullName} turned sixty and became one of the elders.", 1, listOf(p), 8f)
                        else -> {}
                    }
                }
                if (p.age >= 15 && !p.female && p.beard < 0.2f) p.beard = 0.2f
            }
            // The long end of life.
            if (p.age >= 62) {
                val d = p.age - 60
                val risk = d * d / 36000f * (if (p.illness != null) 2f else 1f)
                if (rng.nextFloat() < risk) p.body.die("old age")
            }
        }
        // Couples spend the night together; a woman who is ovulating may conceive.
        Genetics.nightly(world)
        Family.daily(world)
    }
}
