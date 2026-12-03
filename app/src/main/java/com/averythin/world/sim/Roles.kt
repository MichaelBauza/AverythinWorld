package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

// ==================================================================== government and roles

enum class Government(val label: String, val blurb: String) {
    ANARCHY("No government", "Nobody rules. You choose every role yourself."),
    CHIEFTAIN("Chiefdom", "A chief leads, named by you, and appoints the other roles."),
    MONARCHY("Monarchy", "A king or queen rules for life. A grown child, or the best-liked adult, succeeds them."),
    COUNCIL("Council of elders", "The eldest adult leads and appoints the other roles."),
    DEMOCRACY("Democracy", "The people elect a mayor every 30 days.");

    fun title(p: Person?): String = when (this) {
        ANARCHY -> "Leader"
        CHIEFTAIN -> "Chief"
        MONARCHY -> if (p == null) "Monarch" else if (p.female) "Queen" else "King"
        COUNCIL -> "Elder"
        DEMOCRACY -> "Mayor"
    }
}

/** A post in the colony. Some are held by one person; the heads can hire helpers under them. */
enum class Role(val label: String, val blurb: String, val skills: List<Skill>, val helper: String = "", val work: WorkType? = null) {
    LEADER("Leader", "Rules the colony and appoints the other roles.", listOf(Skill.SOCIAL)),
    ORGANIZER("Organizer", "Runs the stores: decides what is kept where, and counts the stock.", listOf(Skill.SOCIAL)),
    SHERIFF("Sheriff", "The law. Breaks up fights, tracks down thieves, holds troublemakers. Recruits deputies.", listOf(Skill.ATHLETICS, Skill.SOCIAL), "Deputy"),
    MASTER_BUILDER("Master builder", "In charge of structures. Builders under them work faster.", listOf(Skill.CONSTRUCTION), "Builder", WorkType.BUILDING),
    MASTER_CRAFTSMAN("Master craftsman", "In charge of goods. Craftsmen under them work faster.", listOf(Skill.CARPENTRY, Skill.SMITHING, Skill.TAILORING, Skill.GLASSWORK), "Craftsman", WorkType.CRAFTING),
    HEAD_CHEF("Head chef", "In charge of food. Cooks under them work faster.", listOf(Skill.COOKING), "Cook", WorkType.COOKING),
    HEAD_DOCTOR("Head doctor", "In charge of medicine. Nurses under them treat faster.", listOf(Skill.MEDICINE), "Nurse", WorkType.MEDICINE),
    THERAPIST("Therapist", "Counsels the troubled: brings people back from hysteria and keeps minds from breaking.", listOf(Skill.SOCIAL, Skill.MEDICINE));

    val hires: Boolean get() = helper.isNotEmpty()
}

class Case(val id: Int, val kind: Int, val culprit: Int, val victim: Int, val tick: Long, val what: String, val thingId: Int) : Serializable {
    var known = true        // thefts nobody saw start out unsolved
    var noticed = true      // the victim has noticed (a theft nobody saw is not yet reported)
    var state = 0           // 0 open, 1 dealt with, 2 unsolved
    var by = -1
    companion object { private const val serialVersionUID = 1L }
}

class RoleBoard : Serializable {
    var gov = Government.ANARCHY
    val holder = IntArray(Role.values().size) { -1 }
    val staff = HashMap<Int, ArrayList<Int>>()          // head role ordinal -> people hired under it
    var autoAppoint = true
    var autoHire = true
    var organizerManages = true
    val locked = HashSet<Int>()                         // storage plots (by lowest tile) the player has set by hand
    var snap = IntArray(CarryKind.values().size)
    var snapThings = HashMap<String, Int>()
    var snapTick = -1L
    var snapStep = 1
    var snapUsed = 0

    private fun readObject(inp: java.io.ObjectInputStream) {
        inp.defaultReadObject()
        if (snap.size < CarryKind.values().size) { snap = IntArray(CarryKind.values().size); snapTick = -1L }
    }
    var snapCap = 0
    var plan = ""
    var lastPlan = -1L
    val cases = ArrayList<Case>()
    var nextCase = 1
    val detained = HashMap<Int, Long>()
    var lastElection = -1L
    var lastLeader = -1
    var lastVotes = ""
    val savedPrio = HashMap<Int, Int>()                 // person * 64 + work type -> the priority before the post
    companion object { private const val serialVersionUID = 1L }
}

object Roles {
    fun board(w: World): RoleBoard = w.board ?: RoleBoard().also { w.board = it }

    fun holder(w: World, r: Role): Person? {
        val id = w.board?.holder?.get(r.ordinal) ?: return null
        return if (id >= 0) w.person(id)?.takeIf { !it.body.dead } else null
    }

