package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class CState(val label: String) { PLANNING("In the yard"), GATHERING("Getting ready"), OUT("On the road"), TRADING("Trading"), BACK("Coming home") }

/** A cart and the people and goods that travel with it to another settlement. */
class Caravan(val id: Int, var cartTile: Int) : Serializable {
    var name = "Caravan $id"
    var state = CState.PLANNING
    val members = ArrayList<Person>()
    val cart = IntArray(CarryKind.values().size)
    val wish = ArrayList<CarryKind>()
    var dest = -1                       // a colony id on the world map
    var route = IntArray(0)             // regions from home to the destination
    var legHours = 0
    var hours = 0                       // hours spent on this leg or at the destination
    var gatherTick = 0L
    var homeTile = -1                   // where the cart stood when it left
    val ready = HashSet<Int>()
    val starved = HashMap<Int, Int>()
    val journal = ArrayList<String>()
    var trips = 0
    var lastResult = ""
    var sold = 0; var bought = 0; var lostGoods = 0

    val loaded: Int get() = cart.sum()
    fun count(k: CarryKind) = cart[k.ordinal]
    companion object { private const val serialVersionUID = 1L }
}

/** What a settlement will sell cheaply, and what it will pay well for. */
class Market(val sells: Map<CarryKind, Int>, val wants: Set<CarryKind>, val glut: Set<CarryKind>, val note: String)

object Caravans {
    const val CAPACITY = 300
    private val foodValue = linkedMapOf(CarryKind.MEAL to 1.5f, CarryKind.MEAT to 0.9f, CarryKind.FOOD to 0.6f, CarryKind.GRAIN to 0.5f)
    private val untradable = setOf(CarryKind.NONE, CarryKind.GARBAGE, CarryKind.TOMBSTONE, CarryKind.CROSS, CarryKind.BORDER_WOOD, CarryKind.BORDER_STONE, CarryKind.FLOWERS)
    val tradable: List<CarryKind> = CarryKind.values().filter { it !in untradable }

    fun all(w: World): ArrayList<Caravan> = w.caravans ?: ArrayList<Caravan>().also { w.caravans = it }
    fun at(w: World, tile: Int): Caravan? = w.caravans?.firstOrNull { it.cartTile == tile && it.state == CState.PLANNING }
    fun of(w: World, p: Person): Caravan? = if (p.caravan == 0) null else w.caravans?.firstOrNull { it.id == p.caravan }
    fun awayPerson(w: World, id: Int): Person? {
        val cs = w.caravans ?: return null
        for (c in cs) if (c.state == CState.OUT || c.state == CState.TRADING || c.state == CState.BACK) c.members.firstOrNull { it.id == id }?.let { return it }
        return null
    }
    fun isAway(c: Caravan) = c.state == CState.OUT || c.state == CState.TRADING || c.state == CState.BACK
    fun note(c: Caravan, w: World, text: String) { c.journal.add("Day ${w.day}: $text"); while (c.journal.size > 60) c.journal.removeAt(0) }

    // ------------------------------------------------------------------ the world map

    private fun risk(b: Biome): Float = when (b) {
        Biome.MOUNTAINS -> 0.5f; Biome.MARSH -> 0.4f; Biome.TUNDRA -> 0.4f; Biome.DRYLANDS -> 0.35f; Biome.HILLS -> 0.3f
        Biome.FOREST -> 0.3f; Biome.GRASSLAND -> 0.15f; Biome.COAST -> 0.15f; Biome.SEA -> 1f
    }

    /** The road overland from home to a region, or null when the sea is in the way. */
    fun route(w: World, to: Int): IntArray? {
        val rm = w.realm; val from = rm.homeRegion
        if (from < 0 || to < 0 || !rm.regions[to].biome.land) return null
        val prev = IntArray(rm.regions.size) { -2 }
        val q = ArrayDeque<Int>(); q.add(from); prev[from] = -1
        while (q.isNotEmpty()) {
            val c = q.removeFirst()
            if (c == to) break
            val cx = c % rm.w; val cy = c / rm.w
            for (dy in -1..1) for (dx in -1..1) {
                if (dx == 0 && dy == 0) continue
                val nx = cx + dx; val ny = cy + dy
                if (nx < 0 || ny < 0 || nx >= rm.w || ny >= rm.h) continue
                val n = ny * rm.w + nx
                if (prev[n] != -2 || !rm.regions[n].biome.land) continue
                prev[n] = c; q.add(n)
            }
        }
        if (prev[to] == -2) return null
        val out = ArrayList<Int>(); var c = to
        while (c != -1) { out.add(c); c = prev[c] }
        out.reverse()
        return out.toIntArray()
    }

