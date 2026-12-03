package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max
import kotlin.math.min

// ==================================================================== circles of friends, betrayal, tempers

/** A group of friends who belong together. Forms by itself when three or more people are friends with each other. */
class Circle(val id: Int, var name: String, val formed: Long) : Serializable {
    val members = ArrayList<Int>()
    var cohesion = 0f
    companion object { private const val serialVersionUID = 1L }
}

class BondState : Serializable {
    val circles = ArrayList<Circle>()
    var nextCircle = 1
    var betrayals = 0
    companion object { private const val serialVersionUID = 1L }
}

object Bonds {
    fun state(w: World): BondState = w.bondState ?: BondState().also { w.bondState = it }
    fun circleOf(w: World, p: Person): Circle? = w.bondState?.circles?.firstOrNull { p.id in it.members }
    fun hostile(w: World, p: Person) = p.hostileUntil > w.tick
    fun hysteric(w: World, p: Person) = p.hystericUntil > w.tick

    /** How close two people are: the average of what each thinks of the other (0 when they barely know each other). */
    private fun tie(a: Person, b: Person): Float {
        val r = a.relations[b.id] ?: return -100f
        val s = b.relations[a.id] ?: return -100f
        if (r.familiarity < 0.15f || s.familiarity < 0.15f) return -100f
        return if (min(r.opinion, s.opinion) < 5f) -50f else (r.opinion + s.opinion) / 2f
    }
    private fun decent(a: Person, b: Person) = tie(a, b) >= 15f
    private fun strong(a: Person, b: Person) = tie(a, b) >= 25f
    private fun friends(a: Person, b: Person) = decent(a, b)

    private fun first(p: Person) = p.name.substringBefore(' ')

    // ------------------------------------------------------------ hourly: circles form, grow and fall apart; betrayals

    fun hourly(w: World) {
        val st = state(w)
        val rng = w.rng
        val live = w.people.filter { !it.body.dead }
        // Members who have died or drifted away.
        val cit = st.circles.iterator()
        while (cit.hasNext()) {
            val c = cit.next()
            c.members.removeAll { id -> w.person(id)?.body?.dead != false }
            for (id in ArrayList(c.members)) {
                val p = w.person(id) ?: continue
                val others = c.members.filter { it != id }
                if (others.isEmpty()) continue
                val ops = others.map { p.relations[it]?.opinion ?: 0f }
                if (ops.average() < 4.0 || ops.count { it < -15f } * 2 >= others.size) leave(w, c, p, "drifted away from")
            }
            if (c.members.size < 2) {
                w.log("${c.name} has come apart.", LogKind.SOCIAL)
                w.chronicle("${c.name} drifted apart and was no more.", 1, c.members.mapNotNull { w.person(it) }, 4f)
                cit.remove()
            } else {
                var tot = 0f; var n = 0
                for (a in c.members) for (b in c.members) if (a != b) { tot += w.person(a)?.relations?.get(b)?.opinion ?: 0f; n++ }
                c.cohesion = if (n > 0) tot / n else 0f
            }
        }
        // Newcomers: people who are friends with most of a circle may join it.
        val free = live.filter { it.age >= 8 && circleOf(w, it) == null }
        for (p in free) {
            for (c in st.circles) {
                val ms = c.members.mapNotNull { w.person(it) }
                val fr = ms.count { friends(p, it) }
                if (fr >= 2 && fr * 10 >= ms.size * 6 && ms.any { strong(p, it) } && rng.nextFloat() < 0.3f) { join(w, c, p); break }
            }
        }
        // A new circle: three or more people who are all friends with one another.
        val loose = live.filter { it.age >= 8 && circleOf(w, it) == null }
        if (loose.size >= 3 && rng.nextFloat() < 0.5f) {
            outer@ for (a in loose) for (b in loose) {
                if (b.id <= a.id || !friends(a, b)) continue
                for (c in loose) {
                    if (c.id <= b.id || !friends(a, c) || !friends(b, c)) continue
                    if (listOf(strong(a, b), strong(a, c), strong(b, c)).count { it } < 2) continue
                    val team = arrayListOf(a, b, c)
                    for (d in loose) if (d !in team && team.all { friends(d, it) }) team.add(d)
                    form(w, team)
                    break@outer
                }
            }
        }
        // Betrayal: a friend turns on a friend.
        for (a in live) {
            if (a.age < 13 || a.asleep || a.body.downed || hysteric(w, a)) continue
            val pe = a.personality
            var chance = 0.0005f * (1f + 2.5f * max(0f, -pe.agreeableness) + (if (hostile(w, a)) 2f else 0f) +
                (if (pe.conscientiousness < -0.3f) 1f else 0f) + (if (a.need(Need.HUNGER) < 0.25f) 1f else 0f) +
                (if (a.has(Quirk.ABRASIVE)) 1f else 0f))
            chance -= 0.0003f * max(0f, pe.agreeableness)
            if (chance <= 0f || rng.nextFloat() >= chance) continue
            val victims = live.filter { it !== a && !it.body.dead && (a.relations[it.id]?.opinion ?: 0f) >= 35f && (a.relations[it.id]?.familiarity ?: 0f) >= 0.3f }
            if (victims.isEmpty()) continue
            betray(w, a, victims[rng.nextInt(victims.size)])
        }
    }

