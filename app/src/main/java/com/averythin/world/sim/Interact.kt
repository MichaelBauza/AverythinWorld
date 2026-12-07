package com.averythin.world.sim

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** Things one person can do with or to another. Some come up by themselves; the player can also ask for any of them. */
enum class PersonAct(val label: String, val kind: Social.Kind? = null) {
    CHAT("Chat", Social.Kind.CHAT),
    JOKE("Tell a joke", Social.Kind.JOKE),
    DEEP("Have a deep talk", Social.Kind.DEEP_TALK),
    COMPLIMENT("Pay a compliment", Social.Kind.COMPLIMENT),
    COMFORT("Comfort", Social.Kind.COMFORT),
    FLIRT("Flirt", Social.Kind.FLIRT),
    HUG("Hug"),
    SHARE_FOOD("Share food"),
    GIFT("Give a gift"),
    TRADE("Trade items"),
    APOLOGISE("Apologise"),
    WRESTLE("Wrestle for fun"),
    PRANK("Play a prank"),
    INSULT("Insult", Social.Kind.INSULT),
    STEAL("Steal something"),
    FIGHT("Start a fight"),
    CALM("Calm down"),
    CHEER("Cheer up");
}

enum class AnimalAct(val label: String) {
    PET("Pet"), FEED("Feed"), PLAY("Play with"), SHOO("Shoo away")
}

object Interact {
    private val petNames = listOf("Biscuit", "Moss", "Pip", "Juniper", "Bramble", "Nettle", "Clover", "Rook", "Sorrel", "Tansy", "Fern", "Barley", "Sprout", "Ember", "Flint", "Hazel")

    // ------------------------------------------------------------ people and people

    private fun hasFood(p: Person) = Inventory.count(p, CarryKind.MEAL) + Inventory.count(p, CarryKind.FOOD) > 0

    /** Why [act] cannot happen right now (null when it can). */
    fun blocker(world: World, a: Person, b: Person, act: PersonAct): String? {
        if (b.body.dead) return "is gone"
        return when (act) {
            PersonAct.SHARE_FOOD -> when {
                !hasFood(a) -> "has no food to share"
                b.need(Need.HUNGER) > 0.85f && Inventory.free(world, b) <= 0 -> "${b.name} is full and has no room to carry it"
                else -> null
            }
            PersonAct.GIFT -> if (Inventory.spare(world, a).isEmpty()) "has nothing spare to give" else null
            PersonAct.TRADE -> when {
                Inventory.spare(world, a).isEmpty() -> "has nothing spare to trade"
                Inventory.spare(world, b).isEmpty() -> "${b.name} has nothing spare to trade"
                else -> null
            }
            PersonAct.STEAL -> if (loot(world, b) == null) "finds nothing worth taking on ${b.name}" else if (Inventory.free(world, a) <= 0 && loot(world, b)?.first != null && false) "has no room" else null
            PersonAct.WRESTLE -> if (a.age < 6 || b.age < 6 || a.body.moving < 0.6f || b.body.moving < 0.6f || a.pregnancy != null || b.pregnancy != null) "is not up to it" else null
            PersonAct.PRANK -> if (a.age < 7) "is too young for pranks" else null
            PersonAct.CALM -> if (b.emotions[Emotion.ANGER.ordinal] < 12f && !Bonds.hostile(world, b) && !Bonds.hysteric(world, b) && b.emotions[Emotion.STRESS.ordinal] < 20f) "sees nothing to calm ${b.name} about" else null
            PersonAct.CHEER -> if (b.mood > 15f && b.emotions[Emotion.SADNESS.ordinal] < 10f) "finds ${b.name} already in good spirits" else null
            else -> null
        }
    }

    /** What could be lifted off [b]: a thing or a food stack, the most valuable first. */
    private fun loot(world: World, b: Person): Pair<Thing?, PackStack?>? {
        val th = Inventory.spare(world, b).maxByOrNull { it.value }
        val st = Inventory.pack(b).maxByOrNull { it.kind.value * it.count }
        val tv = th?.value?.toFloat() ?: 0f
        val sv = st?.let { it.kind.value * min(it.count, 2).toFloat() } ?: 0f
        return when {
            th == null && st == null -> null
            tv >= sv -> th to null
            else -> null to st
        }
    }

    private fun pos(p: Person) = if (p.female) "her" else "his"