    fun days(route: IntArray): Int = max(2, ceil((route.size - 1) * 0.7).toInt())
    fun routeRisk(w: World, route: IntArray): Float = if (route.isEmpty()) 0f else route.map { risk(w.realm.regions[it].biome) }.average().toFloat()
    fun riskWord(r: Float): String = when { r < 0.2f -> "a quiet road"; r < 0.3f -> "mostly safe"; r < 0.38f -> "some danger"; else -> "a dangerous road" }

    /** Settlements the caravan can reach on foot, nearest first. */
    fun destinations(w: World): List<HColony> = w.realm.colonies.filter { it.alive && !it.player && route(w, it.region) != null }
        .sortedBy { w.realm.regionDist(w.realm.homeRegion, it.region) }

    private fun produce(b: Biome): List<CarryKind> = when (b) {
        Biome.FOREST -> listOf(CarryKind.WOOD, CarryKind.FOOD, CarryKind.FIBRE)
        Biome.GRASSLAND -> listOf(CarryKind.GRAIN, CarryKind.FIBRE, CarryKind.CLOTH, CarryKind.MEAT)
        Biome.HILLS -> listOf(CarryKind.STONE, CarryKind.ORE, CarryKind.COAL)
        Biome.MOUNTAINS -> listOf(CarryKind.STONE, CarryKind.ORE, CarryKind.IRON, CarryKind.GEM, CarryKind.COAL)
        Biome.COAST -> listOf(CarryKind.SAND, CarryKind.GLASS, CarryKind.CLOTH, CarryKind.FOOD)
        Biome.MARSH -> listOf(CarryKind.LEAF, CarryKind.POPPY, CarryKind.HEMP, CarryKind.FOOD)
        Biome.TUNDRA -> listOf(CarryKind.PELT, CarryKind.FUR, CarryKind.HIDE, CarryKind.MEAT)
        Biome.DRYLANDS -> listOf(CarryKind.SAND, CarryKind.GLASS, CarryKind.COCA, CarryKind.GEM, CarryKind.LEAF)
        Biome.SEA -> emptyList()
    }

    /** A settlement's market, read off its land, its wars and its recent famines. */
    fun market(w: World, col: HColony): Market {
        val rm = w.realm
        val reg = rm.region(col.region)
        val made = produce(reg?.biome ?: Biome.GRASSLAND)
        val rng = Random(col.id * 7919L + w.year / 3)
        val others = tradable.filter { it !in made && it.value >= 2 }.shuffled(rng)
        val wants = HashSet<CarryKind>(others.take(5))
        val notes = ArrayList<String>()
        if (col.warWith >= 0) { wants.addAll(listOf(CarryKind.IRON, CarryKind.MEAT, CarryKind.MEAL, CarryKind.ALE)); notes.add("at war with ${rm.colonyName(col.warWith)}") }
        val famine = rm.events.any { it.type == HType.FAMINE && it.colony == col.id && it.year >= w.year - 3 }
        if (famine) { wants.addAll(listOf(CarryKind.MEAL, CarryKind.FOOD, CarryKind.GRAIN, CarryKind.MEAT)); notes.add("recent famine") }
        val sells = HashMap<CarryKind, Int>()
        for (k in made) if (k in tradable) sells[k] = 14 + (col.members.size * 1.2f).toInt() + (if (k == CarryKind.GEM) -8 else 0)
        wants.removeAll(made.toSet().filter { !famine && col.warWith < 0 })
        return Market(sells, wants, made.toSet(), notes.joinToString(", "))
    }

    // ------------------------------------------------------------------ the cart

