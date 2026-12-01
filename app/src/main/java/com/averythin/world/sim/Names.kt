package com.averythin.world.sim

import java.util.Random

object Names {
    private val female = listOf(
        "Ana", "Mara", "Lena", "Iris", "Nadia", "Tova", "Rosa", "Edda", "Wren", "Juno",
        "Kaia", "Sela", "Bryn", "Odile", "Hana", "Petra", "Liv", "Neve", "Asha", "Greta",
        "Alma", "Brita", "Cora", "Dagny", "Elin", "Fenna", "Gilda", "Hedda", "Ilse", "Jora",
        "Karin", "Lotte", "Maren", "Nell", "Orla", "Pia", "Runa", "Saga", "Tilde", "Ulla",
        "Vera", "Ylva", "Zelda", "Aud", "Berit", "Clara", "Dora", "Eira", "Frida", "Gerd"
    )
    private val male = listOf(
        "Ben", "Tomas", "Ivo", "Elias", "Rafe", "Oren", "Silas", "Kip", "Bram", "Dov",
        "Milo", "Teo", "Arlo", "Hugo", "Emil", "Cato", "Lars", "Niko", "Joss", "Abel",
        "Anders", "Bo", "Caspar", "Dag", "Erik", "Finn", "Gunnar", "Hal", "Ingvar", "Jon",
        "Knut", "Leif", "Magnus", "Nils", "Ole", "Per", "Rune", "Sten", "Tor", "Ulf",
        "Vidar", "Wim", "Aksel", "Birger", "Colm", "Edvin", "Frode", "Gorm", "Hakon", "Ivar"
    )

    private val clothes = intArrayOf(
        0xFFC0504D.toInt(), 0xFF4F81BD.toInt(), 0xFF9BBB59.toInt(), 0xFF8064A2.toInt(),
        0xFF4BACC6.toInt(), 0xFFF79646.toInt(), 0xFFD9A441.toInt(), 0xFF6B8E5A.toInt()
    )
    private val skins = intArrayOf(
        0xFFF1D3B8.toInt(), 0xFFE0B48E.toInt(), 0xFFC68E62.toInt(), 0xFF9C6644.toInt(), 0xFF6F4630.toInt()
    )

    fun first(rng: Random, isFemale: Boolean): String = if (isFemale) female[rng.nextInt(female.size)] else male[rng.nextInt(male.size)]

    fun pick(rng: Random, n: Int): List<Pair<String, Boolean>> {
        val out = ArrayList<Pair<String, Boolean>>()
        val f = female.shuffled(rng).iterator()
        val m = male.shuffled(rng).iterator()
        repeat(n) { i -> out.add(if (i % 2 == 0) f.next() to true else m.next() to false) }
        return out.shuffled(rng)
    }

    private fun slider(rng: Random): Float = clamp((rng.nextGaussian() * 0.45).toFloat(), -1f, 1f)

    fun makePerson(world: World, id: Int, name: String, female: Boolean, x: Float, y: Float, ageOverride: Int = -1): Person {
        val rng = world.rng
        val quirks = ArrayList<Quirk>()
        val want = 2 + rng.nextInt(2)
        var tries = 0
        while (quirks.size < want && tries++ < 50) {
            val q = Quirk.values()[rng.nextInt(Quirk.values().size)]
            if (q !in quirks && quirks.none { Quirk.clash(it, q) }) quirks.add(q)
        }
        val pers = Personality(slider(rng), slider(rng), slider(rng), slider(rng), slider(rng), quirks)
        val p = Person(
            id, name, if (ageOverride >= 0) ageOverride else 18 + rng.nextInt(40), female, pers,
            clothes[rng.nextInt(clothes.size)], skins[rng.nextInt(skins.size)], x, y
        )
        for (s in Skill.values()) {
            val talent = clamp((1f + rng.nextGaussian().toFloat() * 0.25f), 0.5f, 1.6f)
            val r = rng.nextFloat()
            val passion = if (r < 0.15f) Passion.PASSIONATE else if (r < 0.45f) Passion.INTERESTED else Passion.NONE
            val lvl = when {
                s == Skill.SOCIAL -> (2 + pers.extraversion * 3 + rng.nextInt(4)).toInt().coerceIn(0, 8)
                s == Skill.MEDICINE -> if (rng.nextFloat() < 0.4f) rng.nextInt(6) else 0
                rng.nextFloat() < 0.6f -> rng.nextInt(5) + (if (passion == Passion.PASSIONATE) 2 else 0)
                else -> 0
            }
            p.skills[s.ordinal] = SkillState(lvl, 0f, talent, passion)
        }
        for (n in Need.values()) p.setNeed(n, 0.65f + rng.nextFloat() * 0.3f)
        return p
    }

    /** A living person built from their record in history: their age, trade and years of practice shape their skills. */
    fun fromFigure(world: World, id: Int, f: HFigure, x: Float, y: Float): Person {
        val rng = world.rng
        val age = f.age(world.realm.historyYears)
        val p = makePerson(world, id, f.first, f.female, x, y, age)
        p.lastName = f.last
        p.figureId = f.id
        f.personId = id
        val years = (age - 16).coerceAtLeast(0)
        val main = p.skill(f.occupation.skill)
        p.skills[f.occupation.skill.ordinal] = SkillState((3 + years / 3 + rng.nextInt(3)).coerceAtMost(14), 0f, main.talent,
            if (rng.nextFloat() < 0.55f) Passion.PASSIONATE else Passion.INTERESTED)
        f.occupation.second?.let { s2 ->
            val st = p.skill(s2)
            p.skills[s2.ordinal] = SkillState(maxOf(st.level, (1 + years / 6 + rng.nextInt(2)).coerceAtMost(9)), 0f, st.talent, st.passion)
        }
        return p
    }
}
