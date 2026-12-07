package com.averythin.world.sim

import java.io.Serializable
import java.util.BitSet
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

enum class ActionType(val label: String, val skill: Skill?) {
    IDLE("Idling", null),
    WANDER("Wandering", null),
    EXPLORE("Exploring", null),
    GO_TO("Walking", null),
    EAT_STORE("Eating", null),
    EAT_BUSH("Eating berries", null),
    SLEEP("Sleeping", null),
    SOCIALIZE("Socializing", Skill.SOCIAL),
    RELAX_FIRE("Relaxing by the fire", null),
    WASH("Washing", null),
    HARVEST("Harvesting berries", Skill.FORAGING),
    CHOP("Chopping wood", Skill.WOODCUTTING),
    MINE("Mining", Skill.MINING),
    DELIVER("Hauling to camp", null),
    SULK("Sulking", null),
    FIGHT("Fighting", Skill.ATHLETICS),
    TREAT("Treating a patient", Skill.MEDICINE),
    BEING_TREATED("Being treated", null),
    DOWNED("Collapsed", null),
    BUILD("Building", Skill.CONSTRUCTION),
    DECONSTRUCT("Taking apart", Skill.CONSTRUCTION),
    HAUL("Hauling", null),
    COOK("Cooking", Skill.COOKING),
    CRAFT("Crafting", Skill.CARPENTRY),       // the real skill comes from the recipe
    SOW("Sowing", Skill.FARMING),
    REAP("Harvesting crops", Skill.FARMING),
    DIG("Digging", Skill.MINING),
    EQUIP("Getting kit", null),
    DECORATE("Decorating", null),
    DRINK("Having a drink", null),
    PLAY("Playing", null),
    FESTIVAL("Celebrating", null),
    INTERACT("Interacting", null),
    INTERACT_ANIMAL("With an animal", null),
    EAT_PACK("Eating", null),
    SMOKE("Having a smoke", null),
    DRINK_WATER("Drinking water", null),
    GROOM("Grooming", null),
    TEND_CHILD("Looking after a child", null),
    LABOUR("In labour", null),
    HUNT("Hunting", Skill.HUNTING),
    BUTCHER("Butchering", Skill.HUNTING),
    FIGHT_BEAST("Fighting a beast", Skill.ATHLETICS),
    TALK("Talking", null),
    ORGANIZE("Organising the stores", null),
    ENFORCE("Keeping the peace", null),
    DETAINED("Held by the sheriff", null),
    THERAPY("Counselling", Skill.SOCIAL),
    HYSTERIA("Hysterical", null),
    PASSED_OUT("Passed out", null),
    RESEARCH("Researching", Skill.SCIENCE),
    CLEAN("Cleaning", null),
    RECOVER("Resting to recover", null),
    CARRY("Carrying the wounded", null),
    HAUL_CORPSE("Moving a body", null),
    INTERVENE("Stepping in to stop a fight", null),
    EVACUATE("Getting out of the smoke", null),
    DIG_GRAVE("Digging a grave", Skill.MINING),
    BURY("Burying the dead", null),
    TEND_GRAVE("Tending a grave", null),
    HAUL_CARCASS("Hauling a carcass", null),
    CARAVAN("Getting the caravan ready", null)
}

class Action(
    val type: ActionType,
    val target: Int = -1,
    val person: Int = -1,
    val ordered: Boolean = false,
    val plan: PlannedProcedure? = null
) : Serializable {
    var stage = 0          // 0 = walking, 1 = doing
    var timer = 0
    var duration = 0
    var dest = -1          // tile we are walking to
    var aux = -1           // secondary tile (a stack to fetch from, a table seat, a storage spot)
    var auxF = 0f
    var recipe = ""        // what is being crafted
    var fetched: IntArray? = null   // materials already taken for a craft job
    var resumed = false    // already picked up any progress left on this job

    companion object { private const val serialVersionUID = 3L }
}

enum class OrderType { MOVE, WORK }

class Order(val type: OrderType, val tile: Int) : Serializable {
    companion object { private const val serialVersionUID = 2L }
}