    /** Do it. Returns true when something happened (so the caller sets cooldowns). */
    fun perform(world: World, a: Person, b: Person, act: PersonAct): Boolean {
        val rng = world.rng
        val rab = a.relations[b.id] ?: return false
        val rba = b.relations[a.id] ?: return false
        val why = blocker(world, a, b, act)
        if (why != null) { a.say(world, "Can't"); if (a.action?.ordered == true) world.log("${a.name} $why."); return false }
        a.addNeed(Need.SOCIAL, 0.05f); b.addNeed(Need.SOCIAL, 0.04f)
        val kind = act.kind
        if (kind != null) { Social.interact(world, a, b, kind); return true }
        val sk = a.skill(Skill.SOCIAL).level
        a.emote(world, when (act) {
            PersonAct.HUG -> "hugs ${b.name}"
            PersonAct.SHARE_FOOD -> "shares food with ${b.name}"
            PersonAct.GIFT -> "gives ${b.name} a gift"
            PersonAct.TRADE -> "offers ${b.name} a trade"
            PersonAct.APOLOGISE -> "apologises to ${b.name}"
            PersonAct.WRESTLE -> "wrestles ${b.name}"
            PersonAct.PRANK -> "plays a prank on ${b.name}"
            PersonAct.FIGHT -> "squares up to ${b.name}"
            else -> null
        })
        if (act == PersonAct.WRESTLE) b.emote(world, "wrestles ${a.name}")
        when (act) {
            PersonAct.HUG -> {
                val ok = rng.nextFloat() < clampf(0.5f + 0.006f * rba.opinion + (if (rba.partner) 0.25f else 0f) + b.mood / 400f, 0.1f, 0.97f)
                a.say(world, "Come here"); 
                if (ok) {
                    val sad = b.emotions[Emotion.SADNESS.ordinal] > 10f
                    a.remember(world, MemoryKind.HUGGED, b.id, scale = 0.8f); b.remember(world, MemoryKind.HUGGED, a.id, scale = if (sad) 1.5f else 1f)
                    a.addNeed(Need.SOCIAL, 0.14f); b.addNeed(Need.SOCIAL, 0.16f)
                    world.log("${a.name} hugged ${b.name}.", LogKind.SOCIAL)
                } else { a.remember(world, MemoryKind.REBUFFED, b.id); world.log("${b.name} wasn't in the mood for a hug from ${a.name}.", LogKind.SOCIAL) }
            }
            PersonAct.SHARE_FOOD -> {
                val kind2 = if (Inventory.count(a, CarryKind.FOOD) > 0 && (Inventory.count(a, CarryKind.MEAL) == 0 || b.need(Need.HUNGER) > 0.5f)) CarryKind.FOOD else CarryKind.MEAL
                val (n, q) = Inventory.take(a, kind2, 1)
                if (n == 0) return false
                if (b.need(Need.HUNGER) < 0.7f) {
                    val h0 = b.need(Need.HUNGER)
                    b.addNeed(Need.HUNGER, if (kind2 == CarryKind.MEAL) 0.8f else 0.5f)
                    Physique.ate(b, if (kind2 == CarryKind.MEAL) Physique.MEAL else Physique.BERRY, b.need(Need.HUNGER) - h0, q)
                } else if (Inventory.add(world, b, kind2, 1, q) == 0) { Inventory.add(world, a, kind2, 1, q); return false }
                b.remember(world, MemoryKind.SHARED_FOOD, a.id, scale = 0.8f + (1f - b.need(Need.HUNGER).coerceIn(0f, 1f)))
                a.remember(world, MemoryKind.GAVE_FOOD, b.id)
                world.log("${a.name} shared ${if (kind2 == CarryKind.MEAL) "a meal" else "some food"} with ${b.name}.", LogKind.SOCIAL)
            }
            PersonAct.GIFT -> {
                val t = pickGift(world, a, b) ?: return false
                if (rba.opinion < -25) { a.remember(world, MemoryKind.REBUFFED, b.id); world.log("${b.name} refused a gift from ${a.name}.", LogKind.SOCIAL); return true }
                giveThing(world, a, b, t)
                val sc = 0.6f + min(1f, t.value / 60f)
                b.remember(world, MemoryKind.GOT_GIFT, a.id, what = t.indefinite(), scale = sc)
                a.remember(world, MemoryKind.GAVE_GIFT, b.id, what = t.indefinite())
                a.say(world, "For you"); b.say(world, "Thank you!")
                world.log("${a.name} gave ${b.name} ${t.indefinite()}.", LogKind.SOCIAL)
            }
            PersonAct.TRADE -> {
                var best: Pair<Thing, Thing>? = null; var bd = 1e9f
                for (x in Inventory.spare(world, a)) for (y in Inventory.spare(world, b)) {
                    val d = Math.abs(x.value - y.value).toFloat() / max(1, max(x.value, y.value))
                    if (d < bd) { bd = d; best = x to y }
                }
                val (x, y) = best ?: return false
                if (bd > 0.45f || rba.opinion < -10 || rab.opinion < -10) { a.say(world, "No deal"); world.log("${a.name} and ${b.name} could not agree on a trade.", LogKind.SOCIAL); return true }
                a.gear.remove(x.id); b.gear.remove(y.id)
                a.gear.add(y.id); b.gear.add(x.id); x.owner = b.id; y.owner = a.id
                a.remember(world, MemoryKind.TRADED, b.id); b.remember(world, MemoryKind.TRADED, a.id)
                Inventory.enforce(world, a); Inventory.enforce(world, b)
                world.log("${a.name} traded ${x.indefinite()} to ${b.name} for ${y.indefinite()}.", LogKind.SOCIAL)
            }
            PersonAct.APOLOGISE -> {
                val ok = rng.nextFloat() < clampf(0.55f + 0.25f * b.personality.agreeableness + 0.02f * sk + 0.003f * rba.opinion, 0.15f, 0.95f)
                a.say(world, "I'm sorry")
                if (ok) { b.remember(world, MemoryKind.APOLOGISED, a.id); world.log("${a.name} apologised to ${b.name}, who accepted.", LogKind.SOCIAL) }
                else { a.remember(world, MemoryKind.REBUFFED, b.id); world.log("${b.name} would not hear ${a.name}'s apology.", LogKind.SOCIAL) }
            }
            PersonAct.WRESTLE -> {
                a.say(world, "Come on!"); b.say(world, "You're on!")
                a.addNeed(Need.FUN, 0.1f); b.addNeed(Need.FUN, 0.1f)
                a.remember(world, MemoryKind.ROUGHHOUSED, b.id); b.remember(world, MemoryKind.ROUGHHOUSED, a.id)
                var line = "${a.name} and ${b.name} wrestled for fun."
                if (rng.nextFloat() < 0.14f) {
                    val loser = if (rng.nextBoolean()) a else b
                    val res = loser.body.hit(rng, InjuryType.BRUISE, 1.5f + rng.nextFloat() * 2.5f, "a friendly wrestle")
                    line += " ${loser.name} ${res.text.replace("their", pos(loser))}."
                    loser.body.recompute()
                }
                world.log(line, LogKind.SOCIAL)
            }
            PersonAct.PRANK -> {
                val laugh = rng.nextFloat() < clampf(0.35f + 0.25f * b.personality.agreeableness + 0.004f * rba.opinion + (if (b.has(Quirk.SUNNY)) 0.12f else 0f) - (if (b.has(Quirk.THIN_SKINNED)) 0.15f else 0f), 0.05f, 0.9f)
                a.remember(world, MemoryKind.PLAYED_PRANK, b.id)
                if (laugh) {
                    b.remember(world, MemoryKind.PRANK_LAUGHED, a.id); b.say(world, "Ha! Got me!")
                    world.log("${a.name} pranked ${b.name}, who laughed it off.", LogKind.SOCIAL)
                } else {
                    b.remember(world, MemoryKind.PRANK_ANGRY, a.id); b.say(world, "Not funny!")
                    world.log("${a.name} pranked ${b.name}, who was not amused.", LogKind.SOCIAL)
                    if (b.emotions[Emotion.ANGER.ordinal] > 12f && rng.nextInt(3) == 0) Social.startFight(world, b, a, "a prank")
                }
            }
            PersonAct.STEAL -> steal(world, a, b)
            PersonAct.CALM -> {
                val th = Roles.isTherapist(world, a)
                val rage = (b.emotions[Emotion.ANGER.ordinal] / 60f).coerceAtMost(1f)
                val ch = clampf(0.4f + 0.04f * sk + 0.003f * rba.opinion + 0.15f * a.personality.agreeableness + (if (th) 0.15f else 0f) - 0.25f * rage, 0.1f, 0.95f)
                a.say(world, "Easy now")
                if (rng.nextFloat() < ch) {
                    Bonds.soothe(b, Emotion.ANGER, 0.3f); Bonds.soothe(b, Emotion.STRESS, 0.6f); Bonds.soothe(b, Emotion.FEAR, 0.7f)
                    b.hostileUntil = 0L
                    if (Bonds.hysteric(world, b) && rng.nextFloat() < 0.25f + (if (th) 0.3f else 0f)) Bonds.recover(world, b)
                    b.remember(world, MemoryKind.CALMED_BY, a.id); a.remember(world, MemoryKind.CALMED_SOMEONE, b.id)
                    a.gainXp(world, Skill.SOCIAL, 14f)
                    world.log("${a.name} talked ${b.name} down.", LogKind.SOCIAL)
                } else {
                    a.remember(world, MemoryKind.BRUSHED_OFF, b.id)
                    world.log("${b.name} would not be calmed by ${a.name}.", LogKind.SOCIAL)
                }
            }
            PersonAct.CHEER -> {
                val ch = clampf(0.45f + 0.04f * sk + 0.003f * rba.opinion + 0.12f * a.personality.agreeableness + 0.1f * a.personality.extraversion + (if (Roles.isTherapist(world, a)) 0.1f else 0f), 0.15f, 0.95f)
                a.say(world, "Hey, come on")
                if (rng.nextFloat() < ch) {
                    Bonds.soothe(b, Emotion.SADNESS, 0.5f)
                    b.addNeed(Need.FUN, 0.1f); b.addNeed(Need.SOCIAL, 0.1f)
                    b.remember(world, MemoryKind.CHEERED_BY, a.id); a.remember(world, MemoryKind.CHEERED_SOMEONE, b.id)
                    a.gainXp(world, Skill.SOCIAL, 12f)
                    world.log("${a.name} cheered ${b.name} up.", LogKind.SOCIAL)
                } else {
                    a.remember(world, MemoryKind.BRUSHED_OFF, b.id)
                    world.log("${a.name} could not lift ${b.name}'s mood.", LogKind.SOCIAL)
                }
            }
            PersonAct.FIGHT -> { a.say(world, "Come here!"); Social.startFight(world, a, b, "picked a fight"); world.log("${a.name} picked a fight with ${b.name}.", LogKind.COMBAT) }
            else -> {}
        }
        rab.familiarity = clampf(rab.familiarity + 0.02f, 0f, 1f); rba.familiarity = clampf(rba.familiarity + 0.02f, 0f, 1f)
        return true
    }

