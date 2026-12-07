package com.averythin.world.sim

import java.io.Serializable
import java.util.Random
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin

class Fight(val a: Int, val b: Int, var ticksLeft: Int, val reason: String = "") : Serializable {
    var damageA = 0f
    var damageB = 0f
    val lines = ArrayList<String>()
    val wounds = ArrayList<String>()
    var armedA = false      // has drawn a weapon
    var armedB = false
    var deadly = false      // meant to kill
    var finishing = 0
    var id = 0                        // for the notice that lets the player watch
    var started = 0L
    var endTick = -1L
    var nameA = ""
    var nameB = ""
    var droppedA = false              // weapon knocked out of the hand
    var droppedB = false
    var round = 0
    var verdict = ""                  // how it ended
    var engaged = false               // a skilled pair settles in for a long fight
    var stoppedBy = -1                // someone who broke it up
    var dismissed = false             // cleared from the battle bar by the player
    companion object { private const val serialVersionUID = 4L }
}

class World(val seed: Long, realmIn: Realm? = null) : Serializable {
    companion object Gen {
        private const val serialVersionUID = 8L
        /** Simulate [historyYears] of world history, then found the player's colony with people from it. */
        fun create(seed: Long, historyYears: Int = 150): World {
            val w = World(seed)
            w.realm.simulate(historyYears.coerceAtLeast(20))
            w.generate()
            return w
        }

        /** A new colony in the same world: the history, the other colonies and the map of regions carry on; only the settlers and the ground they settle are new. */
        fun nextColony(old: World): World {
            val realm = old.realm
            Settlers.leave(old)
            realm.historyYears = old.year
            realm.year = old.year
            val w = World(old.seed * 31L + realm.colonies.size, realm)
            w.generate()
            return w
        }
    }

    val realm: Realm = realmIn ?: Realm(seed)
    @Transient private var floaterList: ArrayList<Floater>? = null
    val floaters: ArrayList<Floater> get() = floaterList ?: ArrayList<Floater>().also { floaterList = it }

    fun floater(x: Float, y: Float, text: String, color: Int) {
        floaters.add(Floater(x, y, text, color, tick + 30))
        if (floaters.size > 40) floaters.removeAt(0)
    }

    val home: Region get() = realm.regions[realm.homeRegion]
    val dayOfYear: Int get() = ((tick / TICKS_PER_DAY) % DAYS_PER_YEAR).toInt()

    /** Write something that happened into the world's history; actors and witnesses remember it. */
    fun chronicle(text: String, importance: Int, actors: List<Person>, witnessRadius: Float = 10f): HEvent {
        val figs = actors.mapNotNull { it.figureId.takeIf { f -> f >= 0 } }.toIntArray()
        val e = realm.record(year, dayOfYear, HType.LIVE, figs.getOrElse(0) { -1 }, figs.getOrElse(1) { -1 },
            colony = realm.playerColony, note = text, importance = importance, figuresInvolved = figs)
        for (p in people) {
            if (p in actors || (!p.asleep && !p.body.downed && actors.any { a -> hypot(a.x - p.x, a.y - p.y) < witnessRadius })) p.knows.add(e.id)
        }
        return e
    }

    val rng = Random(seed)
    /** Every cell of the world: levels -10..+10, each MAP_W x MAP_H. Index with idx(x, y, z). Saved by writeObject. */
    @Transient var tiles: Array<Tile> = Array(TOTAL_TILES) { Tile(if (iz(it) == 0) Terrain.GRASS else Terrain.AIR) }
    /** What every cell was when the world was made, mountain heights by column, and how damp each cell is. */
    val geo = ByteArray(TOTAL_TILES)
    val mh = ByteArray(LEVEL_TILES)
    val moist = ByteArray(TOTAL_TILES)
    val floods = ArrayList<Flood>()
    @Transient var floodChanged = false

    private fun writeObject(out: java.io.ObjectOutputStream) {
        out.defaultWriteObject()
        for (k in 0 until LEVEL_TILES) out.writeObject(tiles[GROUND * LEVEL_TILES + k])
        for (i in 0 until TOTAL_TILES) {
            if (i / LEVEL_TILES == GROUND) continue
            if (Levels.isPlain(this, i, tiles[i])) continue
            out.writeInt(i)
            out.writeObject(tiles[i])
        }
        out.writeInt(-1)
    }