    fun staff(w: World, r: Role): List<Person> =
        w.board?.staff?.get(r.ordinal)?.mapNotNull { w.person(it) }?.filter { !it.body.dead } ?: emptyList()

    /** The post a person has, and whether it is a helper's. */
    fun roleOf(w: World, p: Person): Pair<Role, Boolean>? {
        val b = w.board ?: return null
        for (r in Role.values()) if (b.holder[r.ordinal] == p.id) return r to false
        for ((k, v) in b.staff) if (p.id in v) return Role.values()[k] to true
        return null
    }

    fun titleOf(w: World, p: Person): String? {
        val (r, st) = roleOf(w, p) ?: return null
        return if (st) r.helper else if (r == Role.LEADER) board(w).gov.title(p) else r.label
    }

    fun isTherapist(w: World, p: Person) = w.board?.holder?.get(Role.THERAPIST.ordinal) == p.id
    fun isDetained(w: World, p: Person) = (w.board?.detained?.get(p.id) ?: 0L) > w.tick

    /** How well someone does the job, from their skills, character and mood. About 0.5 for a novice, over 1.5 for a master. */
    fun rating(w: World, p: Person, role: Role): Float {
        val lv = role.skills.map { p.skill(it).level.toFloat() }
        val s = when (role) {
            Role.SHERIFF -> lv.average().toFloat()
            Role.THERAPIST -> 0.7f * lv[0] + 0.3f * lv[1]
            else -> lv.maxOrNull() ?: 0f
        }
        var e = 0.45f + 0.09f * s + 0.12f * p.personality.conscientiousness + p.mood / 500f
        if (role == Role.THERAPIST || role == Role.LEADER) e += 0.05f * p.personality.agreeableness
        return e.coerceIn(0.2f, 1.7f)
    }

    fun headRating(w: World, r: Role): Float = holder(w, r)?.let { rating(w, it, r) } ?: 0f

    // ------------------------------------------------------------ effects on the colony

    private fun domainOf(s: Skill): Role? = when (s) {
        Skill.CONSTRUCTION -> Role.MASTER_BUILDER
        Skill.COOKING -> Role.HEAD_CHEF
        Skill.MEDICINE -> Role.HEAD_DOCTOR
        Skill.CARPENTRY, Skill.SMITHING, Skill.TAILORING, Skill.GLASSWORK, Skill.BREWING -> Role.MASTER_CRAFTSMAN
        else -> null
    }

    /** Work speed from the head of the trade: helpers hired under them gain the most. */
    fun speed(w: World, p: Person, skill: Skill): Float {
        val b = w.board ?: return 1f
        val dom = domainOf(skill) ?: return 1f
        val h = b.holder[dom.ordinal]
        if (h < 0) return 1f
        val head = w.person(h) ?: return 1f
        val e = rating(w, head, dom)
        return when {
            p.id == h -> 1.04f
            b.staff[dom.ordinal]?.contains(p.id) == true -> 1f + 0.18f * e
            else -> 1f + 0.03f * e
        }
    }

    /** How firmly the law is felt: thieves and brawlers think twice. */
    fun lawLevel(w: World): Float {
        val b = w.board ?: return 0f
        val s = holder(w, Role.SHERIFF) ?: return 0f
        val deps = b.staff[Role.SHERIFF.ordinal]?.size ?: 0
        return (0.35f * rating(w, s, Role.SHERIFF) + 0.12f * deps).coerceIn(0f, 0.85f)
    }

    // ------------------------------------------------------------ assigning posts

    private fun setPrio(w: World, p: Person, work: WorkType?) {
        if (work == null) return
        val b = board(w)
        val key = p.id * 64 + work.ordinal
        if (key !in b.savedPrio) b.savedPrio[key] = p.routine.prio[work.ordinal]
        p.routine.prio[work.ordinal] = 1
    }

    private fun restorePrio(w: World, p: Person, work: WorkType?) {
        if (work == null) return
        val b = board(w)
        val key = p.id * 64 + work.ordinal
        val old = b.savedPrio.remove(key) ?: return
        p.routine.prio[work.ordinal] = old
    }

    /** Take someone out of whatever post they hold. */
    fun release(w: World, p: Person, quiet: Boolean = false) {
        val b = board(w)
        for (r in Role.values()) if (b.holder[r.ordinal] == p.id) vacate(w, r, quiet)
        for ((k, v) in b.staff) if (v.remove(p.id)) {
            val r = Role.values()[k]
            restorePrio(w, p, r.work)
            if (!quiet) w.log("${p.name} is no longer a ${r.helper.lowercase()}.", LogKind.SOCIAL)
        }
    }