    /** Make sure every finished cart has a caravan; drop caravans whose cart was taken apart. */
    fun sync(w: World) {
        val list = all(w)
        for (i in w.tiles.indices) {
            val t = w.tiles[i]
            if (t.structure == Structure.CART && t.blueprint == null && list.none { it.cartTile == i }) {
                val c = Caravan(++w.caravanSeq, i)
                list.add(c)
            }
        }
        val gone = list.filter { it.state == CState.PLANNING && (it.cartTile < 0 || w.tiles[it.cartTile].structure != Structure.CART) }
        for (c in gone) {
            for (k in CarryKind.values()) if (c.cart[k.ordinal] > 0 && it(k)) unload(w, c, k, c.cart[k.ordinal], max(0, c.cartTile))
            list.remove(c)
        }
    }
    private fun it(k: CarryKind) = k != CarryKind.NONE

    /** Move goods from the colony's stores onto the cart. Returns how many went. */
    fun load(w: World, c: Caravan, k: CarryKind, n: Int): Int {
        if (c.state != CState.PLANNING || k in untradable) return 0
        var want = min(n, CAPACITY - c.loaded)
        var got = 0
        val order = w.tiles.indices.filter { w.tiles[it].item == k && w.tiles[it].itemCount > 0 }.sortedBy { if (w.tiles[it].stockpile) 0 else 1 }
        for (i in order) {
            if (want <= 0) break
            val g = w.takeItemAt(i, k, want); got += g; want -= g
        }
        c.cart[k.ordinal] += got
        return got
    }

    /** Take goods off the cart and back into the stores. */
    fun unload(w: World, c: Caravan, k: CarryKind, n: Int, near: Int = c.cartTile): Int {
        val give = min(n, c.cart[k.ordinal])
        if (give <= 0) return 0
        c.cart[k.ordinal] -= give
        val at = if (near >= 0) near else w.campTile()
        val sp = w.storageSpot(at, k)
        w.dropNear(if (sp >= 0) sp else at, k, give)
        return give
    }

    // ------------------------------------------------------------------ sending it off

    fun canGo(w: World, p: Person): Boolean = p.age >= 16 && !p.body.dead && !p.body.downed && p.caravan == 0 && !p.body.injuries.any { it.type == InjuryType.STUMP && it.part.vital }

    /** Why this caravan cannot leave yet, or null if it can. */
    fun problem(w: World, c: Caravan): String? {
        if (c.state != CState.PLANNING) return "It is already on its way."
        if (c.dest < 0 || w.realm.colony(c.dest)?.alive != true) return "Choose where it is going."
        if (c.members.isEmpty()) return "Choose who goes."
        if (c.members.any { it.body.dead || it !in w.people }) return "One of the travellers is no longer here."
        if (w.people.size - c.members.size < 1) return "Someone has to stay and mind the colony."
        if (c.loaded == 0) return "The cart is empty."
        val need = c.members.size * days(c.route)
        if (foodUnits(c) < need) return "Pack more food: ${c.members.size} people need about $need days of it to reach ${w.realm.colonyName(c.dest)}."
        return null
    }

    fun foodUnits(c: Caravan): Float = foodValue.entries.sumOf { (k, v) -> (c.cart[k.ordinal] * v).toDouble() }.toFloat()

    fun setDestination(w: World, c: Caravan, colony: Int) {
        val col = w.realm.colony(colony) ?: return
        val r = route(w, col.region) ?: return
        c.dest = colony; c.route = r
        c.wish.clear()
    }

    fun depart(w: World, c: Caravan): String? {
        problem(w, c)?.let { return it }
        c.state = CState.GATHERING
        c.gatherTick = w.tick
        c.ready.clear()
        c.hours = 0
        for (p in c.members) {
            p.caravan = c.id
            if (p.asleep) { p.asleep = false }
            w.cancelAction(p)
            p.order = null
        }
        note(c, w, "${c.members.joinToString(", ") { it.name }} gather at the cart.")
        w.log("${c.name} is being got ready: ${c.members.joinToString(", ") { it.name }} go to ${w.realm.colonyName(c.dest)}.", LogKind.WORLD)
        return null
    }

