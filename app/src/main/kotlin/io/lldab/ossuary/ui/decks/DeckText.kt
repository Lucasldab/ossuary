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
    coverageParts(c, rates).let { (label, amount) -> if (amount.isEmpty()) label else "$label $amount" }

/** [coverageText] split in the label ("92/100 · missing") and the amount ("≈€14.20 · 160 kr", empty when nothing is missing). */
fun coverageParts(c: Coverage, rates: Rates?): Pair<String, String> =
    if (c.missing.isEmpty()) "${c.have}/${c.want}" to "" else "${c.have}/${c.want} · missing" to "≈${Money.both(c.missingEur, rates)}"

/** One Decks list row as a two-line card row: name; coverage; the missing amounts on the right. */
data class DeckRowText(val title: String, val meta: String, val eur: String, val sek: String?)

/** "Mohiam" / "92/100" / "≈€14.20" and "160 kr"; a Deck without a list says why on the second line. */
fun deckRow(d: Deck, c: Coverage, rates: Rates?): DeckRowText = when {
    d.cards.isNotEmpty() -> {
        val missing = c.missing.isNotEmpty()
        DeckRowText(d.name, "${c.have}/${c.want}", if (missing) "≈" + Money.eur(c.missingEur) else "",
            if (missing) rates?.let { Money.sek(c.missingEur, it) } else null)
    }
    d.pending -> DeckRowText(d.name, "waiting for hearth", "", null)
    d.readError != null -> DeckRowText(d.name, d.readError, "", null)
    else -> DeckRowText(d.name, "not read yet", "", null)
}

fun sourceText(d: Deck): String {
    val base = d.archidektId?.let { id -> "Archidekt $id" + (d.readAt?.let { " · read ${Money.day(it)}" } ?: "") }
        ?: ("pasted" + (d.readAt?.let { " ${Money.day(it)}" } ?: ""))
    return base + if (d.pending) " · waiting for hearth" else ""
}

fun errorText(d: Deck): String? = d.readError?.let { e -> "Last read failed: $e" + (d.readAt?.let { " · list from ${Money.day(it)}" } ?: "") }

fun missingHeader(c: Coverage, rates: Rates?): String = missingHeaderParts(c, rates).let { (label, amount) -> "$label · $amount" }

/** [missingHeader] split in the label ("Missing · 10 Cards") and the amount ("≈€14.20 · 160 kr"). */
fun missingHeaderParts(c: Coverage, rates: Rates?): Pair<String, String> =
    "Missing · " + counted(c.missing.sumOf { it.short }, "Card") to "≈" + Money.both(c.missingEur, rates)

/** The second line under [missingHeader], or null when every missing name has a Price. */
fun missingUnpricedText(c: Coverage): String? = c.missingUnpriced.takeIf { it > 0 }?.let { "$it without a Price" }

fun missingText(r: MissingRow): String = times(r.short) + r.name + if (r.owned > 0) " (${r.owned} of ${r.wanted} owned)" else ""

fun missingPrice(r: MissingRow, rates: Rates?): String = r.costEur?.let { "≈" + Money.both(it, rates) } ?: "no price"

/** `2× Lightning Bolt`: the title line of an owned or shared row. */
fun wantedTitle(name: String, wanted: Int): String = times(wanted) + name

/** `Deckbox 1 · Trade binder 1`, `elsewhere: …` when the Cards are not in the Deck's Location. */
fun ownedMeta(r: OwnedRow): String = (if (r.elsewhere) "elsewhere: " else "") + r.places.joinToString(" · ") { "${it.name} ${it.count}" }

/** `1 owned, 2 wanted (also Zevlor)`. */
fun sharedMeta(r: SharedRow): String = "${r.owned} owned, ${r.wantedAll} wanted (also ${r.others.joinToString(", ")})"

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