    private fun form(w: World, team: List<Person>) {
        val st = state(w)
        val founder = team.maxByOrNull { t -> team.sumOf { (it.relations[t.id]?.opinion ?: 0f).toDouble() } }!!
        val c = Circle(st.nextCircle++, "${first(founder)}'s Circle", w.tick)
        for (p in team) { c.members.add(p.id); p.remember(w, MemoryKind.JOINED_CIRCLE, what = c.name) }
        st.circles.add(c)
        val names = team.joinToString(", ") { first(it) }
        w.log("Friends have come together: $names are now ${c.name}.", LogKind.SOCIAL)
        w.chronicle("$names grew close and became ${c.name}.", 1, team, 5f)
    }

    private fun join(w: World, c: Circle, p: Person) {
        c.members.add(p.id)
        p.remember(w, MemoryKind.JOINED_CIRCLE, what = c.name)
        w.log("${p.name} has joined ${c.name}.", LogKind.SOCIAL)
    }

    fun leave(w: World, c: Circle, p: Person, how: String) {
        c.members.remove(p.id)
        p.remember(w, MemoryKind.LEFT_CIRCLE, what = c.name)
        w.log("${p.name} $how ${c.name}.", LogKind.SOCIAL)
    }

    // ------------------------------------------------------------ betrayal

    /** [a] turns on a friend: robs them or sells their secrets. Everyone who hears thinks less of the traitor. */
    fun betray(w: World, a: Person, b: Person) {
        val rng = w.rng
        val robbery = rng.nextFloat() < 0.5f && Interact.canRob(w, b)
        if (robbery) {
            val caught = Interact.robFriend(w, a, b)
            if (caught) betrayed(w, b, a, "stole from ${if (b.female) "her" else "him"}")
            return
        }
        // Spilling a friend's secrets to people who will use them.
        val ears = w.people.filter { it !== a && it !== b && !it.body.dead && (it.relations[a.id]?.opinion ?: 0f) > -10f }.shuffled(rng).take(3)
        if (ears.isEmpty()) return
        for (e in ears) {
            e.remember(w, MemoryKind.HEARD_BAD, b.id, scale = 0.8f)
            e.relations[b.id]?.let { it.opinion = (it.opinion - 10f).coerceIn(-100f, 100f) }
        }
        if (rng.nextFloat() < 0.75f) betrayed(w, b, a, "spread ${if (b.female) "her" else "his"} secrets")
    }