    fun gatherAction(w: World, p: Person): Action? {
        val c = of(w, p) ?: return null
        if (c.state != CState.GATHERING) { p.caravan = 0; return null }
        return Action(ActionType.CARAVAN, c.cartTile)
    }

    private fun leave(w: World, c: Caravan) {
        val here = c.members.filter { it.id in c.ready && !it.body.dead }
        for (p in c.members.filter { it !in here }) { p.caravan = 0 }
        c.members.retainAll(here.toSet())
        if (c.members.isEmpty() || w.people.size - c.members.size < 1) {
            for (p in c.members) p.caravan = 0
            c.members.clear(); c.state = CState.PLANNING
            note(c, w, "Nobody was ready in time. The trip is off.")
            return
        }
        val col = w.realm.colony(c.dest)
        c.homeTile = c.cartTile
        val ct = w.tiles[c.cartTile]
        ct.structure = null; ct.owner = -1
        w.roomsDirty = true
        c.cartTile = -1
        for (p in c.members) {
            w.cancelAction(p)
            p.order = null; p.path = null
            Roles.release(w, p, true)
            p.carriedBy = 0
            for (t in w.tiles) if (t.reservedBy == p.id) t.reservedBy = -1
            if (p.carry != CarryKind.NONE && p.carryAmount > 0) { w.dropNear(p.tile, p.carry, p.carryAmount, p.carryQuality); p.carry = CarryKind.NONE; p.carryAmount = 0 }
            w.people.remove(p)
            w.fights.filter { it.a == p.id || it.b == p.id }.forEach { f -> Social.endRecord(w, f, "${p.name} left with a caravan") }
            w.fights.removeAll { it.a == p.id || it.b == p.id }
            w.procedures.removeAll { it.patient == p.id }
            for (o in w.people) if (o.action?.person == p.id || o.action?.target?.let { tt -> tt >= 0 && w.tiles[tt].reservedBy == p.id } == true) w.cancelAction(o)
        }
        c.state = CState.OUT
        c.legHours = days(c.route) * 24
        c.hours = 0
        c.starved.clear()
        c.sold = 0; c.bought = 0; c.lostGoods = 0
        val text = "${c.name} set out for ${col?.name ?: "a far place"}: ${c.members.joinToString(", ") { it.name }}, with ${c.loaded} goods. About ${days(c.route)} days' travel."
        note(c, w, text)
        w.log(text, LogKind.WORLD)
        w.chronicle(text, 2, c.members, 20f)
        Notices.post(w, NoticeKind.INFO, "${c.name} has left for ${col?.name ?: "a far place"}", c.homeTile, key = "caravan-${c.id}-left", lifetime = 1800)
    }

    // ------------------------------------------------------------------ the journey

    fun hourly(w: World) {
        val list = w.caravans ?: return
        if (w.tick % TICKS_PER_HOUR != 0L) return
        if (w.hour == 0) sync(w)
        for (c in list.toList()) when (c.state) {
            CState.PLANNING -> {}
            CState.GATHERING -> {
                val everyone = c.members.all { it.id in c.ready || it.body.dead || it !in w.people }
                if (everyone || w.tick - c.gatherTick > 8L * TICKS_PER_HOUR) leave(w, c)
            }
            CState.OUT, CState.BACK -> travelHour(w, c)
            CState.TRADING -> {
                bodies(w, c)
                if (++c.hours >= 24) { c.state = CState.BACK; c.hours = 0; note(c, w, "Heading home.") }
            }
        }
        list.removeAll { it.state == CState.PLANNING && it.cartTile < 0 && it.members.isEmpty() }
    }

    private fun alive(c: Caravan) = c.members.filter { !it.body.dead }

    private fun bodies(w: World, c: Caravan) {
        for (p in c.members.toList()) {
            if (p.body.dead) continue
            p.body.hourly(false, (c.starved[p.id] ?: 0) == 0)
            if (p.body.dead) awayDeath(w, c, p, p.body.causeOfDeath.ifEmpty { "wounds on the road" })
        }
    }