    private fun readObject(inp: java.io.ObjectInputStream) {
        inp.defaultReadObject()
        val arr = arrayOfNulls<Tile>(TOTAL_TILES)
        for (k in 0 until LEVEL_TILES) arr[GROUND * LEVEL_TILES + k] = inp.readObject() as Tile
        while (true) {
            val i = inp.readInt()
            if (i < 0) break
            arr[i] = inp.readObject() as Tile
        }
        @Suppress("UNCHECKED_CAST")
        tiles = Array(TOTAL_TILES) { arr[it] ?: Levels.natural(this, it) }
        // Older saves know fewer kinds of goods: grow the stock count to fit.
        if (stock.size < CarryKind.values().size) { stock = IntArray(CarryKind.values().size); stockDirty = true }
    }
    val people = ArrayList<Person>()
    val dead = ArrayList<Person>()
    var exiledList: ArrayList<Person>? = null     // cast out by the player
    val logEntries = ArrayList<LogEntry>()
    val fights = ArrayList<Fight>()
    val animals = ArrayList<Animal>()
    var nextAnimal = 0
    val procedures = ArrayList<PlannedProcedure>()
    val things = HashMap<Int, Thing>()
    var nextThing = 0
    val bills = ArrayList<Bill>()
    var research: ResearchState? = null
    var noticeList: ArrayList<Notice>? = null
    var nextNotice = 1
    var nextFightId = 1
    var pastFights: ArrayList<Fight>? = null
    @Transient var zoneCache: Array<IntArray>? = null
    @Transient var zoneCacheTick = 0L
    @Transient var zoneDirty = true
    /** Tiles with dirt, blood, spills or fire (rebuilt after loading). */
    @Transient private var grimy: HashSet<Int>? = null
    @Transient private var burning: HashSet<Int>? = null
    fun grimySet(): HashSet<Int> {
        var s = grimy
        if (s == null) { s = HashSet(); for (i in tiles.indices) if (tiles[i].grimy) s.add(i); grimy = s }
        return s
    }
    fun fireSet(): HashSet<Int> {
        var s = burning
        if (s == null) { s = HashSet(); for (i in grimySet()) if (tiles[i].fire > 0) s.add(i); burning = s }
        return s
    }
    var tick: Long = 8L * TICKS_PER_HOUR
    var weather = Weather.CLEAR
    val rooms = HashMap<Int, Room>()
    var roomsDirty = true
    var stock = IntArray(CarryKind.values().size)
    var stockDirty = true
    var fireLit = true
    var fireFuelTicks = 120
    var campX = MAP_W / 2
    var campY = MAP_H / 2
    var passableCount = 1
    var snowSeenThisWinter = false
    var dryDays = 0
    var airField: Air? = null                                   // smoke, thin air and firedamp, tile by tile
    @Transient var coalFaces: IntArray? = null
    @Transient var coalAt = 0L
    @Transient var hotList: IntArray? = null
    var workSaved: HashMap<Long, SavedWork>? = null
    @Transient var hotAt = 0L
    var rainedToday = false
    var spoiledToday = 0
    var lastGasLog = 0L
    var graves: HashMap<Int, Grave>? = null
    var caravans: ArrayList<Caravan>? = null
    var caravanSeq = 0
    var ghosts: ArrayList<Ghost>? = null
    var festival: Party? = null
    var weddingList: ArrayList<WeddingPlan>? = null
    var festivalHistory: ArrayList<FestivalRecord>? = null
    var festivalsOff = false
    var bondState: BondState? = null
    var board: RoleBoard? = null
    var festivalSeason = 0          // 1 + the absolute season whose fair has been called
    var festivalLastTick = 0L

    /** A rough guess at tonight's coldest outdoor temperature, with early and late frosts at the edges of winter. */
    fun minTempTonight(): Float {
        val d = (day - 1) % DAYS_PER_SEASON
        val edge = if (season == Season.AUTUMN && d >= 6) -4f else if (season == Season.SPRING && d <= 2) -3f else 0f
        return season.baseTemp + climate + weather.tempMod - 6f + edge
    }
    var nextId = 0

    // ------------------------------------------------------------ time

    val day: Int get() = (tick / TICKS_PER_DAY).toInt() + 1
    val hour: Int get() = ((tick % TICKS_PER_DAY) / TICKS_PER_HOUR).toInt()
    val hourF: Float get() = (tick % TICKS_PER_DAY).toFloat() / TICKS_PER_HOUR
    val season: Season get() = Season.values()[((day - 1) / DAYS_PER_SEASON) % 4]
    val year: Int get() = realm.historyYears + (day - 1) / DAYS_PER_YEAR
    val isNight: Boolean get() = hour < 6 || hour >= 21

    val temperature: Float
        get() = season.baseTemp + climate + 6f * sin(((hourF - 9f) / 24f) * 2f * PI.toFloat()) + weather.tempMod

    /** Regional climate: biome plus latitude (the north of the world is colder). */
    val climate: Float get() = if (realm.homeRegion < 0) 0f else home.biome.tempOffset + (home.y.toFloat() / (realm.h - 1) - 0.5f) * 10f

    /** 0 = full night, 1 = full day. */
    val daylight: Float
        get() {
            val h = hourF
            return when {
                h < 5f || h >= 22f -> 0f
                h < 7f -> (h - 5f) / 2f
                h >= 19f -> 1f - (h - 19f) / 3f
                else -> 1f
            }
        }

    fun tile(x: Int, y: Int): Tile = tiles[idx(x, y)]

    @Transient private var spTick = -1L
    @Transient private var spList = IntArray(0)
    /** Every stockpile tile, listed once per tick so the AI need not scan all 86,000 cells for them. */
    fun stockpileTiles(): IntArray {
        if (spTick != tick) {
            spTick = tick
            var n = 0
            val tmp = IntArray(1024)
            var arr = tmp
            for (i in tiles.indices) if (tiles[i].stockpile) {
                if (n == arr.size) arr = arr.copyOf(n * 2)
                arr[n++] = i
            }
            spList = arr.copyOf(n)
        }
        return spList
    }

    // Stock totals across every stack on the map.
    val berries: Int get() = total(CarryKind.FOOD)
    val meals: Int get() = total(CarryKind.MEAL)
    val food: Int get() = berries + meals + total(CarryKind.MEAT) / 2
    val wood: Int get() = total(CarryKind.WOOD)
    val stone: Int get() = total(CarryKind.STONE)
    fun campTile(): Int = idx(campX, campY)
    fun distToFire(x: Float, y: Float): Float = hypot(x - (campX + 0.5f), y - (campY + 0.5f))
    fun nearFire(p: Person): Boolean = fireLit && distToFire(p.x, p.y) <= FIRE_RADIUS
    fun person(id: Int): Person? = people.firstOrNull { it.id == id }
    fun nameOf(id: Int): String = if (id < 0) "someone" else
        (people.firstOrNull { it.id == id } ?: dead.firstOrNull { it.id == id })?.name ?: "someone"

    var logCount = 0L

    fun log(text: String, kind: LogKind = LogKind.GENERAL) {
        logCount++
        logEntries.add(LogEntry(tick, text, kind))
        while (logEntries.size > 400) logEntries.removeAt(0)
    }

    // ------------------------------------------------------------ main loop

