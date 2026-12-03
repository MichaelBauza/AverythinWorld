package com.averythin.world.sim

import java.io.Serializable
import kotlin.math.max

enum class NoticeKind(val label: String) {
    FIGHT("Fight"), FIRE("Fire"), DEATH("Death"), BIRTH("Birth"), WOUND("Wounded"),
    STOCK("Stock"), TOOL("Tools"), ZONE("Zones"), INFO("News")
}

/** Something the player may want to go and look at: a place on the map, and sometimes a fight to watch. */
class Notice(
    val id: Int, val tick: Long, val kind: NoticeKind, var text: String, var tile: Int,
    val fightId: Int, val person: Int, val key: String, var until: Long
) : Serializable {
    companion object { private const val serialVersionUID = 1L }
}

object Notices {
    fun list(w: World): ArrayList<Notice> {
        var l = w.noticeList
        if (l == null) { l = ArrayList(); w.noticeList = l }
        return l
    }

    /** Post a notice. One with the same [key] is refreshed instead of repeated. */
    fun post(w: World, kind: NoticeKind, text: String, tile: Int = -1, fightId: Int = -1, person: Int = -1,
             key: String = text, lifetime: Int = 900) {
        val l = list(w)
        val old = l.firstOrNull { it.key == key }
        if (old != null) { old.until = w.tick + lifetime; old.text = text; if (tile >= 0) old.tile = tile; return }
        l.add(Notice(w.nextNotice++, w.tick, kind, text, tile, fightId, person, key, w.tick + lifetime))
        while (l.size > 30) l.removeAt(0)
    }

    /** What is worth showing now, newest last. */
    fun active(w: World): List<Notice> {
        val l = list(w)
        l.removeAll { it.until < w.tick }
        return l
    }

    fun dismiss(w: World, id: Int) { list(w).removeAll { it.id == id } }

    private fun stored(w: World, k: ThingKind): Int = w.things.values.count { it.kind == k && it.owner < 0 && it.wear < 0.9f }

    /**
     * With an organizer in post, the colony is told when goods and tools run low or out.
     * Without one, only the needs of the moment are raised (a worker who looks for an axe and finds none).
     */
    fun stockWatch(w: World) {
        Roles.holder(w, Role.ORGANIZER) ?: return
        val ppl = w.people.size
        val org = Roles.holder(w, Role.ORGANIZER)!!
        fun low(name: String, have: Int, need: Int, key: String) {
            if (have <= 0) post(w, NoticeKind.STOCK, "${org.name}: out of $name", key = key, lifetime = 1500)
            else if (have < need) post(w, NoticeKind.STOCK, "${org.name}: $name running low ($have)", key = key, lifetime = 1500)
        }
        low("food", w.food, ppl * 2, "st-food")
        low("firewood", w.wood, 6, "st-wood")
        if (w.tiles.any { it.blueprint != null }) low("building stone", w.stone, 4, "st-stone")
        if (w.tiles.any { it.structure == Structure.FORGE }) low("iron", w.total(CarryKind.IRON), 2, "st-iron")
        for (k in listOf(ThingKind.AXE, ThingKind.PICKAXE, ThingKind.MOP)) {
            val have = stored(w, k)
            if (have <= 0) post(w, NoticeKind.STOCK, "${org.name}: no ${k.label} left in storage", key = "st-${k.name}", lifetime = 1500)
        }
        val homeless = w.people.count { it.age >= 8 && w.bedOf(it) < 0 }
        if (homeless > 0 && w.tiles.none { it.structure == Structure.BED && it.owner < 0 && it.zone != ZoneType.MEDICAL.ordinal })
            post(w, NoticeKind.STOCK, "${org.name}: $homeless ${if (homeless == 1) "person has" else "people have"} no bed", key = "st-beds", lifetime = 1500)
        if (Zones.tiles(w, ZoneType.GARBAGE).isEmpty() && w.total(CarryKind.GARBAGE) >= 3)
            post(w, NoticeKind.ZONE, "${org.name}: rubbish is piling up and there is no garbage zone", key = "zn-garbage", lifetime = 1500)
        if (Zones.tiles(w, ZoneType.MORGUE).isEmpty() && w.tiles.any { it.corpse != 0 })
            post(w, NoticeKind.ZONE, "${org.name}: a body lies unburied and there is no morgue zone", key = "zn-morgue", lifetime = 1500)
        if (Zones.medicalBeds(w).isEmpty() && w.people.any { Care.severe(it) })
            post(w, NoticeKind.ZONE, "${org.name}: wounded people and no medical bay", key = "zn-medical", lifetime = 1500)
    }

    @Suppress("unused")
    private fun keep(a: Int) = max(a, 0)
}