    private fun vacate(w: World, r: Role, quiet: Boolean) {
        val b = board(w)
        val id = b.holder[r.ordinal]
        if (id < 0) return
        b.holder[r.ordinal] = -1
        if (r == Role.LEADER) b.lastLeader = id
        val prev = w.person(id)
        if (prev != null) {
            restorePrio(w, prev, r.work)
            if (!prev.body.dead) {
                prev.remember(w, MemoryKind.LOST_ROLE, what = if (r == Role.LEADER) b.gov.title(prev) else r.label.lowercase())
                if (!quiet) w.log("${prev.name} is no longer ${if (r == Role.LEADER) "the ${b.gov.title(prev).lowercase()}" else "the ${r.label.lowercase()}"}.", LogKind.SOCIAL)
            }
        }
        // Their helpers lose their posts too.
        b.staff[r.ordinal]?.toList()?.forEach { sid -> w.person(sid)?.let { dismiss(w, it, true) } }
        b.staff.remove(r.ordinal)
    }

    /** Give a post to someone (or leave it empty with null). */
    fun assign(w: World, role: Role, p: Person?, how: String = "") {
        val b = board(w)
        if (b.holder[role.ordinal] == (p?.id ?: -1)) return
        if (p != null) release(w, p, true)
        vacate(w, role, p != null)
        if (p == null) return
        b.holder[role.ordinal] = p.id
        setPrio(w, p, role.work)
        if (role == Role.LEADER) b.lastLeader = p.id
        val title = if (role == Role.LEADER) b.gov.title(p) else role.label.lowercase()
        p.remember(w, MemoryKind.PROUD_ROLE, what = "the ${title.lowercase()}")
        val line = "${p.name} is now the ${title.lowercase()}${if (how.isNotEmpty()) " ($how)" else ""}."
        w.log(line, LogKind.SOCIAL)
        w.chronicle("${p.name} was made the ${title.lowercase()}${if (how.isNotEmpty()) " ($how)" else ""}.", if (role == Role.LEADER) 2 else 1, listOf(p), 8f)
    }

    fun hire(w: World, head: Role, p: Person) {
        val b = board(w)
        release(w, p, true)
        b.staff.getOrPut(head.ordinal) { ArrayList() }.add(p.id)
        setPrio(w, p, head.work)
        val boss = holder(w, head)
        w.log("${boss?.name ?: "The ${head.label.lowercase()}"} took on ${p.name} as a ${head.helper.lowercase()}.", LogKind.SOCIAL)
        p.remember(w, MemoryKind.PROUD_ROLE, what = "a ${head.helper.lowercase()}", scale = 0.4f)
    }

    fun dismiss(w: World, p: Person, quiet: Boolean = false) {
        val b = board(w)
        for ((k, v) in b.staff) if (v.remove(p.id)) {
            val r = Role.values()[k]
            restorePrio(w, p, r.work)
            if (!quiet) w.log("${p.name} was let go as a ${r.helper.lowercase()}.", LogKind.SOCIAL)
        }
    }

    fun setGovernment(w: World, g: Government) {
        val b = board(w)
        if (b.gov == g) return
        b.gov = g
        b.lastElection = -1L
        w.log("The colony is now ruled as a ${g.label.lowercase()}.", LogKind.SOCIAL)
        w.chronicle("The colony took on a new way of governing itself: ${g.label.lowercase()}.", 2, emptyList())
    }

    /** People who could take a post, best first. */
    fun candidates(w: World, role: Role, helper: Boolean = false): List<Person> {
        val minAge = if (helper) 13 else if (role == Role.SHERIFF) 18 else 16
        val taken = HashSet<Int>()
        val b = w.board
        if (b != null) { for (id in b.holder) if (id >= 0) taken.add(id); for (v in b.staff.values) taken.addAll(v) }
        return w.people.filter { !it.body.dead && it.age >= minAge && it.id !in taken }
            .sortedByDescending { rating(w, it, role) }
    }

    // ------------------------------------------------------------ time

    /** A ruling king or queen feels the lack of a throne, or the comfort of one. */
    private fun throneWatch(w: World, b: RoleBoard) {
        if (b.gov != Government.MONARCHY) return
        val ruler = holder(w, Role.LEADER) ?: return
        if (ruler.body.dead) return
        val has = w.things.values.any { it.kind.throne && it.placed }
        ruler.remember(w, if (has) MemoryKind.ON_THRONE else MemoryKind.NO_THRONE)
    }