    private fun clampf(v: Float, lo: Float, hi: Float) = max(lo, min(hi, v))

    /** The best thing [a] has to give [b]: what [b] would wear or enjoy, else the nicest spare. */
    private fun pickGift(world: World, a: Person, b: Person): Thing? {
        val spare = Inventory.spare(world, a)
        fun fit(t: Thing): Float {
            val k = t.kind
            var v = t.value.toFloat() * 0.1f
            if (k.slot != null && (k.cat == ThingCat.CLOTHING || k.cat == ThingCat.JEWELRY) && Gear.worn(world, b, k.slot) == null) v += 12f
            if (k.cat == ThingCat.TOY && b.age < 14) v += 8f
            if (k.cat == ThingCat.TOY && b.age >= k.minAge && k.music) v += 3f * max(0f, b.personality.openness)
            if (k.cat == ThingCat.JEWELRY) v += 5f * (1f + b.personality.extraversion)
            return v
        }
        return spare.maxByOrNull { fit(it) }
    }

    fun giveThing(world: World, from: Person, to: Person, t: Thing) {
        from.gear.remove(t.id)
        to.gear.add(t.id); t.owner = to.id; t.tile = -1
        Inventory.enforce(world, to)
    }

    fun canRob(world: World, b: Person): Boolean = loot(world, b) != null