    fun update() {
        tick++
        for (p in ArrayList(people)) Ai.step(this, p)
        Social.updateFights(this)
        Festival.update(this)
        Beasts.update(this)
        if (tick % 5 == 0L) Grime.fireStep(this)
        if (floods.isNotEmpty() && tick % 2 == 0L) Levels.floodStep(this)
        if (floodChanged) { floodChanged = false; Levels.rescue(this); roomsDirty = true }
        if (roomsDirty) rebuildRooms()
        if (tick % 10 == 0L) {
            Atmosphere.step(this)
            if (tick % 30 == 0L) Smell.step(this)
            Graves.step(this)
            for (p in people) {
                p.body.recompute()
                p.insul = Gear.insulation(this, p)
                Life.updateBody(this, p)
                p.updateFeelings(this)
            }
            Social.ambient(this)
            for (p in people) { Substances.step(this, p); Grime.pool(this, p) }
            Grime.ambient(this)
            Bonds.ambient(this)
        }
        if (tick % 30 == 0L) for (p in people) p.updateThought(this)
        if (tick % TICKS_PER_HOUR == 0L) hourly()
        if (tick % TICKS_PER_DAY == 0L) daily()
        val deaths = people.filter { it.body.dead }
        for (d in deaths) handleDeath(d)
    }

    private fun hourly() {
        Beasts.hourly(this)
        Festival.hourly(this)
        Family.hourly(this)
        Inventory.hourly(this)
        Bonds.hourly(this)
        Grime.hourly(this)
        Roles.hourly(this)
        Care.hourly(this)
        Graves.hourly(this)
        Caravans.hourly(this)
        Levels.unstick(this)
        Care.woundWatch(this)
        Notices.stockWatch(this)
        if (tick % (6L * TICKS_PER_HOUR) == 0L) Zones.validate(this)
        for (p in people) if (!p.body.dead) { Composure.hourly(this, p); Substances.hourly(this, p) }
        // Weather
        if (rng.nextFloat() < 0.09f) {
            val opts = when (season) {
                Season.SPRING -> listOf(Weather.CLEAR, Weather.CLEAR, Weather.CLOUDY, Weather.RAIN, Weather.RAIN, Weather.STORM)
                Season.SUMMER -> listOf(Weather.CLEAR, Weather.CLEAR, Weather.CLEAR, Weather.CLOUDY, Weather.STORM)
                Season.AUTUMN -> listOf(Weather.CLEAR, Weather.CLOUDY, Weather.CLOUDY, Weather.RAIN, Weather.RAIN, Weather.STORM)
                Season.WINTER -> listOf(Weather.CLEAR, Weather.CLOUDY, Weather.SNOW, Weather.SNOW)
            }
            val nw = opts[rng.nextInt(opts.size)]
            if (nw != weather) {
                weather = nw
                log("The weather turns: ${nw.label.lowercase()}.")
            }
        }
        if (weather == Weather.SNOW && !snowSeenThisWinter) {
            snowSeenThisWinter = true
            for (p in people) if (!p.asleep && p.personality.openness > -0.3f) p.remember(this, MemoryKind.FIRST_SNOW)
        }
        if (season != Season.WINTER) snowSeenThisWinter = false

        // Campfire
        if (fireLit) {
            fireFuelTicks -= (TICKS_PER_HOUR * (if (season == Season.WINTER) 1.5f else 1f) * (if (weather == Weather.STORM) 1.5f else 1f)).toInt()
            while (fireFuelTicks <= 0 && takeNearest(campTile(), CarryKind.WOOD, 1) > 0) fireFuelTicks += 150
            if (fireFuelTicks <= 0) {
                fireLit = false
                log("The campfire has gone out. The camp needs wood.")
                for (p in people) if (!p.asleep) p.remember(this, MemoryKind.FIRE_OUT)
            }
        } else if (takeNearest(campTile(), CarryKind.WOOD, 1) > 0) {
            fireFuelTicks = 150; fireLit = true
            val lighter = people.filter { !it.asleep && !it.body.downed }.minByOrNull { distToFire(it.x, it.y) }
            log("${lighter?.name ?: "Someone"} relit the campfire.")
        }

        for (p in people) {
            val awake = !p.asleep && !p.body.downed
            // Body: bleeding, healing
            val bedRest = p.action?.type == ActionType.RECOVER && p.action?.stage == 1
            p.body.hourly(p.asleep || p.body.downed || bedRest || p.action?.type == ActionType.RELAX_FIRE, p.need(Need.HUNGER) > 0.2f)
            if (bedRest && tiles[p.tile].zone == ZoneType.MEDICAL.ordinal) p.body.extraHeal(0.6f)
            if (p.need(Need.HUNGER) <= 0f) {
                p.body.blood -= 0.004f
                if (p.body.blood < 0.25f) p.body.die("starvation")
            }
            // Bitter cold away from the fire bites fingers and toes.
            val indoors = tiles[p.tile].room >= 0
            if (p.need(Need.WARMTH) < 0.08f && !nearFire(p) && rng.nextFloat() < 0.15f) {
                val part = listOf(BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT)[rng.nextInt(4)]
                val res = p.body.hit(rng, InjuryType.FROSTBITE, 2f + rng.nextFloat() * 4f, "the cold", part)
                p.remember(this, MemoryKind.HURT, what = res.text.replace("their", "my"))
                log("${p.name} ${res.text} from the cold.")
                res.lostPart?.let { p.remember(this, MemoryKind.LOST_LIMB, what = "my ${it.label}") }
            }
            // Weather on the skin
            if (weather.wet && indoors) {
                if (awake && rng.nextFloat() < 0.3f) p.remember(this, MemoryKind.SHELTERED)
            } else if (weather.wet && !nearFire(p)) {
                if (p.has(Quirk.NATURE_LOVER)) { if (awake) p.remember(this, MemoryKind.ENJOYED_RAIN) }
                else p.remember(this, MemoryKind.SOAKED)
                p.addNeed(Need.HYGIENE, 0.05f)
            }
            // How the room they're in feels.
            val room = rooms[tiles[p.tile].room]
            if (awake && room != null && hour % 3 == 0) {
                when {
                    room.tiles.size < 6 -> p.remember(this, MemoryKind.CRAMPED)
                    room.score >= 45 -> p.remember(this, MemoryKind.NICE_ROOM, what = room.quality.lowercase(), scale = 0.6f + (room.score - 45f) / 40f)
                    room.score < 10 -> p.remember(this, MemoryKind.AWFUL_ROOM)
                }
            }
            if (weather == Weather.STORM && awake && p.personality.neuroticism > 0.1f && rng.nextFloat() < 0.5f)
                p.remember(this, MemoryKind.STORM_SCARE)
            if (hour == 6 && awake && p.personality.openness > -0.1f && weather != Weather.STORM && rng.nextFloat() < 0.6f)
                p.remember(this, MemoryKind.SUNRISE)
            if (isNight && awake && !p.has(Quirk.NIGHT_OWL) && distToFire(p.x, p.y) > 12f && p.personality.neuroticism > -0.2f &&
                people.none { it !== p && hypot(it.x - p.x, it.y - p.y) < 5f })
                p.remember(this, MemoryKind.DARK_ALONE)
            if (isNight && awake && p.has(Quirk.NIGHT_OWL)) p.remember(this, MemoryKind.QUIET_NIGHT)
            if (awake && p.has(Quirk.NATURE_LOVER) && treesAround(p.tileX, p.tileY, 3) >= 4) p.remember(this, MemoryKind.AMONG_TREES)
            if (awake && p.has(Quirk.LONER) && people.count { it !== p && hypot(it.x - p.x, it.y - p.y) < 3.5f } >= 3)
                p.remember(this, MemoryKind.CROWDED)
            if (p.exploredThisHour > 25 && p.personality.openness > 0f) p.remember(this, MemoryKind.EXPLORED)
            p.exploredThisHour = 0
            // Opinions drift slowly back toward natural compatibility
            for (r in p.relations.values) r.opinion += (r.compat - r.opinion) * 0.01f
            Life.hourly(this, p)
            p.updateAmbitions(this)
            p.failedTargets.entries.removeAll { it.value < tick }
            if (awake && p.failedTargets.size > 6) breakOutIfTrapped(p)
        }

        // Crops grow in the warm months.
        Farming.hourly(this)
        for (i in tiles.indices) {
            val t = tiles[i]
            val c = t.crop ?: continue
            if (t.cropGrowth !in 0f..0.999f) continue
            val growth = Farming.growth(this, i, c)
            if (growth > 0f) t.cropGrowth = (t.cropGrowth + growth / (c.days * 24f)).coerceAtMost(1f)
        }
        // Wear, fine clothes and habits.
        for (p in people) {
            val awake = !p.asleep && !p.body.downed
            for (slot in Slot.values()) Gear.worn(this, p, slot)?.let {
                it.wear += 0.00028f * (if (p.action?.type?.skill != null) 1.4f else 1f) * (if (weather.wet && !tiles[p.tile].let { t -> t.room >= 0 }) 1.5f else 1f)
                if (it.wear >= 1f) Gear.breakThing(this, p, it)
            }
            if (awake && hour % 4 == 0) {
                if (p.age >= 13 && Gear.bareSlots(this, p) >= 2) p.remember(this, MemoryKind.NOTHING_TO_WEAR)
                else if (Gear.finery(this, p) > 0.4f && rng.nextFloat() < 0.5f) p.remember(this, MemoryKind.WORE_FINE, scale = 0.5f + Gear.finery(this, p))
            }
            p.alcoholHabit = max(0f, p.alcoholHabit - 0.0016f)
            p.tobaccoHabit = max(0f, p.tobaccoHabit - 0.0016f)
            if (awake && hour % 6 == 0) {
                if (p.alcoholHabit > 0.4f && tick - p.lastDrink > 12L * TICKS_PER_HOUR) p.remember(this, MemoryKind.CRAVING, what = "a drink")
                if (p.tobaccoHabit > 0.4f && tick - p.lastSmoke > 12L * TICKS_PER_HOUR) p.remember(this, MemoryKind.CRAVING, what = "a smoke")
            }
            // Admiring fine things in the room.
            val room = rooms[tiles[p.tile].room]
            if (awake && room != null && hour % 3 == 1 && rng.nextFloat() < 0.35f) {
                val d = room.tiles.mapNotNull { thing(tiles[it].thing)?.takeIf { th -> th.placed } }.maxByOrNull { it.kind.beauty * it.quality }
                if (d != null) p.remember(this, MemoryKind.ADMIRED_DECOR, what = d.name, scale = 0.6f + d.quality)
            }
        }

        // Bushes
        for (t in tiles) if (t.feature == Feature.BUSH && t.berries == 0) {
            if (season != Season.WINTER) t.regrow -= TICKS_PER_HOUR
            if (t.regrow <= 0) t.berries = 4 + rng.nextInt(3)
        }
    }

