package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** One celebration that has been held, kept for the colony's records. */
class FestivalRecord(
    val year: Int, val day: Int, val name: String,
    val attended: Int, val invited: Int, val fed: Int,
    val musician: String, val dancers: Int, val talks: Int, val moodGain: Float
) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

/** A celebration under way. */
class Party(
    val name: String,
    val seasonal: Boolean,
    val spot: Int,
    val startTick: Long,
    val endTick: Long,
    var portions: Int,          // plates of food set out
    val foodQuality: Float
) : Serializable {
    val attendees = HashSet<Int>()
    val ate = HashSet<Int>()
    val dancers = HashSet<Int>()
    val danced = HashSet<Int>()
    var musician = -1
    var musicianName = ""
    var talks = 0
    var songs = 0
    var lastMusic = 0L
    var invited = 0
    var moodAtStart = 0f
    var wedding: IntArray? = null     // the two being married, if this is a wedding
    var ceremony = false
    var ceremonyTries = 0
    val fed: Int get() = ate.size

    companion object { private const val serialVersionUID = 1L }
}

/** Seasonal fairs and evening gatherings: the colony comes together around music, food and company. */
object Festival {
    private const val FAIR_DAY = 6            // first day of the season (1-based) the fair may be held
    private const val FAIR_HOUR = 17
    private const val FAIR_HOURS = 6

    private fun fairName(s: Season) = when (s) {
        Season.SPRING -> "Planting Fair"; Season.SUMMER -> "Midsummer Revel"
        Season.AUTUMN -> "Harvest Feast"; Season.WINTER -> "Midwinter Feast"
    }

    private fun seasonIndex(w: World) = (w.day - 1) / DAYS_PER_SEASON

    fun history(w: World): ArrayList<FestivalRecord> {
        var h = w.festivalHistory
        if (h == null) { h = ArrayList(); w.festivalHistory = h }
        return h
    }

    // ------------------------------------------------------------ who can come

    fun fit(w: World, p: Person): Boolean =
        p.age >= 3 && !p.asleep && !p.body.downed && !p.sulking && p.body.moving >= 0.4f &&
            p.need(Need.HUNGER) > 0.15f && p.need(Need.ENERGY) > 0.2f && p.need(Need.WARMTH) > 0.3f &&
            (p.illness?.severity ?: 0f) < 0.5f && p.action?.type != ActionType.LABOUR &&
            p.action?.type != ActionType.FIGHT && p.action?.type != ActionType.FIGHT_BEAST

    private fun potential(w: World) = w.people.count { it.age >= 3 && !it.body.dead }

    fun active(w: World): Party? {
        val f = w.festival ?: return null
        return if (w.tick in f.startTick until f.endTick) f else null
    }

    /** Whether this person is dancing to the music right now (the view makes them bounce). */
    fun dancing(w: World, p: Person): Boolean = w.festival?.dancers?.contains(p.id) == true && p.action?.type == ActionType.FESTIVAL

    /** The option the AI weighs: go to the party. */
    fun wants(w: World, p: Person): Boolean {
        val f = active(w) ?: return false
        if (!fit(w, p)) return false
        // Someone who is badly cold, thirsty or hurt stays out of it.
        if (p.hydration < 0.2f || p.body.pain > 0.5f) return false
        return f.attendees.size < 60
    }

    fun score(w: World, p: Person): Float {
        val f = active(w) ?: return 0f
        var sc = 82f
        sc += 10f * p.personality.extraversion
        if (p.has(Quirk.LONER)) sc -= 14f
        if (p.age < 13) sc += 8f
        if (f.portions > 0 && p.need(Need.HUNGER) < 0.8f) sc += 6f
        return sc
    }

    /** Where this person stands at the party. */
    fun place(w: World, p: Person): Int {
        val f = w.festival ?: return p.tile
        val cx = ix(f.spot); val cy = iy(f.spot)
        repeat(30) {
            val x = cx + w.rng.nextInt(9) - 4; val y = cy + w.rng.nextInt(9) - 4
            if (!inMap(x, y)) return@repeat
            val d = hypot((x - cx).toFloat(), (y - cy).toFloat())
            if (d < 1f || d > 4.2f) return@repeat
            val t = w.tile(x, y)
            if (!t.passable || t.structure != null) return@repeat
            val i = idx(x, y)
            if (p.failedTargets.containsKey(i)) return@repeat
            if (w.people.any { it !== p && it.tile == i && it.action?.type == ActionType.FESTIVAL }) return@repeat
            return i
        }
        return f.spot
    }

    // ------------------------------------------------------------ the AI action

