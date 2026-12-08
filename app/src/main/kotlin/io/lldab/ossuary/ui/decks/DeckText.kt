package io.lldab.ossuary.ui.decks

import io.lldab.ossuary.domain.Board
import io.lldab.ossuary.domain.Build
import io.lldab.ossuary.domain.BuildLine
import io.lldab.ossuary.domain.Card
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
fun missingUnpricedText(c: Coverage): String? = unpricedText(c.missingUnpriced)

/** `3 without a Price`: missing names with no Price; null for none. */
fun unpricedText(n: Int): String? = n.takeIf { it > 0 }?.let { "$it without a Price" }

fun missingText(r: MissingRow): String = times(r.short) + r.name + if (r.owned > 0) " (${r.owned} of ${r.wanted} owned)" else ""

fun missingPrice(r: MissingRow, rates: Rates?): String = r.costEur?.let { "≈" + Money.both(it, rates) } ?: "no price"

/** `2× Lightning Bolt`: the title line of an owned or shared row. */
fun wantedTitle(name: String, wanted: Int): String = times(wanted) + name

/** `Deckbox 1 · Trade binder 1`, `elsewhere: …` when the Cards are not in the Deck's Location. */
fun ownedMeta(r: OwnedRow): String = (if (r.elsewhere) "elsewhere: " else "") + r.places.joinToString(" · ") { "${it.name} ${it.count}" }

/** `BLC #132 · NM`, `TOR #46 · LP · ja`: one copy among others of the same name. */
fun copyTitle(c: Card): String =
    listOfNotNull(c.set?.let { "${it.uppercase()} #${c.number}" } ?: "Printing unknown", c.condition.name, c.lang.takeIf { it != "en" }).joinToString(" · ")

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

/** A Deck with a box: `built 54/100 · 30 elsewhere · 16 missing`, then ` · side 3/10` when it has sideboard lines. */
fun buildHeader(b: Build): String = listOfNotNull(
    "built ${b.mainBuilt}/${b.mainWanted}",
    b.elsewhere.takeIf { it > 0 }?.let { "$it elsewhere" },
    b.missing.takeIf { it > 0 }?.let { "$it missing" },
    b.lines.takeIf { ls -> ls.any { it.side } }?.let { "side ${b.sideBuilt}/${b.sideWanted}" },
).joinToString(" · ")

/** `built`, `in Binder`, `in Deck: Zevlor`, `missing`; a mixed line counts each part: `2 built · 1 in Binder`; a sideboard line starts `side · `. */
fun lineState(l: BuildLine): String {
    val places = (l.elsewhere.map { it.count to "in ${it.name}" } + l.inDecks.map { it.count to "in Deck: ${it.name}" })
        .sortedByDescending { it.first }
    val parts = listOfNotNull(l.built.takeIf { it > 0 }?.let { it to "built" }) + places +
        listOfNotNull(l.missing.takeIf { it > 0 }?.let { it to "missing" })
    val state = if (parts.size == 1) parts.single().second else parts.joinToString(" · ") { (n, s) -> "$n $s" }
    return if (l.side) "side · $state" else state
}

/** `Moved 1× Sol Ring from Binder`, `Moved 30 Cards`. */
fun movedText(n: Int, name: String?, from: String?): String =
    if (n == 1 && name != null) "Moved 1× $name" + (from?.let { " from $it" } ?: "") else "Moved " + counted(n, "Card")

/** `Took 1× Sol Ring out`, `Took 4 Cards out`. */
fun tookText(n: Int, name: String?): String = "Took " + (if (n == 1 && name != null) "1× $name" else counted(n, "Card")) + " out"

/** What a line's missing copies cost at its cheapest Price, as in v0.4; null when none is missing or it has no Price. */
fun buildMissingEur(l: BuildLine): Double? =
    l.priceEur?.takeIf { l.missing > 0 }?.let { Math.round(it * l.missing * 100) / 100.0 }

/** The main lines' [buildMissingEur]: the same lines as the header's `N missing`. */
fun buildMissingTotal(b: Build): Double = b.lines.filter { !it.side }.sumOf { buildMissingEur(it) ?: 0.0 }

/** The line under [buildHeader]: `≈€14.20 · 160 kr`; null when nothing priced is missing (never `≈€0.00`). */
fun buildAmount(b: Build, rates: Rates?): String? = buildMissingTotal(b).takeIf { it > 0 }?.let { "≈" + Money.both(it, rates) }

/** Main lines with missing copies and no Price, as v0.4's `N without a Price`. */
fun buildUnpricedText(b: Build): String? = unpricedText(b.lines.count { !it.side && it.missing > 0 && it.priceEur == null })

/** A grid tile's one text line: the Price of a fully missing line, else its [lineState]. */
fun buildTileText(l: BuildLine): String =
    if (l.missing > 0 && l.missing == l.toMove) buildMissingEur(l)?.let { "≈" + Money.eur(it) } ?: "no price" else lineState(l)

/** `build all ›`: `Moved 1× Sol Ring from Binder` for one Card, else `Moved 30 Cards`. */
fun movedAllText(picked: List<Card>, locationName: (String) -> String?): String =
    picked.singleOrNull()?.let { movedText(1, it.name, locationName(it.location) ?: "another Location") } ?: movedText(picked.size, null, null)

/** `take all out ›`: `Took 1× Sol Ring out` for one Card, else `Took 4 Cards out`. */
fun tookAllText(out: List<Card>): String = tookText(out.size, out.singleOrNull()?.name)
