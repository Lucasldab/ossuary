package io.lldab.ossuary.data

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Status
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
}
