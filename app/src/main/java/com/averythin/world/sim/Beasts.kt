package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ==================================================================== species

/** What an animal is: how tough, how fast, how wary, what it yields, whether it fights. */
enum class Species(
    val label: String,
    val plural: String,
    val maxHp: Float,
    val walk: Float,          // tiles per tick while grazing
    val run: Float,           // tiles per tick when fleeing or charging
    val alert: Float,         // how far away it notices people
    val meat: Int,
    val hides: Int,
    val pelts: Int,
    val predator: Boolean,
    val fights: Boolean,      // will turn on a person when cornered or hurt
    val dodge: Float,         // how hard it is to land a blow
    val cap: Int,             // how many the land can hold
    val parts: List<String>
) {
    RABBIT("rabbit", "rabbits", 6f, 0.07f, 0.55f, 6f, 2, 0, 0, false, false, 0.35f, 18, listOf("head", "back", "flank", "haunch")),
    DEER("deer", "deer", 42f, 0.08f, 0.56f, 9f, 9, 2, 0, false, true, 0.12f, 10, listOf("head", "neck", "shoulder", "flank", "haunch", "foreleg", "belly")),
    BOAR("boar", "boars", 58f, 0.07f, 0.55f, 5f, 11, 2, 0, false, true, 0.05f, 5, listOf("head", "neck", "shoulder", "flank", "haunch", "foreleg", "belly")),
    WOLF("wolf", "wolves", 36f, 0.12f, 0.68f, 12f, 4, 0, 2, true, true, 0.15f, 6, listOf("head", "neck", "shoulder", "flank", "haunch", "foreleg", "belly")),
    BEAR("bear", "bears", 125f, 0.09f, 0.55f, 9f, 16, 0, 3, true, true, 0.02f, 2, listOf("head", "neck", "shoulder", "flank", "haunch", "foreleg", "belly"));

    val dangerous: Boolean get() = this == BOAR || this == WOLF || this == BEAR
    val game: Boolean get() = !predator
}

enum class AState(val label: String) {
    GRAZE("Grazing"), REST("Resting"), FLEE("Fleeing"), STALK("Stalking"), ATTACK("Attacking")
}

class Animal(val id: Int, val species: Species, var x: Float, var y: Float, val female: Boolean) : Serializable {
    var prevX = x
    var prevY = y
    var hp = species.maxHp
    var bleed = 0f                 // hp lost per tick from open wounds
    var state = AState.GRAZE
    var timer = 0                  // ticks left in the current state
    var destX = x
    var destY = y
    var target = -1                // the person it is after
    var prey = -1                  // the animal a predator is after
    var hostile = false            // has been hurt by, or has attacked, a person
    var marked = false             // the player wants it hunted
    var fed = 0.8f                 // predators and boars
    var wary = 0                   // ticks of extra jumpiness after a scare
    var stuck = 0
    var pack = -1                  // wolves: id of the pack leader
    var kills = 0                  // people it has killed
    var mauled = 0                 // people it has hurt
    var lastAttack = -1000L
    var woundNotes = ArrayList<String>()
    var born = 0L
    var trust = 0f                 // 0..1: how much it trusts the colony
    var ownerId = -1               // the person it follows, once it is tame
    var petName = ""
    val tame: Boolean get() = ownerId >= 0
    private var petVer = 1         // 0 in saves made before pets existed: their ownerId/petName fields were never set

    private fun readObject(inp: java.io.ObjectInputStream) {
        inp.defaultReadObject()
        if (petVer == 0) { ownerId = -1; petName = ""; trust = 0f; petVer = 1 }
    }

    val tileX: Int get() = x.toInt().coerceIn(0, MAP_W - 1)
    val tileY: Int get() = y.toInt().coerceIn(0, MAP_H - 1)
    val tile: Int get() = idx(tileX, tileY)

    val health: Float get() = (hp / species.maxHp).coerceIn(0f, 1f)

    fun healthWord(): String = when {
        health > 0.97f && bleed <= 0f -> "unhurt"
        health > 0.75f -> "lightly wounded"
        health > 0.45f -> "wounded"
        health > 0.2f -> "badly wounded"
        else -> "dying"
    }

    companion object { private const val serialVersionUID = 1L }
}

fun World.animal(id: Int): Animal? = if (id < 0) null else animals.firstOrNull { it.id == id }

/** The animal standing on or beside tile [i], if any. */
fun World.animalAt(i: Int): Animal? {
    var best: Animal? = null; var bestD = 1.6f
    val cx = ix(i) + 0.5f; val cy = iy(i) + 0.5f
    for (a in animals) {
        val d = hypot(a.x - cx, a.y - cy)
        if (d < bestD) { bestD = d; best = a }
    }
    return best
}

// ==================================================================== behaviour

object Beasts {
    private val CMB = 0xFFFF7A6B.toInt()
    private val MISS = 0xFFD7DEE6.toInt()
    private val GOOD = 0xFF8FD694.toInt()
    private val ANGLES = floatArrayOf(0f, 0.6f, -0.6f, 1.2f, -1.2f, 1.9f, -1.9f)

    fun article(s: String) = if (s.isNotEmpty() && s[0] in "aeiou") "an $s" else "a $s"
    private fun pos(p: Person) = if (p.female) "her" else "his"

    // ------------------------------------------------------------ population

    private fun standable(world: World, x: Float, y: Float): Boolean {
        val xi = x.toInt(); val yi = y.toInt()
        if (x < 0f || y < 0f || !inMap(xi, yi)) return false
        val t = world.tile(xi, yi)
        return t.passable && t.room < 0 && !t.isWallLike && t.blueprint?.blocks != true
    }

    private fun spawnSpot(world: World, minCamp: Float, maxCamp: Float = 99f): Pair<Float, Float>? {
        repeat(80) {
            val x = world.rng.nextInt(MAP_W); val y = world.rng.nextInt(MAP_H)
            val t = world.tile(x, y)
            if (t.terrain == Terrain.WATER || t.terrain == Terrain.SAND && world.rng.nextFloat() < 0.7f || !t.passable || t.structure != null) return@repeat
            val d = hypot((x - world.campX).toFloat(), (y - world.campY).toFloat())
            if (d < minCamp || d > maxCamp) return@repeat
            if (world.animals.any { hypot(it.x - x, it.y - y) < 1.5f }) return@repeat
            return (x + 0.5f) to (y + 0.5f)
        }
        return null
    }

    private fun edgeSpot(world: World): Pair<Float, Float>? {
        repeat(60) {
            val side = world.rng.nextInt(4)
            val x = when (side) { 0 -> 1; 1 -> MAP_W - 2; else -> world.rng.nextInt(MAP_W - 4) + 2 }
            val y = when (side) { 2 -> 1; 3 -> MAP_H - 2; else -> world.rng.nextInt(MAP_H - 4) + 2 }
            val t = world.tile(x, y)
            if (t.passable && t.terrain != Terrain.WATER) return (x + 0.5f) to (y + 0.5f)
        }
        return null
    }

    fun spawn(world: World, sp: Species, at: Pair<Float, Float>, pack: Int = -1): Animal {
        val a = Animal(world.nextAnimal++, sp, at.first, at.second, world.rng.nextBoolean())
        a.pack = pack
        a.fed = 0.7f + world.rng.nextFloat() * 0.3f
        a.born = world.tick
        a.timer = world.rng.nextInt(120)
        world.animals.add(a)
        return a
    }