    fun act(w: World, p: Person, a: Action) {
        val f = w.festival
        if (f == null || w.tick >= f.endTick || w.tick < f.startTick) { w.cancelAction(p); return }
        if (a.stage == 0) {
            if (Ai.walkTo(w, p, a, a.target, false)) { a.stage = 1; a.timer = 0; p.path = null; a.dest = -1; f.attendees.add(p.id) }
            return
        }
        // Leave early only for the body's sake.
        if (p.need(Need.HUNGER) < 0.1f || p.need(Need.ENERGY) < 0.08f || p.need(Need.WARMTH) < 0.25f || p.hydration < 0.12f) { w.cancelAction(p); return }
        a.timer++
        val others = f.attendees.size
        val music = f.musician >= 0
        val dancing = p.id in f.dancers
        // Being together is the point.
        p.addNeed(Need.FUN, 0.007f + 0.0008f * min(10, others) + (if (music) 0.004f else 0f) + (if (dancing) 0.004f else 0f))
        p.addNeed(Need.SOCIAL, 0.005f + 0.0007f * min(10, others))
        if (dancing) {
            p.addNeed(Need.ENERGY, -0.0004f)
            if (a.timer % 20 == 0) p.gainXp(w, Skill.ATHLETICS, 0.4f)
        }
        // Food on the table.
        if (f.portions > 0 && p.id !in f.ate && a.timer > 15 && p.need(Need.HUNGER) < 0.9f) {
            f.portions--; f.ate.add(p.id)
            val h0 = p.need(Need.HUNGER)
            p.addNeed(Need.HUNGER, 0.55f)
            Physique.ate(p, Physique.MEAL, p.need(Need.HUNGER) - h0, f.foodQuality)
            p.remember(w, if (f.foodQuality > 0.7f) MemoryKind.ATE_FINE else MemoryKind.ATE_COOKED)
        }
        // Mingle: talk to someone nearby every so often.
        if (a.timer % 25 == (p.id % 25) && p.socialCooldown <= 0) {
            val o = w.people.filter { it !== p && it.id in f.attendees && it.action?.type == ActionType.FESTIVAL && it.socialCooldown <= 0 && Social.dist(it, p) < 2.2f }
            if (o.isNotEmpty()) { Social.interact(w, p, o[w.rng.nextInt(o.size)]); f.talks++ }
        }
        // Drift around the spot now and then.
        if (a.timer % 40 == 0 && w.rng.nextInt(3) == 0) { a.aux = place(w, p); a.stage = 2 }
    }

    /** Wandering between spots (stage 2). */
    fun drift(w: World, p: Person, a: Action) {
        if (Ai.walkTo(w, p, a, a.aux, false)) { a.stage = 1; p.path = null; a.dest = -1 }
    }

    // ------------------------------------------------------------ keeping it going