    fun hourly(w: World) {
        val b = w.board ?: return
        if (w.tick % TICKS_PER_DAY == (TICKS_PER_DAY / 2).toLong()) throneWatch(w, b)
        // Dead holders leave their posts.
        for (r in Role.values()) {
            val id = b.holder[r.ordinal]
            if (id >= 0 && w.person(id)?.body?.dead != false) {
                b.holder[r.ordinal] = -1
                if (r == Role.LEADER) b.lastLeader = id
                b.staff[r.ordinal]?.toList()?.forEach { sid -> w.person(sid)?.let { dismiss(w, it, true) } }
                b.staff.remove(r.ordinal)
                w.log("The post of ${r.label.lowercase()} fell vacant.", LogKind.SOCIAL)
            }
        }
        for (v in b.staff.values) v.removeAll { w.person(it)?.body?.dead != false }
        // Old cases lapse.
        for (c in b.cases) if (c.state == 0 && w.tick - c.tick > (if (c.kind == 2) 8L else 3L) * TICKS_PER_DAY) c.state = 2
        if (b.cases.size > 60) b.cases.removeAll { it.state != 0 && w.tick - it.tick > 2L * TICKS_PER_DAY }
        b.detained.entries.removeAll { it.value <= w.tick }
    }

    fun daily(w: World) {
        val b = w.board ?: return
        val rng = w.rng
        val adults = w.people.filter { !it.body.dead && it.age >= 16 }
        // Leadership
        if (b.gov == Government.DEMOCRACY) {
            if (b.lastElection < 0 || w.tick - b.lastElection >= 30L * TICKS_PER_DAY) election(w, adults)
        } else if (b.gov != Government.ANARCHY && holder(w, Role.LEADER) == null && b.autoAppoint && adults.isNotEmpty()) {
            succeed(w, adults)
        }
        // Does the colony like its leader?
        val leader = holder(w, Role.LEADER)
        if (leader != null && b.gov != Government.ANARCHY) {
            val title = b.gov.title(leader).lowercase()
            for (o in adults) {
                if (o === leader) continue
                val op = o.relations[leader.id]?.opinion ?: continue
                if (op > 25f) o.remember(w, MemoryKind.GOOD_LEADER, what = "the $title", scale = min(1.5f, op / 40f))
                else if (op < -25f) o.remember(w, MemoryKind.BAD_LEADER, what = "the $title", scale = min(1.5f, -op / 40f))
            }
        }
        // The leader fills empty posts.
        if (b.autoAppoint && b.gov != Government.ANARCHY && leader != null) {
            for (r in listOf(Role.ORGANIZER, Role.SHERIFF, Role.MASTER_BUILDER, Role.MASTER_CRAFTSMAN, Role.HEAD_CHEF, Role.HEAD_DOCTOR, Role.THERAPIST)) {
                if (b.holder[r.ordinal] >= 0) continue
                val pool = candidates(w, r).filter { it !== leader && !it.sulking && !Bonds.hysteric(w, it) && !it.body.downed }
                val ok = pool.filter { c ->
                    when (r) {
                        Role.MASTER_BUILDER -> c.skill(Skill.CONSTRUCTION).level >= 2
                        Role.MASTER_CRAFTSMAN -> r.skills.any { c.skill(it).level >= 2 }
                        Role.HEAD_CHEF -> c.skill(Skill.COOKING).level >= 2
                        Role.HEAD_DOCTOR -> c.skill(Skill.MEDICINE).level >= 2
                        Role.SHERIFF -> c.skill(Skill.ATHLETICS).level >= 1
                        Role.THERAPIST -> c.skill(Skill.SOCIAL).level >= 2
                        else -> true
                    }
                }
                val pick = ok.maxByOrNull { rating(w, it, r) + 0.004f * (leader.relations[it.id]?.opinion ?: 0f) + rng.nextFloat() * 0.1f } ?: continue
                assign(w, r, pick, "appointed by the ${b.gov.title(leader).lowercase()}")
                break      // one appointment a day
            }
        }
        // Heads hire helpers; helpers learn from them.
        if (b.autoHire) for (r in Role.values()) {
            if (!r.hires) continue
            val head = holder(w, r) ?: continue
            val e = rating(w, head, r)
            val cap = (1 + (e * 1.6f).toInt()).coerceIn(1, 4)
            val cur = b.staff.getOrPut(r.ordinal) { ArrayList() }
            if (cur.size < cap && rng.nextFloat() < 0.7f) {
                val pool = candidates(w, r, true).filter { c ->
                    !c.sulking && !Bonds.hysteric(w, c) && (c.relations[head.id]?.opinion ?: 0f) > -15f &&
                        (r != Role.SHERIFF || c.skill(Skill.ATHLETICS).level >= 1 && c.age >= 16)
                }
                val sk = r.skills
                val pick = pool.maxByOrNull { c ->
                    val lvl = sk.maxOf { c.skill(it).level }.toFloat()
                    val pas = sk.count { c.skill(it).passion == Passion.PASSIONATE } * 3f
                    lvl * 3f + pas + 0.05f * (c.relations[head.id]?.opinion ?: 0f) + rng.nextFloat() * 2f
                }
                if (pick != null) hire(w, r, pick)
            }
        }
        for ((k, v) in b.staff) {
            val r = Role.values()[k]
            val head = holder(w, r) ?: continue
            val e = rating(w, head, r)
            for (id in v) {
                val s = w.person(id) ?: continue
                val sk = r.skills.maxByOrNull { s.skill(it).level } ?: continue
                s.gainXp(w, sk, 10f * e)
            }
        }
    }

