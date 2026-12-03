package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

/** A wedding that has been promised and is waiting for its day. */
class WeddingPlan(val a: Int, val b: Int, var tick: Long) : Serializable {
    var tries = 0
    companion object { private const val serialVersionUID = 1L }
}

/** Marriage, godparents and the taking in of orphans. */
object Family {
    private const val MAX_WARDS = 3

    fun isMarried(r: Relation?): Boolean = r != null && (r.married || r.kin == "husband" || r.kin == "wife")

    fun spouse(w: World, p: Person): Person? {
        val r = p.relations.values.firstOrNull { it.partner && isMarried(it) } ?: return null
        return w.person(r.other)
    }
    fun fiance(w: World, p: Person): Person? {
        val r = p.relations.values.firstOrNull { it.partner && it.engaged } ?: return null
        return w.person(r.other)
    }

    private fun them(w: World, p: Person, o: Person) = if (o.female) "her" else "his"

    // ================================================================ weddings

    fun hourly(w: World) {
        val plans = w.weddingList ?: return
        if (plans.isEmpty()) return
        val it = plans.iterator()
        while (it.hasNext()) {
            val pl = it.next()
            val a = w.person(pl.a); val b = w.person(pl.b)
            if (a == null || b == null || a.relations[b.id]?.partner != true) {
                a?.relations?.get(pl.b)?.engaged = false; b?.relations?.get(pl.a)?.engaged = false
                it.remove(); continue
            }
            if (w.tick < pl.tick || w.hour != 16 || w.festival != null) continue
            val weather = w.weather == Weather.STORM || w.temperature < -9f
            if (weather || w.fireLit.not() || w.people.size < 2) { pl.tick += TICKS_PER_DAY; continue }
            val started = Festival.start(w, "Wedding of ${a.name} and ${b.name}", false, 17, 3)
            if (started) {
                w.festival?.let { fe -> fe.wedding = intArrayOf(a.id, b.id); fe.ceremonyTries = pl.tries }
                Notices.post(w, NoticeKind.INFO, "Wedding tonight: ${a.name} and ${b.name}", w.festival!!.spot, key = "wedding-${a.id}-${b.id}", lifetime = 1200)
                it.remove()
            } else pl.tick += TICKS_PER_DAY
        }
    }

    /** Called while a wedding party is on: once both are there, they are married. */
    fun ceremony(w: World, f: Party, here: List<Person>) {
        val ids = f.wedding ?: return
        val a = w.person(ids[0]); val b = w.person(ids[1])
        if (a == null || b == null) { f.ceremony = true; return }
        // The couple are called to their own wedding.
        for (p in listOf(a, b)) {
            if (p.action?.type == ActionType.FESTIVAL || p.body.downed || p.body.dead || (p.illness?.severity ?: 0f) > 0.7f) continue
            if (p.action?.type == ActionType.LABOUR || p.action?.type == ActionType.FIGHT || p.action?.type == ActionType.FIGHT_BEAST) continue
            w.cancelAction(p); p.asleep = false
            p.action = Action(ActionType.FESTIVAL, Festival.place(w, p))
        }
        val both = here.any { it.id == a.id } && here.any { it.id == b.id } && Social.dist(a, b) < 9f
        if (!both) {
            if (w.tick > f.startTick + 150L) {
                f.ceremony = true
                w.log("${a.name} and ${b.name} missed their own wedding; it is put off.", LogKind.SOCIAL)
                val tries = f.ceremonyTries + 1
                if (tries >= 3) {
                    a.relations[b.id]?.engaged = false; b.relations[a.id]?.engaged = false
                    w.log("${a.name} and ${b.name} give up on a wedding for now.", LogKind.SOCIAL)
                } else {
                    val pl = WeddingPlan(a.id, b.id, (w.tick / TICKS_PER_DAY + 1) * TICKS_PER_DAY)
                    pl.tries = tries
                    (w.weddingList ?: ArrayList<WeddingPlan>().also { w.weddingList = it }).add(pl)
                }
            }
            return
        }
        f.ceremony = true
        marry(w, a, b)
        val guests = here.filter { it.id != a.id && it.id != b.id }
        for (g in guests) g.remember(w, MemoryKind.WEDDING_GUEST, scale = 0.8f + (if ((g.relations[a.id]?.opinion ?: 0f) > 40f) 0.4f else 0f))
        for (p in listOf(a, b)) { p.addNeed(Need.FUN, 0.3f); p.addNeed(Need.SOCIAL, 0.3f) }
    }

    fun marry(w: World, a: Person, b: Person) {
        val ra = a.relations[b.id]; val rb = b.relations[a.id]
        for ((r, o) in listOf(ra to b, rb to a)) {
            if (r == null) continue
            r.partner = true; r.engaged = false; r.married = true
            if (r.kin.isEmpty()) r.kin = if (o.female) "wife" else "husband"
            r.opinion = min(100f, r.opinion + 8f)
        }
        a.remember(w, MemoryKind.WEDDING, b.id); b.remember(w, MemoryKind.WEDDING, a.id)
        val realm = w.realm
        val fa = realm.fig(a.figureId); val fb = realm.fig(b.figureId)
        if (fa != null && fb != null) {
            fa.spouse = fb.id; fb.spouse = fa.id
            val e = realm.record(w.year, w.dayOfYear, HType.MARRIED, fa.id, fb.id, colony = realm.playerColony, importance = 2)
            for (o in w.people) o.knows.add(e.id)
        }
        w.log("${a.name} and ${b.name} were married.", LogKind.SOCIAL)
        w.chronicle("${a.fullName} and ${b.fullName} were married before the whole colony.", 3, listOf(a, b), 14f)
    }