    /** A friend's betrayal: steal from them. True when they were caught at it. */
    fun robFriend(world: World, a: Person, b: Person): Boolean = steal(world, a, b)

    private fun steal(world: World, a: Person, b: Person): Boolean {
        val rng = world.rng
        val (th, st) = loot(world, b) ?: return false
        val aware = if (b.asleep) 0.12f else 0.45f + 0.1f * b.personality.conscientiousness
        val clever = 0.06f * a.skill(Skill.SOCIAL).level + 0.1f * (1f - a.personality.conscientiousness)
        val caught = rng.nextFloat() < clampf(aware - clever, 0.05f, 0.85f)
        val what = th?.indefinite() ?: "some ${st!!.kind.label}"
        if (caught) {
            b.remember(world, MemoryKind.STOLEN_FROM, a.id)
            a.remember(world, MemoryKind.CAUGHT_THIEVING, b.id)
            a.say(world, "…"); b.say(world, "Hey! Thief!")
            b.emote(world, "catches ${a.name} stealing")
            val line = "${b.name} caught ${a.name} trying to steal ${what}."
            world.log(line, LogKind.SOCIAL)
            world.chronicle(line, 2, listOf(a, b), 6f)
            Roles.reportTheft(world, a, b, what, th?.id ?: -1, true)
            if (b.age >= 13 && !b.asleep && (b.emotions[Emotion.ANGER.ordinal] > 8f || rng.nextInt(3) == 0)) Social.startFight(world, b, a, "theft")
            return true
        }
        if (th != null) {
            if (Inventory.free(world, a) <= 0 && !Inventory.canTake(world, a, th)) return false
            giveThing(world, b, a, th)
        } else if (st != null) {
            val (n, q) = Inventory.take(b, st.kind, min(2, st.count))
            if (Inventory.add(world, a, st.kind, n, q) < n) world.dropNear(a.tile, st.kind, n, q)
        }
        a.say(world, "…")
        b.theftWhat = if (th != null) th.name else st!!.kind.label; b.theftNoticeTick = world.tick + 120 + rng.nextInt(700); b.theftBy = -1
        world.log("${a.name} stole ${what} from ${b.name} without being seen.", LogKind.SOCIAL)
        Roles.reportTheft(world, a, b, what, th?.id ?: -1, false)
        return false
    }

