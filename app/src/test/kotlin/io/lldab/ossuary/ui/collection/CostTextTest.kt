package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.Costs
import io.lldab.ossuary.domain.Currency
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CostTextTest {
    private val rates = Rates("2026-12-04", 1.0801, 11.236)
    private val lots = listOf(Lot("L1", "Play Booster", 65.0, Currency.SEK, 5.78, "2026-12-05T10:00:00"))

    private fun card(source: CostSource, cost: Double?, amount: Double? = null, currency: Currency? = null,
                     price: Double? = 3.38, lot: String? = null) = Card(
        uuid = "c", status = Status.CONFIRMED, name = "Opt", location = "l", priceEur = price, scannedAt = "2026-12-05T12:00:00",
        costSource = source, costEur = cost, costAmount = amount, costCurrency = currency, lot = lot,
    )

    @Test fun paidInKronor() = assertEquals("Paid 25 kr · now 38 kr · +13 kr (+52%)",
        costLine(card(CostSource.BOUGHT, 2.23, 25.0, Currency.SEK), lots, rates))

    @Test fun paidInEuros() = assertEquals("Paid €2.00 · now €1.50 · −€0.50 (−25%)",
        costLine(card(CostSource.BOUGHT, 2.0, 2.0, Currency.EUR, price = 1.5), lots, rates))

    @Test fun reaisShowInKronor() = assertEquals("Paid 22 kr · now 38 kr · +16 kr (+73%)",
        costLine(card(CostSource.BOUGHT, 1.95, 12.0, Currency.BRL), lots, rates))

    @Test fun withoutRatesEverythingIsInEuros() = assertEquals("Paid €2.23 · now €3.38 · +€1.15 (+52%)",
        costLine(card(CostSource.BOUGHT, 2.23, 25.0, Currency.SEK), lots, null))

    @Test fun lotAndTrade() {
        assertEquals("Lot Play Booster 22 kr · now 38 kr · +16 kr (+73%)",
            costLine(card(CostSource.LOT, 1.95, 21.91, Currency.SEK, lot = "L1"), lots, rates))
        assertEquals("in open Lot Play Booster", costLine(card(CostSource.LOT, null, lot = "L1"), lots, rates))
        assertEquals("Traded for €2.10 · now €3.38 · +€1.28 (+61%)",
            costLine(card(CostSource.TRADE, 2.1, 2.1, Currency.EUR), lots, rates))
    }

    @Test fun unknownAndWaiting() {
        assertEquals("Cost unknown", costLine(card(CostSource.UNKNOWN, null), lots, rates))
        assertEquals("Paid R$40.00 · waiting for hearth", costLine(card(CostSource.BOUGHT, null, 40.0, Currency.BRL), lots, rates))
    }

    @Test fun partsKeepAmountsApartFromTheLabel() {
        val lot = costParts(card(CostSource.LOT, 1.95, 21.91, Currency.SEK, lot = "L1"), lots, rates)
        assertEquals(CostParts("Lot Play Booster", "22 kr", "now 38 kr · +16 kr (+73%)"), lot)
        val trade = costParts(card(CostSource.TRADE, 4.07, 4.07, Currency.EUR, price = 2.75), lots, rates)
        assertEquals(CostParts("Traded for", "€4.07", "now €2.75 · −€1.32 (−32%)"), trade)
    }

    @Test fun header() {
        assertEquals("Cost €120.00 · now €171.00 · +€51.00 · 14 unknown",
            headerCost(Costs.Summary(120.0, 171.0, 30, 14), sold = false))
        assertEquals("Cost €3.00 · sold €5.00 · +€2.00", headerCost(Costs.Summary(3.0, 5.0, 2, 0), sold = true))
        assertEquals("1 unknown", headerCost(Costs.Summary(0.0, 0.0, 0, 1), sold = false))
        assertNull(headerCost(Costs.Summary(0.0, 0.0, 0, 0), sold = false))
        assertEquals("Cost €10.00 · now €7.50 · −€2.50", headerCost(Costs.Summary(10.0, 7.5, 1, 0), sold = false))
    }

    @Test fun lotLine() = assertEquals("lot: Play Booster · 65 kr · 3 Cards", lotLineText(lots.single(), 3))

    @Test fun soldRow() {
        val sold = Card(uuid = "c", status = Status.CONFIRMED, name = "Opt", set = "m21", number = "59", location = "l",
            priceEur = 1.0, scannedAt = "2026-12-05T12:00:00", goneAt = "2026-12-06T09:00:00",
            costSource = CostSource.BOUGHT, costEur = 2.23, soldEur = 5.34)
        assertEquals("M21 #59 · NM · sold 6 Dec · +€3.11 (+139%)", soldMeta(Group("k", listOf(sold))))
        assertEquals("M21 #59 · NM · sold 6 Dec · Cost unknown",
            soldMeta(Group("k", listOf(sold.copy(costEur = null, costSource = CostSource.UNKNOWN)))))
    }

    @Test fun krGainAgreesWithPercentAtAnyRate() {
        val c = card(CostSource.BOUGHT, 2.23, 25.0, Currency.SEK)
        assertEquals("Paid 25 kr · now 34 kr · +12 kr (+52%)", costLine(c, lots, Rates("2026-12-04", 1.0, 10.0)))
        assertEquals("Paid 25 kr · now 41 kr · +14 kr (+52%)", costLine(c, lots, Rates("2026-12-04", 1.0, 12.0)))
    }

    @Test fun missingLotIsJustLot() {
        assertEquals("in open Lot Lot", costLine(card(CostSource.LOT, null, lot = "gone"), lots, rates))
        assertEquals("Lot Lot 22 kr · now 38 kr · +16 kr (+73%)", costLine(card(CostSource.LOT, 1.95, 21.91, Currency.SEK, lot = "gone"), lots, rates))
    }

    @Test fun aGiftHasNoPercent() = assertEquals("Paid 0 kr · now 38 kr · +38 kr",
        costLine(card(CostSource.BOUGHT, 0.0, 0.0, Currency.SEK), lots, rates))

    @Test fun goneWithoutSalePrice() {
        val c = Card(uuid = "c", status = Status.CONFIRMED, name = "Opt", set = "m21", number = "59", location = "l",
            scannedAt = "2026-12-05T12:00:00", goneAt = "2026-12-06T09:00:00", costSource = CostSource.BOUGHT, costEur = 2.23)
        assertEquals("M21 #59 · NM · sold 6 Dec · Paid €2.23 · no sale price", soldMeta(Group("k", listOf(c))))
    }
}