    private fun daily() {
        Craft.autoBills(this)
        Roles.daily(this)
        Farming.daily(this)
        Research.daily(this)
        Beasts.daily(this)
        Graves.daily(this)
        Life.daily(this)
        for (p in people) Physique.daily(this, p)
        // The rest of the world lives on: each new year, every other colony has its year too.
        if (year > realm.year) {
            val before = realm.events.size
            realm.advance(year)
            val big = realm.events.subList(before, realm.events.size).filter { it.importance >= 3 }
            log("A new year begins: year $year." + if (big.isNotEmpty()) " Far away, ${big.size} notable things happened this past year." else "", LogKind.WORLD)
        }
        // A few new trees sprout next to old ones.
        var sprouted = 0
        repeat(60) {
            if (sprouted >= 3) return@repeat
            val x = rng.nextInt(MAP_W); val y = rng.nextInt(MAP_H)
            val t = tile(x, y)
            if (t.terrain == Terrain.GRASS && t.feature == Feature.NONE && t.structure == null && t.blueprint == null &&
                !t.floored && !t.stockpile && t.itemCount == 0 && t.room < 0 && treesAround(x, y, 1) > 0 &&
                hypot((x - campX).toFloat(), (y - campY).toFloat()) > 6f && t.crop == null && t.carcass == null && t.corpse == 0 && t.thing < 0 && t.zone == 0 && t.designation == Designation.NONE &&
                graves?.containsKey(idx(x, y, 0)) != true &&
                people.none { kotlin.math.abs(it.x - (x + 0.5f)) < 1.6f && kotlin.math.abs(it.y - (y + 0.5f)) < 1.6f } &&
                animals.none { kotlin.math.abs(it.x - (x + 0.5f)) < 1.2f && kotlin.math.abs(it.y - (y + 0.5f)) < 1.2f }) {
                t.feature = Feature.TREE; sprouted++
            }
        }
    }