    /** A theft nobody saw is found out later: the loser notices something gone. */
    fun noticeTheft(world: World, p: Person) {
        if (p.theftNoticeTick <= 0L || world.tick < p.theftNoticeTick) return
        p.remember(world, MemoryKind.MISSING_ITEM, what = p.theftWhat)
        world.log("${p.name} found ${pos(p)} ${p.theftWhat} missing.", LogKind.SOCIAL)
        Roles.theftNoticed(world, p)
        p.theftNoticeTick = 0L
    }

    /** Extra things that come up in an ordinary meeting. Returns true if one happened. */
    fun spontaneous(world: World, a: Person, b: Person): Boolean {
        if (world.rng.nextFloat() > 0.42f) return false
        val rab = a.relations[b.id] ?: return false
        val rba = b.relations[a.id] ?: return false
        val pa = a.personality
        val opts = ArrayList<Pair<Float, PersonAct>>()
        if (rab.opinion > 15) opts.add((2.5f + (if (rab.partner) 4f else 0f) + (if (b.emotions[Emotion.SADNESS.ordinal] > 10f) 6f else 0f)) to PersonAct.HUG)
        if (hasFood(a) && b.need(Need.HUNGER) < 0.55f && rab.opinion > -10) opts.add((8f + 20f * (0.55f - b.need(Need.HUNGER))) to PersonAct.SHARE_FOOD)
        if (rab.opinion > 25 && rab.familiarity > 0.3f && Inventory.spare(world, a).isNotEmpty()) opts.add((1.5f + 2f * max(0f, pa.agreeableness) + (if (a.has(Quirk.KIND)) 2f else 0f)) to PersonAct.GIFT)
        if (rab.opinion > -5 && rba.opinion > -5 && Inventory.spare(world, a).isNotEmpty() && Inventory.spare(world, b).isNotEmpty()) opts.add(1.5f to PersonAct.TRADE)
        if (rab.opinion < 5 && a.memories.any { it.kind == MemoryKind.ARGUED && it.about == b.id }) opts.add((5f + 4f * max(0f, pa.agreeableness)) to PersonAct.APOLOGISE)
        if (rab.opinion > 20 && a.age in 6..45 && b.age in 6..45 && a.body.moving > 0.6f && b.body.moving > 0.6f && a.pregnancy == null && b.pregnancy == null)
            opts.add((1.5f + (if (a.age < 14) 3f else 0f) + 0.1f * a.skill(Skill.ATHLETICS).level) to PersonAct.WRESTLE)
        if (a.age >= 7 && rab.opinion > 0 && (pa.extraversion > 0.2f || a.age < 16)) opts.add((1f + max(0f, pa.openness)) to PersonAct.PRANK)
        val thief = (pa.agreeableness < -0.25f && pa.conscientiousness < -0.1f) || (a.has(Quirk.ABRASIVE) && a.need(Need.HUNGER) < 0.4f)
        if (thief && rab.opinion < 40 && loot(world, b) != null) opts.add(0.9f * (1f - 0.7f * Roles.lawLevel(world)) to PersonAct.STEAL)
        if (opts.isEmpty()) return false
        var roll = world.rng.nextFloat() * opts.sumOf { it.first.toDouble() }.toFloat()
        var pick = opts.last().second
        for (o in opts) { roll -= o.first; if (roll <= 0f) { pick = o.second; break } }
        val done = perform(world, a, b, pick)
        if (done) {
            a.socialCooldown = 80 + world.rng.nextInt(80); b.socialCooldown = 60 + world.rng.nextInt(60)
            a.gainXp(world, Skill.SOCIAL, 8f)
        }
        return done
    }

    // ------------------------------------------------------------ the AI action for a person act