    /** The wild things that live in the home region: more deer where it is wooded, wolves and bears in the cold and the hills. */
    fun populate(world: World) {
        val rng = world.rng
        val b = world.home.biome
        val rabbits = 6 + (b.fertility * 7f).toInt() + rng.nextInt(3)
        val deer = 2 + (b.trees * 3f * (0.6f + b.fertility * 0.5f)).toInt() + rng.nextInt(2)
        val boars = (b.trees * 1.4f + rng.nextFloat() * 1.5f).toInt().coerceIn(1, 4)
        repeat(rabbits) { spawnSpot(world, 9f)?.let { spawn(world, Species.RABBIT, it) } }
        repeat(deer) { spawnSpot(world, 11f)?.let { spawn(world, Species.DEER, it) } }
        repeat(boars) { spawnSpot(world, 14f)?.let { spawn(world, Species.BOAR, it) } }
        val wild = b == Biome.FOREST || b == Biome.TUNDRA || b == Biome.HILLS || b == Biome.MOUNTAINS
        if (rng.nextFloat() < (if (wild) 0.85f else 0.45f)) {
            val at = spawnSpot(world, 24f)
            if (at != null) {
                val n = 2 + rng.nextInt(3)
                val lead = spawn(world, Species.WOLF, at)
                lead.pack = lead.id
                repeat(n - 1) {
                    val near = (at.first + (rng.nextFloat() - 0.5f) * 3f).coerceIn(1f, MAP_W - 1f) to (at.second + (rng.nextFloat() - 0.5f) * 3f).coerceIn(1f, MAP_H - 1f)
                    if (standable(world, near.first, near.second)) spawn(world, Species.WOLF, near, lead.id)
                }
            }
        }
        if (rng.nextFloat() < (if (wild) 0.55f else 0.12f)) spawnSpot(world, 26f)?.let { spawn(world, Species.BEAR, it) }
    }

    fun count(world: World, sp: Species) = world.animals.count { it.species == sp }

    /** Dangerous animals close to camp, awake and on the prowl. */
    fun threats(world: World): List<Animal> = world.animals.filter {
        it.species.predator && (it.state == AState.STALK || it.state == AState.ATTACK) &&
            hypot(it.x - world.campX, it.y - world.campY) < 24f
    }

    fun describe(world: World, a: Animal): String {
        val who = world.person(a.target)?.name
        return when (a.state) {
            AState.GRAZE -> if (a.species.predator) "Prowling" else "Grazing"
            AState.REST -> if (a.hp < a.species.maxHp * 0.3f) "Lying down, bleeding" else "Resting"
            AState.FLEE -> "Fleeing"
            AState.STALK -> if (who != null) "Stalking $who" else "Stalking prey"
            AState.ATTACK -> if (who != null) "Attacking $who" else "Attacking"
        }
    }

    // ------------------------------------------------------------ main loop

    fun update(world: World) {
        if (world.animals.isEmpty()) return
        val dying = ArrayList<Animal>()
        for (a in ArrayList(world.animals)) {
            if (a !in world.animals) continue
            step(world, a)
            if (a.hp <= 0f) dying.add(a)
        }
        for (a in dying) {
            if (a.bleed > 0f || a.hp <= 0f) die(world, a, null, null, "from its wounds")
        }
        if (world.tick % 6 == 0L) responders(world)
    }

    private fun nearestPerson(world: World, a: Animal, within: Float): Pair<Person, Float>? {
        var best: Person? = null; var bestD = within
        for (p in world.people) {
            if (p.body.dead) continue
            val d = hypot(p.x - a.x, p.y - a.y)
            if (d < bestD) { bestD = d; best = p }
        }
        return best?.let { it to bestD }
    }

    private fun step(world: World, a: Animal) {
        a.prevX = a.x; a.prevY = a.y
        if (a.bleed > 0f) {
            a.hp -= a.bleed
            a.bleed *= 0.9985f
            if (a.bleed < 0.003f) a.bleed = 0f
        }
        if (a.hp <= 0f) return
        if (a.wary > 0) a.wary--
        if (a.species.predator || a.species == Species.BOAR) {
            a.fed -= 1f / (8f * TICKS_PER_DAY)
            if (a.fed < -0.3f && world.tick % TICKS_PER_HOUR == 0L && world.rng.nextFloat() < 0.05f) { a.hp = 0f; return }
        } else if (a.hp < a.species.maxHp && a.bleed <= 0f && world.tick % 30 == 0L) a.hp = min(a.species.maxHp, a.hp + 0.1f)

        if ((world.tick + a.id * 7) % 12 == 0L) think(world, a)

        when (a.state) {
            AState.REST -> { if (a.timer-- <= 0 && a.hp > a.species.maxHp * 0.3f) a.state = AState.GRAZE }
            AState.GRAZE -> if (!followOwner(world, a)) graze(world, a)
            AState.FLEE -> {
                if (--a.timer <= 0) { a.state = AState.GRAZE; a.wary = 400; a.timer = 40; return }
                val speed = a.species.run * (if (a.health < 0.5f) 0.75f else 1f)
                if (moveToward(world, a, a.destX, a.destY, speed) < 0.6f) { a.state = AState.GRAZE; a.wary = 400; a.timer = 40 }
                if (a.stuck > 10 && a.species.fights && a.bleed <= 0f) turnAndFight(world, a)
                if (a.bleed > 0f && a.health < 0.3f && a.timer < 20) { a.state = AState.REST; a.timer = 10000 }
            }
            AState.STALK -> stalk(world, a)
            AState.ATTACK -> attack(world, a)
        }
    }

    /** A tame animal trots after its owner when they get too far ahead. True if it is on the move. */
    private fun followOwner(world: World, a: Animal): Boolean {
        if (a.ownerId < 0) return false
        val o = world.person(a.ownerId) ?: return false
        if (o.z != 0 || o.asleep && hypot(o.x - a.x, o.y - a.y) < 7f) return false
        val d = hypot(o.x - a.x, o.y - a.y)
        if (d < 5.5f) return false
        moveToward(world, a, o.x, o.y, a.species.run * (if (d > 14f) 0.55f else 0.3f))
        return true
    }

    private fun graze(world: World, a: Animal) {
        if (a.species.game && world.isNight && a.hp >= a.species.maxHp * 0.6f && a.state == AState.GRAZE && world.rng.nextFloat() < 0.002f) { a.state = AState.REST; a.timer = 200 + world.rng.nextInt(200); return }
        if (--a.timer <= 0) {
            val r = if (a.species.predator) 9f else 4.5f
            val ang = world.rng.nextFloat() * 2f * PI.toFloat()
            val dist = 1f + world.rng.nextFloat() * r
            a.destX = (a.x + cos(ang) * dist).coerceIn(1f, MAP_W - 1f)
            a.destY = (a.y + sin(ang) * dist).coerceIn(1f, MAP_H - 1f)
            if (a.ownerId >= 0) world.person(a.ownerId)?.let { o ->
                if (o.z == 0 && hypot(o.x - a.x, o.y - a.y) > 5f) { a.destX = (o.x + (world.rng.nextFloat() - 0.5f) * 3f).coerceIn(1f, MAP_W - 1f); a.destY = (o.y + (world.rng.nextFloat() - 0.5f) * 3f).coerceIn(1f, MAP_H - 1f) }
            }
            a.timer = 60 + world.rng.nextInt(200)
            if (world.rng.nextFloat() < 0.35f) { a.destX = a.x; a.destY = a.y }
            // Packs keep together.
            if (a.pack >= 0 && a.pack != a.id) world.animal(a.pack)?.let { l -> a.destX = l.x + (world.rng.nextFloat() - 0.5f) * 4f; a.destY = l.y + (world.rng.nextFloat() - 0.5f) * 4f }
        }
        if (hypot(a.destX - a.x, a.destY - a.y) > 0.3f) moveToward(world, a, a.destX, a.destY, a.species.walk)
    }

    /** Steer toward a point, sidestepping trees, water and walls. Returns the distance still to go. */
    private fun moveToward(world: World, a: Animal, tx: Float, ty: Float, speed: Float): Float {
        val dx = tx - a.x; val dy = ty - a.y
        val d = hypot(dx, dy)
        if (d < 0.05f) return d
        val stepLen = min(speed, d)
        val base = atan2(dy, dx)
        val keepAway = a.state != AState.ATTACK && a.state != AState.STALK
        for (da in ANGLES) {
            val ang = base + da
            val nx = a.x + cos(ang) * stepLen; val ny = a.y + sin(ang) * stepLen
            if (!standable(world, nx, ny)) continue
            if (nx.toInt() != a.tileX && ny.toInt() != a.tileY && (!standable(world, a.x, ny) || !standable(world, nx, a.y))) continue
            val fireD = world.distToFire(nx, ny)
            if (keepAway && fireD < (if (a.species.predator) FIRE_RADIUS + 1.5f else FIRE_RADIUS + 3.5f) && fireD < world.distToFire(a.x, a.y)) continue
            a.x = nx; a.y = ny
            a.stuck = if (da == 0f) 0 else a.stuck + 1
            return d - stepLen
        }
        a.stuck++
        return d
    }