    private fun election(w: World, adults: List<Person>) {
        val b = board(w)
        b.lastElection = w.tick
        val cands = adults.filter { it.age >= 18 }
            .sortedByDescending { c ->
                val avg = adults.filter { it !== c }.map { it.relations[c.id]?.opinion ?: 0f }.let { if (it.isEmpty()) 0f else it.average().toFloat() }
                avg * 0.6f + 5f * c.skill(Skill.SOCIAL).level + 2f * (Bonds.circleOf(w, c)?.members?.size ?: 0) + w.rng.nextFloat() * 8f
            }.take(4)
        if (cands.size < 2 || adults.size < 3) { if (cands.size == 1 && holder(w, Role.LEADER) == null) assign(w, Role.LEADER, cands[0], "unopposed"); return }
        val votes = HashMap<Int, Int>()
        for (v in adults) {
            val c = cands.maxByOrNull { (v.relations[it.id]?.opinion ?: 0f) + (if (it === v) 20f else 0f) + w.rng.nextFloat() * 15f }!!
            votes[c.id] = (votes[c.id] ?: 0) + 1
        }
        val win = cands.maxByOrNull { votes[it.id] ?: 0 }!!
        b.lastVotes = cands.joinToString(", ") { "${it.name.substringBefore(' ')} ${votes[it.id] ?: 0}" }
        val old = holder(w, Role.LEADER)
        w.log("Election day: ${win.name} won with ${votes[win.id] ?: 0} of ${adults.size} votes.", LogKind.SOCIAL)
        if (old?.id != win.id) assign(w, Role.LEADER, win, "elected")
        else w.chronicle("${win.name} was re-elected ${b.gov.title(win).lowercase()}.", 1, listOf(win), 8f)
    }

    private fun succeed(w: World, adults: List<Person>) {
        val b = board(w)
        val rng = w.rng
        val pick: Person? = when (b.gov) {
            Government.MONARCHY -> {
                val heir = adults.filter { c -> val k = c.relations[b.lastLeader]?.kin ?: ""; k == "son" || k == "daughter" }.maxByOrNull { it.age }
                heir ?: adults.maxByOrNull { c -> adults.filter { it !== c }.map { it.relations[c.id]?.opinion ?: 0f }.average() }
            }
            Government.CHIEFTAIN -> adults.maxByOrNull { c -> 2f * c.skill(Skill.SOCIAL).level + c.skill(Skill.ATHLETICS).level + rng.nextFloat() * 2f }
            Government.COUNCIL -> adults.maxByOrNull { it.age }
            else -> null
        }
        if (pick != null) assign(w, Role.LEADER, pick, when (b.gov) { Government.MONARCHY -> "succeeded to the throne"; Government.COUNCIL -> "eldest of the colony"; else -> "chosen by the tribe" })
    }

    // ------------------------------------------------------------ what role holders do

    private fun storageTiles(w: World): List<Int> = w.tiles.indices.filter { w.tiles[it].stockpile }

    fun option(w: World, p: Person): Pair<Float, Action>? {
        val b = w.board ?: return null
        if (p.age < 13 || p.sulking || p.body.downed || p.body.manipulation < 0.3f || p.asleep) return null
        val (role, helper) = roleOf(w, p) ?: return null
        when {
            role == Role.ORGANIZER && !helper -> {
                val stale = if (b.snapTick < 0) 24f else (w.tick - b.snapTick).toFloat() / TICKS_PER_HOUR
                if (stale < 3f) return null
                val tiles = storageTiles(w)
                if (tiles.isEmpty()) return null
                val t = tiles.minByOrNull { hypot(ix(it) - p.x, iy(it) - p.y) + 8f * Math.abs(iz(it) - p.z) } ?: return null
                return (30f + min(40f, stale * 3f)) to Action(ActionType.ORGANIZE, t)
            }
            role == Role.SHERIFF -> {
                val open = b.cases.filter { it.state == 0 && it.noticed && it.culprit != p.id && it.victim != p.id }
                val c = open.filter { cs -> w.people.count { it.action?.type == ActionType.ENFORCE && it.action?.aux == cs.id } < 2 }
                    .minByOrNull { cs -> w.person(cs.culprit)?.let { Social.dist(p, it) } ?: 1e6f } ?: return null
                return 85f to Action(ActionType.ENFORCE).also { it.aux = c.id }
            }
            role == Role.THERAPIST && !helper -> {
                var best: Person? = null; var bestV = 0f
                for (o in w.people) {
                    if (o === p || o.body.dead || o.age < 8) continue
                    if (o.counselledUntil > w.tick + TICKS_PER_DAY) continue     // seen recently
                    val need = when {
                        Bonds.hysteric(w, o) -> 100f
                        o.sulking -> 80f
                        o.emotions[Emotion.STRESS.ordinal] > 25f -> 40f + o.emotions[Emotion.STRESS.ordinal]
                        o.mood < -35f -> 50f - o.mood * 0.3f
                        o.lowMoodTicks > 60 -> 30f
                        else -> 0f
                    }
                    if (need <= 0f) continue
                    val v = need - Social.dist(p, o) * 1.5f
                    if (v > bestV) { bestV = v; best = o }
                }
                val t = best ?: return null
                return (35f + bestV * 0.6f) to Action(ActionType.THERAPY, person = t.id)
            }
        }
        return null
    }