    /** The victim learns of it. */
    fun betrayed(w: World, victim: Person, traitor: Person, what: String) {
        val st = state(w)
        st.betrayals++
        victim.remember(w, MemoryKind.BETRAYED, traitor.id, what = what)
        traitor.remember(w, MemoryKind.BETRAYED_FRIEND, victim.id)
        victim.relations[traitor.id]?.let { it.opinion = (it.opinion - 30f).coerceIn(-100f, 100f); it.friendFlag = false }
        traitor.relations[victim.id]?.let { it.opinion = (it.opinion - 12f).coerceIn(-100f, 100f); it.friendFlag = false }
        // Their shared friends take a side.
        for (o in w.people) {
            if (o === victim || o === traitor || o.body.dead) continue
            val ro = o.relations[victim.id]?.opinion ?: 0f
            if (ro > 25f) { o.remember(w, MemoryKind.HEARD_BETRAYAL, traitor.id, what = victim.name, scale = 0.7f) }
        }
        // They can no longer share a circle.
        circleOf(w, victim)?.let { c -> if (traitor.id in c.members) leave(w, c, traitor, "was pushed out of") }
        if (victim.emotions[Emotion.ANGER.ordinal] > 10f || w.rng.nextFloat() < 0.4f) {
            victim.hostileUntil = max(victim.hostileUntil, w.tick + 120 + w.rng.nextInt(120))
        }
        val line = "${traitor.name} betrayed ${victim.name}: ${traitor.name.substringBefore(' ')} $what."
        w.log(line, LogKind.SOCIAL)
        w.chronicle(line, 2, listOf(victim, traitor), 8f)
        w.floater(victim.x, victim.y - 0.8f, "Betrayed!", 0xFFFF7A6B.toInt())
    }

    // ------------------------------------------------------------ every 10 ticks: company, tempers, breakdowns

    fun ambient(w: World) {
        val ps = w.people
        val rng = w.rng
        for (a in ps) {
            if (a.body.dead) continue
            // Company
            var sum = 0f
            if (!a.asleep && !a.body.downed) {
                val ca = circleOf(w, a)
                for (o in ps) {
                    if (o === a || o.body.dead || o.asleep) continue
                    if (Social.dist(a, o) > 5f) continue
                    val op = a.relations[o.id]?.opinion ?: 0f
                    var v = op / 100f * 5f
                    if (ca != null && o.id in ca.members && op > 0f) v += 1.5f
                    if (hostile(w, o)) v -= 3f
                    if (hysteric(w, o)) v -= 3f
                    v += o.mood.coerceIn(-50f, 50f) / 50f * 1.5f
                    sum += v
                }
            }
            a.companyMood += (sum.coerceIn(-14f, 14f) - a.companyMood) * 0.2f

            if (a.age < 10 || a.asleep || a.body.downed) continue
            val pe = a.personality
            val anger = a.emotions[Emotion.ANGER.ordinal]
            // Tempers
            if (hostile(w, a)) {
                if (anger < 6f && w.tick + 40 < a.hostileUntil && rng.nextFloat() < 0.2f) a.hostileUntil = w.tick + 5
            } else if (anger > 22f) {
                var c = 0.05f + 0.06f * max(0f, -pe.agreeableness) + (if (a.has(Quirk.ABRASIVE)) 0.05f else 0f) + (if (a.tipsy(w)) 0.05f else 0f) -
                    0.05f * max(0f, pe.agreeableness) - (if (a.has(Quirk.THICK_SKINNED)) 0.03f else 0f)
                if (a.counselledUntil > w.tick) c *= 0.5f
                if (rng.nextFloat() < max(0.01f, c)) {
                    a.hostileUntil = w.tick + 80 + rng.nextInt(160)
                    w.log("${a.name} is seething and looking for trouble.", LogKind.SOCIAL)
                    a.say(w, "Don't push me.", 50)
                }
            }
            // Breakdowns
            Composure.init(a)
            if (hysteric(w, a)) {
                if (w.tick >= a.hystericUntil) {
                    // It ends only when the person has some grip back and nothing is feeding it.
                    if (a.composure > 24f && Substances.intox(a) < 2f) recover(w, a) else a.hystericUntil = w.tick + 120
                }
            } else if (a.age >= 10 && a.composure < 6f) {
                // Only a mind that has been all but emptied gives way.
                var c = 0.05f * (0.6f + max(0f, pe.neuroticism))
                if (a.counselledUntil > w.tick) c *= 0.2f
                if (rng.nextFloat() < c) breakDown(w, a, "after too much misery")
            }
        }
    }

