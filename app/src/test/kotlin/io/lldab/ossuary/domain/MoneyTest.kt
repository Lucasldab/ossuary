package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime

class MoneyTest {
    private val rates = Rates("2026-12-04", 1.0801, 11.236)
    private val p = Printing("s1", "Dross Harvester", "mh3", number = "250",
        prices = Prices(eur = "1.36", eurFoil = "3.10", usdEtched = "2.00"))
    private fun card(eur: Double?, status: Status = Status.CONFIRMED, approx: Boolean = false, pricedAt: String? = "2026-12-05T17:30:00") =
        Card(uuid = "c", status = status, name = "Dross Harvester", location = "l", priceEur = eur,
            priceApprox = approx, pricedAt = pricedAt, scannedAt = "2026-12-05T12:00:00")

    @Test fun pricePerFinish() {
        assertEquals(Price(1.36, false), Money.priceOf(p, Finish.NONFOIL, rates))
        assertEquals(Price(3.10, false), Money.priceOf(p, Finish.FOIL, rates))
        // etched: USD / ECB USD rate, rounded to cents, approximate (db.price_of)
        assertEquals(Price(1.85, true), Money.priceOf(p, Finish.ETCHED, rates))
        assertNull(Money.priceOf(p, Finish.ETCHED, null))
        assertNull(Money.priceOf(p.copy(prices = Prices()), Finish.FOIL, rates))
    }

    @Test fun amounts() {
        assertEquals("€1.36", Money.eur(1.36))
        assertEquals("€0.00", Money.eur(0.0))
        assertEquals("15 kr", Money.sek(1.36, rates))
        assertEquals("€24.10 · 271 kr", Money.both(24.10, rates))
        assertEquals("€24.10", Money.both(24.10, null))
    }

    @Test fun cardPrices() {
        assertEquals("€1.36 · 15 kr", Money.cardPrice(card(1.36), rates))
        assertEquals("≈€1.85 · 21 kr", Money.cardPrice(card(1.85, approx = true), rates))
        assertEquals("no price", Money.cardPrice(card(null), rates))
    }

    @Test fun totalsAreApproximateWhileAnyCardIsUnconfirmed() {
        assertEquals(Total(4.46, false), Money.total(listOf(card(1.36), card(3.10))))
        assertEquals(Total(1.36, true), Money.total(listOf(card(1.36), card(null, Status.UNCONFIRMED))))
        assertEquals(Total(1.85, true), Money.total(listOf(card(1.85, approx = true))))
    }

    @Test fun dates() {
        assertEquals("4 Dec", Money.day("2026-12-04"))
        assertEquals("4 Dec", Money.day("2026-12-04T13:31:00"))
        assertEquals("ECB 4 Dec", Money.rateNote(rates))
        val now = LocalDateTime.of(2026, 12, 6, 10, 0)
        assertNull(Money.priceAge(card(1.0, pricedAt = "2026-12-05T17:30:00"), now))
        assertEquals("price from 4 Dec", Money.priceAge(card(1.0, pricedAt = "2026-12-04T17:30:00"), now))
        assertNull(Money.priceAge(card(null, pricedAt = null), now))
    }

    @Test fun partsSplitEurAndSek() {
        assertEquals(Money.Parts("€2.00", "22 kr"), Money.parts(2.0, false, rates))
        assertEquals(Money.Parts("≈€2.00", "22 kr"), Money.parts(2.0, true, rates))
        assertEquals(Money.Parts("€2.00", null), Money.parts(2.0, false, null))
    }

    @Test fun totalPartsAndNoPrice() {
        assertEquals(Money.Parts("≈€3.00", "34 kr"), Money.totalParts(Total(3.0, true), rates))
        assertEquals(Money.Parts("€3.00", null), Money.totalParts(Total(3.0, false), null))
        assertEquals(Money.Parts("no price", null), Money.noPrice())
    }
}