    // ------------------------------------------------------------ perception and choices

    private fun noticeChance(a: Animal, p: Person, d: Float): Float {
        val r = a.species.alert * (if (a.wary > 0) 1.35f else 1f) * (if (p.asleep) 0.3f else 1f)
        if (d > r) return 0f
        var c = 0.05f * (1f - d / r) + 0.01f
        val act = p.action
        if (act?.type == ActionType.HUNT && act.stage == 1) c *= 0.3f * max(0.4f, 1f - 0.04f * p.skill(Skill.HUNTING).level)
        if (p.asleep) c *= 0.4f
        if (d < 2.2f) c = max(c, 0.5f)
        return c
    }

    private fun think(world: World, a: Animal) {
        val rng = world.rng
        if (a.state == AState.ATTACK || a.state == AState.STALK) return
        val sp = a.species
        val near = nearestPerson(world, a, 16f)
        // Prey and the jumpy: startled by people.
        if (a.tame) return
        if (!sp.predator && sp != Species.BOAR) {
            if (near != null && a.state != AState.FLEE && rng.nextFloat() < noticeChance(a, near.first, near.second) * Interact.calm(world, a, near.first)) {
                scare(world, a, near.first.x, near.first.y, 80 + rng.nextInt(60))
            }
            return
        }
        if (sp == Species.BOAR) {
            if (near == null) return
            val (p, d) = near
            if (a.hostile && d < 12f && !p.asleep && a.wary <= 0) { beginAttack(world, a, p); return }
            if (d < 2.4f && rng.nextFloat() < 0.18f * Interact.calm(world, a, p)) { beginAttack(world, a, p); return }
            if (d < sp.alert && a.state != AState.FLEE && rng.nextFloat() < noticeChance(a, p, d) * 0.5f) scare(world, a, p.x, p.y, 70)
            return
        }
        // Predators: hunger decides whether anything is worth the risk. One that has just been driven off keeps away.
        if (a.wary > 0) return
        val hungry = a.fed < 0.55f
        if (sp == Species.BEAR) {
            if (near != null) {
                val (p, d) = near
                val alone = world.people.none { it !== p && !it.body.dead && hypot(it.x - p.x, it.y - p.y) < 5f }
                val surprised = d < 3.5f && !p.asleep && rng.nextFloat() < 0.2f
                val desperate = a.fed < 0.3f && d < 12f && alone && world.distToFire(p.x, p.y) > 5f
                val boldHungry = a.fed < 0.4f && d < 10f && alone && world.distToFire(p.x, p.y) > FIRE_RADIUS + 2f && rng.nextFloat() < 0.07f
                if (a.hostile && d < 12f || surprised || desperate || boldHungry) { beginStalk(world, a, p, d); return }
            }
        } else {
            val packmates = if (a.pack >= 0) world.animals.count { it.species == Species.WOLF && it.pack == a.pack && it.hp > 0f && hypot(it.x - a.x, it.y - a.y) < 14f } else 1
            if (near != null && (a.fed < 0.4f || a.hostile) && a.trust < 0.5f) {
                val (p, d) = near
                val others = world.people.count { it !== p && !it.body.dead && hypot(it.x - p.x, it.y - p.y) < 5f }
                val weak = p.age < 13 || p.asleep || p.body.downed || p.body.moving < 0.5f
                val vulnerable = weak || (others == 0 && packmates >= 2) || (a.fed < 0.15f && others <= 1)
                val farFromFire = world.distToFire(p.x, p.y) > FIRE_RADIUS + (if (a.fed < 0.15f) 0f else 2.5f)
                val indoors = world.tiles[p.tile].room >= 0
                if (vulnerable && farFromFire && !indoors && d < sp.alert + 3f && rng.nextFloat() < (if (a.fed < 0.25f) 0.3f else 0.08f)) { beginStalk(world, a, p, d); return }
            }
            if (hungry) {
                var bestPrey: Animal? = null; var bestD = 14f
                for (o in world.animals) {
                    if (!o.species.game || o.hp <= 0f) continue
                    val d = hypot(o.x - a.x, o.y - a.y)
                    if (d < bestD) { bestD = d; bestPrey = o }
                }
                if (bestPrey != null && rng.nextFloat() < 0.5f) {
                    a.prey = bestPrey.id; a.state = AState.STALK; a.target = -1; a.timer = 300
                    if (a.pack >= 0 && a.pack == a.id) for (m in world.animals) if (m.species == Species.WOLF && m.pack == a.pack && m !== a && m.state == AState.GRAZE && m.prey < 0) { m.prey = bestPrey.id; m.state = AState.STALK; m.timer = 300 }
                }
            }
        }
    }

    /** Frighten an animal away from a person (they bolt, or a bold one turns on whoever bothers it). */
    fun scareOff(world: World, a: Animal, p: Person, quiet: Boolean = false) {
        if (a.tame) return
        if (a.species.fights && a.hostile && a.species != Species.RABBIT) return
        scare(world, a, p.x, p.y, 70 + world.rng.nextInt(50))
        a.wary = 150
        if (!quiet) world.log("${p.name} drove off the ${a.species.label}.", LogKind.SOCIAL)
        else if (world.rng.nextInt(3) == 0) world.log("The ${a.species.label} bolted from ${p.name}.", LogKind.SOCIAL)
    }

    private fun scare(world: World, a: Animal, fromX: Float, fromY: Float, ticks: Int) {
        val ang = atan2(a.y - fromY, a.x - fromX) + (world.rng.nextFloat() - 0.5f) * 0.9f
        a.destX = (a.x + cos(ang) * 16f).coerceIn(1f, MAP_W - 1f)
        a.destY = (a.y + sin(ang) * 16f).coerceIn(1f, MAP_H - 1f)
        a.state = AState.FLEE
        a.timer = ticks
        a.stuck = 0
    }

    private fun beginStalk(world: World, a: Animal, p: Person, d: Float) {
        a.target = p.id; a.prey = -1; a.state = AState.STALK; a.timer = 400
        if (a.species == Species.WOLF && a.pack >= 0) for (m in world.animals) if (m !== a && m.species == Species.WOLF && m.pack == a.pack && m.state == AState.GRAZE && hypot(m.x - a.x, m.y - a.y) < 14f) {
            m.target = p.id; m.state = AState.STALK; m.timer = 400
        }
        if (d < 14f && world.people.any { it === p && !it.asleep } && world.rng.nextFloat() < 0.5f)
            world.log("${p.name} notices ${article(a.species.label)} watching from the edge of the ${if (world.tiles[a.tile].terrain == Terrain.ROCKY) "rocks" else "trees"}.", LogKind.COMBAT)
    }

    private fun beginAttack(world: World, a: Animal, p: Person) {
        a.target = p.id; a.prey = -1; a.state = AState.ATTACK; a.timer = 500
    }

    private fun turnAndFight(world: World, a: Animal) {
        val near = nearestPerson(world, a, 4f) ?: return
        a.hostile = true
        beginAttack(world, a, near.first)
    }