    fun update(w: World) {
        val f = w.festival ?: return
        if (w.tick >= f.endTick) { finish(w, f); return }
        if (w.tick < f.startTick || w.tick % 10L != 0L) return
        if (w.tick == f.startTick) f.moodAtStart = spirits(w.people)
        // Those idling or strolling when the party begins are called to it.
        if (w.tick < f.startTick + 40L) for (p in w.people) {
            val t = p.action?.type
            if (t == ActionType.IDLE || t == ActionType.WANDER || t == ActionType.EXPLORE || t == ActionType.RELAX_FIRE) w.cancelAction(p)
        }
        val here = w.people.filter { it.id in f.attendees && it.action?.type == ActionType.FESTIVAL && it.action?.stage != 0 }
        if (f.wedding != null && !f.ceremony) Family.ceremony(w, f, here)
        // Make sure those who are free get the party going.
        val musicOk = f.musician >= 0 && w.person(f.musician)?.action?.let { it.type == ActionType.PLAY && w.thing(it.aux)?.kind?.music == true } == true
        if (!musicOk) {
            if (f.musician >= 0) f.musician = -1
            val owner = here.firstOrNull { p -> p.age >= 6 && p.body.manipulation > 0.4f && Inventory.things(w, p).any { it.kind.music && p.age >= it.kind.minAge } }
            if (owner != null && here.size >= 2) {
                val own = Inventory.things(w, owner).first { it.kind.music }
                w.cancelAction(owner)
                owner.action = Action(ActionType.PLAY, owner.tile).also { it.aux = own.id; it.stage = 0 }
                f.musician = owner.id; f.musicianName = owner.name
                if (f.songs++ == 0) w.log("${owner.name} brings out ${w.run { if (owner.female) "her" else "his" }} ${own.kind.title}: the ${f.name} has music.", LogKind.SOCIAL)
                return
            }
            val instr = instruments(w, f)
            if (instr != null && here.size >= 2) {
                val cand = here.filter { it.age >= instr.kind.minAge && it.body.manipulation > 0.4f }
                    .maxByOrNull { 0.5f * it.personality.extraversion + 0.7f * it.personality.openness + 0.2f * w.rng.nextFloat() }
                if (cand != null) {
                    w.cancelAction(cand)
                    cand.action = Action(ActionType.PLAY, instr.tile).also { it.aux = instr.id; it.stage = 0 }
                    f.musician = cand.id; f.musicianName = cand.name
                    if (f.songs++ == 0) w.log("${cand.name} takes up the ${instr.kind.title}: the ${f.name} has music.", LogKind.SOCIAL)
                }
            }
        }
        // Dancers: those near enough to hear who are not doing something else.
        if (musicOk) f.lastMusic = w.tick
        val mus = w.person(f.musician) ?: here.firstOrNull { it.name == f.musicianName }
        if (!musicOk && w.tick - f.lastMusic > 40L) f.dancers.clear()
        if ((musicOk || w.tick - f.lastMusic <= 40L) && mus != null) {
            f.dancers.clear()
            for (p in here) {
                if (p.age < 5 || p.body.moving < 0.7f || p.pregnancy != null) continue
                if (Social.dist(p, mus) > 14f) continue
                val wants = 0.4f + 0.45f * p.personality.extraversion + 0.2f * p.personality.openness - (if (p.has(Quirk.LONER)) 0.3f else 0f)
                if ((p.id * 31 + (w.tick / 200L).toInt() * 17) % 100 < wants * 100f) { f.dancers.add(p.id); f.danced.add(p.id) }
            }
        }
        // Games laid out near the party draw a few players.
        for (th in w.things.values) {
            val k = th.kind
            if (k.cat != ThingCat.TOY || k.music || th.owner >= 0 || th.tile < 0 || iz(th.tile) != iz(f.spot)) continue
            if (w.dist(th.tile, f.spot) > 14f) continue
            val on = w.people.count { it.action?.type == ActionType.PLAY && it.action?.aux == th.id }
            val need = max(2, k.players) - on
            if (need <= 0 || w.rng.nextInt(4) != 0) continue
            val cand = here.filter { it.age >= max(5, k.minAge) && it.id !in f.dancers && it.action?.type == ActionType.FESTIVAL && it.id != f.musician }
                .shuffled(w.rng).take(need)
            for (p in cand) {
                w.cancelAction(p)
                p.action = Action(ActionType.PLAY, th.tile).also { it.aux = th.id }
            }
        }
    }

    /** The best instrument free and near the party. */
    private fun instruments(w: World, f: Party): Thing? {
        var best: Thing? = null; var bs = 0f
        for (th in w.things.values) {
            if (!th.kind.music || th.owner >= 0 || th.tile < 0 || iz(th.tile) != iz(f.spot)) continue
            if (w.people.any { it.action?.type == ActionType.PLAY && it.action?.aux == th.id }) continue
            val d = w.dist(th.tile, f.spot)
            if (d > 16f) continue
            val sc = th.effective * 3f + th.kind.joy - d * 0.1f
            if (sc > bs || best == null) { bs = sc; best = th }
        }
        return best
    }

    // ------------------------------------------------------------ scheduling

    /** Called every hour. */
    fun hourly(w: World) {
        if (w.festival != null) return
        if (w.festivalsOff || potential(w) < 3) return
        val h = w.hour
        val sIdx = seasonIndex(w)
        val dayIn = (w.day - 1) % DAYS_PER_SEASON + 1
        // A seasonal fair, any evening from the sixth day of the season until one is held.
        if (h == FAIR_HOUR - 1 && w.festivalSeason != sIdx + 1 && dayIn >= FAIR_DAY) {
            if (badWeather(w)) { w.log("The ${fairName(w.season)} is put off: the weather is too foul.", LogKind.WORLD); return }
            start(w, fairName(w.season), true, FAIR_HOUR, FAIR_HOURS)
            return
        }
        // Now and then an evening gathering with no occasion at all.
        if (h == 17 && w.fireLit && w.tick - w.festivalLastTick > 4L * TICKS_PER_DAY && potential(w) >= 5 && !badWeather(w) && w.rng.nextFloat() < 0.3f) {
            val mood = w.people.map { it.mood }.average()
            if (mood > -12.0 && w.food >= w.people.size * 2) start(w, "Evening Gathering", false, 18, 3)
        }
    }

    /** Average fun and company, 0..100: how lively the colony feels. */
    private fun spirits(ps: List<Person>): Float = if (ps.isEmpty()) 0f else ps.map { (it.need(Need.FUN) + it.need(Need.SOCIAL)) * 50f }.average().toFloat()

    private fun badWeather(w: World) = w.weather == Weather.STORM || w.temperature < -9f

