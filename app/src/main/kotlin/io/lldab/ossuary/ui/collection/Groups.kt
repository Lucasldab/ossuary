package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Total
import io.lldab.ossuary.domain.parseSearch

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

/** The Collection's sort choice; PRICE_HIGH is the v0.1 order and the default. */
enum class Sort(val label: String) {
    PRICE_HIGH("Price ↓"),
    PRICE_LOW("Price ↑"),
    NAME("Name"),
    NEWEST("Newest"),
    SET_NUMBER("Set #"),
}

/** The Location filter's "Sold": Gone Cards with a sale price, in place of owned Cards. */
const val SOLD = "sold"

/** The Collection's rows: owned Cards only (or, with [SOLD], Gone Cards with a sale price), filtered by the search box and Location, grouped, sorted. Every Unidentified Card is its own row. */
fun groups(cards: List<Card>, query: String, location: String?, sort: Sort = Sort.PRICE_HIGH): List<Group> {
    val search = parseSearch(query)
    return cards.asSequence()
        .filter { if (location == SOLD) it.goneAt != null && it.soldEur != null else it.goneAt == null && (location == null || it.location == location) }
        .filter { search.matches(it) }
        .groupBy(::alikeKey)
        .map { (key, cs) -> Group(key, cs) }
        .sortedWith(order(sort))
}

private val unnamedLast: Comparator<Group> = compareBy { it.first.name ?: "\uFFFF" }

private fun order(sort: Sort): Comparator<Group> = when (sort) {
    Sort.PRICE_HIGH -> compareByDescending<Group> { it.total.eur }.then(unnamedLast)
    // Groups with no Price at all go last both ways, so Unidentified Cards stay at the bottom.
    Sort.PRICE_LOW -> compareBy<Group> { g -> g.cards.none { it.priceEur != null } }.thenBy { it.total.eur }.then(unnamedLast)
    Sort.NAME -> compareBy<Group> { it.first.name?.lowercase() ?: "\uFFFF" }.thenByDescending { it.total.eur }
    Sort.NEWEST -> compareByDescending<Group> { g -> g.cards.maxOf { it.scannedAt } }.then(unnamedLast)
    Sort.SET_NUMBER -> compareBy<Group> { it.first.set == null }.thenBy { it.first.set?.lowercase() ?: "" }
        .then { a, b -> compareNumbers(a.first.number, b.first.number) }.then(unnamedLast)
}

/**
 * Collector numbers in Set order: by their leading digits as a number, then the rest
 * (`60` < `60s` < `258`); numbers without leading digits after numbered ones; null last.
 */
fun compareNumbers(a: String?, b: String?): Int {
    if (a == b) return 0
    if (a == null) return 1
    if (b == null) return -1
    val da = a.takeWhile { it.isDigit() }
    val db = b.takeWhile { it.isDigit() }
    if (da.isEmpty() != db.isEmpty()) return if (da.isEmpty()) 1 else -1
    if (da.isNotEmpty()) {
        val c = da.toBigInteger().compareTo(db.toBigInteger())
        if (c != 0) return c
    }
    return a.drop(da.length).compareTo(b.drop(db.length))
}

/**
 * The group holding the owned Card [uuid], as the filters show it. When the Card no longer matches them
 * (say it was just moved to another Location), its unfiltered group. Null when no owned Card has that uuid.
 */
fun groupContaining(cards: List<Card>, query: String, location: String?, uuid: String): Group? =
    groups(cards, query, location).find { g -> g.cards.any { it.uuid == uuid } }
        ?: groups(cards, "", null).find { g -> g.cards.any { it.uuid == uuid } }

fun groupLabel(g: Group): String = (listOf(groupTitle(g)) + groupMetaParts(g)).joinToString(" · ")

/** "2× Opt": quantity and name. */
fun groupTitle(g: Group): String = "${g.cards.size}× ${g.first.name ?: "Unidentified Card"}"

private fun groupMetaParts(g: Group): List<String> {
    val c = g.first
    return listOfNotNull(
        c.set?.let { "${it.uppercase()} #${c.number}" },
        c.finish.takeIf { it != Finish.NONFOIL }?.label,
        c.condition.name,
        c.lang.uppercase().takeIf { c.lang != "en" },
    )
}

/** "MH3 #1 · foil · LP · JA": the rest of [groupLabel]. */
fun groupMeta(g: Group): String = groupMetaParts(g).joinToString(" · ")
