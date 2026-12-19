package com.kurgan.helper

/** Мгновенный поиск: по названию, описанию, категории + мини-словарь синонимов и основа слова. */
object Search {
    private val syn = mapOf(
        "машина" to "транспорт", "тачка" to "транспорт", "деньги" to "передать перевод",
        "уволиться" to "leavejob уйти", "жалоба" to "report обращение", "ремонт" to "починить",
        "кик" to "выгнать", "смс" to "sms", "сообщение" to "sms", "админ" to "администрац",
        "ключи" to "key ключ"
    )

    private fun norm(s: String) = s.lowercase().replace('ё', 'е')

    fun find(src: List<Cmd>, query: String): List<Cmd> {
        val toks = norm(query).trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (toks.isEmpty()) return src
        val alts = toks.map { t ->
            val l = mutableListOf(t)
            if (t.length >= 6) l.add(t.dropLast(2))
            syn[t]?.let { l.addAll(it.split(" ")) }
            l
        }
        return src.mapNotNull { c ->
            val n = norm(c.name)
            val d = norm(c.desc)
            val h = "$n ${norm(c.insert)} $d ${norm(c.cat)}"
            if (alts.any { a -> a.none { h.contains(it) } }) return@mapNotNull null
            val s = when {
                n.startsWith(toks[0]) -> 0
                alts[0].any { n.contains(it) } -> 1
                alts[0].any { d.contains(it) } -> 2
                else -> 3
            }
            Triple(s, c.desc.length, c)
        }.sortedWith(compareBy<Triple<Int, Int, Cmd>>({ it.first }, { it.second })).map { it.third }
    }
}