    /** The most-hated living person within reach, if there is anyone hated enough to kill. */
    fun enemyOf(w: World, a: Person): Person? {
        var best: Person? = null; var bv = -45f
        for (o in w.people) {
            if (o === a || o.body.dead || o.age < 13) continue
            val op = a.relations[o.id]?.opinion ?: continue
            if (op < bv) { bv = op; best = o }
        }
        return best
    }

    fun breakDown(w: World, a: Person, why: String) {
        a.hystericUntil = w.tick + 300
        a.sulking = false
        w.cancelAction(a)
        a.remember(w, MemoryKind.HYSTERIA)
        a.say(w, "I can't take this!", 60)
        // What the breakdown drives them to: a rampage at a hated rival, a binge, or just frantic flailing.
        val enemy = if (a.age >= 14) enemyOf(w, a) else null
        val hasDrink = w.total(CarryKind.ALE) > 0 || Drugs.anyInStore(w)
        val pe = a.personality
        val murder = if (enemy != null) 0.18f + 0.25f * max(0f, -pe.agreeableness) + (if (Substances.intox(a) > 2f) 0.1f else 0f) +
            (if (a.emotions[Emotion.ANGER.ordinal] > 20f) 0.15f else 0f) - 0.2f * max(0f, pe.agreeableness) else 0f
        val binge = if (hasDrink && a.age >= 16) 0.25f + 0.5f * a.alcoholHabit + 0.5f * max(a.opioidHabit, a.stimHabit) + 0.15f * max(0f, pe.neuroticism) else 0f
        val roll = w.rng.nextFloat()
        a.hystMode = when {
            roll < murder -> 2
            roll < murder + binge -> 1
            else -> 0
        }
        a.bingeSince = w.tick
        val extra = when (a.hystMode) { 2 -> " and is hunting ${enemy?.name ?: "someone"}"; 1 -> " and is reaching for the bottle"; else -> "" }
        w.log("${a.name} has fallen apart, frantic and in tears$extra.", LogKind.SOCIAL)
        w.chronicle("${a.name} lost ${if (a.female) "her" else "his"} grip $why and fell into hysterics$extra.", 2, listOf(a), 8f)
        for (o in w.people) if (o !== a && !o.asleep && !o.body.downed && Social.dist(o, a) < 9f) o.remember(w, MemoryKind.SAW_HYSTERIA, a.id)
    }

    fun recover(w: World, a: Person) {
        a.hystericUntil = 0L
        a.hystMode = 0
        a.composure = max(a.composure, 35f)
        a.lowMoodTicks = 0
        a.remember(w, MemoryKind.RECOVERED_HYSTERIA)
        w.log("${a.name} has come back to ${if (a.female) "herself" else "himself"}.", LogKind.SOCIAL)
    }

    /** Hysterics wander in a frantic way until they settle. */
    fun hysteriaStep(w: World, p: Person, a: Action) {
        if (!hysteric(w, p)) { p.action = null; return }
        if (p.asleep) return
        if (w.tick % 90L == (p.id % 90).toLong()) p.say(w, listOf("Make it stop!", "I can't!", "No, no, no…", "Leave me alone!")[w.rng.nextInt(4)], 40)
        if (p.hystMode == 1 && binge(w, p, a)) return
        if (p.hystMode == 2 && rampage(w, p, a)) return
        if (a.aux >= 0 && a.auxF != 0f) { a.aux = -1; a.auxF = 0f; a.dest = -1 }
        if (a.dest < 0 || a.timer++ % 25 == 0) {
            val tx = (p.x + (w.rng.nextFloat() - 0.5f) * 10f).toInt().coerceIn(1, MAP_W - 2)
            val ty = (p.y + (w.rng.nextFloat() - 0.5f) * 10f).toInt().coerceIn(1, MAP_H - 2)
            val t = idx(tx, ty, p.z)
            if (w.tiles[t].passable) { a.dest = -1; p.path = null; a.aux = t }
        }
        if (a.aux >= 0 && Ai.walkTo(w, p, a, a.aux, false)) a.aux = -1
    }