    /** Walk to the other person and do it (an order, or an urge). */
    fun act(world: World, p: Person, a: Action) {
        val t = world.person(a.person)
        if (t == null || t.asleep || t.body.downed || t.action?.type == ActionType.FIGHT || ++a.timer > 500) { world.cancelAction(p); return }
        if (Social.dist(p, t) < Social.TALK_RANGE) {
            val act = PersonAct.values().getOrNull(a.aux)
            val done = act != null && perform(world, p, t, act)
            if (act == PersonAct.FIGHT || act == PersonAct.INSULT) Bonds.vented(world, p)
            p.socialCooldown = max(p.socialCooldown, 60)
            world.cancelAction(p)
            if (done && act != PersonAct.STEAL && act != PersonAct.FIGHT) Social.hold(world, p, t)
            return
        }
        if (a.dest != t.tile && a.timer % 15 == 1) p.path = null
        Ai.walkTo(world, p, a, t.tile, true)
    }

    // ------------------------------------------------------------ orders from the player

    private fun willing(world: World, p: Person): Boolean {
        if (p.body.downed || p.asleep && p.need(Need.ENERGY) < 0.3f) return false
        if (p.sulking && world.rng.nextFloat() < 0.15f) { p.say(world, "Not now."); return false }
        return true
    }

    fun orderPersonAct(world: World, p: Person, target: Person, act: PersonAct): Boolean {
        if (!willing(world, p)) return false
        world.cancelAction(p); p.asleep = false; p.order = null
        p.action = Action(ActionType.INTERACT, person = target.id, ordered = true).also { it.aux = act.ordinal }
        p.say(world, "On it!")
        return true
    }

    fun orderAnimalAct(world: World, p: Person, an: Animal, act: AnimalAct): Boolean {
        if (!willing(world, p)) return false
        world.cancelAction(p); p.asleep = false; p.order = null
        p.action = Action(ActionType.INTERACT_ANIMAL, -1, ordered = true).also { it.aux = an.id; it.recipe = act.name }
        p.say(world, "On it!")
        return true
    }

    // ------------------------------------------------------------ people and animals

    fun foodFor(sp: Species): List<CarryKind> = when (sp) {
        Species.WOLF -> listOf(CarryKind.MEAT)
        Species.BOAR -> listOf(CarryKind.FOOD, CarryKind.GRAIN, CarryKind.MEAT)
        Species.BEAR -> emptyList()
        else -> listOf(CarryKind.FOOD, CarryKind.GRAIN)
    }

    fun tameable(sp: Species) = sp != Species.BEAR

    /** How skittish a wild animal still is around a person: trust and an offered treat both calm it. */
    fun calm(world: World, a: Animal, p: Person): Float {
        if (a.tame) return 0f
        var c = 1f - 0.9f * a.trust
        val offering = world.people.any { it.action?.type == ActionType.INTERACT_ANIMAL && it.action?.aux == a.id && it.action?.stage == 1 && foodFor(a.species).any { k -> Inventory.count(it, k) > 0 } }
        if (offering) c *= 0.2f
        return max(0.03f, c)
    }

    fun animalBlocker(world: World, p: Person, an: Animal, act: AnimalAct): String? {
        val sp = an.species
        return when (act) {
            AnimalAct.FEED -> if (foodFor(sp).isEmpty()) "would not dare feed a ${sp.label}" else null
            AnimalAct.PLAY -> if (!an.tame && an.trust < 0.6f) "can't play with a wild ${sp.label}" else if (sp.dangerous && !an.tame) "dares not play with a ${sp.label}" else null
            AnimalAct.PET -> if (sp == Species.BEAR) "dares not touch a bear" else null
            else -> null
        }
    }