    private fun daysTogether(w: World, r: Relation): Float = if (r.partnerSince == 0L) 99f else (w.tick - r.partnerSince).toFloat() / TICKS_PER_DAY

    private fun proposals(w: World) {
        val rng = w.rng
        val plans = w.weddingList ?: ArrayList<WeddingPlan>().also { w.weddingList = it }
        if (plans.size >= 1 || w.festival != null) return
        if (w.food < w.people.size * 3) return                 // no one plans a feast on an empty larder
        for (p in w.people) {
            if (p.body.dead || p.age < 18) continue
            val r = p.relations.values.firstOrNull { it.partner } ?: continue
            if (isMarried(r) || r.engaged) continue
            val q = w.person(r.other) ?: continue
            if (q.id < p.id || q.age < 18 || q.body.dead) continue
            val back = q.relations[p.id] ?: continue
            if (!back.partner || isMarried(back) || back.engaged) continue
            if (r.opinion < 45f || back.opinion < 45f || daysTogether(w, r) < 5f) continue
            if (w.tick - r.lastProposal < 8L * TICKS_PER_DAY) continue
            val keen = 0.1f + (if (p.has(Quirk.ROMANTIC) || q.has(Quirk.ROMANTIC)) 0.08f else 0f)
            if (rng.nextFloat() >= keen) continue
            val (asker, askee) = if (rng.nextBoolean()) p to q else q to p
            r.lastProposal = w.tick; back.lastProposal = w.tick
            val yes = (asker.relations[askee.id]?.let { askee.relations[asker.id]?.opinion } ?: 70f) / 100f + 0.25f
            if (rng.nextFloat() < min(0.95f, yes)) {
                r.engaged = true; back.engaged = true
                val day = (w.tick / TICKS_PER_DAY + 2 + rng.nextInt(2)) * TICKS_PER_DAY
                plans.add(WeddingPlan(asker.id, askee.id, day))
                asker.remember(w, MemoryKind.ENGAGED, askee.id); askee.remember(w, MemoryKind.ENGAGED, asker.id)
                w.log("${asker.name} asked ${askee.name} to marry ${them(w, asker, asker)}, and ${askee.name} said yes!", LogKind.SOCIAL)
                w.chronicle("${asker.fullName} proposed to ${askee.fullName}, who accepted.", 2, listOf(asker, askee), 6f)
                return
            } else {
                asker.remember(w, MemoryKind.PROPOSAL_REFUSED, askee.id)
                w.log("${asker.name} asked ${askee.name} to marry ${them(w, asker, asker)}, but ${askee.name} said no.", LogKind.SOCIAL)
            }
        }
    }

    // ================================================================ godparents

    private fun godScore(w: World, c: Person, baby: Person, mother: Person?, father: Person?): Float {
        val parents = listOfNotNull(mother, father)
        var s = 0f
        for (par in parents) {
            val r = par.relations[c.id]
            s += (r?.opinion ?: 0f) / parents.size
            if (r != null && r.kin.isNotEmpty()) s += 20f / parents.size
        }
        s += 10f * c.personality.agreeableness + 8f * c.personality.conscientiousness
        if (c.partnerId() >= 0) s += 4f
        if (c.has(Quirk.LONER)) s -= 8f
        s -= 6f * w.people.count { it.godparents?.contains(c.id) == true && it !== baby }
        return s
    }

    /** The parents choose people they trust to watch over a new child. */
    fun chooseGodparents(w: World, baby: Person, mother: Person?, father: Person?) {
        val taken = baby.godparents ?: ArrayList<Int>().also { baby.godparents = it }
        val pool = w.people.filter { it.age >= 18 && !it.body.dead && it !== baby && it !== mother && it !== father && it.id !in taken }
        val ranked = pool.map { it to godScore(w, it, baby, mother, father) }.filter { it.second > 28f }.sortedByDescending { it.second }
        for ((c, _) in ranked.take(max(0, 2 - taken.size))) appoint(w, baby, c, announce = false)
        if (taken.isNotEmpty()) {
            val names = taken.mapNotNull { w.person(it)?.name }.joinToString(" and ")
            w.log("$names ${if (taken.size > 1) "were" else "was"} chosen as ${if (taken.size > 1) "godparents" else "godparent"} to ${baby.name}.", LogKind.SOCIAL)
            w.chronicle("$names ${if (taken.size > 1) "were" else "was"} chosen as godparent${if (taken.size > 1) "s" else ""} to ${baby.fullName}.", 1, listOfNotNull(baby, mother, father), 6f)
        }
    }

