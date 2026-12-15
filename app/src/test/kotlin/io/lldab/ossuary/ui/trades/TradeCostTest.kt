package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TradeCostTest {
    private val rates = Rates("2026-12-04", 1.08, 10.0)
    private fun card(price: Double?, cost: Double?, condition: Condition = Condition.NM) = Card(uuid = "c$price$cost", status = Status.CONFIRMED,
        name = "Opt", location = "l", priceEur = price, costEur = cost, condition = condition, scannedAt = "2026-12-05T12:00:00")
    private fun paid(vararg cards: Card) = cards.map(::stake)

    @Test fun aRowSaysWhatItCostAndTheGain() {
        assertEquals("cost 14 kr, −11 kr", costText(paid(card(0.3, 1.4)), rates))
        assertEquals("cost 10 kr, +15 kr", costText(paid(card(2.5, 1.0)), rates))
        assertEquals("cost €1.40, −€1.10", costText(paid(card(0.3, 1.4)), null))
    }

    @Test fun anUnknownCostSaysNothingOnARow() = assertNull(costText(paid(card(0.3, null)), rates))

    @Test fun aCardWithoutAPriceIsNoLoss() = assertEquals("cost 14 kr", costText(paid(card(null, 1.4)), rates))

    @Test fun onlyTheKnownCostsAreCompared() =
        assertEquals("cost 10 kr for 1 of 2, +10 kr", costText(paid(card(2.0, 1.0), card(2.0, null)), rates))

    @Test fun aSideAddsUp() {
        assertEquals("You paid 24 kr · worth 28 kr now · you gain 4 kr (+17%)", sideCost(paid(card(0.3, 1.4), card(2.5, 1.0)), rates))
        assertEquals("You paid 14 kr · worth 3 kr now · you lose 11 kr (−79%) · 2 Cards left out: no Cost or no Price",
            sideCost(paid(card(0.3, 1.4), card(5.0, null), card(null, 1.0)), rates))
        assertNull(sideCost(paid(card(5.0, null)), rates))
        assertNull(sideCost(emptyList(), rates))
    }

    @Test fun sellForTodaysPrice() {
        assertEquals(listOf("Sell for 3 kr", "You paid 14 kr · you lose 11 kr (−79%)"), sellLines(listOf(card(0.3, 1.4)), rates))
        assertEquals(listOf("Sell for 50 kr (25 kr each)", "You paid 20 kr · you gain 30 kr (+150%)"),
            sellLines(listOf(card(2.5, 1.0), card(2.5, 1.0)), rates))
        assertEquals(listOf("Sell for 25 kr", "Cost unknown"), sellLines(listOf(card(2.5, null)), rates))
    }

    @Test fun aCheapCardIsAtLeastOneKronaAsOnThePublicPage() =
        assertEquals(listOf("Sell for 2 kr (1 kr each)", "Cost unknown"), sellLines(listOf(card(0.02, null), card(0.02, null)), rates))

    @Test fun wornAndUnpricedCardsSaySo() {
        assertEquals(listOf("Sell for less than 25 kr: worn (LP)", "Cost unknown"), sellLines(listOf(card(2.5, null, Condition.LP)), rates))
        assertEquals(listOf("No Price: look it up before selling", "You paid 14 kr"), sellLines(listOf(card(null, 1.4)), rates))
    }
}