    // --- organizer ---

    fun organize(w: World, p: Person, a: Action) {
        val b = board(w)
        if (a.stage == 0) {
            if (a.target < 0 || !w.tiles[a.target].stockpile) { w.cancelAction(p); return }
            if (Ai.walkTo(w, p, a, a.target, false)) {
                a.stage = 1
                a.duration = (70f / rating(w, p, Role.ORGANIZER)).toInt().coerceIn(25, 160)
                p.say(w, "Counting the stock", 40)
            }
            return
        }
        if (++a.timer < a.duration) return
        val e = rating(w, p, Role.ORGANIZER)
        snapshot(w, b, e)
        if (b.organizerManages) replan(w, p, b, e)
        p.gainXp(w, Skill.SOCIAL, 10f)
        p.action = null
    }

    private fun snapshot(w: World, b: RoleBoard, e: Float) {
        b.snapStep = ((1.2f - e) * 6f).toInt().coerceIn(1, 6)
        val step = b.snapStep
        for (k in CarryKind.values()) {
            val c = if (k == CarryKind.NONE) 0 else w.total(k)
            b.snap[k.ordinal] = if (step <= 1) c else ((c + step / 2) / step) * step
        }
        val things = HashMap<String, Int>()
        var cap = 0; var used = 0
        for (i in w.tiles.indices) {
            val t = w.tiles[i]
            if (!t.stockpile) continue
            cap++
            if (t.itemCount > 0 || t.thing >= 0) used++
            if (t.thing >= 0) w.things[t.thing]?.let { things[it.kind.label] = (things[it.kind.label] ?: 0) + 1 }
        }
        b.snapThings = things; b.snapCap = cap; b.snapUsed = used
        b.snapTick = w.tick
    }

    fun lockPlot(w: World, tile: Int) {
        val b = board(w)
        val plot = w.plotOf(tile)
        if (plot.isNotEmpty()) b.locked.add(plot.minOrNull() ?: return)
    }

    fun unlockAll(w: World) { board(w).locked.clear() }

    /** Decide which storage plot takes which kinds of goods. A better organizer makes a tidier plan. */
    private fun replan(w: World, p: Person, b: RoleBoard, e: Float) {
        if (b.lastPlan >= 0 && w.tick - b.lastPlan < 2L * TICKS_PER_DAY) return     // plans are not changed every visit
        val seen = HashSet<Int>()
        val plots = ArrayList<List<Int>>()
        for (i in w.tiles.indices) if (w.tiles[i].stockpile && seen.add(i)) {
            val pl = w.plotOf(i); seen.addAll(pl)
            if ((pl.minOrNull() ?: i) !in b.locked) plots.add(pl)
        }
        if (plots.size < 2) { b.plan = if (plots.isEmpty()) "No storage plots to manage." else "Only one plot is open to me: everything goes there."; return }
        plots.sortByDescending { it.size }
        b.lastPlan = w.tick
        val load = DoubleArray(plots.size)
        val assign = HashMap<StoreGroup, Int>()
        val weight = StoreGroup.values().associateWith { g ->
            g.kinds.sumOf { w.total(it) }.toDouble() + (if (g == StoreGroup.GOODS) b.snapThings.values.sum().toDouble() * 3.0 else 0.0)
        }
        for (g in StoreGroup.values().filter { (weight[it] ?: 0.0) > 0.0 }.sortedByDescending { weight[it] }) {
            var idx: Int
            val taking = plots.indices.filter { plots[it].let { pl -> w.tiles[pl[0]].refuse and g.bit == 0 } }
            val firstPlan = plots.all { w.tiles[it[0]].refuse == 0 }
            if (taking.size == 1) idx = taking[0]                                                   // already has a home: leave it there
            else if (firstPlan && w.rng.nextFloat() > 0.5f + 0.5f * min(1f, e)) idx = w.rng.nextInt(plots.size)   // a sloppy first plan
            else idx = plots.indices.minByOrNull { load[it] / plots[it].size }!!
            if (g == StoreGroup.FOOD && e > 0.6f && taking.size != 1) idx = plots.indices.minByOrNull { i -> plots[i].minOf { hypot((ix(it) - w.campX).toDouble(), (iy(it) - w.campY).toDouble()) } }!!
            assign[g] = idx
            load[idx] += weight[g] ?: 0.0
        }
        val changed = ArrayList<String>()
        for ((i, plot) in plots.withIndex()) {
            var mask = 0
            for ((g, to) in assign) if (to != i) mask = mask or g.bit
            if (w.tiles[plot[0]].refuse != mask) { w.setPlotRefuse(plot[0], mask); changed.add("plot ${i + 1}") }
        }
        b.plan = plots.indices.joinToString("; ") { i ->
            val gs = assign.filter { it.value == i }.keys.joinToString(", ") { it.label }
            "Plot ${i + 1} (${plots[i].size} tiles): ${if (gs.isEmpty()) "anything" else gs}"
        }
        if (changed.isNotEmpty()) w.log("${p.name} reorganised the stores. ${b.plan}", LogKind.SOCIAL)
    }

