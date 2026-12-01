package com.averythin.world.sim

import java.util.Random

/** Word lists and name builders for places, families, events and things. */
object Lore {
    private val pre = listOf(
        "Ash", "Oak", "Stone", "Fern", "Raven", "Cold", "Wolf", "Salt", "Iron", "Thorn", "Bright", "Long", "Grey",
        "Red", "Black", "Elder", "Mill", "High", "Deep", "Wild", "Brook", "Hart", "Moss", "Frost", "Gold", "Hollow",
        "Birch", "Elm", "Heath", "Marsh", "Willow", "Crow", "Hawk", "Bear", "Amber", "Rush", "Pine", "Wyn", "Sorrow", "Dun"
    )
    private val surnameEnd = listOf("wood", "field", "well", "ford", "brook", "mere", "hill", "wick", "by", "ton", "shaw", "ley", "worth", "croft", "stead", "dale", "more", "hurst")
    private val placeEnd = listOf("mere", "wick", "holm", "stead", "vale", "haven", "ridge", "crest", "moor", "fell", "cross", "gate", "hollow", "burg", "stow", "barrow", "fold", "garth")

    private fun <T> List<T>.pick(r: Random): T = this[r.nextInt(size)]

    fun surname(r: Random): String = pre.pick(r) + surnameEnd.pick(r)
    fun placeName(r: Random): String = pre.pick(r) + placeEnd.pick(r)

    fun colonyName(r: Random, taken: List<String>): String {
        repeat(30) { val n = placeName(r); if (n !in taken) return n }
        return placeName(r) + " " + listOf("Minor", "New", "Upper", "Lower").pick(r)
    }

    fun biomeWord(b: Biome, r: Random): String = when (b) {
        Biome.SEA -> "Sea"
        Biome.COAST -> listOf("Shore", "Strand", "Bay", "Coast").pick(r)
        Biome.GRASSLAND -> listOf("Fields", "Meadows", "Downs", "Plain").pick(r)
        Biome.FOREST -> listOf("Woods", "Forest", "Weald", "Grove").pick(r)
        Biome.HILLS -> listOf("Hills", "Heights", "Tors", "Knolls").pick(r)
        Biome.MOUNTAINS -> listOf("Peaks", "Crags", "Mountains", "Spires").pick(r)
        Biome.MARSH -> listOf("Fen", "Marsh", "Mire", "Bog").pick(r)
        Biome.TUNDRA -> listOf("Wastes", "Barrens", "Frostlands", "Steppe").pick(r)
        Biome.DRYLANDS -> listOf("Flats", "Scrub", "Badlands", "Dunes").pick(r)
    }

    fun seasonOf(day: Int): String = Season.values()[(day / DAYS_PER_SEASON).coerceIn(0, 3)].label.lowercase()

    fun plagueName(r: Random): String = listOf("the grey cough", "a spotted fever", "the sweating sickness", "a bloody flux", "the shaking fever", "a wasting plague").pick(r)

    fun warReason(r: Random): String = listOf(
        "a disputed hunting ground", "a killing neither side would answer for", "stolen livestock", "a broken marriage pact",
        "the right to the river", "an insult to a leader", "raids on their stores", "the woods between them", "a stolen heirloom"
    ).pick(r)

    fun battlePlace(r: Random, region: Region): String = listOf(
        region.name.substringBefore(" "), region.name.substringBefore(" ") + " Ford", region.name.substringBefore(" ") + " Field",
        "the " + region.name.substringAfter(" ")
    ).pick(r)

    fun building(r: Random): String = listOf(
        "a great hall", "a stone granary", "a bridge over the river", "a watchtower", "a longhouse", "a meeting house",
        "a palisade wall", "a smokehouse", "a well of fitted stone", "a mill", "a shrine to the ancestors", "a bathhouse"
    ).pick(r)

    fun artifact(r: Random, id: Int, maker: HFigure, year: Int, col: HColony, biome: Biome): HArtifact {
        val (kinds, mats) = when (maker.occupation) {
            Occupation.SMITH -> listOf("axe", "knife", "sword", "spearhead", "cauldron", "helm") to listOf("copper", "bronze", "iron", "iron")
            Occupation.COOK -> listOf("feast", "cookbook of family recipes", "smoked ham", "honey cake") to listOf("")
            Occupation.HUNTER -> listOf("bow", "fur cloak", "bone flute", "antler knife") to listOf("yew", "wolf fur", "bone", "antler")
            else -> listOf("chair", "chest", "goblet", "necklace", "ring", "drum", "figurine", "bowl", "lantern") to
                (listOf("oak", "pine", "clay", "stone", "copper", "silver", "amber", "glass") + if (biome == Biome.HILLS || biome == Biome.MOUNTAINS) listOf("silver", "gold") else emptyList())
        }
        val kind = kinds.pick(r)
        val mat = mats.pick(r)
        val quality = listOf("fine", "fine", "excellent", "excellent", "masterwork").pick(r)
        val body = if (mat.isEmpty() || kind.contains("feast")) "$quality $kind" else "$quality $mat $kind"
        val title = (if (body.first() in "aeiou") "an " else "a ") + body
        return HArtifact(id, title, kind, mat, quality, maker.id, year, col.id)
    }
}