class Person(
    val id: Int,
    val name: String,
    var age: Int,
    val female: Boolean,
    var personality: Personality,
    val color: Int,
    var skin: Int,
    var x: Float,
    var y: Float
) : Serializable {
    var prevX = x
    var prevY = y
    val needs = FloatArray(Need.values().size) { 0.8f }
    var skills: Array<SkillState> = Array(Skill.values().size) { SkillState(0, 0f, 1f, Passion.NONE) }
    val memories = ArrayList<Memory>()
    val relations = HashMap<Int, Relation>()
    val ambitions = ArrayList<Ambition>()
    val emotions = FloatArray(Emotion.values().size)
    val body = Body()
    val explored = BitSet(TOTAL_TILES)
    var exploredCount = 0
    var exploredThisHour = 0

    var mood = 0f
    var stateLabel = "Calm"
    var thought = ""
    var action: Action? = null
    var order: Order? = null
    var path: IntArray? = null
    var pathPos = 0
    var carry = CarryKind.NONE
    var carryAmount = 0
    var carryQuality = 0.5f
    var asleep = false
    var sleptByFire = false
    var sulking = false
    var lowMoodTicks = 0
    var sulkUntil = 0L                // a sulk ends by this tick whatever the mood
    var sulkCalmUntil = 0L            // no new sulk can start before this tick
    var companyMood = 0f              // what the people around them do to their mood right now
    var hostileUntil = 0L             // looking for trouble until this tick
    var hystericUntil = 0L            // fallen apart until this tick
    var counselledUntil = 0L          // a talk with the therapist makes breakdowns less likely until this tick
    var foodDelivered = 0
    var festivalsAttended = 0
    var packStore: ArrayList<PackStack>? = null   // food and the like carried in the six pack slots
    var theftNoticeTick = 0L
    var theftWhat = ""
    var theftBy = -1
    var socialCooldown = 0
    var lastFightTick = -100000L
    var speech = ""
    var speechUntil = 0L
    /** What the person is visibly doing to someone, shown as a blue *action* bubble. Nullable so old saves load. */
    var emote: String? = null
    var emoteUntil = 0L
    var nextAmbitionTick = 0L
    var failedTargets = HashMap<Int, Long>()
    var lastName = ""
    var figureId = -1
    var caravan = 0                       // id of the caravan they are gathering for or travelling with; 0 = none
    val knows = HashSet<Int>()          // history events this person knows about
    val talks = ArrayList<String>()     // recent conversations, newest last
    var lastHurtBy = -1
    var lastHurtTick = -100000L
    var lastBeast = ""                   // what last mauled them, for the record of their death
    var lastBeastTick = -100000L

    // Belongings and habits
    var stowed: ArrayList<Int>? = null   // ids of owned things put away by hand, not worn or wielded
    val gear = ArrayList<Int>()          // ids of things owned: worn clothes, tools, weapons
    var carryThing = -1                  // a made object being carried
    var carryBody = 0                    // a dead body being carried (person id + 1)
    var carriedBy = 0                    // someone is carrying this person to a bed (their id + 1)
    var deathTick = 0L
    var recoverEnd = 0L
    var stuckHours = 0                  // consecutive hours with no way to reach the camp
    var alcoholHabit = 0f                // 0..1: how much they've come to lean on a drink
    var tobaccoHabit = 0f
    var lastDrink = 0L
    var lastSmoke = 0L
    var tipsyUntil = 0L
    var drinksSinceSleep = 0
    // State of mind and what they put in their bodies (all default to zero, so old saves load)
    var composure = 70f               // the slow meter of a person's state of mind, 0..100; hysteria comes only when it is nearly gone
    var composureInit = false
    // Stage 13: stimulants and calming herbs
    var stim = 0f
    var stimHabit = 0f
    var lastStim = 0L
    var calm = 0f
    var calmHabit = 0f
    var lastCalm = 0L
    var heartStress = 0f
    // Stage 14: what is on their feet
    var lastGrimeTile = -1
    var footDirt = 0f
    var footGore = 0f
    var softWarnedLaud = false
    var hystMode = 0                  // what a breakdown drives them to: 0 flailing about, 1 a binge, 2 murderous rage
    var gut = 0f                      // drink swallowed but not yet in the blood
    var bac = 0f                      // alcohol in the blood, in drinks
    var opioid = 0f                   // laudanum in the blood, in doses
    var opioidHabit = 0f
    var lastDose = 0L
    var liverStress = 0f
    var co = 0f                       // carbon monoxide in the blood, 0..1
    var smellTicks: LongArray? = null  // when each kind of smell was last remarked on
    var carryCarcass: Carcass? = null     // a dead animal being carried to storage
    var chokeTicks = 0                // consecutive checks spent at the edge of suffocation
    var smokeLoad = 0f                // lifetime smoke taken into the lungs, fading very slowly
    var lungStress = 0f
    var cancer = 0f                   // 0 none; grows slowly once begun; death at 1
    var cancerKnown = false
    var hangoverUntil = 0L
    var bingeSince = 0L
    var liverWarned = false
    var coughWarned = false
    var madeCount = 0
    var insul = 0.18f                   // warmth of what they wear, refreshed regularly

    // Life: years, hair, heat and thirst, illness, children
    var birthTick = 0L
    var motherId = -1
    var fatherId = -1
    var hair = 4f                       // cm
    var hairWish = 4f
    var hairColor = 0xFF4A3426.toInt()
    var beard = 0f
    var beardWish = 0f
    var lastGroomTick = 0L
    var hydration = 0.9f
    var sweat = 0f
    var wet = 0f                        // how soaked their clothes are
    var felt = 15f                      // what the air and ground feel like on them right now
    var illness: Illness? = null
    var immuneUntil = 0L
    var pregnancy: Pregnancy? = null
    var lastBirthTick = -1000000L
    var childrenBorn = 0
    var genes: Genes? = null            // fertility, height, eyes and inherited conditions; made on first need so old saves load
    var godparents: ArrayList<Int>? = null   // adults the parents chose to watch over this child
    var guardian = 0                    // who took in an orphan (their id + 1); 0 for none
    var cribId = 0                      // a baby's crib (thing id + 1); 0 for none
    var lastNight = -1000000L           // the last night spent with a partner
    var birthWeight = 3.3f
    var tendedTick = 0L
    var ageNote = ""                    // last milestone, for the Past tab

    // The player's say over their days, and what their body has become
    val routine = Routine()
    val build = Build()

    val stage: LifeStage get() = Life.stageOf(age)

    val fullName: String get() = if (lastName.isEmpty()) name else "$name $lastName"

    val tileX: Int get() = x.toInt().coerceIn(0, MAP_W - 1)
    val tileY: Int get() = y.toInt().coerceIn(0, MAP_H - 1)
    /** Which level this person is on: 0 is the ground, negative is below it, positive above. */
    var z: Int = 0
    val tile: Int get() = idx(tileX, tileY, z)

    // The last blow or shot, kept only so the screen can animate it (not saved).
    @Transient var swingTick: Long = -1000L
    @Transient var swingKind: Int = 0        // 1 punch/kick, 2 swung weapon, 3 spear thrust, 4 bow shot
    @Transient var swingX: Float = 0f        // where it was aimed
    @Transient var swingY: Float = 0f
    @Transient var swingThing: Int = -1      // ThingKind ordinal of the weapon, if any
    fun swing(world: World, kind: Int, tx: Float, ty: Float, thing: ThingKind?) {
        swingTick = world.tick; swingKind = kind; swingX = tx; swingY = ty; swingThing = thing?.ordinal ?: -1
    }
    val pronoun: String get() = if (female) "she" else "he"

    fun need(n: Need): Float = needs[n.ordinal]
    fun setNeed(n: Need, v: Float) { needs[n.ordinal] = clamp(v, 0f, 1f) }
    fun addNeed(n: Need, v: Float) { setNeed(n, needs[n.ordinal] + v) }
    fun skill(s: Skill): SkillState = skills[s.ordinal]
    fun has(q: Quirk) = personality.has(q)

    fun tipsy(world: World): Boolean = world.tick < tipsyUntil

    fun partnerId(): Int = relations.values.firstOrNull { it.partner }?.other ?: -1

    // ---------------------------------------------------------------- memories

    /** Judge an event through this person's personality, then remember it. */
    fun remember(world: World, kind: MemoryKind, about: Int = -1, what: String = "", scale: Float = 1f) {
        val p = personality
        var m = kind.mood * scale
        if (m < 0) {
            m *= 1f + 0.35f * p.neuroticism
            if (has(Quirk.THIN_SKINNED)) m *= 1.4f
            if (has(Quirk.THICK_SKINNED)) m *= 0.6f
            if (kind == MemoryKind.SOAKED && has(Quirk.HATES_RAIN)) m *= 2f
            if (kind == MemoryKind.STORM_SCARE) m *= 1f + 0.5f * p.neuroticism
        } else {
            m *= 1f - 0.15f * p.neuroticism
            if (kind == MemoryKind.SUNRISE || kind == MemoryKind.EXPLORED || kind == MemoryKind.FIRST_SNOW) m *= 1f + 0.4f * p.openness
            if (kind == MemoryKind.ATE_MEAL && has(Quirk.GLUTTON)) m *= 1.8f
        }
        if (kind.social) {
            m *= 1f + 0.3f * p.extraversion
            if (has(Quirk.CHATTERBOX)) m *= 1.3f
            if (has(Quirk.LONER)) m *= 0.7f
        }
        // Stacking: repeated memories of the same kind about the same person count for less.
        val same = memories.filter { it.kind == kind && it.about == about }
        if (same.size >= kind.maxStack) {
            val oldest = same.minByOrNull { it.tick }
            if (oldest != null) memories.remove(oldest)
        }
        val stackFactor = 1f / (1f + 0.5f * same.size.coerceAtMost(kind.maxStack - 1))
        memories.add(Memory(kind, world.tick, m * stackFactor, about, what))

        if (about >= 0 && kind.opinion != 0f) {
            val r = relations[about]
            if (r != null) {
                var o = kind.opinion * scale
                if (o < 0 && has(Quirk.THICK_SKINNED)) o *= 0.6f
                if (o < 0 && has(Quirk.THIN_SKINNED)) o *= 1.3f
                if (o > 0) o *= 1f + 0.2f * p.agreeableness
                r.opinion = clamp(r.opinion + o, -100f, 100f)
            }
        }
    }

    fun memoryText(world: World, m: Memory): String =
        m.kind.fill(m.kind.text, world.nameOf(m.about), m.what)

    // ---------------------------------------------------------------- feelings

    fun updateFeelings(world: World) {
        val now = world.tick
        memories.removeAll { abs(it.current(now)) < 0.25f }
        for (i in emotions.indices) emotions[i] = 0f
        var memMood = 0f
        for (m in memories) {
            val c = m.current(now)
            memMood += c
            if (c > 0) emotions[Emotion.JOY.ordinal] += c
            else emotions[m.kind.emotion.let { if (it == Emotion.JOY) Emotion.SADNESS else it }.ordinal] += -c
        }
        val h = need(Need.HUNGER); val e = need(Need.ENERGY); val s = need(Need.SOCIAL)
        val f = need(Need.FUN); val w = need(Need.WARMTH); val hy = need(Need.HYGIENE)
        if (h < 0.35f) emotions[Emotion.STRESS.ordinal] += (0.35f - h) * 50f
        if (e < 0.25f) emotions[Emotion.STRESS.ordinal] += (0.25f - e) * 40f
        if (s < 0.35f) emotions[Emotion.SADNESS.ordinal] += (0.35f - s) * 35f
        if (f < 0.3f) emotions[Emotion.SADNESS.ordinal] += (0.3f - f) * 25f
        if (w < 0.4f) {
            emotions[Emotion.STRESS.ordinal] += (0.4f - w) * 25f
            emotions[Emotion.SADNESS.ordinal] += (0.4f - w) * 15f
        }
        if (hy < 0.25f) emotions[Emotion.SADNESS.ordinal] += (0.25f - hy) * 15f
        val pain = body.pain
        emotions[Emotion.STRESS.ordinal] += pain * 30f
        if (body.blood < 0.7f) emotions[Emotion.FEAR.ordinal] += (0.7f - body.blood) * 60f
        if (body.missing.any { it.severable }) emotions[Emotion.SADNESS.ordinal] += 3f

        var base = -5f * personality.neuroticism + 3f * personality.extraversion
        if (has(Quirk.SUNNY)) base += 8f
        if (has(Quirk.GLOOMY)) base -= 8f
        var needMood = 0f
        val weights = floatArrayOf(45f, 32f, 22f, 16f, 30f, 10f)
        for (n in Need.values()) {
            val v = need(n)
            if (v < 0.5f) needMood -= (0.5f - v) * 2f * weights[n.ordinal]
        }
        if (needs.all { it > 0.65f }) needMood += 6f
        if (partnerId() >= 0) base += 4f
        needMood -= body.pain * 40f

        // The company they keep: friends lift a mood, enemies and angry people drag it down.
        if (companyMood > 3f) emotions[Emotion.JOY.ordinal] += companyMood
        else if (companyMood < -3f) emotions[Emotion.ANGER.ordinal] += -companyMood * 0.8f
        mood = clamp(base + memMood + needMood + companyMood, -100f, 100f)

        var best = -1
        var bestV = 7f
        for (i in emotions.indices) {
            if (i == Emotion.JOY.ordinal && mood < 0f) continue
            if (emotions[i] > bestV) { bestV = emotions[i]; best = i }
        }
        stateLabel = when {
            body.dead -> "Dead"
            body.downed -> "Collapsed"
            hystericUntil > world.tick -> "Hysterical"
            sulking -> "Sulking"
            hostileUntil > world.tick -> "Hostile"
            asleep -> "Asleep"
            body.pain > 0.45f -> "In agony"
            body.pain > 0.2f -> "In pain"
            best == Emotion.JOY.ordinal -> if (mood > 40) "Cheerful" else "Happy"
            best == Emotion.SADNESS.ordinal -> if (bestV > 25) "Miserable" else "Gloomy"
            best == Emotion.ANGER.ordinal -> if (bestV > 20) "Furious" else "Irritable"
            best == Emotion.FEAR.ordinal -> "Anxious"
            best == Emotion.STRESS.ordinal -> if (bestV > 20) "Frazzled" else "Tense"
            mood > 15 -> "Content"
            mood < -25 -> "Unhappy"
            else -> "Calm"
        }

        // Breakdowns: a long stretch of misery makes them sulk.
        // Only the very bottom of the mood scale (about 0% on the bar) does it; counselling makes it harder.
        val threshold = -92f + 6f * personality.neuroticism - (if (counselledUntil > world.tick) 8f else 0f)
        // A sulk lasts only a few hours; afterwards they are back to normal for a day before another can set in.
        if (age < 10) { sulking = false; lowMoodTicks = 0 }
        else if (!sulking) {
            if (world.tick < sulkCalmUntil) lowMoodTicks = 0
            else if (mood < threshold) lowMoodTicks += 10 else lowMoodTicks = max(0, lowMoodTicks - 20)
            if (lowMoodTicks > 120) {
                sulking = true
                sulkUntil = world.tick + (3L + (id % 3)).toLong() * TICKS_PER_HOUR
                world.log("$name has had enough and is sulking.", LogKind.SOCIAL)
                world.chronicle("$name, worn down by misery, withdrew from everyone for a while.", 1, listOf(this), 6f)
                world.cancelAction(this)
            }
        } else if (mood > -65f) {
            sulking = false
            lowMoodTicks = 0
            world.log("$name is feeling better and stops sulking.")
        } else if (world.tick >= sulkUntil) {
            sulking = false
            lowMoodTicks = 0
            sulkCalmUntil = world.tick + TICKS_PER_DAY.toLong()
            world.log("$name has sulked enough and gets back to things.")
        }
    }

    // ---------------------------------------------------------------- skills

    fun learnRate(s: Skill): Float {
        val st = skill(s)
        var r = st.talent * st.passion.learn * (1f + 0.15f * personality.openness)
        if (has(Quirk.QUICK_LEARNER)) r *= 1.5f
        r *= clamp(1f + mood / 250f, 0.6f, 1.25f)
        return r
    }

    fun gainXp(world: World, s: Skill, amount: Float) {
        val st = skill(s)
        if (st.level >= 20) return
        st.xp += amount * learnRate(s)
        while (st.xp >= st.xpToNext() && st.level < 20) {
            st.xp -= st.xpToNext()
            st.level++
            if (st.level == 1) {
                remember(world, MemoryKind.LEARNED_BASICS, what = s.label.lowercase())
                world.log("$name learned the basics of ${s.label.lowercase()}.")
            } else {
                remember(world, MemoryKind.LEVEL_UP, what = s.label.lowercase())
                if (st.level % 2 == 0 || st.level >= 8) world.log("$name reached ${s.label} ${st.level}.", LogKind.WORK)
                if (st.level == 10) world.chronicle("$name mastered ${s.label.lowercase()}.", 2, listOf(this), 6f)
            }
        }
    }

    // ---------------------------------------------------------------- desires

    fun updateAmbitions(world: World) {
        for (a in ambitions) {
            if (a.done) continue
            a.progress = when (a.kind) {
                AmbitionKind.MASTER_SKILL -> skill(a.skill ?: Skill.FORAGING).level.toFloat() / a.target
                AmbitionKind.MAKE_FRIENDS -> relations.values.count { it.isFriend }.toFloat() / a.target
                AmbitionKind.FIND_LOVE -> if (partnerId() >= 0) 1f else
                    (relations.values.maxOfOrNull { if (it.chemistry > 0.5f) it.opinion / 100f else 0f } ?: 0f) * 0.8f
                AmbitionKind.BE_LIKED -> {
                    val ops = world.people.filter { it.id != id }.mapNotNull { it.relations[id]?.opinion }
                    if (ops.isEmpty()) 0f else ops.average().toFloat() / a.target
                }
                AmbitionKind.EXPLORE -> exploredCount * 100f / world.passableCount / a.target
                AmbitionKind.PROVIDE -> foodDelivered.toFloat() / a.target
                AmbitionKind.OWN_ROOM -> {
                    val bed = world.bedOf(this)
                    val room = if (bed >= 0) world.roomAt(bed) else null
                    when { room != null && room.beds == 1 -> 1f; room != null -> 0.6f; bed >= 0 -> 0.3f; else -> 0f }
                }
            }.coerceIn(0f, 1f)
            if (a.progress >= 1f) {
                a.done = true
                remember(world, MemoryKind.AMBITION_DONE, what = a.describe().lowercase())
                world.log("$name achieved a life goal: ${a.describe().lowercase()}!", LogKind.SOCIAL)
                world.chronicle("$name achieved a life goal: ${a.describe().replaceFirstChar { it.lowercase() }}.", 2, listOf(this), 6f)
                nextAmbitionTick = world.tick + TICKS_PER_DAY
            }
        }
        if (ambitions.none { !it.done } && world.tick >= nextAmbitionTick) {
            val a = world.rollAmbition(this)
            if (a != null) {
                ambitions.add(a)
                world.log("$name has a new dream: ${a.describe().lowercase()}.")
            }
        }
        while (ambitions.size > 6) ambitions.removeAt(ambitions.indexOfFirst { it.done }.coerceAtLeast(0))
    }

    fun activeAmbition(kind: AmbitionKind): Ambition? = ambitions.firstOrNull { !it.done && it.kind == kind }

    /** Short-term wants, in plain words, strongest first. */
    fun wants(world: World): List<String> {
        val out = ArrayList<Pair<Float, String>>()
        if (need(Need.HUNGER) < 0.45f) out.add((1 - need(Need.HUNGER)) to "Wants something to eat")
        if (need(Need.ENERGY) < 0.35f) out.add((1 - need(Need.ENERGY)) to "Wants to sleep")
        if (need(Need.SOCIAL) < 0.5f) {
            val fav = favourite(world)
            out.add((1 - need(Need.SOCIAL)) to if (fav != null) "Wants to talk to ${fav.name}" else "Wants some company")
        }
        if (need(Need.WARMTH) < 0.5f) out.add((1 - need(Need.WARMTH)) to "Wants to sit by the fire")
        if (need(Need.FUN) < 0.45f) out.add((1 - need(Need.FUN)) to
            if (personality.openness > 0.2f) "Wants to see somewhere new" else "Wants to relax")
        if (need(Need.HYGIENE) < 0.35f) out.add((1 - need(Need.HYGIENE)) to "Wants to wash")
        if (world.bedOf(this) < 0) out.add(0.3f to "Wants a bed of their own")
        if (world.meals == 0 && world.tiles.any { it.structure == Structure.STOVE }) out.add(0.25f to "Wants a cooked meal")
        val crush = relations.values.filter { !it.partner && it.label() == "Crush" }.maxByOrNull { it.opinion }
        if (crush != null && partnerId() < 0) out.add(0.4f to "Wants to be closer to ${world.nameOf(crush.other)}")
        for (s in Skill.values()) if (skill(s).passion == Passion.PASSIONATE && s != Skill.ATHLETICS && s != Skill.SOCIAL)
            out.add(0.2f to "Wants to spend time ${verbFor(s)}")
        return out.sortedByDescending { it.first }.map { it.second }
    }

    fun favourite(world: World): Person? = relations.values
        .filter { it.opinion > 0 }
        .maxByOrNull { it.opinion + it.familiarity * 30 + if (it.partner) 50 else 0 }
        ?.let { world.person(it.other) }

    fun updateThought(world: World) {
        val c = ArrayList<Pair<Float, String>>()
        if (sulking) c.add(100f to "Leave me alone.")
        if (asleep) { thought = "Zzz…"; return }
        if (body.downed) { thought = if (body.blood < 0.6f) "Everything's going dark…" else "I can't get up…"; return }
        if (body.pain > 0.3f) c.add(90f to "It hurts so much.")
        if (body.bleedingPerHour() > 0.01f) c.add(85f to "I'm bleeding. Someone help me.")
        if (need(Need.HUNGER) < 0.25f) c.add(80f to "I'm so hungry…")
        if (need(Need.ENERGY) < 0.2f) c.add(70f to "I can barely keep my eyes open.")
        if (need(Need.WARMTH) < 0.3f) c.add(70f to "Brr… I'm freezing.")
        if (need(Need.SOCIAL) < 0.25f) c.add(50f to "I could really use some company.")
        if (need(Need.FUN) < 0.25f) c.add(45f to "I'm bored out of my mind.")
        if (need(Need.HYGIENE) < 0.2f) c.add(30f to "I need a wash.")
        val strongest = memories.maxByOrNull { abs(it.current(world.tick)) }
        if (strongest != null) {
            val v = abs(strongest.current(world.tick))
            c.add(v * 4f to strongest.kind.fill(strongest.kind.thought, world.nameOf(strongest.about), strongest.what))
        }
        val crush = relations.values.firstOrNull { !it.partner && it.label() == "Crush" }
        if (crush != null) c.add(22f to "I can't stop thinking about ${world.nameOf(crush.other)}.")
        val p = partnerId()
        if (p >= 0) c.add(14f to "I'm lucky to have ${world.nameOf(p)}.")
        val amb = ambitions.firstOrNull { !it.done }
        if (amb != null) c.add(12f to "One day I'll ${amb.describe().replaceFirstChar { it.lowercase() }}.")
        val sk = actionSkill()
        if (sk != null && sk != Skill.SOCIAL && skill(sk).passion == Passion.PASSIONATE)
            c.add(18f to "I love ${verbFor(sk)}.")
        routineThoughts(world, c)
        if (c.isEmpty()) c.add(1f to if (mood > 10) "Life's not bad out here." else "Just getting by.")
        // Small random wobble so the inner voice doesn't sit on one line forever.
        thought = c.maxByOrNull { it.first * (0.8f + world.rng.nextFloat() * 0.4f) }!!.second
    }

    /** Thoughts that come from what they are doing, what they were told to do, and the shape they are in. */
    private fun routineThoughts(world: World, c: ArrayList<Pair<Float, String>>) {
        val a = action
        if (routine.forced >= 0 && a != null && WorkType.of(a.type) == routine.forcedType)
            c.add(60f to "I'm being made to do this. Nobody asked me.")
        val slot = routine.slot(world.hour)
        if (slot == Duty.SLEEP && !asleep && need(Need.ENERGY) < 0.8f) c.add(16f to "I should be in bed by now.")
        if (slot == Duty.FREE && a != null && WorkType.of(a.type) != null) c.add(14f to "I was meant to have this hour to myself.")
        when (a?.type) {
            ActionType.CHOP -> c.add(16f to if (world.wood < 6) "We're running low on wood." else if (!world.fireLit) "The fire needs feeding." else "Another tree down.")
            ActionType.HARVEST -> c.add(14f to if (world.food < world.people.size * 2) "There's not much food stored." else "These bushes are heavy with berries.")
            ActionType.MINE -> c.add(14f to "Stone is a good honest living.")
            ActionType.BUILD -> c.add(14f to "Piece by piece, it's coming together.")
            ActionType.COOK -> c.add(14f to "A hot meal makes all the difference.")
            ActionType.HUNT -> c.add(18f to "Quiet now. Don't spook it.")
            ActionType.BUTCHER -> c.add(14f to "Waste nothing: the hide, the meat, all of it.")
            ActionType.CRAFT -> c.add(14f to "Get the shape right and the rest follows.")
            ActionType.HAUL, ActionType.DELIVER -> c.add(10f to "Heavy, but it all has to go somewhere.")
            ActionType.SOW, ActionType.REAP -> c.add(14f to "The field will feed us if the weather holds.")
            else -> {}
        }
        if (age >= 13) {
            val b = build
            val recent = world.tick - b.labelTick < 6L * TICKS_PER_DAY && b.labelTick > 0L
            if (recent) when (b.label) {
                "Fat" -> c.add(22f to "My clothes feel tight. I've been eating well.")
                "Skinny" -> c.add(22f to "I'm all bones. I need to eat more.")
                "Muscular" -> c.add(20f to "All this work has made me strong.")
                "Stocky" -> c.add(16f to "I've filled out. Solid, at least.")
            }
        }
    }

    fun say(world: World, text: String, ticks: Int = 40) {
        speech = text
        speechUntil = world.tick + ticks
    }

    /** Show an action bubble: the text is drawn as *text* in white on blue. */
    fun emote(world: World, text: String?, ticks: Int = 60) {
        if (text.isNullOrEmpty()) return
        emote = text
        emoteUntil = world.tick + ticks
    }

    fun addTalk(line: String) {
        talks.add(line)
        while (talks.size > 40) talks.removeAt(0)
    }

    /** The skill their current action uses (crafting depends on the recipe). */
    fun actionSkill(): Skill? {
        val a = action ?: return null
        return if (a.type == ActionType.CRAFT) Recipes.get(a.recipe)?.skill else a.type.skill
    }

    companion object {
        private const val serialVersionUID = 7L
        fun verbFor(s: Skill): String = when (s) {
            Skill.FARMING -> "farming"
            Skill.SMITHING -> "smithing"
            Skill.CARPENTRY -> "carpentry"
            Skill.TAILORING -> "sewing and weaving"
            Skill.BREWING -> "brewing and curing"
            Skill.GLASSWORK -> "working glass"
            Skill.HUNTING -> "hunting"
            Skill.FORAGING -> "foraging"
            Skill.WOODCUTTING -> "cutting wood"
            Skill.MINING -> "mining"
            Skill.SOCIAL -> "talking with people"
            Skill.ATHLETICS -> "moving around"
            Skill.MEDICINE -> "healing people"
            Skill.CONSTRUCTION -> "building things"
            Skill.COOKING -> "cooking"
            Skill.SCIENCE -> "studying and experimenting"
        }
    }

    /** Old saves hold fewer skills: grow the list to fit. */
    private fun readObject(inp: java.io.ObjectInputStream) {
        inp.defaultReadObject()
        val n = Skill.values().size
        if (skills.size < n) skills = Array(n) { if (it < skills.size) skills[it] else SkillState(0, 0f, 1f, Passion.NONE) }
    }
}

@Suppress("unused")
private fun minOf3(a: Int, b: Int, c: Int) = min(a, min(b, c))
