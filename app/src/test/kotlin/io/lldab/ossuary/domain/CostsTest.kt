package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CostsTest {
    @Test fun splitByPrice() = assertEquals(listOf(3.9, 1.3, 1.3), Costs.split(6.50, listOf(3.0, 1.0, 1.0)))

    @Test fun centsAddUp() {
        assertEquals(listOf(0.67, 0.33), Costs.split(1.00, listOf(2.0, 1.0)))
        assertEquals(listOf(0.34, 0.33, 0.33), Costs.split(1.00, listOf(null, null, null)))
    }

    @Test fun cardsWithoutAPriceShareWhatIsLeft() {
        assertEquals(listOf(3.0, 3.5), Costs.split(6.50, listOf(3.0, null)))
        assertEquals(listOf(1.5, 0.5, 0.0), Costs.split(2.00, listOf(3.0, 1.0, null)))
        assertEquals(listOf(1.5, 1.5), Costs.split(3.00, listOf(0.0, null)))
    }

    @Test fun aLotOfOne() {
        assertEquals(listOf(5.8), Costs.split(5.80, listOf(null)))
        assertEquals(listOf(5.8), Costs.split(5.80, listOf(0.25)))
        assertEquals(emptyList<Double>(), Costs.split(5.80, emptyList()))
    }

    @Test fun toEur() {
        val rates = Rates("2026-12-04", 1.25, 11.0, brl = 5.5)
        assertEquals(10.0, Costs.toEur(110.0, Currency.SEK, rates)!!, 0.0)
        assertEquals(10.0, Costs.toEur(55.0, Currency.BRL, rates)!!, 0.0)
        assertEquals(6.5, Costs.toEur(6.5, Currency.EUR, null)!!, 0.0)
        assertNull(Costs.toEur(5.0, Currency.BRL, rates.copy(brl = null)))
        assertNull(Costs.toEur(5.0, Currency.SEK, null))
    }

    @Test fun shareAmount() {
        assertEquals(38.5, Costs.shareAmount(3.5, 66.0, 6.0), 0.0)
        assertEquals(0.0, Costs.shareAmount(1.0, 5.0, 0.0), 0.0)
    }

    @Test fun typedAmounts() {
        assertEquals("65 kr", Money.typed(65.0, Currency.SEK))
        assertEquals("€6.50", Money.typed(6.5, Currency.EUR))
        assertEquals("R$40.00", Money.typed(40.0, Currency.BRL))
    }

    private fun card(cost: Double?, price: Double?, gone: String? = null, sold: Double? = null) = Card(
        uuid = "c", status = Status.CONFIRMED, name = "Opt", location = "l", priceEur = price, scannedAt = "2026-12-05T12:00:00",
        goneAt = gone, soldEur = sold, costEur = cost, costSource = if (cost == null) CostSource.UNKNOWN else CostSource.BOUGHT,
    )

    @Test fun gain() {
        assertEquals(Costs.Gain(1.15, 52), Costs.gain(card(2.23, 3.38)))
        assertEquals(Costs.Gain(-2.0, -100), Costs.gain(card(2.0, null)))   // no price counts as zero
        assertNull(Costs.gain(card(null, 3.0)))
        assertEquals(Costs.Gain(0.5, null), Costs.gain(card(0.0, 0.5)))      // a gift: no percentage
        assertEquals(Costs.Gain(3.11, 139), Costs.gain(card(2.23, 1.0, gone = "2026-12-06T09:00:00", sold = 5.34)))
        assertNull(Costs.gain(card(2.23, 1.0, gone = "2026-12-06T09:00:00")))   // Gone without a sale price
    }

    @Test fun summaryOverTheShownCards() {
        val s = Costs.summary(listOf(card(2.0, 3.0), card(1.0, 0.5), card(null, 9.0), card(null, null)))
        assertEquals(Costs.Summary(3.0, 3.5, 2, 2), s)
        assertEquals(0.5, s.gainEur, 0.0)
        assertEquals(17, s.pct)
    }

    @Test fun goneWithCostButNoSalePriceIsNeitherKnownNorUnknown() {
        val s = Costs.summary(listOf(card(2.0, 3.0), card(2.23, 1.0, gone = "2026-12-06T09:00:00"), card(null, 1.0)))
        assertEquals(Costs.Summary(2.0, 3.0, 1, 1), s)
    }
}