    private fun travelHour(w: World, c: Caravan) {
        bodies(w, c)
        if (alive(c).isEmpty()) { lost(w, c); return }
        c.hours++
        if (c.hours % 24 == 0) dayStep(w, c)
        if (c.state == CState.OUT || c.state == CState.BACK) {
            if (c.hours >= c.legHours) { if (c.state == CState.OUT) arrive(w, c) else homecoming(w, c) }
        }
    }

    private fun eat(w: World, c: Caravan) {
        for (p in alive(c)) {
            var need = 1f
            for ((k, v) in foodValue) {
                while (need > 0.01f && c.cart[k.ordinal] > 0) { c.cart[k.ordinal]--; need -= v }
                if (need <= 0.01f) break
            }
            if (need > 0.4f) {
                val d = (c.starved[p.id] ?: 0) + 1
                c.starved[p.id] = d
                if (d == 1) note(c, w, "${p.name} goes hungry; the food has run out.")
                if (d >= 2) {
                    p.body.blood = max(0f, p.body.blood - 0.06f)
                    if (p.body.blood <= 0.22f) { p.body.die("starvation on the road"); awayDeath(w, c, p, "starvation on the road") }
                }
            } else c.starved[p.id] = 0
        }
    }

    private fun power(p: Person): Float = (1f + p.skill(Skill.ATHLETICS).level.toFloat() * 0.12f) * (if (p.body.downed) 0.3f else 1f)

    private fun hurt(w: World, p: Person, cause: String, lo: Float, hi: Float) {
        val parts = listOf(BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.TORSO)
        val part = parts[w.rng.nextInt(parts.size)]
        val type = if (cause.contains("bandit")) listOf(InjuryType.CUT, InjuryType.STAB, InjuryType.BRUISE)[w.rng.nextInt(3)] else listOf(InjuryType.CUT, InjuryType.BRUISE, InjuryType.STAB)[w.rng.nextInt(3)]
        p.body.injuries.add(Injury(part, type, lo + w.rng.nextFloat() * (hi - lo), cause))
    }

    private fun loseGoods(w: World, c: Caravan, share: Float): Int {
        var lost = 0
        for (k in CarryKind.values()) {
            if (k in foodValue.keys) continue
            val n = (c.cart[k.ordinal] * share).toInt()
            if (n > 0) { c.cart[k.ordinal] -= n; lost += n }
        }
        c.lostGoods += lost
        return lost
    }

