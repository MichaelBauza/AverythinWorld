package com.averythin.world.sim

/** Areas the player paints on the map. Each must hold a patch of floor at least 2 × 2 tiles. */
enum class ZoneType(val label: String, val blurb: String, val colour: Int, val needsFloor: Boolean) {
    NONE("None", "", 0, false),
    MEDICAL("Medical bay", "Beds here are for the badly hurt. The wounded are carried here and rest until they mend; doctors work here.", 0xFFE2566B.toInt(), true),
    GARBAGE("Garbage", "Rubbish and spoiled goods are carried here.", 0xFF9C8A5E.toInt(), false),
    MORGUE("Morgue", "The dead are laid here.", 0xFF8A97A6.toInt(), false),
    DORM("Dorm", "A general sleeping area. Beds here are shared, and people would rather have a room of their own.", 0xFF6FA8DC.toInt(), true),
    ROOM("Private room", "Assign it to a person or a family. Beds here belong to them alone.", 0xFFC38AD9.toInt(), true),
    CEMETERY("Cemetery", "Where graves are dug and the dead are buried. Mark graves with the Dig grave tool.", 0xFF7FA37A.toInt(), false)
}

object Zones {
    const val MIN_SIDE = 2

    fun typeOf(t: Tile): ZoneType = ZoneType.values().getOrElse(t.zone) { ZoneType.NONE }

    /** Can this tile be part of a zone of this kind? */
    fun ok(w: World, i: Int, type: ZoneType): Boolean {
        val t = w.tiles[i]
        if (!t.passable || t.stockpile || t.water || t.blueprint?.blocks == true) return false
        val s = t.structure
        if (s != null && (s.blocks || s == Structure.DOOR || t.isStairLike)) return false
        if (type.needsFloor && !(t.floored || t.room >= 0)) return false
        return true
    }

    private fun side(i: Int): IntArray {
        val x = ix(i); val y = iy(i); val z = iz(i)
        val out = IntArray(4) { -1 }
        if (inMap(x + 1, y)) out[0] = idx(x + 1, y, z)
        if (inMap(x - 1, y)) out[1] = idx(x - 1, y, z)
        if (inMap(x, y + 1)) out[2] = idx(x, y + 1, z)
        if (inMap(x, y - 1)) out[3] = idx(x, y - 1, z)
        return out
    }

    /** The connected patch of the same zone type that contains tile [i]. */
    fun component(w: World, i: Int): List<Int> {
        val z = w.tiles[i].zone
        if (z == 0) return emptyList()
        val out = ArrayList<Int>(); val seen = HashSet<Int>(); val q = ArrayDeque<Int>()
        q.add(i); seen.add(i)
        while (q.isNotEmpty()) {
            val c = q.removeFirst(); out.add(c)
            for (n in side(c)) if (n >= 0 && w.tiles[n].zone == z && seen.add(n)) q.add(n)
        }
        return out
    }

    /** True when the tiles contain a full 2 × 2 block. */
    fun hasBlock(tiles: Collection<Int>): Boolean {
        val set = if (tiles is Set<*>) @Suppress("UNCHECKED_CAST") (tiles as Set<Int>) else tiles.toHashSet()
        for (i in set) {
            val x = ix(i); val y = iy(i); val z = iz(i)
            if (!inMap(x + 1, y + 1)) continue
            if (idx(x + 1, y, z) in set && idx(x, y + 1, z) in set && idx(x + 1, y + 1, z) in set) return true
        }
        return false
    }

    /** Paint a zone. Returns null on success, or why it was refused (nothing changes then). */
    fun paint(w: World, tiles: List<Int>, type: ZoneType): String? {
        val good = tiles.filter { ok(w, it, type) }
        if (good.isEmpty()) return if (type.needsFloor) "A ${type.label.lowercase()} needs floor tiles: build a floor or a room first" else "Can't mark that here"
        val changed = ArrayList<Triple<Int, Int, Pair<Int, String?>>>()
        for (i in good) {
            val t = w.tiles[i]
            if (t.zone != type.ordinal) { changed.add(Triple(i, t.zone, t.zoneOwn to t.zoneFam)); t.zone = type.ordinal; t.zoneOwn = 0; t.zoneFam = null }
        }
        val seen = HashSet<Int>()
        for (i in good) if (i !in seen) {
            val comp = component(w, i)
            seen.addAll(comp)
            if (!hasBlock(comp)) {
                for ((j, old, own) in changed) { w.tiles[j].zone = old; w.tiles[j].zoneOwn = own.first; w.tiles[j].zoneFam = own.second }
                return "A ${type.label.lowercase()} must be at least $MIN_SIDE × $MIN_SIDE floor tiles"
            }
        }
        w.zoneDirty = true
        return null
    }

    fun clear(w: World, tiles: List<Int>): Int {
        var n = 0
        for (i in tiles) { val t = w.tiles[i]; if (t.zone != 0) { t.zone = 0; t.zoneOwn = 0; t.zoneFam = null; n++ } }
        if (n > 0) w.zoneDirty = true
        return n
    }

    /** All tiles of one zone type (cached, refreshed when zones change and now and then). */
    fun tiles(w: World, type: ZoneType): IntArray {
        var c = w.zoneCache
        if (c == null || w.zoneDirty || w.tick - w.zoneCacheTick > 300) {
            val lists = Array(ZoneType.values().size) { ArrayList<Int>() }
            for (i in w.tiles.indices) { val z = w.tiles[i].zone; if (z != 0 && z < lists.size) lists[z].add(i) }
            c = Array(lists.size) { lists[it].toIntArray() }
            w.zoneCache = c; w.zoneCacheTick = w.tick; w.zoneDirty = false
        }
        return c[type.ordinal]
    }

