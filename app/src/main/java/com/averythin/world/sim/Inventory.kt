package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/** A stack of one material in a person's pack: it takes one slot. */
class PackStack(var kind: CarryKind, var count: Int, var quality: Float) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

/**
 * Everyone has a pack of [SLOTS] slots. Each made object or each stack of food (and the like) takes one slot.
 * What is worn or wielded (clothes, armour, jewelry, the best weapon and bow) does not count.
 */
object Inventory {
    const val SLOTS = 6
    private const val STACK = 8

    fun pack(p: Person): ArrayList<PackStack> {
        var s = p.packStore
        if (s == null) { s = ArrayList(); p.packStore = s }
        return s
    }

    /** Ids of the things in use: worn in a slot, or wielded. */
    fun equippedIds(world: World, p: Person): Set<Int> {
        val out = HashSet<Int>()
        for (slot in Slot.values()) Gear.worn(world, p, slot)?.let { out.add(it.id) }
        Gear.weapon(world, p)?.let { out.add(it.id) }
        Gear.bow(world, p)?.let { out.add(it.id) }
        return out
    }

    fun equipped(world: World, p: Person): List<Thing> = equippedIds(world, p).mapNotNull { world.thing(it) }

    /** Owned things that are carried in the pack. */
    fun things(world: World, p: Person): List<Thing> {
        val eq = equippedIds(world, p)
        return p.gear.filter { it !in eq }.mapNotNull { world.thing(it) }
    }

    fun used(world: World, p: Person): Int = things(world, p).size + pack(p).size
    fun free(world: World, p: Person): Int = SLOTS - used(world, p)

    fun stackMax(k: CarryKind): Int = min(STACK, max(1, k.stackMax))

    fun count(p: Person, k: CarryKind): Int = pack(p).filter { it.kind == k }.sumOf { it.count }

    /** Room for [n] more of [k]: spare room in matching stacks plus free slots. */
    fun roomFor(world: World, p: Person, k: CarryKind): Int {
        val inStacks = pack(p).filter { it.kind == k }.sumOf { stackMax(k) - it.count }
        return inStacks + max(0, free(world, p)) * stackMax(k)
    }

    /** Put [n] of a material into the pack. Returns how many fit. */
    fun add(world: World, p: Person, k: CarryKind, n: Int, quality: Float): Int {
        if (k == CarryKind.NONE || n <= 0) return 0
        var left = n
        for (s in pack(p)) if (s.kind == k && left > 0) {
            val take = min(left, stackMax(k) - s.count)
            if (take > 0) { s.quality = (s.quality * s.count + quality * take) / (s.count + take); s.count += take; left -= take }
        }
        while (left > 0 && free(world, p) > 0) {
            val take = min(left, stackMax(k))
            pack(p).add(PackStack(k, take, quality)); left -= take
        }
        return n - left
    }

    /** Take up to [n] of [k] out of the pack. Returns (how many, their quality). */
    fun take(p: Person, k: CarryKind, n: Int): Pair<Int, Float> {
        var got = 0; var q = 0f
        val it = pack(p).iterator()
        while (it.hasNext() && got < n) {
            val s = it.next()
            if (s.kind != k) continue
            val t = min(n - got, s.count)
            q += s.quality * t; got += t; s.count -= t
            if (s.count <= 0) it.remove()
        }
        return got to (if (got > 0) q / got else 0.5f)
    }

    /** How much a person would hate to lose this (for choosing what to put down when full). */
    fun keepValue(world: World, p: Person, t: Thing): Float {
        val k = t.kind
        var v = t.value.toFloat() * 0.15f
        when (k.cat) {
            ThingCat.TOOL -> v += 4f + (k.skills.maxOfOrNull { s -> p.skill(s).level } ?: 0) * 2f
            ThingCat.WEAPON -> v += 3f
            ThingCat.TOY -> v += 2f
            else -> {}
        }
        return v
    }

    /** Can the person take [t] without dropping something they would rather keep? */
    fun canTake(world: World, p: Person, t: Thing): Boolean {
        val k = t.kind
        val eq = equippedIds(world, p)
        // Something that replaces what is already worn or held does not need a slot.
        val slotted = k.slot != null && (k.cat == ThingCat.CLOTHING || k.cat == ThingCat.ARMOUR || k.cat == ThingCat.JEWELRY)
        if (slotted) return true
        if (k.cat == ThingCat.WEAPON && (if (k.ranged) Gear.bow(world, p) == null else Gear.weapon(world, p) == null)) return true
        if (p.gear.mapNotNull { world.thing(it) }.any { it.kind == k && it.id !in eq }) return true   // would swap with its twin
        return free(world, p) > 0
    }

    /** Over-full (an old save, or a swap): put the least wanted things down. */
    fun enforce(world: World, p: Person) {
        var guard = 0
        while (used(world, p) > SLOTS && guard++ < 12) {
            val worst = things(world, p).minByOrNull { keepValue(world, p, it) }
            val stack = pack(p).minByOrNull { it.count * it.kind.value }
            if (worst != null && (stack == null || keepValue(world, p, worst) < stack.count * stack.kind.value.toFloat())) {
                p.gear.remove(worst.id); world.dropThingNear(worst, p.tile)
            } else if (stack != null) {
                pack(p).remove(stack); world.dropNear(p.tile, stack.kind, stack.count, stack.quality)
            } else break
        }
    }

    /** Things lose their freshness in a pack, a bit faster than in a shelter. */
    fun hourly(world: World) {
        for (p in world.people) {
            val st = pack(p)
            if (st.isEmpty()) continue
            val it = st.iterator()
            while (it.hasNext()) {
                val s = it.next()
                val r = Farming.spoilRate(s.kind) * 1.2f * (when (world.season) { Season.SUMMER -> 1.5f; Season.WINTER -> 0.4f; else -> 1f })
                if (r <= 0f) continue
                var n = (s.count * r).toInt()
                if (world.rng.nextFloat() < s.count * r - n) n++
                if (n > 0) { s.count -= n; if (s.count <= 0) it.remove() }
            }
            enforce(world, p)
        }
    }

    /** A person's spare things: nothing they are using, nothing a skill they have needs. */
    fun spare(world: World, p: Person): List<Thing> = things(world, p).filter { t ->
        when (t.kind.cat) {
            ThingCat.TOOL -> t.kind.skills.none { s -> p.skill(s).level >= 2 || p.skill(s).passion != Passion.NONE } && t.kind != ThingKind.SCISSORS
            ThingCat.WEAPON -> false
            else -> true
        }
    }
}