    /** One interaction with an animal; the person is next to it. */
    fun animalPerform(world: World, p: Person, an: Animal, act: AnimalAct) {
        val rng = world.rng
        val sp = an.species
        val name = if (an.petName.isNotEmpty()) an.petName else "the ${sp.label}"
        val calmed = an.tame || an.trust > 0.15f
        p.emote(world, when (act) {
            AnimalAct.SHOO -> "shoos $name"
            AnimalAct.FEED -> "feeds $name"
            AnimalAct.PET -> "pets $name"
            AnimalAct.PLAY -> "plays with $name"
        })
        when (act) {
            AnimalAct.SHOO -> {
                if (an.tame) { world.log("${p.name} shooed ${name}, who went off sulking.", LogKind.SOCIAL); an.trust = max(0f, an.trust - 0.15f) }
                else Beasts.scareOff(world, an, p)
                return
            }
            AnimalAct.FEED -> {
                val kind = foodFor(sp).firstOrNull { Inventory.count(p, it) > 0 }
                if (kind == null) { p.say(world, "Nothing to give"); return }
                // A wild one has to take it.
                val danger = if (sp.dangerous && !an.tame) 0.25f * (1f - an.trust) else 0f
                if (!calmed && rng.nextFloat() < 0.35f) { Beasts.scareOff(world, an, p, quiet = true); world.log("The ${sp.label} would not take food from ${p.name}.", LogKind.SOCIAL); return }
                Inventory.take(p, kind, 1)
                an.fed = min(1f, an.fed + 0.2f)
                val rate = (when (sp) { Species.RABBIT -> 0.14f; Species.DEER -> 0.1f; Species.BOAR -> 0.06f; else -> 0.05f }) * (1f + 0.04f * p.skill(Skill.SOCIAL).level + 0.2f * max(0f, p.personality.agreeableness))
                an.trust = min(1f, an.trust + rate)
                p.addNeed(Need.FUN, 0.04f)
                p.remember(world, MemoryKind.FED_ANIMAL, what = sp.label)
                if (rng.nextFloat() < danger) bite(world, p, an)
                else world.log("${p.name} fed ${name}.", LogKind.SOCIAL)
                maybeTame(world, p, an)
            }
            AnimalAct.PET -> {
                val chance = clampf(0.25f + 0.7f * (if (an.tame) 1f else an.trust) + 0.02f * p.skill(Skill.SOCIAL).level, 0.1f, 0.98f)
                if (rng.nextFloat() < chance) {
                    an.trust = min(1f, an.trust + (if (an.tame) 0.01f else 0.05f))
                    p.addNeed(Need.FUN, 0.1f); p.addNeed(Need.SOCIAL, 0.08f)
                    p.remember(world, MemoryKind.PETTED_ANIMAL, what = sp.label)
                    p.emotions[Emotion.STRESS.ordinal] = max(0f, p.emotions[Emotion.STRESS.ordinal] - 4f)
                    if (rng.nextInt(3) == 0) world.log("${p.name} petted ${name}.", LogKind.SOCIAL)
                    maybeTame(world, p, an)
                } else {
                    val danger = (if (sp.dangerous) 0.5f else if (sp == Species.DEER) 0.12f else 0.05f) * (1f - an.trust)
                    if (rng.nextFloat() < danger) bite(world, p, an) else Beasts.scareOff(world, an, p, quiet = true)
                }
            }
            AnimalAct.PLAY -> {
                an.trust = min(1f, an.trust + 0.02f)
                p.addNeed(Need.FUN, 0.2f); p.addNeed(Need.SOCIAL, 0.06f)
                p.remember(world, MemoryKind.PLAYED_ANIMAL, what = sp.label)
                if (rng.nextInt(3) == 0) world.log("${p.name} played with ${name}.", LogKind.SOCIAL)
            }
        }
    }

    private fun bite(world: World, p: Person, an: Animal) {
        val rng = world.rng
        val sp = an.species
        val (type, dmg) = when (sp) {
            Species.WOLF -> InjuryType.CUT to 3f + rng.nextFloat() * 3f
            Species.BOAR -> InjuryType.CRUSH to 3f + rng.nextFloat() * 3f
            Species.DEER -> InjuryType.BRUISE to 1.5f + rng.nextFloat() * 2f
            else -> InjuryType.CUT to 0.8f + rng.nextFloat() * 1.2f
        }
        val part = listOf(BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM)[rng.nextInt(4)]
        val res = p.body.hit(rng, type, dmg, "${Beasts.article(sp.label)} it was feeding", part)
        p.body.recompute()
        p.say(world, "Ow!", 20)
        p.emote(world, "is ${if (sp == Species.DEER) "kicked" else "bitten"} by ${Beasts.article(sp.label)}", 50)
        p.remember(world, MemoryKind.BITTEN, what = sp.label)
        an.trust = max(0f, an.trust - 0.2f)
        world.log("${p.name} was ${if (sp == Species.DEER) "kicked" else "bitten"} by ${Beasts.article(sp.label)} and ${res.text.replace("their", pos(p))}.", LogKind.BODY)
        // Wild mouths are dirty.
        if (!an.tame && type != InjuryType.BRUISE && rng.nextFloat() < 0.12f) Life.fallIll(world, p, IllnessKind.WOUND_FEVER, 0.3f, "an animal bite")
        Beasts.scareOff(world, an, p, quiet = true)
    }

