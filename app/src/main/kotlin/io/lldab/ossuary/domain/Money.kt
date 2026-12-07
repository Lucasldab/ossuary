package io.lldab.ossuary.domain

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

/** A Price in EUR; approx when converted from USD (etched). */
data class Price(val eur: Double, val approx: Boolean)

data class Total(val eur: Double, val approx: Boolean)

/** Prices and how amounts are written (spec "Amounts"). SEK is always EUR at the ECB rate (D8). */
object Money {
    private val DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)

    /** cardslib.db.price_of: EUR for non-foil and foil, etched from USD at the ECB rate. */
    fun priceOf(p: Printing, finish: Finish, rates: Rates?): Price? = when (finish) {
        Finish.NONFOIL -> p.prices.eur?.toDoubleOrNull()?.let { Price(it, false) }
        Finish.FOIL -> p.prices.eurFoil?.toDoubleOrNull()?.let { Price(it, false) }
        Finish.ETCHED -> {
            val usd = p.prices.usdEtched?.toDoubleOrNull()
            if (usd == null || rates == null || rates.usd <= 0.0) null
            else Price(Math.round(usd / rates.usd * 100) / 100.0, true)
        }
    }

    fun eur(v: Double): String = "€" + String.format(Locale.ROOT, "%.2f", v)

    /** An amount as typed: "65 kr" (whole kronor), "€6.50", "R$40.00". */
    fun typed(amount: Double, currency: Currency): String = when (currency) {
        Currency.SEK -> "${amount.roundToLong()} kr"
        Currency.EUR -> eur(amount)
        Currency.BRL -> "R$" + String.format(Locale.ROOT, "%.2f", amount)
    }

    fun sek(eur: Double, rates: Rates): String = "${(eur * rates.sek).roundToLong()} kr"

    fun both(eur: Double, rates: Rates?): String = if (rates == null) eur(eur) else "${eur(eur)} · ${sek(eur, rates)}"

    /** Like [both], but under 1 kr with öre: "€0.04 · 0.46 kr". */
    fun exact(eur: Double, rates: Rates?): String =
        if (rates == null || eur * rates.sek >= 0.995) both(eur, rates) else "${eur(eur)} · ${String.format(Locale.ROOT, "%.2f", eur * rates.sek)} kr"

    /** The EUR and SEK halves of an amount, for rows that show them apart: "≈€2.12" and "24 kr" (null without rates). */
    data class Parts(val eur: String, val sek: String?)

    fun parts(eur: Double, approx: Boolean, rates: Rates?): Parts =
        Parts((if (approx) "≈" else "") + eur(eur), rates?.let { sek(eur, it) })

    fun totalParts(t: Total, rates: Rates?): Parts = parts(t.eur, t.approx, rates)

    /** "no price" goes in the EUR slot. */
    fun noPrice(): Parts = Parts("no price", null)

    fun cardPrice(c: Card, rates: Rates?): String =
        c.priceEur?.let { (if (c.priceApprox) "≈" else "") + both(it, rates) } ?: "no price"

    /** Sum of Prices (no price counts as zero); approximate while any Card is not Confirmed or any Price is. */
    fun total(cards: List<Card>): Total = Total(
        eur = Math.round(cards.sumOf { it.priceEur ?: 0.0 } * 100) / 100.0,
        approx = cards.any { it.status != Status.CONFIRMED || it.priceApprox },
    )

    fun totalText(t: Total, rates: Rates?): String = (if (t.approx) "≈" else "") + both(t.eur, rates)

    /** "4 Dec" from "2026-12-04" or "2026-12-04T13:31:00". */
    fun day(iso: String): String = LocalDate.parse(iso.take(10)).format(DAY)

    fun rateNote(rates: Rates): String = "ECB ${day(rates.date)}"

    /** "price from 4 Dec" once a Price is older than a day, else null. */
    fun priceAge(c: Card, now: LocalDateTime = LocalDateTime.now()): String? {
        val pricedAt = c.pricedAt ?: return null
        val at = runCatching { LocalDateTime.parse(pricedAt) }.getOrNull() ?: return null
        return if (at.isBefore(now.minusDays(1))) "price from ${day(pricedAt)}" else null
    }
}