    /** A binge: drink or dose again and again, which can keep the breakdown going. Returns true while it has their attention. */
    private fun binge(w: World, p: Person, a: Action): Boolean {
        if (p.action?.type == ActionType.PASSED_OUT) return true
        if (Substances.intox(p) >= 6f) { p.hystMode = 0; return false }
        if (w.tick - p.lastDrink < 12 && w.tick - p.lastDose < 12 && w.tick - p.lastStim < 12) return false
        val pick = listOf(DrugClass.OPIOID to p.opioidHabit, DrugClass.STIMULANT to p.stimHabit, DrugClass.CALMING to p.calmHabit * 0.5f)
            .filter { Drugs.best(w, it.first) != null }.maxByOrNull { it.second }
        val drug = if (pick != null && (pick.second > p.alcoholHabit || w.total(CarryKind.ALE) <= 0)) Drugs.best(w, pick.first) else null
        val kind = drug?.kind ?: CarryKind.ALE
        val src = w.nearestStack(p.tile, kind)
        if (src < 0) { p.hystMode = 0; return false }
        if (!Ai.walkTo(w, p, a, src, false)) return true
        if (w.takeItemAt(src, kind, 1) == 0) { p.hystMode = 0; return false }
        p.path = null
        p.say(w, listOf("More.", "Make it stop.", "Just one more.", "I don't care.")[w.rng.nextInt(4)], 40)
        if (kind == CarryKind.ALE) { Substances.drank(w, p, 0.3f); p.alcoholHabit = min(1f, p.alcoholHabit + 0.03f); p.drinksSinceSleep++ }
        else if (drug != null) Substances.take(w, p, drug)
        return true
    }

    /** A rampage: hunt the one person hated most and try to kill them. */
    private fun rampage(w: World, p: Person, a: Action): Boolean {
        val f = w.fights.any { it.a == p.id || it.b == p.id }
        if (f) return true
        if (a.timer % 40 == 0 || a.auxF == 0f) {
            val e = enemyOf(w, p)
            a.auxF = if (e != null) e.id + 1f else 0f
        }
        a.timer++
        val t = w.person(a.auxF.toInt() - 1)?.takeIf { !it.body.dead && !it.body.downed && Roles.isDetained(w, it).not() }
        if (t == null) { p.hystMode = 0; return false }
        if (Social.dist(p, t) > 1.7f) { if (a.dest != t.tile && a.timer % 12 == 1) p.path = null; Ai.walkTo(w, p, a, t.tile, true); return true }
        p.say(w, "This is your fault!", 50)
        Social.startFight(w, p, t, "in a murderous rage", deadly = true)
        return true
    }

    /** A death in a fight: a killing, or a murder when it was meant. */
    fun killed(w: World, killer: Person, victim: Person, deadly: Boolean) {
        val line = if (deadly) "${killer.name} murdered ${victim.name}." else "${killer.name} killed ${victim.name} in a fight."
        w.log(line, LogKind.COMBAT)
        w.chronicle(line, 3, listOf(killer, victim), 12f)
        killer.remember(w, MemoryKind.COMMITTED_MURDER, victim.id, scale = if (deadly) 1f else 0.6f)
        Composure.add(killer, if (deadly) -25f else -12f)
        killer.hystMode = 0
        for (o in w.people) {
            if (o === killer || o === victim || o.body.dead) continue
            if (!o.asleep && Social.dist(o, killer) < 10f) o.remember(w, MemoryKind.SAW_MURDER, killer.id)
            val op = o.relations[victim.id]?.opinion ?: 0f
            if (op >= 20f) {
                o.remember(w, MemoryKind.FRIEND_MURDERED, killer.id, what = victim.name, scale = 0.6f + op / 100f)
                o.relations[killer.id]?.let { it.opinion = min(it.opinion, -70f) }
                if (op > 45f) o.hostileUntil = max(o.hostileUntil, w.tick + 180)
            }
        }
        Roles.reportMurder(w, killer, victim, deadly)
    }