    private fun dayStep(w: World, c: Caravan) {
        eat(w, c)
        if (alive(c).isEmpty()) { lost(w, c); return }
        val risk = routeRisk(w, c.route)
        val col = w.realm.colony(c.dest)
        val war = (col?.warWith ?: -1) >= 0
        val chance = min(0.55f, 0.10f + risk * 0.75f + (if (war) 0.06f else 0f))
        if (w.rng.nextFloat() >= chance) return
        val members = alive(c)
        val roll = w.rng.nextFloat() * (risk * 3.2f + (if (war) 1f else 0f) + risk * 2.4f + 1.2f + 1.0f + 1.0f + 1.0f + 0.8f)
        var acc = risk * 3.2f + (if (war) 1f else 0f)
        if (roll < acc) {                                   // bandits
            val raiders = 2 + w.rng.nextInt(3) + (risk * 4f).toInt()
            val us = members.sumOf { power(it).toDouble() }.toFloat()
            if (us >= raiders * 1.15f) {
                note(c, w, "Bandits ($raiders of them) tried the road and were driven off.")
                members.maxByOrNull { power(it) }?.let { it.gainXp(w, Skill.ATHLETICS, 3f) }
                if (w.rng.nextFloat() < 0.4f) hurt(w, members[w.rng.nextInt(members.size)], "bandit blade", 1.5f, 4f)
            } else {
                val lostN = loseGoods(w, c, 0.35f + w.rng.nextFloat() * 0.3f)
                val hit = members.shuffled(w.rng).take(1 + w.rng.nextInt(2))
                for (p in hit) hurt(w, p, "bandit blade", 3f, 9f)
                note(c, w, "Bandits ($raiders of them) robbed the caravan: $lostN goods lost, ${hit.joinToString(", ") { it.name }} hurt.")
            }
            return
        }
        acc += risk * 2.4f
        if (roll < acc) {                                   // beast
            val beast = 3f + w.rng.nextFloat() * 3f
            val us = members.sumOf { power(it).toDouble() }.toFloat()
            val p = members[w.rng.nextInt(members.size)]
            if (us >= beast * 1.1f) note(c, w, "A beast stalked the camp at night but the group held it off.")
            else { hurt(w, p, "a mauling by a beast", 4f, 11f); note(c, w, "A beast mauled ${p.name} on the road.") }
            return
        }
        acc += 1.2f
        if (roll < acc) {                                   // storm
            var spoiled = 0
            for (k in listOf(CarryKind.MEAL, CarryKind.FOOD, CarryKind.GRAIN, CarryKind.MEAT)) { val n = (c.cart[k.ordinal] * 0.12f).toInt(); c.cart[k.ordinal] -= n; spoiled += n }
            c.legHours += 12
            note(c, w, "A storm pinned the caravan down for half a day" + (if (spoiled > 0) "; $spoiled food was ruined." else "."))
            return
        }
        acc += 1.0f
        if (roll < acc) { c.legHours += 8; note(c, w, "A wheel cracked on the road. Repairs cost a third of a day."); members.maxByOrNull { it.skill(Skill.CARPENTRY).level }?.gainXp(w, Skill.CARPENTRY, 2f); return }
        acc += 1.0f
        if (roll < acc) {                                   // foraging windfall
            val n = 4 + w.rng.nextInt(6)
            c.cart[CarryKind.FOOD.ordinal] += min(n, max(0, CAPACITY - c.loaded))
            members.maxByOrNull { it.skill(Skill.FORAGING).level }?.gainXp(w, Skill.FORAGING, 3f)
            note(c, w, "The travellers found a good patch of berries and roots: +$n food.")
            return
        }
        acc += 1.0f
        if (roll < acc) {                                   // fellow travellers
            val who = members[w.rng.nextInt(members.size)]
            who.gainXp(w, Skill.SOCIAL, 4f)
            val near = w.realm.colonies.filter { it.alive && !it.player }.let { l -> if (l.isEmpty()) null else l[w.rng.nextInt(l.size)] }
            note(c, w, "They fell in with other travellers for a day, and traded news" + (if (near != null) " of ${near.name}." else "."))
            return
        }
        c.legHours += 12
        note(c, w, "The way was lost for half a day in rough country.")
    }

    private fun arrive(w: World, c: Caravan) {
        val col = w.realm.colony(c.dest)
        if (col == null || !col.alive) {
            note(c, w, "${col?.name ?: "The settlement"} is gone: only ruins stand there. The goods are not sold, and the caravan turns back.")
            c.state = CState.BACK; c.hours = 0; c.legHours = days(c.route) * 24
            return
        }
        c.state = CState.TRADING; c.hours = 0
        note(c, w, "Reached ${col.name}.")
        trade(w, c, col)
    }