    private fun stalk(world: World, a: Animal) {
        if (--a.timer <= 0) { a.state = AState.GRAZE; a.target = -1; a.prey = -1; a.timer = 40; return }
        val sp = a.species
        if (a.prey >= 0) {
            val o = world.animal(a.prey)
            if (o == null || o.hp <= 0f) { a.prey = -1; a.state = AState.GRAZE; a.timer = 40; return }
            val left = moveToward(world, a, o.x, o.y, sp.run * 0.8f)
            if (left < 1.3f && world.tick % 4 == 0L && world.rng.nextFloat() < 0.35f) {
                a.fed = min(1.2f, a.fed + o.species.meat / 14f)
                world.animals.remove(o)
                if (world.people.any { hypot(it.x - a.x, it.y - a.y) < 14f && !it.asleep })
                    world.log("${article(sp.label).replaceFirstChar { it.uppercase() }} pulls down ${article(o.species.label)}.", LogKind.WORLD)
                a.prey = -1; a.state = AState.GRAZE; a.timer = 200
            } else if (o.state != AState.FLEE && left < 12f) scare(world, o, a.x, a.y, 90)
            return
        }
        val p = world.person(a.target)
        if (p == null || p.body.dead) { a.state = AState.GRAZE; a.target = -1; a.timer = 40; return }
        val d = hypot(p.x - a.x, p.y - a.y)
        // Give up when the person is safe: back by the fire, among others, or behind walls.
        val indoors = world.tiles[p.tile].room >= 0
        val others = world.people.count { it !== p && !it.body.dead && hypot(it.x - p.x, it.y - p.y) < 5f }
        val safe = indoors || (sp == Species.BEAR && !a.hostile && others >= 1) || (sp == Species.WOLF && !a.hostile && (world.distToFire(p.x, p.y) < FIRE_RADIUS + 1f || others >= 3)) || d > 24f
        if (safe) { a.state = AState.GRAZE; a.target = -1; a.timer = 80; a.wary = 300; return }
        val speed = if (d > 5f) sp.walk * 3.2f else sp.run * 0.85f
        moveToward(world, a, p.x, p.y, speed)
        if (d < 3.2f) { a.state = AState.ATTACK; a.timer = 500 }
    }

    private fun attack(world: World, a: Animal) {
        val p = world.person(a.target)
        if (p == null || p.body.dead || --a.timer <= 0) { a.state = AState.GRAZE; a.target = -1; a.timer = 60; return }
        val sp = a.species
        val d = hypot(p.x - a.x, p.y - a.y)
        val indoors = world.tiles[p.tile].room >= 0
        if (indoors && d > 2f) { a.state = AState.GRAZE; a.target = -1; a.timer = 60; return }
        if (d > 22f) { a.state = AState.GRAZE; a.target = -1; a.timer = 60; return }
        if (world.fireLit && world.distToFire(p.x, p.y) < FIRE_RADIUS - 0.5f && sp != Species.RABBIT && world.rng.nextFloat() < 0.06f) { retreat(world, a, p); return }
        val defenders = world.people.count { it.action?.type == ActionType.FIGHT_BEAST && it.action?.aux == a.id }
        val nerve = when (sp) { Species.WOLF -> 0.7f; Species.BEAR -> 0.45f; Species.BOAR -> 0.4f; else -> 0.6f }
        if ((a.health < nerve && a.fed > 0.02f) || (sp == Species.WOLF && defenders >= 3 && a.health < 0.95f)) { retreat(world, a, p); return }
        if (d > 1.3f) { moveToward(world, a, p.x, p.y, sp.run); return }
        // Contact: the person is dragged into the fight.
        engage(world, a, p)
        if ((world.tick + a.id) % 5 == 0L) attackPerson(world, a, p)
    }

    private fun retreat(world: World, a: Animal, p: Person) {
        world.log("${article(a.species.label).replaceFirstChar { it.uppercase() }} gives up and limps off, ${if (a.species == Species.WOLF) "yelping" else "snarling"}.", LogKind.COMBAT)
        a.hostile = false
        a.target = -1
        scare(world, a, p.x, p.y, 260)
        a.wary = 900
    }

    /** Put [p] into the fight with [a], waking and calling for help as needed. */
    private fun engage(world: World, a: Animal, p: Person) {
        if (p.body.downed) return
        val cur = p.action
        if (cur?.type == ActionType.FIGHT_BEAST && cur.aux == a.id) return
        val first = cur?.type != ActionType.FIGHT_BEAST
        world.cancelAction(p)
        p.asleep = false
        val fa = Action(ActionType.FIGHT_BEAST)
        fa.aux = a.id; fa.stage = 1
        p.action = fa
        if (first) {
            world.log("${article(a.species.label).replaceFirstChar { it.uppercase() }} ${if (a.species == Species.BEAR) "bursts out and falls on" else if (a.species == Species.BOAR) "charges" else "springs at"} ${p.name}!", LogKind.COMBAT)
            world.floater(p.x, p.y - 0.8f, "Attacked!", CMB)
            p.remember(world, MemoryKind.BEAST_ATTACK, what = a.species.label)
            for (o in world.people) if (o !== p && !o.asleep && !o.body.dead && hypot(o.x - p.x, o.y - p.y) < 12f) o.remember(world, MemoryKind.SAW_BEAST_ATTACK, what = a.species.label)
        }
    }

    /** Anyone close enough runs to help: the armed, the kin and the brave. */
    private fun responders(world: World) {
        for (a in world.animals) {
            if (a.state != AState.ATTACK || a.hp <= 0f) continue
            val victim = world.person(a.target) ?: continue
            if (victim.action?.type != ActionType.FIGHT_BEAST) continue
            val helping = world.people.count { it.action?.type == ActionType.FIGHT_BEAST && it.action?.aux == a.id }
            if (helping >= 4) continue
            for (o in world.people) {
                if (o === victim || o.body.dead || o.body.downed || o.age < 16 || o.action?.type == ActionType.FIGHT_BEAST) continue
                if (o.action?.type == ActionType.FIGHT || o.action?.type == ActionType.LABOUR || o.action?.type == ActionType.BEING_TREATED) continue
                if (o.pregnancy != null || o.body.manipulation < 0.4f || o.body.moving < 0.5f) continue
                val d = hypot(o.x - victim.x, o.y - victim.y)
                if (d > (if (o.asleep) 7f else 16f)) continue
                val rel = o.relations[victim.id]
                var will = 0.25f + 0.1f * o.skill(Skill.ATHLETICS).level / 4f + 0.2f * o.personality.agreeableness
                if (Gear.weapon(world, o) != null || Gear.bow(world, o) != null) will += 0.35f
                if (rel != null) { if (rel.partner) will += 0.6f; if (rel.opinion > 20f) will += 0.25f; if (rel.opinion < -40f) will -= 0.3f }
                if (o.motherId == victim.id || o.fatherId == victim.id || victim.motherId == o.id || victim.fatherId == o.id) will += 0.5f
                if (victim.age < 13) will += 0.3f
                if (o.has(Quirk.KIND)) will += 0.1f
                if (world.rng.nextFloat() > will) continue
                world.cancelAction(o)
                o.asleep = false
                val fa = Action(ActionType.FIGHT_BEAST)
                fa.aux = a.id; fa.stage = 0
                o.action = fa
                val w = Gear.weapon(world, o)
                world.log("${o.name} ${if (w != null) "grabs ${pos(o)} ${w.kind.label} and " else ""}runs to help ${victim.name}.", LogKind.COMBAT)
                o.say(world, "Hold on!", 25)
            }
        }
    }

    // ------------------------------------------------------------ the person's side of a fight

    /** One tick of a person fighting a beast (called from Ai.step). */
    fun personTurn(world: World, p: Person, act: Action) {
        val a = world.animal(act.aux)
        if (a == null || a.hp <= 0f) { p.action = null; return }
        val d = hypot(p.x - a.x, p.y - a.y)
        if ((a.state == AState.FLEE || a.state == AState.GRAZE || a.state == AState.REST) && d > 3.5f) { p.action = null; return }
        val weapon = Gear.weapon(world, p)
        val bow = Gear.bow(world, p)
        // Hurt, or facing something deadly with bare hands: make for the fire.
        val defenders = world.people.count { it.action?.type == ActionType.FIGHT_BEAST && it.action?.aux == a.id }
        val hurt = p.body.pain > 0.5f || p.body.blood < 0.65f || p.body.moving < 0.55f
        val outmatched = a.species.dangerous && weapon == null && bow == null && defenders < 3 && a.species != Species.WOLF
        if (act.stage == 2 || ((hurt || outmatched) && act.stage == 1 && a.state == AState.ATTACK && a.target == p.id)) {
            if (act.stage != 2) {
                act.stage = 2
                world.log("${p.name} turns and runs for the fire.", LogKind.COMBAT)
                p.say(world, "Run!", 30)
            }
            val fireX = world.campX + 0.5f; val fireY = world.campY + 0.5f
            if (world.fireLit && world.distToFire(p.x, p.y) < FIRE_RADIUS - 1f || hypot(fireX - p.x, fireY - p.y) < 1.5f || a.state != AState.ATTACK) { p.action = null; return }
            stepToward(world, p, fireX, fireY, 0.37f)
            return
        }
        val reach = if (weapon?.kind == ThingKind.SPEAR) 1.9f else 1.4f
        // Archers back off and shoot.
        if (bow != null && d > 2.5f && d < 8f && p.body.manipulation > 0.4f) {
            if ((world.tick + p.id) % 22 == 0L) strike(world, p, a, bow)
            return
        }
        if (d > reach) {
            stepToward(world, p, a.x, a.y, 0.36f)
            return
        }
        if ((world.tick + p.id) % 4 == 0L) strike(world, p, a, null)
    }

