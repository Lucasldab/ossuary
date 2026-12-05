package io.lldab.ossuary.ui.picker

import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Price
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import org.junit.Assert.assertEquals
import org.junit.Test

class PickerRowsTest {
    private val rates = Rates("2026-12-04", 1.0801, 11.236)
    private fun p(id: String, set: String, setName: String, lang: String = "en", released: String = "2024-06-14") =
        Printing(id, "Dross Harvester", set, setName, "1", lang, released, prices = Prices(eur = "1.00", eurFoil = "2.00", usdEtched = "3.00"))

    private val mh3 = p("a", "mh3", "Modern Horizons 3")
    private val clb = p("b", "clb", "Battle for Baldur's Gate", released = "2022-06-10")
    private val mh3ja = p("c", "mh3", "Modern Horizons 3", lang = "ja")

    @Test fun hearthsOrderWithTheSuggestedPrintingFirst() =
        assertEquals(listOf("b", "a"), pickerRows(listOf(mh3, clb), "", "b", "en", rates).map { it.printing.scryfallId })

    @Test fun theCardsLanguageComesFirst() =
        assertEquals(listOf("c", "a", "b"), pickerRows(listOf(mh3, clb, mh3ja), "", null, "ja", rates).map { it.printing.scryfallId })

    @Test fun typingASetCodeOrNameFilters() {
        assertEquals(listOf("b"), pickerRows(listOf(mh3, clb), "CL", null, "en", rates).map { it.printing.scryfallId })
        assertEquals(listOf("b"), pickerRows(listOf(mh3, clb), "baldur", null, "en", rates).map { it.printing.scryfallId })
    }

    @Test fun rowsCarryYearAndPricesPerFinish() {
        val row = pickerRows(listOf(clb), "", "b", "en", rates).single()
        assertEquals(true, row.suggested)
        assertEquals("2022", row.year)
        assertEquals(Price(1.0, false), row.nonfoil)
        assertEquals(Price(2.0, false), row.foil)
        assertEquals(Price(2.78, true), row.etched)
    }

    // SLC #114 (Lightning Bolt) is foil-only: the picker said "non-foil no price" on the phone.
    @Test fun rowsOfferOnlyThePrintingsFinishes() {
        val foilOnly = clb.copy(finishes = listOf("foil"))
        assertEquals(listOf(Finish.FOIL), pickerRows(listOf(foilOnly), "", null, "en", rates).single().offered)
        assertEquals(listOf(Finish.NONFOIL, Finish.FOIL), pickerRows(listOf(clb.copy(finishes = listOf("nonfoil", "foil"))), "", null, "en", rates).single().offered)
        assertEquals(emptyList<Finish>(), pickerRows(listOf(clb.copy(finishes = emptyList())), "", null, "en", rates).single().offered)
    }
}