    fun any(w: World): Boolean = ZoneType.values().any { it != ZoneType.NONE && tiles(w, it).isNotEmpty() }

    /** Drop zone patches that no longer hold a 2 × 2 block (built over, walls taken down). */
    fun validate(w: World) {
        val seen = HashSet<Int>()
        for (type in ZoneType.values()) {
            if (type == ZoneType.NONE) continue
            for (i in tiles(w, type)) {
                if (i in seen || w.tiles[i].zone != type.ordinal) continue
                val comp = component(w, i)
                seen.addAll(comp)
                val good = comp.filter { ok(w, it, type) }
                if (!hasBlock(good)) {
                    for (j in comp) { val t = w.tiles[j]; t.zone = 0; t.zoneOwn = 0; t.zoneFam = null }
                    w.zoneDirty = true
                    Notices.post(w, NoticeKind.ZONE, "A ${type.label.lowercase()} zone got too small and was removed", i, key = "zv-$i", lifetime = 1200)
                }
            }
        }
    }

    // ---------------------------------------------------------------- beds

    fun medicalBeds(w: World): List<Int> = tiles(w, ZoneType.MEDICAL).filter { w.tiles[it].structure == Structure.BED }

    /** A bed in the medical bay nobody is using. A patient already lying on one keeps it. */
    fun freeMedicalBed(w: World, p: Person): Int {
        val beds = medicalBeds(w)
        if (beds.isEmpty()) return -1
        if (p.tile in beds) return p.tile
        val taken = HashSet<Int>()
        for (o in w.people) {
            if (o === p) continue
            val a = o.action
            if (a != null && a.type == ActionType.RECOVER && a.target >= 0) taken.add(a.target)
            if (a != null && a.type == ActionType.CARRY && a.aux >= 0) taken.add(a.aux)
            if (o.body.downed) taken.add(o.tile)
        }
        return beds.filter { it !in taken }.minByOrNull { w.dist(it, p.tile) } ?: -1
    }

    /** Does this person have a right to the bed at [i]? Rooms assigned to someone else are not theirs. */
    fun mayUse(w: World, i: Int, p: Person): Boolean {
        val t = w.tiles[i]
        if (t.zone != ZoneType.ROOM.ordinal) return true
        if (t.zoneOwn != 0) return t.zoneOwn - 1 == p.id
        val f = t.zoneFam
        if (f != null) return p.lastName.equals(f, ignoreCase = true)
        return true
    }

    fun assigned(w: World, i: Int): Boolean = w.tiles[i].zone == ZoneType.ROOM.ordinal && (w.tiles[i].zoneOwn != 0 || w.tiles[i].zoneFam != null)

    fun ownerText(w: World, i: Int): String {
        val t = w.tiles[i]
        if (t.zoneOwn != 0) return w.person(t.zoneOwn - 1)?.fullName ?: "someone who has gone"
        t.zoneFam?.let { return "the $it family" }
        return "no one yet"
    }

    /** Give a private room to a person, a family, or nobody. Beds in it held by others are freed. */
    fun assign(w: World, tile: Int, person: Person?, family: String?) {
        val comp = component(w, tile)
        if (comp.isEmpty() || w.tiles[tile].zone != ZoneType.ROOM.ordinal) return
        for (i in comp) {
            val t = w.tiles[i]
            t.zoneOwn = if (person != null) person.id + 1 else 0
            t.zoneFam = if (person == null) family else null
        }
        for (i in comp) {
            val t = w.tiles[i]
            if (t.structure == Structure.BED && t.owner >= 0) {
                val o = w.person(t.owner)
                if (o != null && !mayUse(w, i, o)) { t.owner = -1; w.roomsDirty = true }
            }
        }
        // The new occupant moves into a bed there.
        val movers = if (person != null) listOf(person) else if (family != null) w.people.filter { it.lastName.equals(family, true) && it.age >= 8 } else emptyList()
        for (m in movers) {
            if (comp.any { w.tiles[it].structure == Structure.BED && w.tiles[it].owner == m.id }) continue
            val bed = comp.firstOrNull { w.tiles[it].structure == Structure.BED && w.tiles[it].owner < 0 } ?: continue
            val old = w.bedOf(m)
            if (old >= 0) w.tiles[old].owner = -1
            w.tiles[bed].owner = m.id
            w.roomsDirty = true
        }
        w.zoneDirty = true
    }

    // ---------------------------------------------------------------- bodies and rubbish

    fun morgueSpot(w: World, from: Int): Int {
        var best = -1; var bd = Float.MAX_VALUE
        for (i in tiles(w, ZoneType.MORGUE)) {
            val t = w.tiles[i]
            if (t.corpse != 0 || !t.passable) continue
            val d = w.dist(from, i)
            if (d < bd) { bd = d; best = i }
        }
        return best
    }

    fun garbageSpot(w: World, from: Int): Int {
        var best = -1; var bd = Float.MAX_VALUE
        for (i in tiles(w, ZoneType.GARBAGE)) {
            if (!w.canHold(i, CarryKind.GARBAGE)) continue
            val t = w.tiles[i]
            val d = w.dist(from, i) - (if (t.item == CarryKind.GARBAGE && t.itemCount > 0) 4f else 0f)
            if (d < bd) { bd = d; best = i }
        }
        return best
    }
}