    /** Move a person straight toward a point (used in chases and fights), sidestepping obstacles. */
    fun stepToward(world: World, p: Person, tx: Float, ty: Float, speed: Float) {
        val dx = tx - p.x; val dy = ty - p.y
        val d = hypot(dx, dy)
        if (d < 0.05f) return
        val sp = speed * (0.2f + 0.8f * p.body.moving) * (if (p.age < 13) 0.8f else 1f)
        val len = min(sp, d)
        val base = atan2(dy, dx)
        for (da in ANGLES) {
            val ang = base + da
            val nx = p.x + cos(ang) * len; val ny = p.y + sin(ang) * len
            val xi = nx.toInt(); val yi = ny.toInt()
            if (nx < 0f || ny < 0f || !inMap(xi, yi)) continue
            // Check the level the person is actually on, not the ground below.
            val t = world.tiles[idx(xi, yi, p.z)]
            if (!t.passable) continue
            // No squeezing diagonally between two blocked tiles: the pathfinder could never get out again.
            if (xi != p.tileX && yi != p.tileY && (world.tiles[idx(p.tileX, yi, p.z)].let { !it.passable && !it.trunkOnly } || world.tiles[idx(xi, p.tileY, p.z)].let { !it.passable && !it.trunkOnly })) continue
            p.x = nx; p.y = ny
            p.path = null
            return
        }
    }

    private fun partFor(world: World, a: Animal): String = a.species.parts[world.rng.nextInt(a.species.parts.size)]

    /** One blow or arrow from [p] at [a]. [bow] set means a shot from range. */
    fun strike(world: World, p: Person, a: Animal, bow: Thing?) {
        val rng = world.rng
        if (p.body.downed || p.body.dead || a.hp <= 0f) return
        val sp = a.species
        val weapon = if (bow == null) Gear.weapon(world, p) else null
        val d = hypot(p.x - a.x, p.y - a.y)
        p.swing(world, if (bow != null) 4 else if (weapon == null) 1 else if (weapon.kind == ThingKind.SPEAR || weapon.kind == ThingKind.DAGGER) 3 else 2, a.x, a.y, (bow ?: weapon)?.kind)
        val part = partFor(world, a)
        val hLvl = p.skill(Skill.HUNTING).level
        val opener: String
        var power: Float
        var injury = InjuryType.BRUISE
        val landed: String
        val noun: String
        if (bow != null) {
            opener = "${p.name} looses an arrow at the ${sp.label}'s $part"
            power = 1f; injury = InjuryType.STAB; landed = "puts an arrow into"; noun = "an arrow"
        } else if (weapon != null && rng.nextFloat() < 0.85f) {
            val k = weapon.kind
            opener = "${p.name} ${k.swing} the ${sp.label}'s $part"
            power = k.power * (0.7f + 0.6f * weapon.effective); injury = k.injury; landed = k.strike; noun = "a ${k.label} blow"
        } else {
            val kick = rng.nextFloat() < 0.3f && p.body.moving > 0.4f
            opener = "${p.name} ${if (kick) "kicks at" else "throws a punch at"} the ${sp.label}'s $part"
            power = if (kick) 1.2f else 1f; landed = if (kick) "kicks" else "punches"; noun = if (kick) "a kick" else "a punch"
        }
        var hit = 0.55f + 0.02f * (if (bow != null) hLvl else p.skill(Skill.ATHLETICS).level) + 0.2f * (p.body.sight - 1f) -
            0.2f * (1f - p.body.manipulation) - sp.dodge - (if (a.state == AState.FLEE) 0.12f else 0f) + (if (a.state == AState.REST) 0.3f else 0f)
        if (bow != null) hit += 0.08f * (bow.effective - 0.4f) - 0.03f * max(0f, d - 3f)
        if (p.tipsy(world)) hit -= 0.12f
        hit = clamp(hit, 0.08f, 0.9f)
        p.gainXp(world, Skill.HUNTING, if (bow != null) 2f else 1.2f)
        p.gainXp(world, Skill.ATHLETICS, 0.6f)
        if (rng.nextFloat() > hit) {
            val how = if (bow != null) listOf("the arrow whistles past", "it skips off a stone", "it buries itself in the dirt", "it flies wide")[rng.nextInt(4)]
                else listOf("the ${sp.label} twists away", "it darts clear", "it dodges", "it jerks back")[rng.nextInt(4)]
            world.log("$opener; $how. Miss.", LogKind.COMBAT)
            world.floater(a.x, a.y - 0.5f, "Miss", MISS)
            if (bow != null) { bow.wear += 0.003f; reactToShot(world, p, a, false) }
            return
        }
        var dmg = if (bow != null) (6f + rng.nextFloat() * 8f) * (0.7f + 0.6f * bow.effective) * (1f + 0.04f * hLvl) * (0.4f + 0.6f * p.body.manipulation)
        else (2f + rng.nextFloat() * 4f) * power * (1f + 0.04f * p.skill(Skill.ATHLETICS).level) * (0.3f + 0.7f * p.body.manipulation) * (if (weapon != null) 1.4f else 1f)
        if (weapon != null) { weapon.wear += 0.008f; if (weapon.wear >= 1f) Gear.breakThing(world, p, weapon) }
        if (bow != null) { bow.wear += 0.004f; if (bow.wear >= 1f) Gear.breakThing(world, p, bow) }
        a.hp -= dmg
        if (injury == InjuryType.CUT || injury == InjuryType.STAB) a.bleed += 0.02f + dmg * 0.003f
        val frac = dmg / sp.maxHp
        val outcome = when {
            a.hp <= 0f -> "it drops and does not get up."
            frac < 0.08f -> "a glancing hit."
            frac < 0.22f -> if (injury == InjuryType.BRUISE || injury == InjuryType.CRUSH) "a solid blow that stuns it." else "it draws blood."
            frac < 0.45f -> if (injury == InjuryType.BRUISE || injury == InjuryType.CRUSH) "a heavy blow; it staggers." else "a deep wound; blood runs freely."
            else -> "a terrible wound."
        }
        if (frac >= 0.12f) a.woundNotes.add("${noun} to the $part")
        val tool = if (bow != null) "" else weapon?.let { " with ${pos(p)} ${it.kind.label}" } ?: ""
        world.log("${p.name} $landed the ${sp.label} in the $part$tool — $outcome", LogKind.COMBAT)
        world.floater(a.x, a.y - 0.5f, if (a.hp <= 0f) "Killed" else if (frac < 0.08f) "Graze" else "Hit", if (a.hp <= 0f) GOOD else CMB)
        if (a.hp <= 0f) {
            weapon?.let { it.kills++ }
            bow?.let { it.kills++ }
            die(world, a, p, weapon ?: bow, null)
            return
        }
        reactToShot(world, p, a, true)
    }