    private fun maybeTame(world: World, p: Person, an: Animal) {
        if (an.tame || an.trust < 1f || !tameable(an.species)) return
        if (world.animals.count { it.ownerId == p.id } >= 2) return
        an.ownerId = p.id
        if (an.petName.isEmpty()) an.petName = petNames[world.rng.nextInt(petNames.size)]
        an.hostile = false
        p.remember(world, MemoryKind.BEFRIENDED, what = an.species.label)
        p.emote(world, "befriends ${an.petName}", 90)
        val line = "${p.name} has made a friend of ${Beasts.article(an.species.label)}: ${an.petName} follows ${p.name} now."
        world.log(line, LogKind.SOCIAL)
        world.chronicle(line, 2, listOf(p), 8f)
    }

    // ------------------------------------------------------------ the AI action for an animal act

    fun animalAct(world: World, p: Person, a: Action) {
        val an = world.animal(a.aux)
        val act = AnimalAct.values().firstOrNull { it.name == a.recipe }
        if (an == null || an.hp <= 0f || act == null || ++a.timer > 600) { world.cancelAction(p); return }
        if (a.stage == 0) {
            // Fetch a treat first if there is none in the pack.
            if (act != AnimalAct.FEED || foodFor(an.species).any { Inventory.count(p, it) > 0 }) { a.stage = 1; a.dest = -1; p.path = null; return }
            val k = foodFor(an.species).firstOrNull { world.nearestStack(p.tile, it) >= 0 }
            if (k == null) { p.say(world, "No food"); world.log("${p.name} has nothing to feed the ${an.species.label} with.", LogKind.SOCIAL); world.cancelAction(p); return }
            val i = world.nearestStack(p.tile, k)
            if (!Ai.walkTo(world, p, a, i, false)) return
            val tile = world.tiles[i]
            val q = tile.itemQuality
            val got = world.takeItemAt(i, k, min(2, tile.itemCount))
            if (got > 0) Inventory.add(world, p, k, got, q)
            a.stage = 1; a.dest = -1; p.path = null
            return
        }
        if (hypot(p.x - an.x, p.y - an.y) < 1.7f) {
            val why = animalBlocker(world, p, an, act)
            if (why != null) { p.say(world, "Hmm"); world.log("${p.name} $why.", LogKind.SOCIAL) } else animalPerform(world, p, an, act)
            world.cancelAction(p)
            return
        }
        if (a.dest != an.tile && a.timer % 12 == 1) p.path = null
        Ai.walkTo(world, p, a, an.tile, true)
    }

    /** Idle urges: spend time with a tame animal, or win over a gentle wild one. */
    fun animalOption(world: World, p: Person, f: Float): Pair<Float, Action>? {
        if (p.age < 3 || p.z != 0 || p.body.moving < 0.5f || world.tick % 4L != p.id.toLong() % 4L) return null
        var best: Animal? = null; var bs = 0f; var act = AnimalAct.PET
        for (an in world.animals) {
            if (an.hp <= 0f || an.state == AState.ATTACK || an.state == AState.STALK) continue
            val d = hypot(an.x - p.x, an.y - p.y)
            if (d > 22f) continue
            val mine = an.ownerId == p.id
            var sc: Float
            var ac = AnimalAct.PET
            if (an.tame) {
                sc = (1 - f) * (1 - f) * 36f + (if (mine) 9f else 0f) + (if (p.has(Quirk.NATURE_LOVER)) 6f else 0f) + 4f * max(0f, p.personality.agreeableness)
                if (p.age < 14 || (mine && world.rng.nextInt(3) == 0)) ac = AnimalAct.PLAY
                else if (mine && foodFor(an.species).any { Inventory.count(p, it) > 0 } && an.fed < 0.7f) ac = AnimalAct.FEED
            } else {
                if (!(an.species == Species.RABBIT || an.species == Species.DEER) || an.hostile || an.state == AState.FLEE || an.trust >= 1f) continue
                if (!foodFor(an.species).any { Inventory.count(p, it) > 0 }) continue
                if (!(p.has(Quirk.NATURE_LOVER) || (p.personality.openness > 0.3f && p.personality.agreeableness > 0.1f))) continue
                if (world.animals.count { it.ownerId == p.id } >= 1) continue
                sc = (1 - f) * (1 - f) * 28f + 6f + 10f * an.trust
                ac = AnimalAct.FEED
            }
            if (p.age < 12 && !an.tame) continue
            sc -= d * 0.35f
            if (world.isNight) sc -= 25f
            if (sc > bs) { bs = sc; best = an; act = ac }
        }
        val an = best ?: return null
        if (bs < 14f) return null
        return bs to Action(ActionType.INTERACT_ANIMAL, -1).also { it.aux = an.id; it.recipe = act.name }
    }
}