    // --- sheriff ---

    fun reportFight(w: World, culprit: Person, victim: Person, reason: String) {
        val b = w.board ?: return
        if (b.holder[Role.SHERIFF.ordinal] < 0) return
        if (b.cases.any { it.kind == 0 && it.state == 0 && (it.culprit == culprit.id || it.victim == culprit.id) }) return
        b.cases.add(Case(b.nextCase++, 0, culprit.id, victim.id, w.tick, reason, -1))
    }

    fun reportTheft(w: World, culprit: Person, victim: Person, what: String, thingId: Int, caught: Boolean) {
        val b = w.board ?: return
        if (b.holder[Role.SHERIFF.ordinal] < 0) return
        val c = Case(b.nextCase++, 1, culprit.id, victim.id, w.tick, what, thingId)
        c.known = caught; c.noticed = caught
        b.cases.add(c)
    }

    fun reportMurder(w: World, culprit: Person, victim: Person, deadly: Boolean) {
        val b = w.board ?: return
        if (b.holder[Role.SHERIFF.ordinal] < 0) return
        val c = Case(b.nextCase++, 2, culprit.id, victim.id, w.tick, if (deadly) "murder" else "a killing", -1)
        b.cases.add(c)
    }

    fun theftNoticed(w: World, victim: Person) {
        val b = w.board ?: return
        b.cases.lastOrNull { it.kind == 1 && it.victim == victim.id && !it.noticed }?.noticed = true
    }

    fun enforce(w: World, p: Person, a: Action) {
        val b = board(w)
        val c = b.cases.firstOrNull { it.id == a.aux && it.state == 0 }
        if (c == null) { w.cancelAction(p); return }
        if (++a.timer > 600) { c.state = 2; w.cancelAction(p); return }
        val cul = w.person(c.culprit)
        if (cul == null || cul.body.dead) { c.state = 2; w.cancelAction(p); return }
        if (cul === p) { w.cancelAction(p); return }
        val e = rating(w, p, Role.SHERIFF)
        if (c.kind == 1 && !c.known) {
            val vic = w.person(c.victim)
            if (vic == null) { c.state = 2; w.cancelAction(p); return }
            if (Social.dist(p, vic) > 1.8f) { if (a.dest != vic.tile && a.timer % 15 == 1) p.path = null; Ai.walkTo(w, p, a, vic.tile, true); return }
            if (a.auxF == 0f) p.say(w, "Tell me what happened.", 40)
            a.auxF += 1f
            if (a.auxF < 40f) return
            if (w.rng.nextFloat() < (0.25f + 0.4f * e).coerceAtMost(0.9f)) {
                c.known = true; a.auxF = 0f
                w.log("${p.name} works out that ${cul.name} took ${vic.name}'s ${c.what}.", LogKind.SOCIAL)
            } else {
                c.state = 2
                w.log("${p.name} could not find out who took ${vic.name}'s ${c.what}.", LogKind.SOCIAL)
                w.cancelAction(p)
            }
            return
        }
        if (Social.dist(p, cul) > 1.8f) { if (a.dest != cul.tile && a.timer % 15 == 1) p.path = null; Ai.walkTo(w, p, a, cul.tile, true); return }
        val f = w.fights.firstOrNull { it.a == cul.id || it.b == cul.id }
        if (f != null) {
            if (w.rng.nextFloat() < (0.25f + 0.4f * e).coerceAtMost(0.9f)) Social.breakUp(w, f, p)
            else { p.say(w, "Break it up!", 20); return }
        }
        resolve(w, p, c, cul, e)
        c.state = 1; c.by = p.id
        p.gainXp(w, Skill.SOCIAL, 12f); p.gainXp(w, Skill.ATHLETICS, 8f)
        w.cancelAction(p)
    }