    // ------------------------------------------------------------ soothing

    /** Take the sting out of a person's memories of a given feeling. */
    fun soothe(p: Person, e: Emotion, factor: Float) {
        for (i in p.memories.indices) {
            val m = p.memories[i]
            if (m.strength >= 0f) continue
            val em = m.kind.emotion.let { if (it == Emotion.JOY) Emotion.SADNESS else it }
            if (em == e) p.memories[i] = Memory(m.kind, m.tick, m.strength * factor, m.about, m.what)
        }
    }

    // ------------------------------------------------------------ AI options

    /** Someone who is hostile looks for a person to take it out on. */
    fun lashOption(w: World, p: Person): Pair<Float, Action>? {
        if (!hostile(w, p) || p.age < 8 || p.body.downed) return null
        var best: Person? = null; var bestV = -1e9f
        for (o in w.people) {
            if (o === p || o.body.dead || o.asleep || o.body.downed || o.age < 7) continue
            val d = Social.dist(p, o)
            if (d > 12f) continue
            val v = -(p.relations[o.id]?.opinion ?: 0f) - d * 2f
            if (v > bestV) { bestV = v; best = o }
        }
        val t = best ?: return null
        val op = p.relations[t.id]?.opinion ?: 0f
        var act = if (p.age >= 13 && t.age >= 13 && (p.emotions[Emotion.ANGER.ordinal] > 38f || op < -30f)) PersonAct.FIGHT else PersonAct.INSULT
        if (act == PersonAct.FIGHT && w.rng.nextFloat() < Roles.lawLevel(w) * 0.7f) act = PersonAct.INSULT   // the sheriff's shadow
        return 95f to Action(ActionType.INTERACT, person = t.id).also { it.aux = act.ordinal }
    }

    /** Someone who is upset has a friend who goes to help. */
    fun helpOption(w: World, p: Person): Pair<Float, Action>? {
        if (p.age < 8 || p.sulking || hostile(w, p) || hysteric(w, p) || p.socialCooldown > 0 || p.body.downed) return null
        val pe = p.personality
        if (pe.agreeableness < -0.25f && !p.has(Quirk.KIND)) return null
        var best: Person? = null; var bestV = 0f; var calm = true
        for (o in w.people) {
            if (o === p || o.body.dead || o.asleep || o.body.downed) continue
            val op = p.relations[o.id]?.opinion ?: 0f
            if (op < 5f) continue
            val d = Social.dist(p, o)
            if (d > 14f) continue
            val anger = o.emotions[Emotion.ANGER.ordinal]
            val sad = o.emotions[Emotion.SADNESS.ordinal]
            val need = when {
                hostile(w, o) || anger > 20f -> 30f + anger
                hysteric(w, o) -> 60f
                sad > 22f || o.mood < -25f -> 18f + sad * 0.8f + max(0f, -o.mood - 25f) * 0.4f
                else -> 0f
            }
            if (need <= 0f) continue
            val v = need + 0.3f * op - d
            if (v > bestV) { bestV = v; best = o; calm = hostile(w, o) || anger > 20f || hysteric(w, o) }
        }
        val t = best ?: return null
        val sc = 22f + 28f * max(0f, pe.agreeableness) + (if (p.has(Quirk.KIND)) 10f else 0f) + 0.25f * bestV
        val act = if (calm) PersonAct.CALM else PersonAct.CHEER
        return sc to Action(ActionType.INTERACT, person = t.id).also { it.aux = act.ordinal }
    }

    /** After lashing out, some of the heat goes. */
    fun vented(w: World, p: Person) {
        if (!hostile(w, p)) return
        p.hostileUntil = min(p.hostileUntil, w.tick + 25)
        p.remember(w, MemoryKind.VENTED)
        soothe(p, Emotion.ANGER, 0.7f)
    }
}
