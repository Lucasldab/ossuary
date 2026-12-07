package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CardDraft
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.GetEntry
import io.lldab.ossuary.domain.LeftOut
import io.lldab.ossuary.domain.Listed
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeCard
import io.lldab.ossuary.domain.TradeDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TradeRowsTest {
    private val xln = Printing("s9", "Opt", "xln", "Ixalan", "65")
    private val rates = Rates("2026-12-04", 1.0801, 11.236)
    private fun card(uuid: String, name: String, eur: Double?, gone: Boolean = false) = Card(uuid = uuid, status = Status.CONFIRMED,
        name = name, set = "mh3", number = "250", location = "loc-1", priceEur = eur, scannedAt = "2026-12-05T12:00:00",
        goneAt = if (gone) "2026-12-05T13:00:00" else null)
    private val cards = listOf(card("c1", "Dross Harvester", 1.36), card("c2", "Opt", 0.20), card("c3", "Ponder", null), card("c4", "Brainstorm", 2.0, gone = true))
    private val open = TradeDraft(uuid = "t2", createdAt = "2026-12-06T10:00:00", name = "Erik").withGive("c1")
    private val sent = TradeDraft(uuid = "t3", createdAt = "2026-12-06T11:00:00", sentAs = "k1").withGive("c2")
    private val done = CompletedTrade("t1", completedAt = "2026-12-05T16:00:00", cards = listOf(TradeCard("c4", Side.GIVE, 2.0)))
    /** t3 as the overlay shows it once sent: completed, waiting for hearth. */
    private val sentShown = CompletedTrade("t3", completedAt = "2026-12-06T11:00:00", pending = true, cards = listOf(TradeCard("c2", Side.GIVE, 0.20)))
    private val state = CollectionState(cards = cards, rates = rates, drafts = listOf(sent, open), trades = listOf(sentShown, done))

    @Test fun getLineTextShowsFinishAndCondition() {
        val plain = GetEntry("g1", CardDraft("Opt", xln, Status.CONFIRMED, Finish.NONFOIL, Condition.NM, "en", ""), 3)
        assertEquals("3× Opt · XLN #65 · NM", getLineText(plain))
        val foil = GetEntry("g2", CardDraft("Opt", xln, Status.UNCONFIRMED, Finish.FOIL, Condition.LP, "ja", ""), 1)
        assertEquals("1× Opt · XLN #65 · foil · LP · JA · Unconfirmed", getLineText(foil))
    }

    @Test fun anOpenTradeShowsItsAgeAndStandsOutAfterTwoWeeks() {
        fun row(now: String) = tradeRows(state, now).first { it.uuid == "t2" }   // began 6 Dec 10:00
        assertEquals("open · Give side 1 Card · Get side 0 Cards", row("2026-12-06T23:59:00").detail)
        assertEquals("open 1 day · Give side 1 Card · Get side 0 Cards", row("2026-12-07T00:10:00").detail)
        assertEquals("open 13 days · Give side 1 Card · Get side 0 Cards", row("2026-12-19T12:00:00").detail)
        assertFalse(row("2026-12-19T12:00:00").old)
        assertTrue(row("2026-12-20T00:00:00").old)
        assertFalse(tradeRows(state, "2027-12-20T00:00:00").first { it.uuid == "t1" }.old)   // completed: never old
        assertEquals("open · Give side 1 Card · Get side 0 Cards", row("2026-12-01T00:00:00").detail)   // the clock was set back
    }

    @Test fun anOpenTradeNamesWornAndUnpricedCards() {
        val worn = cards.map { if (it.uuid == "c1") it.copy(condition = Condition.MP) else if (it.uuid == "c2") it.copy(condition = Condition.LP) else it }
        val s = state.copy(cards = worn)
        assertEquals(emptyList<String>(), tradeNotes(open, state))
        assertEquals(listOf("1 worn Card (MP): Prices don't account for wear"), tradeNotes(open, s))
        assertEquals(listOf("2 worn Cards (LP, MP): Prices don't account for wear", "1 Card without a Price: not in the total"),
            tradeNotes(open.withGive("c2").withGive("c3"), s))
    }

    @Test fun aListsTotalShowsOnlyWhileItDiffersFromTheCash() {
        val d = open.copy(getCashSek = 15, listed = Listed(412))
        assertEquals(listOf("list said 412 kr"), tradeNotes(d, state))
        assertEquals(emptyList<String>(), tradeNotes(d.copy(getCashSek = 412), state))
    }

    @Test fun whyAListMadeNoTrade() {
        assertEquals("No Trade made: Opt · XLN #65 · NM: gone", nothingFreeText(listOf(LeftOut("Opt · XLN #65 · NM", "gone"))))
        assertEquals("No Trade made: A: gone; B: in a Deck; and 2 more", nothingFreeText(
            listOf(LeftOut("A", "gone"), LeftOut("B", "in a Deck"), LeftOut("C", "gone"), LeftOut("D", "gone"))))
    }

    @Test fun openTradesFirstThenCompletedOnes() {
        val rows = tradeRows(state, "2026-12-06T12:00:00")
        assertEquals(listOf("t2", "t3", "t1"), rows.map { it.uuid })   // a sent draft shows once, through its completed Trade
        assertEquals("Erik", rows[0].label)
        assertEquals("open · Give side 1 Card · Get side 0 Cards", rows[0].detail)
        assertEquals("You give them: €1.36 · 15 kr", rows[0].difference)
        assertEquals("completed 6 Dec · waiting for hearth", rows[1].detail)
        assertEquals("completed 5 Dec", rows[2].detail)
    }

    @Test fun withoutRatesTheListSaysNoRatesYet() {
        val cash = open.copy(giveCashSek = 20)
        assertEquals("no rates yet", tradeRows(state.copy(rates = null, drafts = listOf(cash), trades = emptyList())).single().difference)
    }

    @Test fun aSentTradeNotYetShownAsCompletedStillAppears() {
        val rows = tradeRows(state.copy(trades = listOf(done)))
        assertEquals("waiting for hearth", rows.single { it.uuid == "t3" }.detail)
    }

    @Test fun givableCardsAreOwnedAndFreeMostValuableFirst() {
        assertEquals(listOf("c3"), givable(state, "").map { it.uuid })   // c1 is on t2, c2 on t3, c4 is Gone
        val freed = state.copy(drafts = listOf(open))
        assertEquals(listOf("c2", "c3"), givable(freed, "").map { it.uuid })
        assertEquals(listOf("c2"), givable(freed, "op").map { it.uuid })
    }

    @Test fun undoOnlyOnTheDayAndNotWhileWaiting() {
        assertTrue(canUndo(done, state, "2026-12-05T23:00:00"))
        assertFalse(canUndo(done, state, "2026-12-06T00:00:01"))
        assertFalse(canUndo(done.copy(pending = true), state, "2026-12-05T17:00:00"))
    }

    @Test fun undoNeedsEveryGetCardStillHere() {
        val got = done.copy(cards = done.cards + TradeCard("c1", Side.GET, 1.36))
        assertTrue(canUndo(got, state.copy(drafts = emptyList()), "2026-12-05T23:00:00"))
        val goneGet = state.copy(cards = cards.map { if (it.uuid == "c1") it.copy(goneAt = "2026-12-05T20:00:00") else it })
        assertFalse(canUndo(got, goneGet, "2026-12-05T23:00:00"))
        assertFalse(canUndo(got, state, "2026-12-05T23:00:00"))   // c1 is on the open Trade t2's Give side
    }

    @Test fun aCardLine() {
        assertEquals("Dross Harvester · MH3 #250 · foil · LP", cardLine(cards[0].copy(finish = Finish.FOIL, condition = io.lldab.ossuary.domain.Condition.LP)))
        assertEquals("Unidentified Card · NM", cardLine(Card(uuid = "x", status = Status.UNIDENTIFIED, location = "loc-1", scannedAt = "2026-12-05T12:00:00")))
    }

    private fun alike(uuid: String, name: String = "Opt", id: String = "s-opt", gone: Boolean = false) = Card(uuid = uuid,
        status = Status.CONFIRMED, name = name, set = "xln", number = "65", scryfallId = id, location = "loc-1", priceEur = 0.2,
        scannedAt = "2026-12-05T12:00:00", goneAt = if (gone) "2026-12-05T13:00:00" else null)

    @Test fun giveLinesGroupAlikeCardsInGiveOrder() {
        val cs = listOf(alike("o1"), alike("o2"), alike("b1", "Bolt", "s-bolt"), alike("o3"))
        val d = TradeDraft(uuid = "t", createdAt = "2026-12-05T10:00:00").withGive("o1").withGive("b1").withGive("o2").withGive("gone-uuid")
        val rows = giveRows(d, CollectionState(cards = cs, drafts = listOf(d)))
        assertEquals(listOf(listOf("o1", "o2"), listOf("b1"), emptyList()), rows.map { r -> r.cards.map { it.uuid } })
        assertEquals("gone-uuid", rows[2].missing)
    }

    @Test fun aLongPressRemovesTheLinesLastCardOrItsMissingOne() {
        val cs = listOf(alike("o1"), alike("o2"))
        val d = TradeDraft(uuid = "t", createdAt = "2026-12-05T10:00:00").withGive("o1").withGive("o2").withGive("gone-uuid")
        val rows = giveRows(d, CollectionState(cards = cs, drafts = listOf(d)))
        assertEquals(GiveRemoval("o2", "Removed 1× Opt", undo = true), giveRemoval(rows[0]))
        // no Card to put back: a plain "Removed", no Undo
        assertEquals(GiveRemoval("gone-uuid", "Removed", undo = false), giveRemoval(rows[1]))
    }

    @Test fun removedTextNamesTheOneCard() {
        assertEquals("Removed 1× Inkmoth Nexus", removedText("1× Inkmoth Nexus"))
    }

    @Test fun nextAlikeIsAFreeOwnedAlikeCard() {
        val cs = listOf(alike("o1"), alike("o2"), alike("o3", gone = true), alike("o4"), alike("b1", "Bolt", "s-bolt"))
        val d = TradeDraft(uuid = "t", createdAt = "2026-12-05T10:00:00").withGive("o1")
        val other = TradeDraft(uuid = "u", createdAt = "2026-12-05T11:00:00").withGive("o2")
        val state = CollectionState(cards = cs, drafts = listOf(d, other))
        val row = giveRows(d, state).single()
        assertEquals("o4", nextAlike(state, row)?.uuid)   // o2 is on another Trade, o3 is Gone
        val full = CollectionState(cards = cs, drafts = listOf(d.withGive("o4"), other))
        assertEquals(null, nextAlike(full, giveRows(d.withGive("o4"), full).single()))
    }

    @Test fun nextAlikePrefersTheLinesLocation() {
        val cs = listOf(alike("o1"), alike("d1").copy(location = "deck"), alike("o2"))
        val d = TradeDraft(uuid = "t", createdAt = "2026-12-05T10:00:00").withGive("o1")
        val state = CollectionState(cards = cs, drafts = listOf(d))
        assertEquals("o2", nextAlike(state, giveRows(d, state).single())?.uuid)   // d1 is worth as much but sits in the deck box
        val onlyDeck = CollectionState(cards = cs.filter { it.uuid != "o2" }, drafts = listOf(d))
        assertEquals("d1", nextAlike(onlyDeck, giveRows(d, onlyDeck).single())?.uuid)   // still offered, the sheet names its Location
    }
}
