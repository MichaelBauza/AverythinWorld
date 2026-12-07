package com.averythin.world.sim

/** Chooses the player's founders from people who really lived through the generated history. */
object Settlers {

    /** The player's colony is left behind: it goes on as one of the world's colonies, or is recorded as lost if no one is left. */
    fun leave(old: World) {
        val realm = old.realm
        for (f in realm.figures) f.personId = -1
        val col = realm.colony(realm.playerColony) ?: return
        col.player = false
        if (col.alive && col.members.none { realm.fig(it)?.alive == true }) {
            col.fell = old.year; col.fate = "abandoned when its last settler was gone"
            realm.regions[col.region].colony = -1; realm.regions[col.region].ruins.add(col.id)
            realm.record(old.year, old.dayOfYear, HType.ABANDONED, colony = col.id, note = "when its last settler was gone", importance = 3)
        }
    }

    fun found(world: World) {
        val realm = world.realm
        val rng = world.rng
        val year = realm.historyYears
        fun eligible(f: HFigure) = f.alive && f.age(year) in 18..55 &&
            f.children.none { c -> realm.fig(c)?.let { it.alive && it.age(year) < 14 } == true }

        val living = realm.colonies.filter { it.alive && !it.player }
        val origin = living.maxByOrNull { c -> c.members.count { realm.fig(it)?.let(::eligible) == true } + rng.nextInt(8) }
        val chosen = LinkedHashSet<HFigure>()
        if (origin != null) {
            val pool = origin.members.mapNotNull { realm.fig(it) }.filter { eligible(it) && it.id != origin.leader }.shuffled(rng)
            // Start from one person, bring their spouse and adult siblings, then friends from the same place.
            pool.firstOrNull()?.let { first ->
                chosen.add(first)
                realm.fig(first.spouse)?.takeIf { eligible(it) && it.colony == origin.id }?.let { chosen.add(it) }
                realm.siblings(first).mapNotNull { realm.fig(it) }.filter { eligible(it) && it.colony == origin.id }.take(2).forEach { chosen.add(it) }
            }
            // Bring a healer if the town has one to spare.
            pool.firstOrNull { it.occupation == Occupation.HEALER && it !in chosen }?.let { if (chosen.size < 6) chosen.add(it) }
            for (f in pool) {
                if (chosen.size >= 6) break
                if (f in chosen) continue
                chosen.add(f)
                val sp = realm.fig(f.spouse)
                if (sp != null && chosen.size < 6 && eligible(sp) && sp.colony == origin.id) chosen.add(sp)
            }
        }
        // Wanderers from elsewhere fill any gaps.
        if (chosen.size < 6) for (f in realm.figures.filter(::eligible).shuffled(rng)) { if (chosen.size >= 6) break; chosen.add(f) }
        while (chosen.size < 4) {
            // A world with almost no one left: newcomers of unknown origin, recorded from today.
            val f = HFigure(realm.figures.size, Names.first(rng, rng.nextBoolean()), Lore.surname(rng), rng.nextBoolean(), year - 20 - rng.nextInt(20), -1, -1, -1)
            realm.figures.add(f); chosen.add(f)
        }

        // Home: free land near where they came from.
        val near = origin?.region ?: -1
        val home = realm.regions.filter { it.biome.land && it.colony < 0 && it.biome != Biome.MOUNTAINS && it.biome != Biome.TUNDRA &&
            (near < 0 || realm.regionDist(it.index, near) in 2f..6f) }
            .maxByOrNull { it.biome.fertility + rng.nextFloat() * 0.4f }
            ?: realm.regions.filter { it.biome.land && it.colony < 0 }.maxByOrNull { it.biome.fertility }
            ?: realm.regions.filter { it.biome.land }.maxByOrNull { it.biome.fertility + rng.nextFloat() * 0.4f }!!
        val col = HColony(realm.colonies.size, Lore.colonyName(rng, realm.colonies.map { it.name }), home.index, year, origin?.id ?: -1)
        col.player = true
        realm.colonies.add(col)
        home.colony = col.id; home.visited = true
        realm.playerColony = col.id; realm.homeRegion = home.index
        for (f in chosen) {
            realm.colony(f.colony)?.members?.remove(f.id)
            f.colony = col.id
            col.members.add(f.id)
        }
        col.leader = chosen.maxByOrNull { it.age(year) }!!.id
        realm.year = year
        realm.record(year, 0, HType.FOUNDED, chosen.first().id, -1, chosen.size, col.id, origin?.id ?: -1, importance = 3,
            figuresInvolved = chosen.map { it.id }.toIntArray())
        origin?.let { o -> o.relations[col.id] = 35f; col.relations[o.id] = 35f }
    }

    /** Family ties, old friendships and memories of the past for the new colony's people. */
    fun bond(world: World) {
        val realm = world.realm
        val year = realm.historyYears
        for (p in world.people) {
            val f = realm.fig(p.figureId) ?: continue
            for (o in world.people) {
                if (o === p) continue
                val g = realm.fig(o.figureId) ?: continue
                val r = p.relations[o.id] ?: continue
                val kin = realm.kinWord(f, g)
                if (kin != null) {
                    r.kin = kin
                    r.familiarity = 0.9f
                    r.opinion = (r.opinion + if (kin == "wife" || kin == "husband") 55f else 30f).coerceAtMost(100f)
                    if (kin == "wife" || kin == "husband") { r.partner = true; r.flirts = 3 }
                } else {
                    // Same home town: they grew up around each other.
                    val sharedYears = minOf(f.age(year), g.age(year))
                    val fromOrigin = realm.events.firstOrNull { it.type == HType.FOUNDED && it.colony == realm.playerColony }?.colony2 ?: -1
                    if (fromOrigin >= 0) r.familiarity = (0.25f + sharedYears / 80f + world.rng.nextFloat() * 0.2f).coerceAtMost(0.8f)
                }
            }
            // What they know: their own life, their family's, their town's big moments, and the great events of their lifetime.
            p.knows.addAll(f.events)
            for (k in realm.kinIds(f)) realm.fig(k)?.let { p.knows.addAll(it.events) }
            val born = f.born
            val homeTowns = HashSet<Int>()
            for (eid in f.events) realm.events[eid].let { if (it.colony >= 0) homeTowns.add(it.colony); if (it.colony2 >= 0) homeTowns.add(it.colony2) }
            for (e in realm.events) {
                if (e.year < born - 30) continue
                val local = e.colony in homeTowns || e.colony2 in homeTowns
                if ((local && e.importance >= 2 && e.year >= born) || e.importance >= 3) p.knows.add(e.id)
            }
        }
    }
}
