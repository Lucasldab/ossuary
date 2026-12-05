package io.lldab.ossuary.ui.decks

import io.lldab.ossuary.domain.Board
import io.lldab.ossuary.domain.Coverage
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckLine
import io.lldab.ossuary.domain.MissingRow
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.OwnedRow
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.SharedRow
import io.lldab.ossuary.domain.colourLetters
import io.lldab.ossuary.ui.counted

private fun times(n: Int): String = if (n > 1) "$n× " else ""

/** "92/100 · missing ≈€14.20 · 160 kr": Missing at the cheapest Prices is always an estimate. */
fun coverageText(c: Coverage, rates: Rates?): String =
    "${c.have}/${c.want}" + if (c.missing.isEmpty()) "" else " · missing ≈${Money.both(c.missingEur, rates)}"

/** The Decks list row: "Mohiam: 92/100 · missing ≈€14.20 · 160 kr". */
fun deckSummary(d: Deck, c: Coverage, rates: Rates?): String = d.name + ": " + when {
    d.cards.isNotEmpty() -> coverageText(c, rates)
    d.pending -> "waiting for hearth"
    d.readError != null -> d.readError
    else -> "not read yet"
}

fun sourceText(d: Deck): String {
    val base = d.archidektId?.let { id -> "Archidekt $id" + (d.readAt?.let { " · read ${Money.day(it)}" } ?: "") }
        ?: ("pasted" + (d.readAt?.let { " ${Money.day(it)}" } ?: ""))
    return base + if (d.pending) " · waiting for hearth" else ""
}

fun errorText(d: Deck): String? = d.readError?.let { e -> "Last read failed: $e" + (d.readAt?.let { " · list from ${Money.day(it)}" } ?: "") }

fun missingHeader(c: Coverage, rates: Rates?): String =
    listOfNotNull("Missing", counted(c.missing.sumOf { it.short }, "Card"), "≈" + Money.both(c.missingEur, rates),
        c.missingUnpriced.takeIf { it > 0 }?.let { "$it without a Price" }).joinToString(" · ")

fun missingText(r: MissingRow): String = times(r.short) + r.name + if (r.owned > 0) " (${r.owned} of ${r.wanted} owned)" else ""

fun missingPrice(r: MissingRow, rates: Rates?): String = r.costEur?.let { "≈" + Money.both(it, rates) } ?: "no price"

fun ownedText(r: OwnedRow): String =
    times(r.wanted) + r.name + " · " + (if (r.elsewhere) "elsewhere: " else "") + r.places.joinToString(" · ") { "${it.name} ${it.count}" }

fun sharedText(r: SharedRow): String = "${r.name} · ${r.owned} owned, ${r.wantedAll} wanted (also ${r.others.joinToString(", ")})"

/** Under the pasted list: "62 Cards · 1 commander · 2 sideboard". */
fun listPreview(lines: List<DeckLine>): String {
    if (lines.isEmpty()) return "No Card names yet"
    fun on(b: Board) = lines.filter { it.board == b }.sumOf { it.quantity }
    return listOfNotNull(counted(lines.sumOf { it.quantity }, "Card"),
        on(Board.COMMANDER).takeIf { it > 0 }?.let { "$it commander" },
        on(Board.SIDEBOARD).takeIf { it > 0 }?.let { "$it sideboard" }).joinToString(" · ")
}

/** "Find in Collection": `id<=` the commanders' Colour identity; null without a commander. */
fun findQuery(d: Deck): String? = d.colorIdentity?.let { "id<=" + colourLetters(it.joinToString("")).lowercase() }

fun basicsText(c: Coverage): String? = c.basicsNotCounted.takeIf { it > 0 }?.let { counted(it, "basic land") + " not counted" }