    /** Someone walled in with no way to camp takes apart the nearest wall or door. */
    private fun breakOutIfTrapped(p: Person) {
        if (Pathfinder.find(this, p.tile, campTile(), true) != null) return
        var best = -1; var bestD = Float.MAX_VALUE
        for (y in p.tileY - 6..p.tileY + 6) for (x in p.tileX - 6..p.tileX + 6) {
            if (!inMap(x, y) || !tile(x, y).isWallLike) continue
            val i = idx(x, y)
            if (Pathfinder.find(this, p.tile, i, true) == null) continue
            val d = hypot((x - campX).toFloat(), (y - campY).toFloat())
            if (d < bestD) { bestD = d; best = i }
        }
        var tree = false
        if (best < 0) {
            // Boxed in by saplings: cut the nearest tree that can be reached.
            bestD = Float.MAX_VALUE
            for (y in p.tileY - 4..p.tileY + 4) for (x in p.tileX - 4..p.tileX + 4) {
                if (!inMap(x, y) || tile(x, y).feature != Feature.TREE) continue
                val i = idx(x, y)
                if (Pathfinder.find(this, p.tile, i, true) == null) continue
                val d = hypot((x - p.x).toFloat(), (y - p.y).toFloat()) + 0.5f * hypot((x - campX).toFloat(), (y - campY).toFloat())
                if (d < bestD) { bestD = d; best = i }
            }
            if (best < 0) return
            tree = true
        }
        designate(best, if (tree) Designation.CHOP else Designation.DECONSTRUCT)
        cancelAction(p)
        p.order = Order(OrderType.WORK, best)
        p.failedTargets.clear()
        if (tree) {
            p.order = null
            tiles[best].reservedBy = p.id
            p.action = Action(ActionType.CHOP, best, ordered = true)
            log("${p.name} was hemmed in by trees and is cutting a way out.", LogKind.WORK)
            return
        }
        log("${p.name} was walled in and is breaking out.", LogKind.WORK)
        chronicle("${p.name} found ${if (p.female) "herself" else "himself"} walled in and broke out.", 1, listOf(p))
    }

    private fun world_recent(p: Person): Boolean = p.lastHurtBy >= 0 && tick - p.lastHurtTick < 2 * TICKS_PER_DAY

    fun treesAround(x: Int, y: Int, r: Int): Int {
        var n = 0
        for (yy in y - r..y + r) for (xx in x - r..x + r) if (inMap(xx, yy) && tile(xx, yy).feature == Feature.TREE) n++
        return n
    }

    // ------------------------------------------------------------ helpers used by AI

    fun cancelAction(p: Person) {
        val a = p.action ?: return
        if (a.target >= 0 && tiles[a.target].reservedBy == p.id) tiles[a.target].reservedBy = -1
        a.plan?.let { if (it.doctor == p.id) it.doctor = -1 }
        if (a.type == ActionType.CARRY) person(a.person)?.carriedBy = 0
        if (p.carryBody != 0) Care.dropBody(this, p)
        if (p.carryCarcass != null) Graves.dropCarcass(this, p)
        if ((a.type == ActionType.BURY || a.type == ActionType.HAUL_CARCASS) && a.aux >= 0 && tiles[a.aux].reservedBy == p.id) tiles[a.aux].reservedBy = -1
        // A half-finished craft gives its materials back.
        val got = a.fetched
        if (a.type == ActionType.CRAFT && got != null) {
            val r = Recipes.get(a.recipe)
            if (r != null) for ((k, pair) in r.inputs.withIndex()) if (got[k] > 0) dropNear(p.tile, pair.first, got[k])
            a.fetched = null
        }
        p.action = null
        p.path = null
    }

    /** Materials that other people are on their way to fetch for a craft. */
    fun reservedMaterials(except: Person?): Map<CarryKind, Int> {
        val m = HashMap<CarryKind, Int>()
        for (o in people) {
            val a = o.action ?: continue
            if (o === except || a.type != ActionType.CRAFT || a.fetched == null) continue
            val r = Recipes.get(a.recipe) ?: continue
            for ((i, pair) in r.inputs.withIndex()) {
                val missing = pair.second - (a.fetched!![i])
                if (missing > 0) m[pair.first] = (m[pair.first] ?: 0) + missing
            }
        }
        return m
    }