    private fun reactToShot(world: World, p: Person, a: Animal, wounded: Boolean) {
        val sp = a.species
        if (wounded) { a.hostile = a.hostile || sp.fights }
        when {
            !sp.fights && !sp.predator -> scare(world, a, p.x, p.y, 140 + (if (wounded) 120 else 0))
            sp == Species.DEER -> if (a.state != AState.ATTACK) {
                if (hypot(p.x - a.x, p.y - a.y) < 2f && wounded && world.rng.nextFloat() < 0.3f && a.health > 0.4f) beginAttack(world, a, p) else scare(world, a, p.x, p.y, 160)
            }
            sp == Species.BOAR -> { a.hostile = true; if (a.state != AState.ATTACK) beginAttack(world, a, p) }
            else -> { // wolves and bears turn on whoever hurt them
                a.hostile = true
                if (a.state != AState.ATTACK) beginAttack(world, a, p)
                if (sp == Species.WOLF && a.pack >= 0) for (m in world.animals) if (m !== a && m.species == Species.WOLF && m.pack == a.pack && m.hp > 0f && hypot(m.x - a.x, m.y - a.y) < 14f && m.state != AState.ATTACK) { m.hostile = true; beginAttack(world, m, p) }
            }
        }
    }

    // ------------------------------------------------------------ the animal's side of a fight

    private class Att(val attempt: String, val landed: String, val noun: String, val injury: InjuryType, val lo: Float, val hi: Float, val targets: List<BodyPart>)

    private val legsFirst = listOf(BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT, BodyPart.TORSO, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.NECK)
    private val wide = listOf(BodyPart.TORSO, BodyPart.TORSO, BodyPart.HEAD, BodyPart.LEFT_ARM, BodyPart.RIGHT_ARM, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_HAND, BodyPart.RIGHT_HAND)
    private val lowBlows = listOf(BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.LEFT_LEG, BodyPart.RIGHT_LEG, BodyPart.TORSO, BodyPart.LEFT_FOOT, BodyPart.RIGHT_FOOT)

    private fun attacksOf(sp: Species): List<Att> = when (sp) {
        Species.WOLF -> listOf(
            Att("snaps at", "bites", "a bite", InjuryType.CUT, 2.5f, 6f, legsFirst),
            Att("lunges for", "sinks its teeth into", "a bite", InjuryType.STAB, 2.5f, 5.5f, legsFirst),
            Att("tears at", "tears at", "a savaging", InjuryType.CUT, 2f, 5f, wide))
        Species.BEAR -> listOf(
            Att("swipes at", "rakes", "a claw swipe", InjuryType.CUT, 7f, 13f, wide),
            Att("rears up over", "mauls", "a mauling", InjuryType.CRUSH, 8f, 16f, wide),
            Att("bites at", "bites", "a bite", InjuryType.STAB, 6f, 12f, wide))
        Species.BOAR -> listOf(
            Att("charges", "gores", "a goring", InjuryType.STAB, 4f, 9f, lowBlows),
            Att("barrels into", "slams into", "a charge", InjuryType.CRUSH, 3.5f, 7f, lowBlows),
            Att("slashes with its tusks at", "rips", "a tusk slash", InjuryType.CUT, 3.5f, 8f, lowBlows))
        Species.DEER -> listOf(
            Att("lashes out at", "kicks", "a kick", InjuryType.BRUISE, 3f, 7f, wide),
            Att("lowers its head and rams", "rams", "a butt of the antlers", InjuryType.STAB, 4f, 9f, wide))
        Species.RABBIT -> listOf(Att("kicks at", "kicks", "a kick", InjuryType.BRUISE, 0.5f, 1.5f, wide))
    }

    private fun attackPerson(world: World, a: Animal, p: Person) {
        val rng = world.rng
        val sp = a.species
        val atts = attacksOf(sp)
        val at = atts[rng.nextInt(atts.size)]
        val part = at.targets.filter { !p.body.isMissing(it) }.let { if (it.isEmpty()) BodyPart.TORSO else it[rng.nextInt(it.size)] }
        a.lastAttack = world.tick
        val weapon = Gear.weapon(world, p)
        val opener = "The ${sp.label} ${at.attempt} ${p.name}'s ${part.label}"
        var hit = 0.58f - 0.02f * p.skill(Skill.ATHLETICS).level + 0.25f * (1f - p.body.moving) + (if (p.body.downed || p.asleep) 0.35f else 0f) -
            (if (weapon != null) 0.05f else 0f) - (if (p.tipsy(world)) -0.1f else 0f) + (if (a.hostile) 0.04f else 0f)
        hit = clamp(hit, 0.2f, 0.92f)
        if (rng.nextFloat() > hit) {
            if (weapon != null && rng.nextFloat() < 0.3f) {
                world.log("$opener; ${p.name} parries with ${pos(p)} ${weapon.kind.label}.", LogKind.COMBAT)
                world.floater(p.x, p.y - 0.6f, "Parried", MISS)
            } else {
                val how = listOf("${p.name} twists clear", "${p.name} throws ${if (p.female) "herself" else "himself"} aside", "${p.name} ducks away", "${p.name} scrambles back")[rng.nextInt(4)]
                world.log("$opener; $how. Miss.", LogKind.COMBAT)
                world.floater(p.x, p.y - 0.6f, "Miss", MISS)
            }
            return
        }
        var dmg = (at.lo + rng.nextFloat() * (at.hi - at.lo)) * (if (p.age < 13) 1.25f else 1f) * (if (p.body.downed) 1.2f else 1f)
        val (through, note) = Gear.absorb(world, p, part, dmg)
        dmg = through
        val was = p.body.missing.toSet()
        val beforeFract = p.body.fractured(part)
        val cause = "${at.noun} from ${article(sp.label)}"
        val res = p.body.hit(rng, at.injury, max(0.4f, dmg), cause, part)
        p.lastBeast = "an attack by ${article(sp.label)}"
        p.lastBeastTick = world.tick
        p.lastHurtTick = world.tick
        p.say(world, "Argh!", 10)
        a.mauled++
        val lost = p.body.missing - was
        val outcome = when {
            p.body.dead -> "${p.name} goes down and does not get up."
            lost.isNotEmpty() -> "${p.name}'s ${lost.first().label} is ruined!"
            !beforeFract && p.body.fractured(part) -> "there's a crack: ${p.name}'s ${part.boneName()} ${if (part == BodyPart.TORSO) "break" else "breaks"}!"
            part.internal || res.text.contains("punctured") -> "something tears inside ${p.name}."
            at.injury == InjuryType.CUT || at.injury == InjuryType.STAB -> if (dmg < 2.5f) "it barely breaks the skin." else if (at.injury == InjuryType.STAB) "it goes in deep." else "it opens the flesh."
            dmg < 3.5f -> "a glancing blow."
            else -> "a crushing blow."
        }
        val extra = if (note != null) " ($note)" else ""
        world.log("The ${sp.label} ${at.landed} ${p.name} in the ${part.label} — $outcome$extra", LogKind.COMBAT)
        world.floater(p.x, p.y - 0.6f, if (p.body.dead) "Killed" else if (lost.isNotEmpty()) "Lost ${lost.first().label}" else if (dmg < 2.5f) "Scratched" else "Hurt", CMB)
        if (p.body.downed && !p.body.dead) world.log("${p.name} collapses.", LogKind.COMBAT)
        if (res.severe || p.body.dead) {
            p.remember(world, MemoryKind.HURT, what = res.text.replace("their", "my"))
            res.lostPart?.let { p.remember(world, MemoryKind.LOST_LIMB, what = "my ${it.label}") }
            world.chronicle("${article(sp.label).replaceFirstChar { it.uppercase() }} ${at.landed} ${p.fullName}: ${p.name} ${res.text.replace("their", pos(p))}.", if (p.body.dead) 3 else 2, listOf(p))
        }
        if (p.body.dead) {
            a.kills++
            a.fed = min(1.2f, a.fed + 0.6f)
            a.hostile = false
            a.target = -1
            scare(world, a, p.x, p.y, 500)
            a.wary = 1200
        }
    }

    // ------------------------------------------------------------ death and butchery

