package com.averythin.world.sim

import kotlin.math.abs

/** What people actually talk about: their past, what they've just lived through, work, family and dreams. */
object Talk {

    private class Topic(val weight: Float, val say: () -> String)

    private fun their(p: Person) = if (p.female) "her" else "his"

    /** Pick a topic for [a] talking to [b], apply its effects, and return the line that describes it. */
    fun converse(world: World, a: Person, b: Person, deep: Boolean): String {
        val realm = world.realm
        val rng = world.rng
        val fa = realm.fig(a.figureId)
        val fb = realm.fig(b.figureId)
        val topics = ArrayList<Topic>()

        // 1. Things from the past (or from the colony's own story) that a knows about.
        if (a.knows.isNotEmpty()) {
            val known = a.knows.toList()
            repeat(minOf(12, known.size)) {
                val e = realm.events[known[rng.nextInt(known.size)]]
                var w = e.importance.toFloat()
                val involvesSelf = fa != null && (e.a == fa.id || e.b == fa.id)
                if ((e.type == HType.MARRIED || e.type == HType.BORN || e.type == HType.LEADER || e.type == HType.MIGRATED) && !involvesSelf) {
                    val ownChild = fa != null && e.type == HType.BORN && (e.b == fa.id || e.c == fa.id)
                    if (!ownChild) w *= 0.15f
                }
                val involvesA = fa != null && (e.a == fa.id || e.b == fa.id || fa.events.contains(e.id))
                val kinA = fa != null && realm.kinIds(fa).any { it == e.a || it == e.b }
                if (involvesA) w *= 3f
                if (kinA) w *= 2.5f
                w *= if (b.knows.contains(e.id)) 0.8f else 1.3f
                if (e.type == HType.LIVE && world.year - e.year < 1) w *= 2f
                if (e.type == HType.LIVE && e.importance < 2 && !involvesSelf) w *= 0.2f
                w *= if (deep) 1.4f else 0.8f
                topics.add(Topic(w) { tellEvent(world, a, b, e, deep) })
            }
        }
        // 2. Something they just lived through.
        a.memories.filter { !it.kind.social && abs(it.current(world.tick)) > 3f }.maxByOrNull { abs(it.current(world.tick)) }?.let { m ->
            topics.add(Topic(2.5f) {
                val what = a.memoryText(world, m).replaceFirstChar { it.lowercase() }
                if (m.strength < 0) b.remember(world, MemoryKind.OPENED_UP, a.id, scale = 0.5f)
                "${a.name} told ${b.name} about how ${a.pronoun} ${pastTense(what)}"
            })
        }
        // 3. Work and craft.
        Skill.values().filter { it != Skill.ATHLETICS && it != Skill.SOCIAL }.maxByOrNull { a.skill(it).level }?.let { s ->
            topics.add(Topic(1.2f) {
                if (b.skill(s).level + 2 < a.skill(s).level) b.gainXp(world, s, 10f)
                "${a.name} and ${b.name} talked about ${Person.verbFor(s)}" + (if (a.skill(s).level >= 8) ", ${a.name} sharing what years of it had taught ${if (a.female) "her" else "him"}" else "")
            })
        }
        // 4. Dreams (deep talks).
        a.ambitions.firstOrNull { !it.done }?.let { amb ->
            if (deep) topics.add(Topic(1.5f) { "${a.name} told ${b.name} about ${their(a)} dream: ${amb.describe().replaceFirstChar { it.lowercase() }}" })
        }
        // 5. Home and family left behind.
        if (fa != null) {
            val origin = realm.events.firstOrNull { it.type == HType.FOUNDED && it.colony == realm.playerColony }?.colony2 ?: -1
            if (origin >= 0) topics.add(Topic(1f) {
                val shared = fb != null && b.knows.any { realm.events[it].colony == origin }
                if (shared) { a.remember(world, MemoryKind.SHARED_PAST, b.id); b.remember(world, MemoryKind.SHARED_PAST, a.id) }
                "${a.name} and ${b.name} talked about life back in ${realm.colonyName(origin)}"
            })
            val leftBehind = realm.kinIds(fa).mapNotNull { realm.fig(it) }.filter { it.alive && it.colony != realm.playerColony }
            if (leftBehind.isNotEmpty() && deep) {
                val k = leftBehind[rng.nextInt(leftBehind.size)]
                topics.add(Topic(1.6f) {
                    "${a.name} told ${b.name} how much ${a.pronoun} misses ${their(a)} ${realm.kinWord(fa, k) ?: "kin"} ${k.first}, still in ${realm.colonyName(k.colony)}"
                })
            }
        }
        // 6. Small talk.
        val wx = when (world.weather) { Weather.CLEAR -> "clear"; Weather.CLOUDY -> "grey"; Weather.RAIN -> "rainy"; Weather.STORM -> "stormy"; Weather.SNOW -> "snowy" }
        topics.add(Topic(0.6f) { "${a.name} and ${b.name} chatted about the $wx ${world.season.label.lowercase()} weather" })

        var r = rng.nextFloat() * topics.sumOf { it.weight.toDouble() }.toFloat()
        var pick = topics.last()
        for (t in topics) { r -= t.weight; if (r <= 0f) { pick = t; break } }
        val line = pick.say() + "."
        a.addTalk(line); b.addTalk(line)
        world.log(line, LogKind.TALK)
        return line
    }