    fun rollAmbition(p: Person): Ambition? {
        val per = p.personality
        val opts = ArrayList<Pair<Float, Ambition>>()
        val passionate = Skill.values().filter { p.skill(it).passion != Passion.NONE && it != Skill.ATHLETICS }
        for (s in passionate) {
            val t = (p.skill(s).level + 5).coerceAtMost(20)
            if (p.ambitions.none { it.kind == AmbitionKind.MASTER_SKILL && it.skill == s && !it.done })
                opts.add((if (p.skill(s).passion == Passion.PASSIONATE) 3f else 1.5f) to Ambition(AmbitionKind.MASTER_SKILL, s, t))
        }
        val friends = p.relations.values.count { it.isFriend }
        opts.add((1f + per.extraversion * 1.5f) to Ambition(AmbitionKind.MAKE_FRIENDS, null, (friends + 2).coerceAtMost(people.size - 1).coerceAtLeast(1)))
        if (p.partnerId() < 0) opts.add((0.8f + (if (p.has(Quirk.ROMANTIC)) 3f else 0f)) to Ambition(AmbitionKind.FIND_LOVE, null, 1))
        opts.add((0.8f + per.agreeableness + per.neuroticism * 0.5f) to Ambition(AmbitionKind.BE_LIKED, null, 25))
        val exploredPct = p.exploredCount * 100 / max(1, passableCount)
        if (exploredPct < 80) opts.add((0.8f + per.openness * 2f) to Ambition(AmbitionKind.EXPLORE, null, (exploredPct + 30).coerceAtMost(90)))
        opts.add((0.8f + per.conscientiousness * 1.5f) to Ambition(AmbitionKind.PROVIDE, null, p.foodDelivered + 30))
        if (bedOf(p).let { it < 0 || roomAt(it)?.beds != 1 })
            opts.add((0.7f - per.extraversion * 0.8f + (if (p.has(Quirk.LONER)) 1.5f else 0f)) to Ambition(AmbitionKind.OWN_ROOM, null, 1))
        val valid = opts.filter { it.first > 0f && p.ambitions.none { a -> !a.done && a.kind == it.second.kind && a.skill == it.second.skill } }
        if (valid.isEmpty()) return null
        var r = rng.nextFloat() * valid.sumOf { it.first.toDouble() }.toFloat()
        for (o in valid) { r -= o.first; if (r <= 0f) return o.second }
        return valid.last().second
    }

    fun handleDeath(p: Person) {
        cancelAction(p)
        people.remove(p)
        dead.add(p)
        for (f in fights.filter { it.a == p.id || it.b == p.id }) Social.endRecord(this, f, "${p.name} died")
        fights.removeAll { it.a == p.id || it.b == p.id }
        procedures.removeAll { it.patient == p.id }
        Care.dropBody(this, p)
        p.carriedBy = 0
        Care.layBody(this, p)
        Notices.post(this, NoticeKind.DEATH, "${p.name} has died (${p.body.causeOfDeath})", p.tile, key = "death-${p.id}", lifetime = 1800)
        for (t in tiles) {
            if (t.reservedBy == p.id) t.reservedBy = -1
            if (t.owner == p.id) t.owner = -1
        }
        if (p.carry != CarryKind.NONE && p.carryAmount > 0) dropNear(p.tile, p.carry, p.carryAmount, p.carryQuality)
        for (s in Inventory.pack(p)) if (s.count > 0) dropNear(p.tile, s.kind, s.count, s.quality)
        Inventory.pack(p).clear()
        for (id in p.gear.toList()) thing(id)?.let { dropThingNear(it, p.tile) }
        p.gear.clear()
        thing(p.carryThing)?.let { dropThingNear(it, p.tile) }
        p.carryThing = -1
        log("${p.name} has died (${p.body.causeOfDeath}).", LogKind.BODY)
        val killer = if (world_recent(p)) person(p.lastHurtBy) else null
        realm.fig(p.figureId)?.let { f ->
            f.died = year; f.deathCause = "of ${p.body.causeOfDeath}"; f.killer = killer?.figureId ?: -1
            realm.colony(f.colony)?.members?.remove(f.id)
            val e = realm.record(year, dayOfYear, HType.DIED, f.id, killer?.figureId ?: -1, colony = f.colony, note = "of ${p.body.causeOfDeath}", importance = 3)
            for (o in people) o.knows.add(e.id)
        }
        for (o in people) {
            val r = o.relations[p.id] ?: continue
            if (r.partner) { o.remember(this, MemoryKind.DEATH_PARTNER, p.id); r.partner = false }
            else if (r.opinion >= 20f) o.remember(this, MemoryKind.DEATH_FRIEND, p.id, scale = 0.6f + r.opinion / 100f)
            else if (r.opinion > -20f) o.remember(this, MemoryKind.DEATH_SOMEONE, p.id)
            o.relations.remove(p.id)
            if (o.action?.person == p.id) cancelAction(o)
        }
    }

    /** Cast someone out of the colony for good. They take only what they wear and leave. */
    fun exile(p: Person): Boolean {
        if (p.body.dead || p !in people || people.size <= 1) return false
        cancelAction(p)
        p.order = null
        p.path = null
        Roles.release(this, p, true)
        Bonds.circleOf(this, p)?.let { Bonds.leave(this, it, p, "was driven out of") }
        for (f in fights.filter { it.a == p.id || it.b == p.id }) Social.endRecord(this, f, "${p.name} was exiled")
        fights.removeAll { it.a == p.id || it.b == p.id }
        procedures.removeAll { it.patient == p.id }
        p.carriedBy = 0
        for (t in tiles) {
            if (t.reservedBy == p.id) t.reservedBy = -1
            if (t.owner == p.id) t.owner = -1
        }
        if (p.carry != CarryKind.NONE && p.carryAmount > 0) { dropNear(p.tile, p.carry, p.carryAmount, p.carryQuality); p.carry = CarryKind.NONE; p.carryAmount = 0 }
        for (s in Inventory.pack(p)) if (s.count > 0) dropNear(p.tile, s.kind, s.count, s.quality)
        Inventory.pack(p).clear()
        thing(p.carryThing)?.let { dropThingNear(it, p.tile) }
        p.carryThing = -1
        people.remove(p)
        (exiledList ?: ArrayList<Person>().also { exiledList = it }).add(p)
        log("${p.name} was exiled from the colony.", LogKind.SOCIAL)
        chronicle("${p.name} was exiled from the colony.", 3, listOf(p), 12f)
        realm.fig(p.figureId)?.let { f -> realm.colony(f.colony)?.members?.remove(f.id) }
        for (o in people) {
            val r = o.relations[p.id]
            if (r != null && r.partner) { o.remember(this, MemoryKind.EXILED_PARTNER, p.id); r.partner = false }
            else if (r != null && r.opinion >= 20f) o.remember(this, MemoryKind.EXILED_FRIEND, p.id, scale = 0.6f + r.opinion / 100f)
            else if (!o.asleep && Social.dist(o, p) < 14f) o.remember(this, MemoryKind.SAW_EXILE, p.id)
            if (o.action?.person == p.id) cancelAction(o)
        }
        return true
    }

