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
}
