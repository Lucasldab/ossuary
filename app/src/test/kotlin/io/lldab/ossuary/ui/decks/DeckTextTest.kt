package io.lldab.ossuary.ui.decks

import io.lldab.ossuary.domain.Board
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.Build
import io.lldab.ossuary.domain.BuildLine
import io.lldab.ossuary.domain.Coverage
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckLine
import io.lldab.ossuary.domain.MissingRow
import io.lldab.ossuary.domain.OwnedRow
import io.lldab.ossuary.domain.Place
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.SharedRow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckTextTest {
    private val rates = Rates("2026-12-04", 1.08, 11.236)
    private fun cov(have: Int, want: Int, missing: List<MissingRow> = emptyList(), basics: Int = 0) =
        Coverage(have, want, missing, emptyList(), emptyList(), emptyList(), basics)
    private val mohiam = Deck("d1", "Mohiam", "archidekt:28713714", readAt = "2026-12-05T17:30:00", cards = listOf(DeckLine("Sol Ring")))

    @Test fun deckRows() {
        val c = cov(92, 100, listOf(MissingRow("Opt", 8, 0, 1.775)))
        assertEquals(DeckRowText("Mohiam", "92/100", "≈€14.20", "160 kr"), deckRow(mohiam, c, rates))
        assertEquals(DeckRowText("Mohiam", "92/100", "≈€14.20", null), deckRow(mohiam, c, null))
        assertEquals(DeckRowText("Mohiam", "100/100", "", null), deckRow(mohiam, cov(100, 100), rates))
        assertEquals(DeckRowText("Archidekt 5", "waiting for hearth", "", null), deckRow(Deck("d", "Archidekt 5", "archidekt:5", pending = true), cov(0, 0), rates))
        assertEquals(DeckRowText("Archidekt 5", "Archidekt has no public deck 5", "", null),
            deckRow(Deck("d", "Archidekt 5", "archidekt:5", readError = "Archidekt has no public deck 5"), cov(0, 0), rates))
        assertEquals(DeckRowText("X", "not read yet", "", null), deckRow(Deck("d", "X", "archidekt:5"), cov(0, 0), rates))
    }

    @Test fun sourceAndError() {
        assertEquals("Archidekt 28713714 · read 5 Dec", sourceText(mohiam))
        assertEquals("pasted 5 Dec · waiting for hearth", sourceText(Deck("d", "Z", Deck.PASTED, readAt = "2026-12-05T10:00:00", pending = true)))
        assertEquals("pasted", sourceText(Deck("d", "Z", Deck.PASTED)))
        assertNull(errorText(mohiam))
        assertEquals("Last read failed: Archidekt unreachable: timed out · list from 5 Dec",
            errorText(mohiam.copy(readError = "Archidekt unreachable: timed out")))
        assertEquals("Last read failed: Archidekt has no public deck 1",
            errorText(Deck("d", "M", "archidekt:1", readError = "Archidekt has no public deck 1")))
    }

    @Test fun rows() {
        assertEquals("2× Lightning Bolt (2 of 4 owned)", missingText(MissingRow("Lightning Bolt", 4, 2, 0.8)))
        assertEquals("Opt", missingText(MissingRow("Opt", 1, 0, null)))
        assertEquals("≈€1.60 · 18 kr", missingPrice(MissingRow("Lightning Bolt", 4, 2, 0.8), rates))
        assertEquals("no price", missingPrice(MissingRow("Opt", 1, 0, null), rates))
        val places = listOf(Place("box", "Deckbox", 1), Place("binder", "Trade binder", 1))
        assertEquals("2× Lightning Bolt", wantedTitle("Lightning Bolt", 2))
        assertEquals("Opt", wantedTitle("Opt", 1))
        assertEquals("Deckbox 1 · Trade binder 1", ownedMeta(OwnedRow("Lightning Bolt", 2, 2, places, elsewhere = false)))
        assertEquals("elsewhere: Trade binder 1", ownedMeta(OwnedRow("Opt", 1, 1, places.drop(1), elsewhere = true)))
        assertEquals("1 owned, 2 wanted (also Zevlor)", sharedMeta(SharedRow("Sol Ring", 1, 1, 2, listOf("Zevlor"), places.take(1))))
        assertEquals("1 owned, 3 wanted (also Zevlor, Mind Powers)",
            sharedMeta(SharedRow("Sol Ring", 1, 1, 3, listOf("Zevlor", "Mind Powers"), places.take(1))))
    }

    @Test fun theAmountPartsKeepTheirOwnSlot() {
        val c = cov(0, 10, listOf(MissingRow("Opt", 8, 0, 1.775), MissingRow("Sol Ring", 2, 0, 0.0)))
        assertEquals("Missing · 10 Cards" to "≈€14.20 · 160 kr", missingHeaderParts(c, rates))
        assertEquals("0/10 · missing" to "≈€14.20 · 160 kr", coverageParts(c, rates))
        assertEquals("10/10" to "", coverageParts(cov(10, 10), rates))
    }

    @Test fun missingHeaderSaysWhatHasNoPrice() {
        assertEquals("Missing · 10 Cards · ≈€14.20 · 160 kr", missingHeader(cov(0, 10, listOf(MissingRow("Opt", 8, 0, 1.775), MissingRow("Sol Ring", 2, 0, 0.0))), rates))
        val unpriced = cov(0, 1, listOf(MissingRow("Opt", 1, 0, null)))
        assertEquals("Missing · 1 Card · ≈€0.00 · 0 kr", missingHeader(unpriced, rates))
        assertEquals("1 without a Price", missingUnpricedText(unpriced))
        assertNull(missingUnpricedText(cov(0, 1, listOf(MissingRow("Opt", 1, 0, 0.5)))))
    }

    @Test fun preview() {
        assertEquals("5 Cards · 1 commander", listPreview(listOf(DeckLine("Zevlor", 1, Board.COMMANDER), DeckLine("Sol Ring"), DeckLine("Opt", 3))))
        assertEquals("3 Cards · 2 sideboard", listPreview(listOf(DeckLine("Opt"), DeckLine("Duress", 2, Board.SIDEBOARD))))
        assertEquals("No Card names yet", listPreview(emptyList()))
    }

    @Test fun findAndBasics() {
        assertEquals("id<=ub", findQuery(mohiam.copy(colorIdentity = listOf("B", "U"))))
        assertEquals("id<=c", findQuery(mohiam.copy(colorIdentity = emptyList())))
        assertNull(findQuery(mohiam))
        assertEquals("16 basic lands not counted", basicsText(cov(100, 100, basics = 16)))
        assertEquals("1 basic land not counted", basicsText(cov(1, 1, basics = 1)))
        assertNull(basicsText(cov(1, 1)))
    }

    private fun line(name: String, wanted: Int, built: Int, elsewhere: List<Place> = emptyList(), inDecks: List<Place> = emptyList(),
        side: Boolean = false, price: Double? = null) = BuildLine(name, side, wanted, built, elsewhere, inDecks, price, null, null)
    private val binder = Place("b", "Binder", 1)
    private val zevlor = Place("z", "Zevlor", 1)

    @Test fun buildHeaderCountsMainAndSideApart() {
        val main = listOf(line("Sol Ring", 54, 54), line("Opt", 30, 0, listOf(Place("b", "Binder", 30))), line("Duress", 16, 0))
        assertEquals("built 54/100 · 30 elsewhere · 16 missing", buildHeader(Build("box", main, emptyList())))
        val side = main + line("Negate", 10, 3, side = true)
        assertEquals("built 54/100 · 30 elsewhere · 16 missing · side 3/10", buildHeader(Build("box", side, emptyList())))
    }

    @Test fun buildHeaderLeavesZeroPartsOutButNeverBuilt() {
        assertEquals("built 2/2", buildHeader(Build("box", listOf(line("Sol Ring", 2, 2)), emptyList())))
        assertEquals("built 0/3 · 3 missing", buildHeader(Build("box", listOf(line("Opt", 3, 0)), emptyList())))
        assertEquals("built 1/2 · 1 elsewhere", buildHeader(Build("box", listOf(line("Opt", 2, 1, listOf(binder))), emptyList())))
        assertEquals("built 0/0 · side 0/1", buildHeader(Build("box", listOf(line("Negate", 1, 0, side = true)), emptyList())))
    }

    @Test fun sideboardLinesSaySo() {
        assertEquals("side · built", lineState(line("Opt", 1, 1, side = true)))
        assertEquals("side · 1 built · 1 in Binder", lineState(line("Opt", 2, 1, listOf(binder), side = true)))
    }

    @Test fun lineStates() {
        assertEquals("built", lineState(line("Sol Ring", 1, 1)))
        assertEquals("built", lineState(line("Island", 4, 4)))
        assertEquals("in Binder", lineState(line("Sol Ring", 1, 0, listOf(binder))))
        assertEquals("in Binder", lineState(line("Opt", 3, 0, listOf(Place("b", "Binder", 3)))))
        assertEquals("in Deck: Zevlor", lineState(line("Sol Ring", 1, 0, inDecks = listOf(zevlor))))
        assertEquals("missing", lineState(line("Sol Ring", 1, 0)))
        assertEquals("2 built · 1 in Binder", lineState(line("Opt", 3, 2, listOf(binder))))
        assertEquals("1 built · 1 missing", lineState(line("Opt", 2, 1)))
    }

    @Test fun lineStatesListEveryPlaceFullestFirst() {
        val l = line("Opt", 7, 1, listOf(Place("t", "Trade binder", 2), binder), listOf(Place("z", "Zevlor", 3)))
        assertEquals("1 built · 3 in Deck: Zevlor · 2 in Trade binder · 1 in Binder", lineState(l))
        assertEquals("1 in Binder · 1 in Deck: Zevlor · 1 missing", lineState(line("Opt", 3, 0, listOf(binder), listOf(zevlor))))
    }

    @Test fun movedAndTookTexts() {
        assertEquals("Moved 1× Sol Ring from Binder", movedText(1, "Sol Ring", "Binder"))
        assertEquals("Moved 1× Sol Ring", movedText(1, "Sol Ring", null))
        assertEquals("Moved 30 Cards", movedText(30, null, null))
        assertEquals("Took 1× Sol Ring out", tookText(1, "Sol Ring"))
        assertEquals("Took 4 Cards out", tookText(4, null))
    }

    @Test fun missingLinesKeepTheirPrice() {
        assertEquals(1.6, buildMissingEur(line("Lightning Bolt", 4, 1, listOf(binder), price = 0.8))!!, 1e-9)
        assertNull(buildMissingEur(line("Opt", 1, 0)))
        assertNull(buildMissingEur(line("Opt", 1, 1, price = 0.5)))
        // main lines only, like the header's `N missing`
        assertEquals(1.6, buildMissingTotal(Build("box", listOf(line("Lightning Bolt", 2, 0, price = 0.8), line("Negate", 1, 0, side = true, price = 0.5)), emptyList())), 1e-9)
    }

    @Test fun buildAmountNeverReadsZero() {
        val unpriced = Build("box", listOf(line("Opt", 2, 0), line("Negate", 1, 0, side = true)), emptyList())
        assertNull(buildAmount(unpriced, rates))
        assertEquals("1 without a Price", buildUnpricedText(unpriced))
        val priced = Build("box", listOf(line("Lightning Bolt", 2, 0, price = 0.8), line("Opt", 1, 0)), emptyList())
        assertEquals("≈€1.60 · 18 kr", buildAmount(priced, rates))
        assertEquals("1 without a Price", buildUnpricedText(priced))
        assertNull(buildAmount(Build("box", listOf(line("Sol Ring", 1, 1, price = 2.0)), emptyList()), rates))
        assertNull(buildUnpricedText(Build("box", listOf(line("Sol Ring", 1, 1)), emptyList())))
    }

    @Test fun tileTextShowsTheStateUnlessFullyMissing() {
        assertEquals("≈€1.60", buildTileText(line("Lightning Bolt", 2, 0, price = 0.8)))
        assertEquals("no price", buildTileText(line("Opt", 1, 0)))
        assertEquals("1 built · 1 in Deck: Zevlor · 1 missing", buildTileText(line("Opt", 3, 1, inDecks = listOf(zevlor), price = 0.4)))
        assertEquals("built", buildTileText(line("Opt", 1, 1, price = 0.4)))
    }

    private fun card(uuid: String, name: String?, loc: String) = Card(uuid, Status.CONFIRMED, name, location = loc, scannedAt = "2026-12-06T10:00:00")

    @Test fun manyCardTextsUseTheOneCardFormForOne() {
        val names = mapOf("b" to "Binder")
        assertEquals("Moved 1× Sol Ring from Binder", movedAllText(listOf(card("1", "Sol Ring", "b")), names::get))
        assertEquals("Moved 1× Sol Ring from another Location", movedAllText(listOf(card("1", "Sol Ring", "x")), names::get))
        assertEquals("Moved 2 Cards", movedAllText(listOf(card("1", "Sol Ring", "b"), card("2", "Opt", "b")), names::get))
        assertEquals("Took 1× Sol Ring out", tookAllText(listOf(card("1", "Sol Ring", "box"))))
        assertEquals("Took 2 Cards out", tookAllText(listOf(card("1", "Sol Ring", "box"), card("2", "Opt", "box"))))
    }

    @Test fun unpricedTextIsShared() {
        assertEquals("3 without a Price", unpricedText(3))
        assertNull(unpricedText(0))
    }
}
