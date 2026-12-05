package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.domain.Card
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

    @Test fun openTradesFirstThenCompletedOnes() {
        val rows = tradeRows(state)
        assertEquals(listOf("t2", "t3", "t1"), rows.map { it.uuid })   // a sent draft shows once, through its completed Trade
        assertEquals("Erik", rows[0].label)
        assertEquals("open · Give side 1 Card · Get side 0 Cards", rows[0].detail)
        assertEquals("You give €1.36 · 15 kr more", rows[0].difference)
        assertEquals("completed 6 Dec · waiting for hearth", rows[1].detail)
        assertEquals("completed 5 Dec", rows[2].detail)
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
}