    // ------------------------------------------------------------ player orders

    /** True when something here is out of place and could be carried: loose goods, a thing, a body or a carcass. */
    fun haulPending(i: Int): Boolean {
        val t = tiles[i]
        if (t.blueprint != null) return false
        return (t.itemCount > 0 && t.itemMisplaced()) ||
            (t.thing >= 0 && (!t.stockpile || !t.takesThings()) && things[t.thing]?.let { it.placed || it.owner >= 0 } == false) ||
            (t.corpse != 0 && t.zone != ZoneType.MORGUE.ordinal) ||
            (t.carcass?.let { !t.stockpile && Decay.carcassStage(this, it) < 2 } == true)
    }

    fun designate(i: Int, d: Designation): Boolean {
        val t = tiles[i]
        val ok = when (d) {
            Designation.CHOP -> t.feature == Feature.TREE
            Designation.HARVEST -> t.feature == Feature.BUSH
            Designation.MINE -> t.feature == Feature.BOULDER || (t.cell.mineable && t.structure == null && t.blueprint == null)
            Designation.DIG_DOWN -> canDigDown(i) == null
            Designation.DIG -> t.terrain == Terrain.SAND && t.feature == Feature.NONE && t.structure == null && t.blueprint == null && t.crop == null
            Designation.DECONSTRUCT -> t.structure != null || t.floored
            Designation.GRAVE -> Graves.canMark(this, i)
            Designation.HAUL -> haulPending(i)
            Designation.NONE -> true
        }
        if (ok) t.designation = d
        return ok
    }

    fun orderPerson(p: Person, tile: Int) {
        val t = tiles[tile]
        val work = t.feature == Feature.TREE || t.feature == Feature.BUSH || t.feature == Feature.BOULDER || t.cell.mineable || t.designation == Designation.DIG_DOWN ||
            t.blueprint != null || t.designation == Designation.DECONSTRUCT || t.structure == Structure.STOVE ||
            t.structure?.isBench == true || t.crop != null || t.designation == Designation.DIG ||
            (t.itemCount > 0 && (!t.stockpile || !t.takes(t.item))) || (t.thing >= 0 && (!t.stockpile || !t.takesThings()) && things[t.thing]?.placed != true)
        val type = if (work) OrderType.WORK else OrderType.MOVE
        if (type == OrderType.MOVE && !t.passable) return
        if (type == OrderType.WORK && (t.cell.mineable || t.designation == Designation.DIG_DOWN) && t.designation == Designation.NONE) t.designation = if (t.cell.mineable) Designation.MINE else t.designation
        p.order = Order(type, tile)
        if (p.asleep) {
            p.asleep = false
            p.remember(this, MemoryKind.WOKEN_UP)
        }
        cancelAction(p)
    }

    /** Mark a tile as a farm plot (or clear it). */
    fun setField(i: Int, crop: Crop?): Boolean {
        val t = tiles[i]
        if (crop == null) { t.crop = null; t.cropGrowth = -1f; return true }
        if ((t.terrain != Terrain.GRASS && t.terrain != Terrain.DIRT) || t.feature != Feature.NONE || t.structure != null ||
            t.blueprint != null || t.floored || t.itemCount > 0 || t.thing >= 0) return false
        if (t.crop != crop) { t.crop = crop; t.cropGrowth = -1f }
        t.stockpile = false
        return true
    }

    fun planProcedure(patient: Person, proc: Procedure, part: BodyPart?) {
        if (procedures.any { it.patient == patient.id && it.procedure == proc && it.part == part }) return
        procedures.add(PlannedProcedure(patient.id, proc, part))
        log("${proc.label}${part?.let { " (${it.label})" } ?: ""} planned for ${patient.name}.")
    }

    // ------------------------------------------------------------ generation