    /** An animal dies: the body lies where it fell until someone butchers it. */
    fun die(world: World, a: Animal, killer: Person?, weapon: Thing?, because: String?) {
        if (!world.animals.remove(a)) return
        val sp = a.species
        if (a.ownerId >= 0) world.person(a.ownerId)?.let { o ->
            o.remember(world, MemoryKind.PET_LOST, what = if (a.petName.isNotEmpty()) a.petName else "my ${sp.label}")
            world.log("${if (a.petName.isNotEmpty()) a.petName else "The ${sp.label}"} has died. ${o.name} is heartbroken.", LogKind.SOCIAL)
        }
        // Find a free tile for the body.
        var spot = a.tile
        if (world.tiles[spot].carcass != null || world.tiles[spot].corpse != 0 || !world.tiles[spot].passable) {
            search@ for (r in 1..4) for (y in a.tileY - r..a.tileY + r) for (x in a.tileX - r..a.tileX + r) {
                if (!inMap(x, y) || max(kotlin.math.abs(x - a.tileX), kotlin.math.abs(y - a.tileY)) != r) continue
                val t = world.tile(x, y)
                if (t.passable && t.carcass == null && t.corpse == 0) { spot = idx(x, y); break@search }
            }
        }
        val how = when {
            killer != null && weapon != null -> "killed by ${killer.name} with ${weapon.indefinite()}"
            killer != null -> "killed by ${killer.name} bare-handed"
            else -> because ?: "dead"
        }
        world.tiles[spot].carcass = Carcass(sp, world.tick, killer?.fullName ?: "", how)
        // Hunters clear the marks, and talk about it.
        if (killer != null) {
            world.log("${killer.name} killed ${article(sp.label)}${weapon?.let { " with ${pos(killer)} ${it.kind.label}" } ?: ""}.", LogKind.WORK)
            killer.gainXp(world, Skill.HUNTING, if (sp.dangerous) 14f else 6f)
            killer.gainXp(world, Skill.ATHLETICS, if (sp.dangerous) 6f else 1f)
            if (sp.dangerous) {
                killer.remember(world, MemoryKind.KILLED_BEAST, what = sp.label, scale = if (sp == Species.BEAR) 2.2f else 1f)
                world.chronicle("${killer.fullName} killed ${article(sp.label)}${weapon?.let { " with ${article(it.kind.label)}" } ?: ""}" +
                    (if (a.kills > 0) ", the beast that had killed ${if (a.kills == 1) "a person" else "${a.kills} people"}" else if (a.mauled > 0) ", which had been mauling people" else "") + ".",
                    if (sp == Species.BEAR) 3 else 2, listOf(killer))
                // Those it had hurt, if they live, owe the one who finished it.
                for (v in world.people) if (v !== killer && v.lastBeast.endsWith(article(sp.label)) && world.tick - v.lastBeastTick < 300) v.remember(world, MemoryKind.SAVED_BY, killer.id)
            } else killer.remember(world, MemoryKind.HUNT_SUCCESS, what = sp.label)
            weapon?.let { w -> if (w.kills == 1 && w.artifact >= 0) { /* a first kill is not worth a line in history */ } }
        } else if (sp.dangerous) world.log("${article(sp.label).replaceFirstChar { it.uppercase() }} dies of its wounds.", LogKind.WORK)
        // People who were fighting it stand down.
        for (p in world.people) if (p.action?.type == ActionType.FIGHT_BEAST && p.action?.aux == a.id) p.action = null
        for (o in world.animals) { if (o.prey == a.id) o.prey = -1 }
    }

    fun carcassTiles(world: World): List<Int> = world.tiles.indices.filter { world.tiles[it].carcass != null }

    /** Butchery yields: (meat, hides, pelts). */
    fun yields(world: World, p: Person, c: Carcass, haveKnife: Boolean): Triple<Int, Int, Int> {
        val lvl = p.skill(Skill.HUNTING).level
        val mult = (0.65f + 0.03f * lvl + world.rng.nextFloat() * 0.2f) * (if (haveKnife) 1f else 0.7f)
        val sp = c.species
        val age = (world.tick - c.tick) / TICKS_PER_HOUR
        val fresh = if (age > 36) 0.6f else if (age > 18) 0.85f else 1f
        return Triple(max(1, Math.round(sp.meat * mult * fresh)), Math.round(sp.hides * mult * 1.1f), Math.round(sp.pelts * mult * 1.1f))
    }

    // ------------------------------------------------------------ people hunting and butchering

    /** A hunting job for [p], or null. Score is comparable to other jobs. */
    fun huntChoice(world: World, p: Person, forced: Boolean = false): Pair<Float, Action>? {
        if (p.age < 16 || p.sulking || p.body.manipulation < 0.5f || p.body.moving < 0.6f || p.pregnancy != null) return null
        val bow = Gear.bow(world, p)
        val weapon = Gear.weapon(world, p)
        if (bow == null && weapon == null) return null
        val per = p.personality
        val ppl = world.people.size
        val hunting = p.skill(Skill.HUNTING)
        val larder = when (world.season) { Season.WINTER -> 3; Season.AUTUMN -> 8; Season.SUMMER -> 5; Season.SPRING -> 4 }
        val foodShort = world.food < ppl * larder + 3 * world.people.count { it.age < 3 }
        val keen = hunting.passion != Passion.NONE || hunting.level >= 2 || p.activeAmbition(AmbitionKind.MASTER_SKILL)?.skill == Skill.HUNTING
        if (!forced && !foodShort && !keen && world.animals.none { it.marked }) return null
        var best: Animal? = null; var bestScore = -1000f
        for (a in world.animals) {
            if (a.hp <= 0f || a.state == AState.ATTACK || a.tame) continue
            if (p.failedTargets.containsKey(-a.id - 1)) continue
            val sp = a.species
            if (sp.predator && !a.marked && !(a.hostile && (bow != null || (weapon?.kind?.power ?: 0f) >= 1.8f) && hunting.level >= 3)) continue
            if (sp == Species.BEAR && hunting.level < 5 && !a.marked) continue
            if (sp == Species.BOAR && bow == null && (weapon?.kind?.power ?: 0f) < 1.4f && !a.marked) continue
            if (sp == Species.RABBIT && bow == null && weapon?.kind != ThingKind.SPEAR) continue
            if (world.people.count { o -> o.action?.type == ActionType.HUNT && o.action?.aux == a.id && o !== p } >= 2) continue
            val d = hypot(a.x - p.x, a.y - p.y)
            if (d > 36f) continue
            var sc = 14f + 14f * per.conscientiousness + p.mood / 10f - d * 0.3f
            sc += when (hunting.passion) { Passion.PASSIONATE -> 12f; Passion.INTERESTED -> 6f; Passion.NONE -> 0f } + hunting.level * 0.9f
            if (foodShort) sc += 16f + (if (world.food < ppl) 14f else 0f)
            if (a.marked) sc += 28f
            sc += sp.meat * 0.8f
            if (sp == Species.RABBIT) sc -= 6f
            if (sp.dangerous) sc -= if (a.marked) 4f else 12f
            if (bow != null) sc += 6f
            if (!forced && world.isNight && !p.has(Quirk.NIGHT_OWL)) sc -= 40f
            if (p.has(Quirk.IDLER)) sc -= 12f
            if (sc > bestScore) { bestScore = sc; best = a }
        }
        val a = best ?: return null
        val act = Action(ActionType.HUNT)
        act.aux = a.id
        return (bestScore + 20f) to act
    }

    /** One tick of hunting: stalk, shoot or strike, then give up if the trail goes cold. */
    fun hunt(world: World, p: Person, act: Action) {
        val a = world.animal(act.aux)
        if (a == null || a.hp <= 0f) { world.cancelAction(p); return }
        val bow = Gear.bow(world, p)
        val weapon = Gear.weapon(world, p)
        if (bow == null && weapon == null) { p.say(world, "Need a weapon"); world.cancelAction(p); return }
        act.timer++
        if (act.timer > 1100 || (!act.ordered && p.need(Need.HUNGER) < 0.12f)) {
            world.log("${p.name} loses the trail of the ${a.species.label}.", LogKind.WORK)
            p.failedTargets[-a.id - 1] = world.tick + 6L * TICKS_PER_HOUR
            world.cancelAction(p); return
        }
        if (a.state == AState.ATTACK && a.target == p.id) {
            val fa = Action(ActionType.FIGHT_BEAST); fa.aux = a.id; fa.stage = 1
            p.action = fa; return
        }
        val d = hypot(a.x - p.x, a.y - p.y)
        val reach = if (weapon?.kind == ThingKind.SPEAR) 1.9f else 1.4f
        act.stage = if (d < 13f) 1 else 0                 // sneaking when close
        if (bow != null && d <= 7.5f) {
            if ((world.tick + p.id) % 20 == 0L) strike(world, p, a, bow)
            return
        }
        if (bow == null && d <= reach) {
            if ((world.tick + p.id) % 4 == 0L) strike(world, p, a, null)
            return
        }
        if (bow != null && d <= 9f && weapon != null && a.state == AState.FLEE) { /* keep closing */ }
        // Close the distance: a path while far away, a straight line when near and the target moves.
        if (d > 7f) {
            val goal = if (act.dest >= 0 && act.timer % 15 != 0) act.dest else a.tile
            Ai.walkTo(world, p, act, goal, true)
        } else {
            stepToward(world, p, a.x, a.y, 0.33f * (if (act.stage == 1) 0.7f else 1f))
        }
    }