    private fun resolve(w: World, p: Person, c: Case, cul: Person, e: Float) {
        val b = board(w)
        var dur = (150f + 90f * e).toInt()
        if (c.kind == 2) dur = 1800
        val vic = w.person(c.victim)
        if (c.kind == 1) {
            dur = 100
            val th = w.things[c.thingId]
            if (th != null && th.id in cul.gear && vic != null) { Interact.giveThing(w, cul, vic, th); w.log("${p.name} got ${th.indefinite()} back for ${vic.name}.", LogKind.SOCIAL) }
        }
        b.detained[cul.id] = w.tick + dur
        w.cancelAction(cul)
        cul.action = Action(ActionType.DETAINED).also { it.aux = p.tile }
        cul.remember(w, MemoryKind.ARRESTED, p.id)
        for (o in w.people) if (o !== cul && o !== p && !o.asleep && !o.body.downed && Social.dist(o, p) < 9f) o.remember(w, MemoryKind.SAW_ORDER)
        val why = when (c.kind) { 1 -> "for stealing"; 2 -> "for killing ${w.person(c.victim)?.name ?: "someone"}"; else -> "for fighting" }
        val line = "${p.name} held ${cul.name} $why."
        w.log(line, LogKind.SOCIAL)
        w.chronicle(line, 2, listOf(p, cul), 8f)
        if (Bonds.hostile(w, cul)) cul.hostileUntil = 0L
    }

    fun detained(w: World, p: Person, a: Action) {
        val until = w.board?.detained?.get(p.id) ?: 0L
        if (w.tick >= until) { w.board?.detained?.remove(p.id); p.action = null; return }
        if (a.aux >= 0 && p.tile != a.aux) Ai.walkTo(w, p, a, a.aux, false)
    }

    // --- therapist ---

    fun therapy(w: World, p: Person, a: Action) {
        val pt = w.person(a.person)
        if (pt == null || pt.body.dead || pt.body.downed || pt.action?.type == ActionType.FIGHT) { w.cancelAction(p); return }
        if (++a.timer > 500) { w.cancelAction(p); return }
        if (a.stage == 0) {
            if (Social.dist(p, pt) > 1.7f) { if (a.dest != pt.tile && a.timer % 15 == 1) p.path = null; Ai.walkTo(w, p, a, pt.tile, true); return }
            a.stage = 1; a.timer = 0; a.duration = 48
            if (pt.action?.type != ActionType.FIGHT) {
                w.cancelAction(pt)
                pt.action = Action(ActionType.TALK, person = p.id).also { it.duration = a.duration + 4 }
            }
            p.say(w, "Tell me about it.", 40)
            return
        }
        if (a.timer == 24) pt.say(w, "…", 30)
        if (a.timer < a.duration) return
        val e = rating(w, p, Role.THERAPIST)
        val k = (0.75f - 0.35f * min(1.2f, e)).coerceIn(0.2f, 0.7f)
        Bonds.soothe(pt, Emotion.STRESS, k); Bonds.soothe(pt, Emotion.SADNESS, k + 0.05f)
        Bonds.soothe(pt, Emotion.FEAR, k + 0.1f); Bonds.soothe(pt, Emotion.ANGER, k + 0.1f)
        pt.lowMoodTicks = 0
        pt.hostileUntil = 0L
        if (pt.sulking && pt.mood > -65f) pt.sulking = false
        if (Bonds.hysteric(w, pt) && w.rng.nextFloat() < 0.35f + 0.4f * min(1f, e)) Bonds.recover(w, pt)
        pt.counselledUntil = w.tick + 3L * TICKS_PER_DAY
        pt.remember(w, MemoryKind.THERAPY, p.id)
        p.remember(w, MemoryKind.HELPED_THROUGH, pt.id)
        p.gainXp(w, Skill.SOCIAL, 22f)
        w.log("${p.name} sat with ${pt.name} and talked it through.", LogKind.SOCIAL)
        w.cancelAction(p)
    }

    // ------------------------------------------------------------ views for the UI

    fun stockGroups(w: World): List<Pair<StoreGroup, List<Pair<String, Int>>>> {
        val b = w.board ?: return emptyList()
        val out = ArrayList<Pair<StoreGroup, List<Pair<String, Int>>>>()
        for (g in StoreGroup.values()) {
            if (g == StoreGroup.GOODS) {
                val l = b.snapThings.entries.sortedByDescending { it.value }.map { it.key to it.value }
                if (l.isNotEmpty()) out.add(g to l)
            } else {
                val l = g.kinds.filter { b.snap[it.ordinal] > 0 }.map { it.label to b.snap[it.ordinal] }
                if (l.isNotEmpty()) out.add(g to l)
            }
        }
        return out
    }
}