    /** The player (or the calendar) calls a celebration for tonight. */
    fun start(w: World, name: String, seasonal: Boolean, hour: Int, hours: Int): Boolean {
        if (w.festival != null || potential(w) < 2) return false
        val dayStart = (w.tick / TICKS_PER_DAY) * TICKS_PER_DAY
        var st = dayStart + hour.toLong() * TICKS_PER_HOUR
        if (st < w.tick) st = w.tick + 1
        val en = dayStart + (hour + hours).toLong() * TICKS_PER_HOUR
        if (en <= st) return false
        val spot = chooseSpot(w)
        val invitees = potential(w)
        // Lay the feast out of the stores.
        val keep = if (seasonal) w.people.size / 2 else w.people.size
        val avail = max(0, w.berries + w.meals - keep)
        val want = min(invitees, avail)
        var q = 0f; var got = 0
        for (kind in listOf(CarryKind.MEAL, CarryKind.FOOD)) {
            for (i in w.stockpileTiles()) {
                if (got >= want) break
                val t = w.tiles[i]
                if (t.item != kind || t.itemCount <= 0) continue
                val n = w.takeItemAt(i, kind, min(want - got, t.itemCount))
                if (n > 0) { q += n * (if (kind == CarryKind.MEAL) max(0.6f, t.itemQuality) else 0.45f); got += n }
            }
        }
        val f = Party(name, seasonal, spot, st, en, got, if (got > 0) q / got else 0.5f)
        f.invited = invitees
        f.moodAtStart = spirits(w.people)
        w.festival = f
        w.festivalLastTick = st
        if (seasonal) w.festivalSeason = seasonIndex(w) + 1
        val feast = if (got > 0) "with a feast of $got plates" else "with no feast: the larder is bare"
        w.log("Tonight: the $name at the camp, $feast. Everyone is invited.", LogKind.WORLD)
        return true
    }

    private fun chooseSpot(w: World): Int {
        // Near a free instrument out in the open if there is one, else around the camp fire.
        var best = -1; var bd = 1e9f
        for (th in w.things.values) {
            if (!th.kind.music || th.owner >= 0 || th.tile < 0 || iz(th.tile) != 0) continue
            if (w.tiles[th.tile].room >= 0) continue
            val d = w.dist(th.tile, w.campTile())
            if (d < bd && d < 18f) { bd = d; best = th.tile }
        }
        val cx = if (best >= 0) ix(best) else w.campX
        val cy = if (best >= 0) iy(best) else w.campY
        repeat(60) {
            val x = cx + w.rng.nextInt(7) - 3; val y = cy + w.rng.nextInt(7) - 3
            if (!inMap(x, y)) return@repeat
            val t = w.tile(x, y)
            if (t.passable && t.room < 0 && t.structure == null && t.itemCount == 0) {
                var open = 0
                for (dy in -2..2) for (dx in -2..2) if (inMap(x + dx, y + dy) && w.tile(x + dx, y + dy).passable) open++
                if (open >= 16) return idx(x, y)
            }
        }
        return idx(cx, cy)
    }

    /** The party ends: record it, and everyone remembers whether they were there. */
    private fun finish(w: World, f: Party) {
        w.festival = null
        for (p in w.people) if (p.action?.type == ActionType.FESTIVAL) w.cancelAction(p)
        val going = w.people.filter { it.id in f.attendees }
        val moodNow = if (going.isEmpty()) f.moodAtStart else spirits(going)
        val scale = 0.7f + 0.5f * min(1f, going.size / 8f) + (if (f.fed > 0) 0.2f else 0f) + (if (f.musician >= 0) 0.2f else 0f)
        for (p in going) {
            p.remember(w, MemoryKind.FESTIVAL, what = f.name, scale = scale)
            p.festivalsAttended++
            if (p.id in f.danced) p.remember(w, MemoryKind.DANCED, what = f.name)
        }
        for (p in w.people) if (p.id !in f.attendees && p.age >= 8 && !p.body.dead && f.seasonal) p.remember(w, MemoryKind.MISSED_FESTIVAL, what = f.name)
        val rec = FestivalRecord(w.year, w.dayOfYear, f.name, going.size, f.invited, f.fed,
            f.musicianName, f.danced.size, f.talks, moodNow - f.moodAtStart)
        val h = history(w)
        h.add(rec); while (h.size > 60) h.removeAt(0)
        var line = "The ${f.name}: ${going.size} of ${f.invited} came"
        if (f.fed > 0) line += ", ${f.fed} ate"
        if (f.musicianName.isNotEmpty()) line += ", ${f.musicianName} played music"
        if (f.danced.isNotEmpty()) line += ", ${f.danced.size} danced"
        line += "."
        w.log(line, LogKind.SOCIAL)
        if (going.isNotEmpty()) w.chronicle(line, if (going.size >= 8 || f.seasonal) 3 else 2, going.take(12))
    }
}