    fun appoint(w: World, baby: Person, c: Person, announce: Boolean = true) {
        val l = baby.godparents ?: ArrayList<Int>().also { baby.godparents = it }
        if (c.id in l) return
        if (l.size >= 3) l.removeAt(0)
        l.add(c.id)
        c.remember(w, MemoryKind.BECAME_GODPARENT, what = baby.name)
        c.relations[baby.id]?.let { it.opinion = min(100f, it.opinion + 8f); it.familiarity = max(it.familiarity, 0.5f) }
        baby.relations[c.id]?.let { it.opinion = min(100f, it.opinion + 8f); it.familiarity = max(it.familiarity, 0.4f) }
        if (announce) w.log("${c.name} was chosen as godparent to ${baby.name}.", LogKind.SOCIAL)
    }

    /** Adults a parent could appoint to a child (not a parent already and not full up). */
    fun candidates(w: World, child: Person): List<Person> =
        w.people.filter { it.age >= 18 && !it.body.dead && it.id != child.motherId && it.id != child.fatherId && it.id != child.id && child.godparents?.contains(it.id) != true }

    // ================================================================ orphans

    fun hasParent(w: World, c: Person): Boolean =
        w.person(c.motherId) != null || w.person(c.fatherId) != null ||
            c.relations.values.any { (it.kin == "mother" || it.kin == "father") && w.person(it.other) != null }

    fun guardianOf(w: World, c: Person): Person? = if (c.guardian > 0) w.person(c.guardian - 1) else null

    fun wards(w: World, p: Person): List<Person> = w.people.filter { it.guardian == p.id + 1 }

    fun isOrphan(w: World, c: Person): Boolean = c.age < 16 && !c.body.dead && (c.motherId >= 0 || c.fatherId >= 0) && !hasParent(w, c)

    private fun adopterScore(w: World, c: Person, a: Person): Float {
        var s = 0f
        if (c.godparents?.contains(a.id) == true) s += 55f
        val r = a.relations[c.id]; val back = c.relations[a.id]
        if (r != null && r.kin.isNotEmpty()) s += 35f
        s += (r?.opinion ?: 0f) * 0.4f + (back?.opinion ?: 0f) * 0.3f
        s += 8f * a.personality.agreeableness
        if (a.partnerId() >= 0) s += 8f
        if (a.has(Quirk.LONER)) s -= 14f
        val deps = wards(w, a).size + w.people.count { it.age < 13 && (it.motherId == a.id || it.fatherId == a.id) }
        s -= 14f * deps
        if (a.pregnancy != null) s -= 8f
        return s
    }

    private fun adoptions(w: World) {
        val rng = w.rng
        for (c in ArrayList(w.people)) {
            if (c.age >= 16 || c.body.dead) continue
            if (guardianOf(w, c) != null && c.guardian > 0) continue
            c.guardian = 0
            if (!isOrphan(w, c)) continue
            if (c.age >= 3 && rng.nextFloat() > 0.6f) continue          // older children are given a day or two to grieve
            val pool = w.people.filter { it.age >= 18 && !it.body.dead && it !== c && wards(w, it).size < MAX_WARDS }
            val best = pool.map { it to adopterScore(w, c, it) }.filter { it.second > 12f }.maxByOrNull { it.second }?.first
                ?: if (c.age < 3) pool.maxByOrNull { adopterScore(w, c, it) } else null
            if (best == null) continue
            adopt(w, c, best)
        }
    }

    fun adopt(w: World, c: Person, a: Person) {
        c.guardian = a.id + 1
        if (a.lastName.isNotEmpty()) c.lastName = a.lastName
        val mum = a.female
        c.relations[a.id]?.let { it.kin = if (mum) "adoptive mother" else "adoptive father"; it.opinion = min(100f, it.opinion + 25f); it.familiarity = max(it.familiarity, 0.6f) }
        a.relations[c.id]?.let { it.kin = if (c.female) "adopted daughter" else "adopted son"; it.opinion = min(100f, it.opinion + 25f); it.familiarity = max(it.familiarity, 0.6f) }
        a.remember(w, MemoryKind.ADOPTED_CHILD, what = c.name)
        if (c.age >= 2) c.remember(w, MemoryKind.WAS_ADOPTED, a.id)
        c.tendedTick = w.tick - 200
        w.log("${a.name} took in ${c.name}, who has no parents left.", LogKind.SOCIAL)
        w.chronicle("${a.fullName} adopted the orphaned ${c.fullName}.", 2, listOf(a, c), 8f)
        Notices.post(w, NoticeKind.INFO, "${a.name} adopted ${c.name}", a.tile, person = c.id, key = "adopt-${c.id}", lifetime = 900)
    }

    // ================================================================ every day

    fun daily(w: World) {
        proposals(w)
        adoptions(w)
        // A godparent who has gone is replaced while the child is small.
        for (c in w.people) {
            val l = c.godparents ?: continue
            l.removeAll { w.person(it) == null }
            if (c.age < 3 && l.isEmpty() && hasParent(w, c) && w.rng.nextFloat() < 0.3f) chooseGodparents(w, c, w.person(c.motherId), w.person(c.fatherId))
        }
    }
}