    private fun noise(seedOff: Int, x: Float, y: Float): Float {
        fun hash(ix: Int, iy: Int): Float {
            var h = ix * 374761393 + iy * 668265263 + (seed.toInt() + seedOff) * 1442695041
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0xffff) / 65535f
        }
        fun smooth(t: Float) = t * t * (3 - 2 * t)
        val x0 = floor(x).toInt(); val y0 = floor(y).toInt()
        val fx = smooth(x - x0); val fy = smooth(y - y0)
        val a = hash(x0, y0); val b = hash(x0 + 1, y0); val c = hash(x0, y0 + 1); val d = hash(x0 + 1, y0 + 1)
        return (a + (b - a) * fx) + ((c + (d - c) * fx) - (a + (b - a) * fx)) * fy
    }

    private fun fbm(off: Int, x: Float, y: Float): Float {
        var v = 0f; var amp = 0.5f; var f = 1f / 14f
        repeat(4) { v += noise(off + it * 17, x * f, y * f) * amp; amp *= 0.5f; f *= 2f }
        return v / 0.9375f
    }

    private fun generate() {
        Settlers.found(this)
        val b = home.biome
        for (y in 0 until MAP_H) for (x in 0 until MAP_W) {
            val h = fbm(1, x.toFloat(), y.toFloat())
            val m = fbm(99, x.toFloat(), y.toFloat())
            val t = tile(x, y)
            t.terrain = when {
                h < 0.30f + (b.wet - 1f) * 0.04f -> Terrain.WATER
                h < 0.34f -> Terrain.SAND
                h > 0.70f - (b.rocks - 1f) * 0.06f -> Terrain.ROCKY
                m < 0.35f -> Terrain.DIRT
                else -> Terrain.GRASS
            }
            when (t.terrain) {
                Terrain.ROCKY -> if (rng.nextFloat() < 0.22f) t.feature = Feature.BOULDER
                Terrain.GRASS -> {
                    if (m > 0.62f - b.trees * 0.06f && rng.nextFloat() < (0.45f * b.trees).coerceAtMost(0.85f)) t.feature = Feature.TREE
                    else if (rng.nextFloat() < 0.035f * (0.4f + b.fertility)) t.feature = Feature.BUSH
                }
                Terrain.DIRT -> if (rng.nextFloat() < 0.04f * b.trees) t.feature = Feature.TREE
                else -> {}
            }
        }
        // Camp: the dry spot closest to the centre with plenty of land around it.
        var best = idx(MAP_W / 2, MAP_H / 2); var bestScore = Float.MAX_VALUE
        for (y in 10 until MAP_H - 10) for (x in 10 until MAP_W - 10) {
            var land = 0
            for (yy in y - 5..y + 5) for (xx in x - 5..x + 5) if (tile(xx, yy).terrain != Terrain.WATER) land++
            val score = hypot((x - MAP_W / 2).toFloat(), (y - MAP_H / 2).toFloat()) + (121 - land) * 2f
            if (score < bestScore) { bestScore = score; best = idx(x, y) }
        }
        campX = ix(best); campY = iy(best)
        for (yy in campY - 4..campY + 4) for (xx in campX - 4..campX + 4) {
            val t = tile(xx, yy)
            if (hypot((xx - campX).toFloat(), (yy - campY).toFloat()) <= 4.2f) {
                t.terrain = if (abs(xx - campX) + abs(yy - campY) <= 2) Terrain.DIRT else Terrain.GRASS
                t.feature = Feature.NONE
            }
        }
        tile(campX, campY).feature = Feature.CAMPFIRE
        // A starting storage area just south of the fire, with supplies.
        for (yy in campY + 2..campY + 3) for (xx in campX - 2..campX + 2) if (inMap(xx, yy) && tile(xx, yy).passable) tile(xx, yy).stockpile = true
        val spots = tiles.indices.filter { tiles[it].stockpile }
        if (spots.size >= 2) {
            addItemAt(spots[0], CarryKind.FOOD, 16)
            addItemAt(spots[1], CarryKind.WOOD, 14)
        }
        // Make sure there is food, wood and water within reach.
        placeNear(Feature.BUSH, 5, 6, 10)
        placeNear(Feature.TREE, 8, 7, 14)
        placeNear(Feature.BOULDER, 5, 8, 16)
        if (tiles.none { it.terrain == Terrain.WATER }) {
            val px = (campX + 9).coerceAtMost(MAP_W - 4); val py = campY
            for (yy in py - 2..py + 2) for (xx in px - 2..px + 2) if (inMap(xx, yy)) { tile(xx, yy).terrain = Terrain.WATER; tile(xx, yy).feature = Feature.NONE }
        }
        for (t in tiles) if (t.feature == Feature.BUSH) t.berries = 4 + rng.nextInt(3)
        // Iron veins: some boulders hold ore, and a few are always within reach of camp.
        for (t in tiles) if (t.feature == Feature.BOULDER && rng.nextFloat() < 0.3f) t.vein = true
        run {
            val near = tiles.indices.filter { tiles[it].feature == Feature.BOULDER && hypot((ix(it) - campX).toFloat(), (iy(it) - campY).toFloat()) < 22f }.shuffled(rng)
            var have = near.count { tiles[it].vein }
            for (i in near) { if (have >= 3) break; if (!tiles[i].vein) { tiles[i].vein = true; have++ } }
        }
        Levels.build(this)
        passableCount = tiles.count { it.passable && it.surface }.coerceAtLeast(1)
        Beasts.populate(this)

        val founders = realm.colony(realm.playerColony)!!.members.mapNotNull { realm.fig(it) }
        for ((i, f) in founders.withIndex()) {
            val angle = i / founders.size.toFloat() * 2f * PI.toFloat()
            var sx = campX + (2.5f * kotlin.math.cos(angle)).toInt()
            var sy = campY + (2.5f * sin(angle)).toInt()
            if (!tile(sx, sy).passable) { sx = campX + 1; sy = campY + 1 }
            people.add(Names.fromFigure(this, nextId++, f, sx + 0.5f, sy + 0.5f))
        }
        for (p in people) Life.setup(this, p)
        for (a in people) for (o in people) if (a !== o) a.relations[o.id] = Social.newRelation(this, a, o)
        Settlers.bond(this)
        Gear.startingKit(this)
        for (p in people) Inventory.enforce(this, p)
        for (p in people) {
            Ai.markExplored(this, p)
            p.exploredThisHour = 0
            rollAmbition(p)?.let { p.ambitions.add(it) }
            if (rng.nextFloat() < 0.5f) rollAmbition(p)?.let { p.ambitions.add(it) }
            p.updateFeelings(this)
            p.updateThought(this)
        }
        val col = realm.colony(realm.playerColony)!!
        val origin = realm.colony(col.parent)
        log("${people.size} settlers${origin?.let { " from ${it.name}" } ?: ""} make camp in ${home.name}. ${season.label} of year $year.", LogKind.WORLD)
    }

    private fun placeNear(f: Feature, count: Int, minR: Int, maxR: Int) {
        var have = 0
        for (t in tiles.indices) {
            val d = hypot((ix(t) - campX).toFloat(), (iy(t) - campY).toFloat())
            if (tiles[t].feature == f && d <= maxR) have++
        }
        var tries = 0
        while (have < count && tries++ < 500) {
            val x = campX + rng.nextInt(maxR * 2 + 1) - maxR
            val y = campY + rng.nextInt(maxR * 2 + 1) - maxR
            if (!inMap(x, y)) continue
            val d = hypot((x - campX).toFloat(), (y - campY).toFloat())
            val t = tile(x, y)
            if (d < minR || d > maxR || t.terrain == Terrain.WATER || t.feature != Feature.NONE) continue
            if (f == Feature.BOULDER) t.terrain = Terrain.ROCKY
            t.feature = f
            have++
        }
    }
}
