package io.lldab.ossuary.ui.scan

import io.lldab.ossuary.data.Lookup
import io.lldab.ossuary.domain.Currency
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Price
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.Typed
import io.lldab.ossuary.recognize.Recognition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanSheetTest {
    private val mh3 = Printing("s1", "Dross Harvester", "mh3", number = "250", prices = Prices(eur = "1.36", eurFoil = "3.10"))
    private val clb = Printing("s2", "Dross Harvester", "clb", number = "750", prices = Prices(eur = "0.30"))
    private val rec = Recognition.Card("Dross Harvester", "mh3", "250", "ja")

    @Test fun aSuggestedPrintingConfirmsOnlyThroughTheConfirmButton() {
        val s = ScanSheet.of(rec).withLookup(Lookup(mh3, mh3))
        assertTrue(s.confirms)
        assertEquals("Confirm", s.addLabel)
        val d = s.draft("loc-1")
        assertEquals(Status.CONFIRMED, d.status)
        assertEquals(mh3, d.printing)
        assertEquals("ja", d.lang)
    }

    @Test fun theGetSideButtonSaysWhatItDoes() {
        val suggested = ScanSheet.of(rec).withLookup(Lookup(mh3, mh3))
        val defaultOnly = ScanSheet.of(rec.copy(set = null, number = null)).withLookup(Lookup(null, clb))
        assertEquals("Confirm to Get side", suggested.tradeLabel)
        assertEquals("Get side, unconfirmed", defaultOnly.tradeLabel)
    }

    // Ruling 7: the default Printing goes with the add, still Unconfirmed.
    @Test fun aDefaultPrintingStaysUnconfirmed() {
        val s = ScanSheet.of(rec.copy(set = null, number = null)).withLookup(Lookup(null, clb))
        assertFalse(s.confirms)
        assertEquals("Add unconfirmed", s.addLabel)
        val d = s.draft("loc-1")
        assertEquals(Status.UNCONFIRMED, d.status)
        assertEquals("s2", d.toNewCard("u").scryfallId)
    }

    @Test fun offlineTheSetLineTravelsAsASuggestion() {
        val s = ScanSheet.of(rec).withLookup(Lookup(null, null))
        assertNull(s.printing)
        val n = s.draft("loc-1").toNewCard("u")
        assertEquals(Status.UNCONFIRMED, n.status)
        assertEquals("mh3", n.set)
        assertEquals("250", n.number)
        assertNull(n.scryfallId)
    }

    @Test fun pickingAPrintingIsATap() {
        val s = ScanSheet.of(rec).withLookup(Lookup(null, clb)).picked(mh3)
        assertTrue(s.confirms)
        assertEquals(Status.CONFIRMED, s.draft("loc-1").status)
        assertEquals(mh3, s.printing)
    }

    @Test fun quantityAndPrice() {
        val s = ScanSheet.ofName("Dross Harvester").withLookup(Lookup(mh3, mh3))
        assertEquals(1, s.quantity)
        assertEquals(99, s.withQuantity(500).quantity)
        assertEquals(1, s.withQuantity(0).quantity)
        val rates = Rates("2026-12-04", 1.0801, 11.236)
        assertEquals(Price(3.10, false), s.copy(finish = Finish.FOIL).price(rates))
        assertEquals("en", s.lang)
    }

    @Test fun finishesOfferedAreThePrintingsOwn() {
        val foilOnly = mh3.copy(finishes = listOf("foil"))
        val s = ScanSheet.ofName("Dross Harvester").withLookup(Lookup(foilOnly, foilOnly))
        assertEquals(listOf(Finish.FOIL), s.finishes)
        assertEquals(Finish.FOIL, s.finish)
        assertEquals(Finish.entries.toList(), ScanSheet.ofName("x").finishes)
    }

    @Test fun aLateLookupDoesNotUndoAPick() {
        val s = ScanSheet.of(rec).withLookup(Lookup(null, clb)).picked(mh3).withLookup(Lookup(clb, clb))
        assertEquals(mh3, s.printing)
        assertTrue(s.picked)
        assertTrue(s.confirms)
    }

    // hearth refuses an empty language, and stores an unknown one as it is.
    @Test fun onlyAKnownLanguageReplacesTheLanguage() {
        val s = ScanSheet.of(rec)
        assertEquals("de", s.withLang(" DE ").lang)
        assertEquals("zhs", s.withLang("zhs").lang)
        assertEquals("ja", s.withLang("").lang)
        assertEquals("ja", s.withLang("j").lang)
        assertEquals("ja", s.withLang("xx").lang)
    }

    @Test fun paidIsOptionalAndPerCard() {
        val s = ScanSheet.ofName("Dross Harvester").withLookup(Lookup(null, clb))
        assertTrue(s.paidOk)
        assertNull(s.draft("loc-1").paid)
        assertEquals(Typed(25.0, Currency.SEK), s.copy(paid = "25 kr").draft("loc-1").paid)
        assertEquals(Typed(25.0, Currency.SEK), s.copy(paid = "25 kr", quantity = 3).draft("loc-1").paid)   // each
        assertFalse(s.copy(paid = "25 usd").paidOk)
        assertTrue(s.copy(paid = "  ").paidOk)
    }

    @Test fun anOpenLotTakesThePlaceOfPaid() {
        val d = ScanSheet.ofName("Dross Harvester").withLookup(Lookup(null, clb)).copy(paid = "25 kr").draft("loc-1", lot = "L1")
        assertNull(d.paid)
        assertEquals("L1", d.lot)
    }

    @Test fun aLotWithAPendingCloseIsNotJoined() {
        val lot = io.lldab.ossuary.domain.Lot("L1", "Play Booster", 65.0, io.lldab.ossuary.domain.Currency.SEK, 5.78, "2026-12-05T10:00:00")
        assertEquals(lot, joiningLot(lot, closePending = false))
        val joining = joiningLot(lot, closePending = true)
        assertNull(joining)
        val d = ScanSheet.ofName("Dross Harvester").withLookup(Lookup(null, clb)).copy(paid = "25 kr").draft("loc-1", lot = joining?.uuid)
        assertNull(d.lot)
        assertEquals(25.0, d.paid!!.amount, 0.0)
    }
}