    private fun trade(w: World, c: Caravan, col: HColony) {
        val m = market(w, col)
        val social = alive(c).maxOfOrNull { it.skill(Skill.SOCIAL).level.toFloat() } ?: 0f
        val sm = (0.85f + 0.03f * social).coerceAtMost(1.25f)
        val backDays = days(c.route)
        val reserve = alive(c).size * backDays * 1.15f
        var budget = 0f; var soldN = 0
        val foodNeedKeep = reserve
        var foodLeft = foodUnits(c)
        for (k in CarryKind.values()) {
            val have = c.cart[k.ordinal]
            if (have <= 0 || k in untradable) continue
            val isFood = k in foodValue.keys
            val mult = (when { k in m.wants -> 1.4f; k in m.glut -> 0.55f; else -> 0.95f }) * (if (isFood && k in m.wants && col.warWith < 0 && m.note.isEmpty()) 1f else 1f)
            var qty = have
            if (isFood) {
                if (k !in m.wants) continue
                val surplusUnits = foodLeft - foodNeedKeep
                if (surplusUnits <= 0f) continue
                qty = min(have, (surplusUnits / foodValue[k]!!).toInt())
                if (qty <= 0) continue
                foodLeft -= qty * foodValue[k]!!
            }
            c.cart[k.ordinal] -= qty
            budget += qty * k.value * mult * sm
            soldN += qty
        }
        c.sold = soldN
        val sold = budget
        // The road home needs feeding first.
        val stock = HashMap<CarryKind, Int>(m.sells)
        var spare = budget
        val bought = ArrayList<String>()
        var short = reserve - foodUnits(c)
        for ((fk, fv) in foodValue) {
            if (short <= 0.5f) break
            val avail = stock[fk] ?: continue
            val price = max(0.5f, fk.value * 0.9f * (2f - sm) * (if (col.warWith >= 0) 1.2f else 1f))
            val qty = minOf(avail, ceil(short / fv).toInt(), (spare / price).toInt(), max(0, CAPACITY - c.loaded))
            if (qty <= 0) continue
            c.cart[fk.ordinal] += qty; stock[fk] = avail - qty; spare -= qty * price; short -= qty * fv; c.bought += qty
            bought.add("$qty ${fk.label} for the road")
        }
        budget = spare
        // What to buy: the player's list, else whatever the colony is shortest of.
        val offers = m.sells.keys.toList()
        var shop = c.wish.filter { it in m.sells }.toMutableList()
        if (shop.isEmpty()) shop = offers.sortedBy { w.total(it).toFloat() / max(1, w.people.size) }.filter { it.value >= 1 }.take(3).toMutableList()
        for (pass in 0..1) {
            if (shop.isEmpty()) break
            val share = spare / shop.size
            var spent = 0f
            for (k in shop) {
                val price = max(0.5f, k.value * 0.9f * (2f - sm) * (if (col.warWith >= 0) 1.2f else 1f))
                var qty = min((share / price).toInt(), stock[k] ?: 0)
                qty = min(qty, max(0, CAPACITY - c.loaded))
                if (qty <= 0) continue
                c.cart[k.ordinal] += qty; stock[k] = (stock[k] ?: 0) - qty
                spent += qty * price; c.bought += qty
                bought.add("$qty ${k.label}")
            }
            spare -= spent
            shop = shop.filter { (stock[it] ?: 0) > 0 }.toMutableList()
            if (spare < 3f) break
        }
        for (p in alive(c)) p.gainXp(w, Skill.SOCIAL, 5f)
        note(c, w, "Trading in ${col.name}: sold $soldN goods (worth ${sold.toInt()})" + (if (bought.isEmpty()) ", and bought nothing." else ", bought ${bought.joinToString(", ")}."))
    }

    private fun lost(w: World, c: Caravan) {
        val text = "${c.name} never came back. Everyone with it died on the road, and the cart was lost."
        note(c, w, text)
        w.log(text, LogKind.WORLD)
        w.chronicle(text, 3, emptyList(), 20f)
        Notices.post(w, NoticeKind.DEATH, "${c.name} was lost on the road", c.homeTile, key = "caravan-${c.id}-lost", lifetime = 2400)
        c.state = CState.PLANNING; c.cartTile = -1; c.members.clear()
    }

    private fun awayDeath(w: World, c: Caravan, p: Person, cause: String) {
        p.deathTick = w.tick
        c.members.remove(p)
        w.dead.add(p)
        val text = "${p.name} died on the road with ${c.name} ($cause)."
        note(c, w, text)
        w.log(text, LogKind.BODY)
        w.chronicle(text, 3, listOf(p), 5f)
        w.realm.fig(p.figureId)?.let { f ->
            f.died = w.year; f.deathCause = "on the road, $cause"
            w.realm.colony(f.colony)?.members?.remove(f.id)
            w.realm.record(w.year, w.dayOfYear, HType.DIED, f.id, -1, colony = f.colony, note = "on the road, $cause", importance = 3)
        }
        for (o in w.people) {
            val r = o.relations[p.id] ?: continue
            if (r.partner) { o.remember(w, MemoryKind.DEATH_PARTNER, p.id); r.partner = false }
            else if (r.opinion >= 20f) o.remember(w, MemoryKind.DEATH_FRIEND, p.id, scale = 0.6f + r.opinion / 100f)
            else if (r.opinion > -20f) o.remember(w, MemoryKind.DEATH_SOMEONE, p.id)
            o.relations.remove(p.id)
        }
        Notices.post(w, NoticeKind.DEATH, text, c.homeTile, key = "death-${p.id}", lifetime = 1800)
    }

