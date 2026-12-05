package io.lldab.ossuary.domain

import kotlin.math.floor

/**
 * Cost arithmetic shared with hearth (cardslib/costs.py), so the overlay shows the shares hearth will store.
 * Spec "Cost and price movers (v0.5)"; the split is the plan's Decision 3.
 */
object Costs {
    /** Rounded to cents, halves up (costs.cents). */
    fun cents(v: Double): Double = floor(v * 100 + 0.5) / 100

    /** [amount] in EUR at [rates] (EUR → currency); null without that rate. hearth converts at the typed day's rate and wins. */
    fun toEur(amount: Double, currency: Currency, rates: Rates?): Double? = when (currency) {
        Currency.EUR -> cents(amount)
        Currency.SEK -> rates?.sek?.takeIf { it > 0 }?.let { cents(amount / it) }
        Currency.BRL -> rates?.brl?.takeIf { it > 0 }?.let { cents(amount / it) }
    }

    /**
     * Shares of [amountEur] in whole cents that add up to it, one per Price (null or 0: no Price). Every Card priced:
     * by Price. Some unpriced: each priced Card gets its Price scaled by min(1, amount / their sum) and the rest goes
     * in equal shares to the unpriced ones. None priced: equal shares. Leftover cents to the largest remainders,
     * ties to the earlier Card. Same steps, in the same order, as costs.split.
     */
    fun split(amountEur: Double, prices: List<Double?>): List<Double> {
        val n = prices.size
        if (n == 0) return emptyList()
        val total = floor(amountEur * 100 + 0.5)
        val priced = prices.map { p -> p?.takeIf { it > 0 } }
        val known = priced.sumOf { it ?: 0.0 }
        val unpriced = priced.count { it == null }
        val raw: List<Double> = when {
            known == 0.0 -> List(n) { total / n }
            unpriced == 0 -> priced.map { total * it!! / known }
            else -> {
                val scale = minOf(1.0, total / (known * 100))
                val some = priced.map { p -> p?.let { it * 100 * scale } }
                val left = maxOf(0.0, total - some.sumOf { it ?: 0.0 })
                some.map { it ?: (left / unpriced) }
            }
        }
        val base = raw.map { floor(it) }.toMutableList()
        val rest = (total - base.sum()).toInt()
        val order = raw.indices.sortedWith(compareBy<Int> { -(raw[it] - base[it]) }.thenBy { it })
        for (i in order.take(rest)) base[i] += 1.0
        return base.map { it / 100 }
    }

    /** A Lot share in the Lot's own currency (costs.share_amount). */
    fun shareAmount(shareEur: Double, amount: Double, amountEur: Double): Double =
        if (amountEur > 0) cents(shareEur * amount / amountEur) else 0.0

    /** A Card's Gain in EUR, and in percent of its Cost (null for a Cost of 0). */
    data class Gain(val eur: Double, val pct: Int?)

    /**
     * Today's Price (no price counts as zero) minus the Cost; once Gone, the sale price minus the Cost.
     * Null while the Cost is unknown (an open Lot too) or a Gone Card has no sale price.
     */
    fun gain(c: Card): Gain? {
        val cost = c.costEur ?: return null
        val value = if (c.goneAt != null) c.soldEur ?: return null else c.priceEur ?: 0.0
        return Gain(cents(value - cost), pct(value, cost))
    }

    private fun pct(value: Double, cost: Double): Int? = if (cost > 0) Math.round((value - cost) / cost * 100).toInt() else null

    /** Sums over the shown Cards that have a Gain; [unknown] counts those without a Cost (a Gone Card with a Cost but no sale price is in neither). */
    data class Summary(val costEur: Double, val valueEur: Double, val withCost: Int, val unknown: Int) {
        val gainEur: Double get() = cents(valueEur - costEur)
        val pct: Int? get() = pct(valueEur, costEur)
    }

    fun summary(cards: List<Card>): Summary {
        val known = cards.filter { gain(it) != null }
        return Summary(
            costEur = cents(known.sumOf { it.costEur ?: 0.0 }),
            valueEur = cents(known.sumOf { if (it.goneAt != null) it.soldEur ?: 0.0 else it.priceEur ?: 0.0 }),
            withCost = known.size,
            unknown = cards.size - known.size - cards.count { it.goneAt != null && it.costEur != null && it.soldEur == null },
        )
    }
}
