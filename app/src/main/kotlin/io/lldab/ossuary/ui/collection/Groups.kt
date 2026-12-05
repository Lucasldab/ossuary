package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Total

/** Cards that look alike in the Collection: same Printing, Finish, condition and language. */
data class Group(val key: String, val cards: List<Card>) {
    val first: Card get() = cards.first()
    val total: Total get() = Money.total(cards)
}

/** Cards that look alike: same Printing (or name), Finish, condition and language. An Unidentified Card is alike only to itself. */
fun alikeKey(c: Card): String {
    val what = c.scryfallId ?: c.name?.let { "name:$it" } ?: "card:${c.uuid}"
    return "$what|${c.finish}|${c.condition}|${c.lang}"
}

/** The Collection's rows: owned Cards only, filtered, grouped, most valuable first. Every Unidentified Card is its own row. */
fun groups(cards: List<Card>, query: String, location: String?): List<Group> {
    val q = query.trim().lowercase()
    return cards.asSequence()
        .filter { it.goneAt == null }
        .filter { location == null || it.location == location }
        .filter { q.isEmpty() || it.name?.lowercase()?.contains(q) == true }
        .groupBy(::alikeKey)
        .map { (key, cs) -> Group(key, cs) }
        .sortedWith(compareByDescending<Group> { it.total.eur }.thenBy { it.first.name ?: "￿" })
}

/**
 * The group holding the owned Card [uuid], as the filters show it. When the Card no longer matches them
 * (say it was just moved to another Location), its unfiltered group. Null when no owned Card has that uuid.
 */
fun groupContaining(cards: List<Card>, query: String, location: String?, uuid: String): Group? =
    groups(cards, query, location).find { g -> g.cards.any { it.uuid == uuid } }
        ?: groups(cards, "", null).find { g -> g.cards.any { it.uuid == uuid } }

fun groupLabel(g: Group): String {
    val c = g.first
    return listOfNotNull(
        "${g.cards.size}× ${c.name ?: "Unidentified Card"}",
        c.set?.let { "${it.uppercase()} #${c.number}" },
        c.finish.takeIf { it != Finish.NONFOIL }?.label,
        c.condition.name,
        c.lang.uppercase().takeIf { c.lang != "en" },
    ).joinToString(" · ")
}
