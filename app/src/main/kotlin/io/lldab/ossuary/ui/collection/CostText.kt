package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.Costs
import io.lldab.ossuary.domain.Currency
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.ui.counted
import kotlin.math.abs
import kotlin.math.roundToLong

private const val MINUS = "−"

/** "+€0.35", "−€1.20". */
fun signedEur(v: Double): String = (if (v < 0) MINUS else "+") + Money.eur(abs(v))

/** "+13 kr", "−4 kr". */
fun signedKr(v: Long): String = (if (v < 0) MINUS else "+") + "${abs(v)} kr"

private fun pctText(pct: Int?): String = pct?.let { " (" + (if (it < 0) MINUS else "+") + "${abs(it)}%)" } ?: ""

/**
 * The Card detail's Cost line: "Paid 25 kr · now 38 kr · +13 kr (+52%)", "Lot Play Booster 22 kr · now …",
 * "Traded for €2.10 · now …", "in open Lot Play Booster", "Paid R$40.00 · waiting for hearth", "Cost unknown".
 * In kr when the Cost was typed in kr or R$ and rates are known; in EUR otherwise.
 */
fun costLine(c: Card, lots: List<Lot>, rates: Rates?): String = costParts(c, lots, rates).text

/** The Cost line in pieces: only [label] may be cut short on screen; [amount] and [rest] hold the figures. */
data class CostParts(val label: String, val amount: String? = null, val rest: String? = null) {
    val text: String get() = listOfNotNull(listOfNotNull(label, amount).joinToString(" "), rest).joinToString(" · ")
}

fun costParts(c: Card, lots: List<Lot>, rates: Rates?): CostParts {
    val lotLabel = c.lot?.let { u -> lots.find { it.uuid == u }?.label } ?: "Lot"
    val cost = c.costEur ?: return when (c.costSource) {
        CostSource.LOT -> CostParts("in open Lot $lotLabel")
        CostSource.BOUGHT -> c.costAmount?.let { a -> CostParts("Paid", Money.typed(a, c.costCurrency ?: Currency.EUR), "waiting for hearth") } ?: CostParts("Cost unknown")
        else -> CostParts("Cost unknown")
    }
    val head = when (c.costSource) {
        CostSource.LOT -> "Lot $lotLabel"
        CostSource.TRADE -> "Traded for"
        else -> "Paid"
    }
    val value = c.priceEur ?: 0.0
    val pct = pctText(Costs.gain(c)?.pct)
    val currency = c.costCurrency
    if (rates == null || currency == null || currency == Currency.EUR) {
        return CostParts(head, Money.eur(cost), "now ${Money.eur(value)} · ${signedEur(Costs.cents(value - cost))}$pct")
    }
    val amount = c.costAmount
    val paidKr = if (currency == Currency.SEK && amount != null) amount.roundToLong() else (cost * rates.sek).roundToLong()
    val nowKr = (value * rates.sek).roundToLong()
    return CostParts(head, "$paidKr kr", "now $nowKr kr · ${signedKr(Costs.gain(c)?.let { (it.eur * rates.sek).roundToLong() } ?: (nowKr - paidKr))}$pct")
}

/** The Collection header's Cost line over the shown Cards; null when there is nothing to say. */
fun headerCost(s: Costs.Summary, sold: Boolean): String? {
    val unknown = if (s.unknown > 0) "${s.unknown} unknown" else null
    if (s.withCost == 0) return unknown
    return listOfNotNull("Cost ${Money.eur(s.costEur)}", "${if (sold) "sold" else "now"} ${Money.eur(s.valueEur)}",
        signedEur(s.gainEur), unknown).joinToString(" · ")
}

/** The Scan screen's open Lot: "lot: Play Booster · 65 kr · 3 Cards". */
fun lotLineText(lot: Lot, cards: Int): String = "lot: ${lot.label} · ${Money.typed(lot.amount, lot.currency)} · ${counted(cards, "Card")}"

/** A Sold row's second line: "M21 #59 · NM · sold 6 Dec · +€3.11 (+139%)". */
fun soldMeta(g: Group): String {
    val s = Costs.summary(g.cards)
    val noSale = g.first.costEur?.takeIf { g.first.goneAt != null && g.first.soldEur == null }
    val gain = when {
        noSale != null -> "Paid ${Money.eur(noSale)} · no sale price"
        s.withCost == 0 -> "Cost unknown"
        else -> signedEur(s.gainEur) + pctText(s.pct)
    }
    return listOfNotNull(groupMeta(g).ifEmpty { null }, g.first.goneAt?.let { "sold ${Money.day(it)}" }, gain).joinToString(" · ")
}
