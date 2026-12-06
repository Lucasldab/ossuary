package io.lldab.ossuary.data

import io.lldab.ossuary.domain.DeckSpec
import io.lldab.ossuary.domain.DeckLine
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.Currency
import io.lldab.ossuary.domain.LotSpec
import io.lldab.ossuary.domain.Paid
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeCard
import io.lldab.ossuary.domain.TradeSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverlayTest {
    private val rates = Rates("2026-12-04", 1.0801, 11.236)
    private val binder = Location("loc-1", "Trade binder")
    private val dross = Card(uuid = "c1", status = Status.UNCONFIRMED, name = "Dross Harvester", set = "mh3", number = "250",
        scryfallId = "s1", location = "loc-1", priceEur = 1.36, pricedAt = "2026-12-05T17:30:00", scannedAt = "2026-12-05T12:00:00")
    private val snapshot = Snapshot(listOf(dross), listOf(binder), rates, "loc-1")
    private val clb = Printing("s2", "Dross Harvester", "clb", number = "750", prices = Prices(eur = "0.30", eurFoil = "0.90"))
    private fun p(c: Command, hint: Printing? = null) = Pending(c, hint, "2026-12-06T09:00:00")

    @Test fun pendingSetDigitalWinsOverTheSnapshot() {
        assertEquals(false, overlay(Snapshot(), emptyList()).digital)
        assertEquals(true, overlay(Snapshot(), listOf(p(Command.SetDigital("dg1", true)))).digital)
        assertEquals(false, overlay(Snapshot(digital = true), listOf(p(Command.SetDigital("dg1", false)))).digital)
        assertEquals(true, overlay(Snapshot(digital = true), emptyList()).digital)
    }

    @Test fun pendingMoveRemembersWhereACardCameFrom() {
        val box = Deck(uuid = "d1", name = "Mohiam", source = "pasted", location = "box")
        val snap = Snapshot(cards = listOf(dross.copy(location = "binder")), decks = listOf(box))
        val inBox = overlay(snap, listOf(p(Command.Move("m1", "c1", "box")))).cards.single()
        assertEquals("box" to "binder", inBox.location to inBox.cameFrom)
        val back = overlay(snap, listOf(p(Command.Move("m1", "c1", "box")), p(Command.Move("m2", "c1", "shelf")))).cards.single()
        assertEquals("shelf" to null, back.location to back.cameFrom)
    }

    @Test fun nothingPendingIsTheSnapshot() {
        val v = overlay(snapshot, emptyList())
        assertEquals(listOf(dross), v.cards)
        assertEquals(listOf(binder), v.locations)
    }

    @Test fun anAddShowsAtOnceWithItsPrice() {
        val add = Command.Add("k1", NewCard("c2", "Dross Harvester", Status.CONFIRMED, Finish.FOIL, Condition.LP, "en", "loc-1", scryfallId = "s2"))
        val c = overlay(snapshot, listOf(p(add, clb))).cards.single { it.uuid == "c2" }
        assertEquals("clb", c.set)
        assertEquals(0.90, c.priceEur!!, 0.0)
        assertEquals(Condition.LP, c.condition)
        assertEquals("2026-12-06T09:00:00", c.scannedAt)
        assertTrue(c.pending)
    }

    @Test fun anAddOfferedOfflineHasNameAndSuggestionOnly() {
        val add = Command.Add("k1", NewCard("c2", "Opt", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", set = "m21", number = "59"))
        val c = overlay(snapshot, listOf(p(add))).cards.single { it.uuid == "c2" }
        assertEquals("Opt", c.name)
        assertEquals("m21", c.set)
        assertNull(c.scryfallId)
        assertNull(c.priceEur)
    }

    @Test fun anAddAlreadyInTheSnapshotIsNotDoubled() {
        val add = Command.Add("k1", NewCard("c1", "Dross Harvester", Status.UNCONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1"))
        assertEquals(1, overlay(snapshot, listOf(p(add))).cards.size)
    }

    @Test fun confirmTakesThePickedPrinting() {
        val c = overlay(snapshot, listOf(p(Command.Confirm("k1", "c1", "s2"), clb))).cards.single()
        assertEquals(Status.CONFIRMED, c.status)
        assertEquals("750", c.number)
        assertEquals(0.30, c.priceEur!!, 0.0)
        assertTrue(c.pending)
    }

    @Test fun aDifferentPrintingResetsTheTraitsUntilHearthAnswers() {
        val filled = dross.copy(colors = listOf("B"), colorIdentity = listOf("B"), rarity = "rare", typeLine = "Creature", commander = true)
        val snap = Snapshot(listOf(filled), listOf(binder), rates, "loc-1")
        val c = overlay(snap, listOf(p(Command.Confirm("k1", "c1", "s2"), clb))).cards.single()
        assertNull(c.colors); assertNull(c.colorIdentity); assertNull(c.rarity); assertNull(c.typeLine)
        assertFalse(c.commander)
        val same = overlay(snap, listOf(p(Command.Confirm("k1", "c1", "s1"), clb.copy(scryfallId = "s1")))).cards.single()
        assertEquals(listOf("B"), same.colors)
        assertTrue(same.commander)
    }

    @Test fun finishWithoutAPrintingLosesThePriceUntilHearthAnswers() {
        val c = overlay(snapshot, listOf(p(Command.SetFinish("k1", "c1", Finish.FOIL)))).cards.single()
        assertEquals(Finish.FOIL, c.finish)
        assertNull(c.priceEur)
    }

    @Test fun moveGoneDiscardAndLocations() {
        val deck = Location("loc-2", "Deck box")
        val v = overlay(snapshot, listOf(
            p(Command.AddLocation("k1", deck)),
            p(Command.Move("k2", "c1", "loc-2")),
            p(Command.SetCondition("k3", "c1", Condition.HP)),
            p(Command.Gone("k4", "c1")),
        ))
        assertEquals(listOf(binder, deck), v.locations)
        val c = v.cards.single()
        assertEquals("loc-2", c.location)
        assertEquals(Condition.HP, c.condition)
        assertEquals("2026-12-06T09:00:00", c.goneAt)
        assertTrue(overlay(snapshot, listOf(p(Command.Discard("k5", "c1")))).cards.isEmpty())
    }

    @Test fun pendingKeepOutShowsAtOnceAndClears() {
        val kept = overlay(snapshot, listOf(p(Command.SetKeepOut("k1", "c1", true)))).cards.single()
        assertTrue(kept.keepOut); assertTrue(kept.pending)
        val back = overlay(snapshot.copy(cards = listOf(dross.copy(keepOut = true))), listOf(p(Command.SetKeepOut("k2", "c1", false)))).cards.single()
        assertFalse(back.keepOut)
    }

    private val goneDross = dross.copy(goneAt = "2026-12-01T10:00:00")
    private val goneSnapshot = Snapshot(listOf(goneDross), listOf(binder), rates, "loc-1")

    @Test fun hearthRefusesChangesOnAGoneCard() {
        val v = overlay(goneSnapshot, listOf(
            p(Command.Move("k1", "c1", "loc-2")),
            p(Command.SetCondition("k2", "c1", Condition.HP)),
        ))
        val c = v.cards.single()
        assertEquals("loc-1", c.location)
        assertEquals(Condition.NM, c.condition)
        assertFalse(c.pending)
    }

    @Test fun aSecondGoneKeepsTheOriginalGoneAt() {
        val v = overlay(goneSnapshot, listOf(p(Command.Gone("k1", "c1"))))
        assertEquals("2026-12-01T10:00:00", v.cards.single().goneAt)
        assertFalse(v.cards.single().pending)
    }

    @Test fun discardRemovesAGoneCard() {
        assertTrue(overlay(goneSnapshot, listOf(p(Command.Discard("k1", "c1")))).cards.isEmpty())
    }

    @Test fun aCommandOnAnUnknownCardChangesNothing() {
        val v = overlay(snapshot, listOf(p(Command.Gone("k1", "nope"))))
        assertEquals(listOf(dross), v.cards)
        assertFalse(v.cards.single().pending)
    }

    private val opt = Printing("s9", "Opt", "xln", number = "65", prices = Prices(eur = "0.20"))
    private val newOpt = NewCard("n1", "Opt", Status.CONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", scryfallId = "s9")
    private fun trade(give: List<String> = listOf("c1"), get: List<NewCard> = listOf(newOpt)) =
        Command.CompleteTrade("k9", TradeSpec(uuid = "t1", name = "Erik", give = give, get = get, getCashSek = 50))

    @Test fun aSentTradeShowsAtOnce() {
        val v = overlay(snapshot, listOf(Pending(trade(), null, "2026-12-06T09:00:00", mapOf("n1" to opt))))
        assertEquals("2026-12-06T09:00:00", v.cards.single { it.uuid == "c1" }.goneAt)
        val got = v.cards.single { it.uuid == "n1" }
        assertEquals(0.20, got.priceEur!!, 0.0)
        assertTrue(got.pending)
        val t = v.trades.single()
        assertTrue(t.pending)
        assertEquals("2026-12-06T09:00:00", t.completedAt)
        assertEquals(50L, t.getCashSek)
        assertEquals(listOf(TradeCard("c1", Side.GIVE, 1.36), TradeCard("n1", Side.GET, 0.20)), t.cards)
    }

    @Test fun aTradeWithAGoneOrUnknownGiveCardShowsNothing() {
        val gone = snapshot.copy(cards = listOf(dross.copy(goneAt = "2026-12-05T20:00:00")))
        val v = overlay(gone, listOf(p(trade())))
        assertTrue(v.trades.isEmpty())
        assertTrue(v.cards.none { it.uuid == "n1" })
        assertTrue(overlay(snapshot, listOf(p(trade(give = listOf("nope"))))).trades.isEmpty())
    }

    @Test fun undoBringsTheGiveSideBackAndDropsTheGetSide() {
        val done = CompletedTrade("t1", completedAt = "2026-12-06T08:00:00",
            cards = listOf(TradeCard("c1", Side.GIVE, 1.36), TradeCard("n1", Side.GET, 0.20)))
        val after = snapshot.copy(
            cards = listOf(dross.copy(goneAt = "2026-12-06T08:00:00"), dross.copy(uuid = "n1", name = "Opt")),
            trades = listOf(done),
        )
        val v = overlay(after, listOf(p(Command.UndoTrade("k10", "t1"))))
        assertTrue(v.trades.isEmpty())
        assertNull(v.cards.single { it.uuid == "c1" }.goneAt)
        assertTrue(v.cards.none { it.uuid == "n1" })
    }

    @Test fun tradesAreNewestFirst() {
        val old = CompletedTrade("t0", completedAt = "2026-12-01T10:00:00")
        val v = overlay(snapshot.copy(trades = listOf(old)), listOf(Pending(trade(), null, "2026-12-06T09:00:00", mapOf("n1" to opt))))
        assertEquals(listOf("t1", "t0"), v.trades.map { it.uuid })
    }

    private val mohiam = Deck("d1", "Mohiam", "archidekt:28713714", readAt = "2026-12-05T17:30:00",
        cards = listOf(DeckLine("Sol Ring", priceEur = 0.9)))

    @Test fun deckCommandsShowAtOnce() {
        val snap = snapshot.copy(decks = listOf(mohiam))
        val pasted = DeckSpec("d2", "Zevlor", Deck.PASTED, cards = listOf(DeckLine("Sol Ring")))
        val v = overlay(snap, listOf(
            p(Command.AddDeck("k1", pasted)),
            p(Command.AddDeck("k2", DeckSpec("d3", null, "archidekt:5"))),
            p(Command.SetDeck("k3", "d1", "Mohiam UB", "loc-1", true)),
            p(Command.RefreshDeck("k4", "d1")),
        ))
        val (d1, d2, d3) = v.decks
        assertEquals(Deck("d1", "Mohiam UB", "archidekt:28713714", "loc-1", true, readAt = "2026-12-05T17:30:00",
            cards = mohiam.cards, pending = true), d1)
        assertEquals(Deck("d2", "Zevlor", Deck.PASTED, cards = listOf(DeckLine("Sol Ring")), pending = true), d2)
        assertEquals("Archidekt 5", d3.name)
        assertTrue(d3.cards.isEmpty() && d3.pending)
    }

    @Test fun deleteAndNoDoubles() {
        val snap = snapshot.copy(decks = listOf(mohiam))
        assertEquals(emptyList<Deck>(), overlay(snap, listOf(p(Command.DeleteDeck("k1", "d1")))).decks)
        val again = DeckSpec("d1", "Other", Deck.PASTED)
        assertEquals(listOf(mohiam), overlay(snap, listOf(p(Command.AddDeck("k1", again)))).decks)   // hearth's wins
        assertEquals(emptyList<Deck>(), overlay(snapshot, listOf(p(Command.SetDeck("k1", "nope", "X")))).decks)
    }

    // --- Cost (v0.5) ---
    private fun newCard(uuid: String, cost: Paid? = null, lot: String? = null) =
        NewCard(uuid, "Dross Harvester", Status.CONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", scryfallId = "s2", cost = cost, lot = lot)

    @Test fun aPaidAddShowsItsCostAtOnce() {
        val c = overlay(snapshot, listOf(p(Command.Add("k1", newCard("c2", Paid(112.36, Currency.SEK, "2026-12-06"))), clb)))
            .cards.single { it.uuid == "c2" }
        assertEquals(CostSource.BOUGHT, c.costSource)
        assertEquals(10.0, c.costEur!!, 0.0)
        assertEquals(112.36, c.costAmount!!, 0.0)
        assertEquals(Currency.SEK, c.costCurrency)
    }

    @Test fun setCostClearItAndSell() {
        val two = p(Command.SetCost("k1", "c1", Paid(2.5, Currency.EUR, "2026-12-06")))
        assertEquals(2.5, overlay(snapshot, listOf(two)).cards.single().costEur!!, 0.0)
        val cleared = overlay(snapshot, listOf(two, p(Command.SetCost("k2", "c1")))).cards.single()
        assertEquals(CostSource.UNKNOWN, cleared.costSource)
        assertNull(cleared.costEur)
        val gone = overlay(snapshot, listOf(p(Command.Gone("k1", "c1", Paid(4.0, Currency.EUR, "2026-12-06"))))).cards.single()
        assertEquals("2026-12-06T09:00:00", gone.goneAt)
        assertEquals(4.0, gone.soldEur!!, 0.0)
    }

    @Test fun aLotGathersCardsAndSplitsWhenItCloses() {
        val pending = listOf(
            p(Command.OpenLot("k1", LotSpec("L1", "Play Booster", 6.5, Currency.EUR, "2026-12-06"))),
            p(Command.Add("k2", newCard("c2", lot = "L1")), clb),   // EUR 0.30
            p(Command.Add("k3", newCard("c3", lot = "L1"))),        // offline, no Printing: no Price
        )
        val before = overlay(snapshot, pending)
        assertTrue(before.lots.single().open)
        assertEquals(listOf(CostSource.LOT, CostSource.LOT), before.cards.filter { it.lot == "L1" }.map { it.costSource })
        assertNull(before.cards.single { it.uuid == "c2" }.costEur)
        val after = overlay(snapshot, pending + p(Command.CloseLot("k4", "L1")))
        assertEquals("2026-12-06T09:00:00", after.lots.single().closedAt)
        assertEquals(listOf(0.3, 6.2), after.cards.filter { it.lot == "L1" }.map { it.costEur })
        assertEquals(Currency.EUR, after.cards.single { it.uuid == "c3" }.costCurrency)
    }

    @Test fun closingALotWithoutAnEurAmountStillClosesIt() {
        val pending = listOf(
            p(Command.OpenLot("k1", LotSpec("L1", "Play Booster", 65.0, Currency.SEK, "2026-12-06"))),
            p(Command.Add("k2", newCard("c2", lot = "L1")), clb),
            p(Command.CloseLot("k3", "L1")),
        )
        val v = overlay(snapshot.copy(rates = null), pending)
        assertNull(v.lots.single().amountEur)
        assertFalse(v.lots.single().open)
        val c = v.cards.single { it.uuid == "c2" }
        assertNull(c.lot)
        assertEquals(CostSource.UNKNOWN, c.costSource)
        assertNull(c.costEur)
    }
}