    // ------------------------------------------------------------------ coming home

    private fun freeTileNear(w: World, from: Int): Int {
        for (r in 0..8) for (y in iy(from) - r..iy(from) + r) for (x in ix(from) - r..ix(from) + r) {
            if (!inMap(x, y) || max(kotlin.math.abs(x - ix(from)), kotlin.math.abs(y - iy(from))) != r) continue
            val i = idx(x, y, iz(from)); val t = w.tiles[i]
            if (t.passable && t.structure == null && t.blueprint == null && t.crop == null && t.itemCount == 0 && t.thing < 0 && !t.stockpile && t.corpse == 0 && t.carcass == null && w.graves?.containsKey(i) != true && w.people.none { it.tile == i }) return i
        }
        return from
    }

    private fun homecoming(w: World, c: Caravan) {
        val spot = freeTileNear(w, if (c.homeTile >= 0) c.homeTile else w.campTile())
        val t = w.tiles[spot]
        t.structure = Structure.CART; w.roomsDirty = true
        t.stockpile = false
        c.cartTile = spot
        for (o in w.people) if (o.tile == spot) { val n = w.neighbours(spot).firstOrNull { w.tiles[it].passable }; if (n != null) { o.x = ix(n) + 0.5f; o.y = iy(n) + 0.5f; o.prevX = o.x; o.prevY = o.y; o.path = null } }
        val back = alive(c)
        var n = 0
        for (p in back) {
            val tile = w.neighbours(spot).filter { w.tiles[it].passable }.let { l -> if (l.isEmpty()) null else l[w.rng.nextInt(l.size)] } ?: spot
            p.x = ix(tile) + 0.5f; p.y = iy(tile) + 0.5f; p.z = iz(tile); p.prevX = p.x; p.prevY = p.y; p.path = null
            p.caravan = 0; p.action = null; p.order = null
            val hungry = c.starved[p.id] ?: 0
            p.setNeed(Need.HUNGER, if (hungry > 0) 0.15f else 0.55f)
            p.setNeed(Need.ENERGY, 0.35f)
            p.setNeed(Need.HYGIENE, 0.3f)
            p.gainXp(w, Skill.ATHLETICS, 3f)
            if (!w.people.contains(p)) w.people.add(p)
            n++
        }
        val hard = c.lostGoods > 0 || back.size < c.members.size + (0) || c.starved.values.any { it > 0 }
        for (p in back) p.remember(w, if (hard) MemoryKind.CARAVAN_HARD else MemoryKind.CARAVAN_HOME, scale = 1f)
        // Unload: every item goes on the ground by the cart, marked to be hauled into storage.
        var units = 0
        for (k in CarryKind.values()) {
            val q = c.cart[k.ordinal]
            if (q > 0) { w.dropNear(spot, k, q); units += q; c.cart[k.ordinal] = 0 }
        }
        for (dy in -6..6) for (dx in -6..6) {
            val x = ix(spot) + dx; val y = iy(spot) + dy
            if (!inMap(x, y)) continue
            val i = idx(x, y, iz(spot))
            if (w.haulPending(i)) w.tiles[i].designation = Designation.HAUL
        }
        w.stockDirty = true
        c.trips++
        c.members.clear(); c.members.addAll(back)
        val col = w.realm.colony(c.dest)
        val text = "${c.name} came home from ${col?.name ?: "afar"} with ${back.joinToString(", ") { it.name }}: $units goods unloaded (sold ${c.sold}, bought ${c.bought}${if (c.lostGoods > 0) ", ${c.lostGoods} stolen" else ""})."
        c.lastResult = text
        note(c, w, text)
        w.log(text, LogKind.WORLD)
        w.chronicle(text, 2, back, 20f)
        Notices.post(w, NoticeKind.INFO, "${c.name} is back from ${col?.name ?: "afar"}", spot, key = "caravan-${c.id}-home-${c.trips}", lifetime = 1800)
        c.state = CState.PLANNING
        c.members.clear()
        c.wish.clear()
    }
}