    private fun pastTense(s: String): String = s
        .replaceFirst(Regex("^got "), "got ")
        .replaceFirst(Regex("^had "), "had ")

    /** Tell [b] about history event [e] from [a]'s point of view; news and grief travel this way. */
    private fun tellEvent(world: World, a: Person, b: Person, e: HEvent, deep: Boolean): String {
        val realm = world.realm
        val fa = realm.fig(a.figureId)
        val fb = realm.fig(b.figureId)
        val bKnew = b.knows.contains(e.id)
        b.knows.add(e.id)
        val subject = realm.fig(e.a)
        val kinA = if (fa != null && subject != null) realm.kinWord(fa, subject) else null
        val kinB = if (fb != null && subject != null) realm.kinWord(fb, subject) else null
        val raw = realm.describe(e).trimEnd('.')
        val sentence = if (raw.startsWith("The ") || raw.startsWith("A ") || raw.startsWith("Famine")) raw.replaceFirstChar { it.lowercase() } else raw

        // Effects
        if (e.type == HType.DIED && subject != null) {
            if (kinA != null || subject.id == fa?.spouse) a.remember(world, MemoryKind.SAD_MEMORY, what = "losing ${subject.first}")
            if (kinB != null && !bKnew) {
                b.remember(world, MemoryKind.GRIM_NEWS, what = "${their(b)} $kinB ${subject.first} had died")
                world.log("${b.name} learned from ${a.name} that ${their(b)} $kinB ${subject.first} had died.", LogKind.TALK)
            }
        }
        if (bKnew && (fa?.events?.contains(e.id) == true) && (fb?.events?.contains(e.id) == true)) {
            a.remember(world, MemoryKind.SHARED_PAST, b.id); b.remember(world, MemoryKind.SHARED_PAST, a.id)
        } else if (deep && (kinA != null || subject?.id == fa?.id)) b.remember(world, MemoryKind.OPENED_UP, a.id)

        // The words
        return when {
            e.type == HType.DIED && kinA != null ->
                "${a.name} told ${b.name} how ${their(a)} $kinA ${subject!!.first} died ${e.note}" + (realm.fig(e.b)?.let { " at the hands of ${it.name}" } ?: "")
            e.type == HType.BORN && subject?.id == fa?.id ->
                "${a.name} told ${b.name} about growing up in ${realm.colonyName(e.colony)}"
            e.type == HType.BORN && kinA != null && (kinA == "son" || kinA == "daughter") ->
                "${a.name} told ${b.name} about the day ${their(a)} $kinA ${subject!!.first} was born"
            e.type == HType.MARRIED && fa != null && (e.a == fa.id || e.b == fa.id) ->
                "${a.name} told ${b.name} about ${their(a)} wedding to ${realm.figName(if (e.a == fa.id) e.b else e.a).substringBefore(" ")}"
            e.type == HType.BATTLE -> "${a.name} told ${b.name} about the ${e.note}" + (if (fa?.events?.contains(e.id) == true) ", which ${a.pronoun} lived through" else "")
            e.type == HType.LIVE -> "${a.name} brought up the time ${sentence}"
            bKnew -> "${a.name} and ${b.name} remembered how $sentence"
            else -> "${a.name} told ${b.name} how $sentence"
        }
    }
}