    /** Butcher a carcass: meat and hides lie on the ground for hauling. */
    fun butcher(world: World, p: Person, a: Action) {
        val t = world.tiles[a.target]
        val c = t.carcass
        if (c == null) { world.cancelAction(p); return }
        if (Decay.carcassStage(world, c) >= 2) { p.say(world, "Too far gone", 40); t.reservedBy = -1; world.cancelAction(p); return }
        t.reservedBy = p.id
        if (a.stage == 0) {
            if (p.carry != CarryKind.NONE || p.carryThing >= 0) { Ai.dropAll(world, p); return }
            if (Ai.walkTo(world, p, a, a.target, false)) {
                a.stage = 1
                val base = 110f + c.species.meat * 7f
                var dur = base / (1f + 0.08f * p.skill(Skill.HUNTING).level) / Gear.speed(world, p, Skill.HUNTING)
                dur /= max(0.25f, p.body.manipulation)
                a.duration = dur.toInt().coerceAtLeast(30)
            }
            return
        }
        p.gainXp(world, Skill.HUNTING, 0.8f)
        if (++a.timer < a.duration) return
        val knife = Gear.tool(world, p, Skill.HUNTING) != null
        val (meat0, hides, pelts) = yields(world, p, c, knife)
        val meat = if (Decay.carcassStage(world, c) >= 1) max(1, (meat0 * 0.75f).toInt()) else meat0
        val q = clamp(0.3f + 0.035f * p.skill(Skill.HUNTING).level + world.rng.nextFloat() * 0.2f, 0.05f, 1f)
        t.carcass = null
        t.reservedBy = -1
        world.dropNear(a.target, CarryKind.MEAT, meat, q)
        if (hides > 0) world.dropNear(a.target, CarryKind.HIDE, hides, q)
        if (pelts > 0) world.dropNear(a.target, CarryKind.PELT, pelts, q)
        Gear.wearTool(world, p, Skill.HUNTING, 0.004f)
        val parts = listOfNotNull("$meat meat", if (hides > 0) "$hides ${if (hides == 1) "hide" else "hides"}" else null, if (pelts > 0) "$pelts ${if (pelts == 1) "pelt" else "pelts"}" else null)
        world.log("${p.name} butchered ${article(c.species.label)}: ${parts.joinToString(", ")}.", LogKind.WORK)
        if (p.personality.neuroticism > 0.5f && p.skill(Skill.HUNTING).level < 2 && world.rng.nextFloat() < 0.5f) p.remember(world, MemoryKind.BUTCHERED)
        if (!knife) p.say(world, "Wish I had a knife", 30)
        world.cancelAction(p)
    }

    // ------------------------------------------------------------ hours and days

    fun hourly(world: World) {
        // Raw meat does not keep: faster in summer, slowest in the cold.
        val rate = when (world.season) { Season.SUMMER -> 0.05f; Season.WINTER -> 0.008f; else -> 0.025f }
        for (i in world.tiles.indices) {
            val t = world.tiles[i]
            if (t.item == CarryKind.MEAT && t.itemCount > 0 && world.rng.nextFloat() < rate * Farming.shelter(world, i) * t.itemCount.coerceAtMost(8)) {
                world.takeItemAt(i, CarryKind.MEAT, 1)
            }
        }
        // Carcasses spoil and are picked over.
        for (i in world.tiles.indices) {
            val c = world.tiles[i].carcass ?: continue
            if (world.tick - c.tick > 40L * TICKS_PER_DAY) {
                world.tiles[i].carcass = null
            } else if (Decay.carcassStage(world, c) >= 2 && world.tiles[i].reservedBy >= 0) {
                val rp = world.person(world.tiles[i].reservedBy)
                if (rp?.action?.type == ActionType.BUTCHER && rp.action?.target == i) world.cancelAction(rp)
            }
        }
    }

    fun daily(world: World) {
        val rng = world.rng
        // A tame animal near its owner is good company.
        for (a in world.animals) if (a.ownerId >= 0) {
            val o = world.person(a.ownerId)
            if (o == null || o.body.dead) { a.ownerId = -1; continue }
            if (hypot(o.x - a.x, o.y - a.y) < 10f) o.remember(world, MemoryKind.PET_COMPANY, what = if (a.petName.isNotEmpty()) a.petName else "the ${a.species.label}")
        }
        val season = world.season
        // Prey breeds in the warm months, up to what the land will hold.
        if (season == Season.SPRING || season == Season.SUMMER) {
            for (sp in listOf(Species.RABBIT, Species.DEER, Species.BOAR)) {
                val herd = world.animals.filter { it.species == sp }
                if (herd.size >= sp.cap || herd.none { it.female } || herd.size < 2) continue
                val chance = when (sp) { Species.RABBIT -> 0.45f; Species.DEER -> 0.14f; else -> 0.08f }
                if (rng.nextFloat() < chance) {
                    val mother = herd.filter { it.female }.let { it[rng.nextInt(it.size)] }
                    val litter = if (sp == Species.RABBIT) 1 + rng.nextInt(3) else 1 + rng.nextInt(2)
                    repeat(litter) { if (count(world, sp) < sp.cap) spawn(world, sp, (mother.x to mother.y)) }
                }
            }
        }
        // Wandering in from the wilds.
        val wolves = count(world, Species.WOLF)
        if (wolves == 0 && (season == Season.WINTER || season == Season.AUTUMN) && rng.nextFloat() < 0.05f) edgeSpot(world)?.let { at ->
            val n = 2 + rng.nextInt(3)
            val lead = spawn(world, Species.WOLF, at); lead.pack = lead.id; lead.fed = 0.35f
            repeat(n - 1) { spawn(world, Species.WOLF, at, lead.id).fed = 0.35f }
            world.log("Howling is heard in the hills: a pack of wolves has come down.", LogKind.WORLD)
        }
        if (count(world, Species.BEAR) == 0 && (season == Season.AUTUMN || season == Season.SPRING) && rng.nextFloat() < 0.02f) edgeSpot(world)?.let { at ->
            spawn(world, Species.BEAR, at).fed = 0.4f
            world.log("Fresh bear tracks are found on the edge of the land.", LogKind.WORLD)
        }
        // Prey wanders in too, if the land has been emptied.
        for (sp in listOf(Species.RABBIT, Species.DEER)) if (count(world, sp) < 2 && season != Season.WINTER && rng.nextFloat() < 0.25f) edgeSpot(world)?.let { spawn(world, sp, it) }
        for (a in world.animals) if (a.hostile && rng.nextFloat() < 0.5f) a.hostile = false
        // Packs have a leader.
        for (a in world.animals) if (a.species == Species.WOLF && a.pack >= 0 && world.animal(a.pack) == null) {
            val newLead = world.animals.firstOrNull { it.species == Species.WOLF && it.pack == a.pack }
            if (newLead != null) for (m in world.animals) if (m.species == Species.WOLF && m.pack == a.pack) m.pack = newLead.id
        }
    }

    /** Mark or unmark an animal for the hunters. */
    fun mark(world: World, a: Animal, on: Boolean) {
        a.marked = on
        if (on) world.log("The ${a.species.label} is marked for the hunters.", LogKind.WORK)
    }
}
