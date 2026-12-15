package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Costs
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.ui.collection.signedEur
import io.lldab.ossuary.ui.collection.signedKr
import io.lldab.ossuary.ui.counted
import kotlin.math.abs
import kotlin.math.roundToLong

/** What a Give Card cost and what it goes for, both in EUR; null: unknown, or no Price. */
data class Stake(val costEur: Double?, val valueEur: Double?)

fun stake(c: Card) = Stake(c.costEur, c.priceEur)

/** The Give side of a completed Trade: its frozen Trade values against what the Cards cost. */
fun stakes(t: CompletedTrade, card: (String) -> Card?): List<Stake> = t.side(Side.GIVE).map { Stake(card(it.card)?.costEur, it.valueEur) }

private fun amount(eur: Double, rates: Rates?) = rates?.let { Money.sek(eur, it) } ?: Money.eur(eur)

private fun signed(eur: Double, rates: Rates?) = rates?.let { signedKr((eur * it.sek).roundToLong()) } ?: signedEur(eur)

/** "you lose 11 kr (−79%)". */
private fun outcome(cost: Double, value: Double, rates: Rates?): String {
    val gain = Costs.cents(value - cost)
    val pct = if (cost > 0) Math.round(gain / cost * 100).toInt() else null
    return (if (gain < 0) "you lose " else "you gain ") + amount(abs(gain), rates) +
        pct?.let { " (" + (if (it < 0) "−" else "+") + "${abs(it)}%)" }.orEmpty()
}

/** A Give row's "cost 14 kr, −11 kr"; null while no Cost is known. Without a Price there is no gain to tell. */
fun costText(stakes: List<Stake>, rates: Rates?): String? {
    val known = stakes.filter { it.costEur != null }
    if (known.isEmpty()) return null
    val cost = known.sumOf { it.costEur ?: 0.0 }
    val text = "cost ${amount(cost, rates)}" + if (known.size < stakes.size) " for ${known.size} of ${stakes.size}" else ""
    return if (known.any { it.valueEur == null }) text else "$text, ${signed(Costs.cents(known.sumOf { it.valueEur ?: 0.0 } - cost), rates)}"
}

/** The Give side's line, over the Cards with both a Cost and a Price; null when there are none. */
fun sideCost(stakes: List<Stake>, rates: Rates?, now: String = " now"): String? {
    val known = stakes.filter { it.costEur != null && it.valueEur != null }
    if (known.isEmpty()) return null
    val cost = known.sumOf { it.costEur ?: 0.0 }
    val value = known.sumOf { it.valueEur ?: 0.0 }
    val rest = stakes.size - known.size
    return listOfNotNull("You paid ${amount(cost, rates)}", "worth ${amount(value, rates)}$now", outcome(cost, value, rates),
        if (rest > 0) "${counted(rest, "Card")} left out: no Cost or no Price" else null).joinToString(" · ")
}

/**
 * What to ask for alike Cards: today's Price, never raised to the Cost (a buyer sees the same Price on the
 * public page, which asks at least 1 kr a Card too). The second line says what that means against the Cost.
 */
fun sellLines(cards: List<Card>, rates: Rates?): List<String> {
    val paid = cards.mapNotNull { it.costEur }
    val cost = paid.sum()
    val youPaid = "You paid ${amount(cost, rates)}" + if (paid.size < cards.size) " for ${paid.size} of ${cards.size}" else ""
    val price = cards.firstOrNull()?.priceEur
        ?: return listOf("No Price: look it up before selling", if (paid.isEmpty()) "Cost unknown" else youPaid)
    fun ask(n: Int) = if (rates == null) Money.eur(price * n) else "${maxOf(1L, (price * rates.sek).roundToLong()) * n} kr"
    val each = if (cards.size > 1) " (${ask(1)} each)" else ""
    val worn = cards.map { it.condition }.filter { it != Condition.NM }.distinct()
    return listOf(
        if (worn.isEmpty()) "Sell for ${ask(cards.size)}$each" else "Sell for less than ${ask(cards.size)}$each: worn (${worn.joinToString("/")})",
        if (paid.isEmpty()) "Cost unknown" else "$youPaid · ${outcome(cost, price * paid.size, rates)}",
    )
}
