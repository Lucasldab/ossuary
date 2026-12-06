package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.CardDraft
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Status
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CardCollectionTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OssuaryDb::class.java)
        .allowMainThreadQueries().build()
    private val hearth = FakeHearth()
    private var ids = 0
    private var changes = 0
    private val catalogFile: File by lazy { File(tmp.root, "catalog.txt") }
    private val collection by lazy {
        CardCollection(db, hearth, catalogFile, onChange = { changes++ },
            clock = { "2026-12-06T09:00:00" }, newId = { "id-${++ids}" })
    }
    private val mh3 = Printing("s1", "Dross Harvester", "mh3", "Modern Horizons 3", "250", prices = Prices(eur = "1.36", eurFoil = "3.10"))
    private val clb = Printing("s2", "Dross Harvester", "clb", "Battle for Baldur's Gate", "750", prices = Prices(eur = "0.30"))

    @After fun close() = db.close()

    private fun draft(printing: Printing? = mh3, status: Status = Status.UNCONFIRMED) =
        CardDraft("Dross Harvester", printing, status, Finish.NONFOIL, Condition.NM, "en", "loc-1")

    private suspend fun state() = collection.state.first()

    @Test fun setDigitalShowsBeforeAnySync() = runTest {
        hearth.reachable = false
        assertEquals(false, state().digital)
        collection.setDigital(true)
        val s = state()
        assertEquals(true, s.digital)
        assertEquals(1, s.waiting)
    }

    @Test fun setKeepOutIsOneEnqueueAndShowsAtOnce() = runTest {
        hearth.reachable = false
        val (uuid) = collection.add(draft(printing = null), 1)
        collection.setKeepOut(uuid, true)
        val rows = db.dao().outbox().first()
        assertEquals(io.lldab.ossuary.domain.Command.SetKeepOut("id-3", uuid, true), rows.last().command())
        assertEquals("Dross Harvester: kept out of Decks", rows.last().summary)
        assertTrue(state().cards.single().keepOut)
        hearth.reachable = true
        collection.sync()
        assertTrue(hearth.cards.getValue(uuid).keepOut)
        assertTrue(state().cards.single().keepOut)
    }

    @Test fun anOfflineAddShowsAndWaits() = runTest {
        hearth.reachable = false
        val added = collection.add(draft(printing = null), 2)
        assertEquals(2, added.size)
        val s = state()
        assertEquals(2, s.cards.size)
        assertTrue(s.cards.all { it.pending && it.status == Status.UNCONFIRMED })
        assertEquals(2, s.waiting)
        assertEquals(1, changes)
        assertEquals(HearthStatus.UNREACHABLE, collection.sync())
        assertEquals(2, state().waiting)
    }

    @Test fun syncSendsInOrderAndShowsHearthsSnapshot() = runTest {
        hearth.printings += mh3
        val (uuid) = collection.add(draft(), 1)
        collection.move(uuid, "loc-1")
        assertEquals(HearthStatus.OK, collection.sync())
        assertEquals(listOf("add", "move"), hearth.batches.single().map { it::class.simpleName!!.lowercase() })
        val s = state()
        assertEquals(0, s.waiting)
        val c = s.cards.single()
        assertFalse(c.pending)
        assertEquals(1.36, c.priceEur!!, 0.0)
        assertEquals("loc-1", s.defaultLocation)
    }

    @Test fun aLostAnswerIsResentAndNotDoubled() = runTest {
        collection.add(draft(printing = null), 1)
        hearth.loseAnswers = 1
        assertEquals(HearthStatus.UNREACHABLE, collection.sync())
        assertEquals(HearthStatus.OK, collection.sync())
        assertEquals(2, hearth.batches.size)                  // sent twice
        assertEquals(1, hearth.cards.size)                    // applied once
        assertEquals(1, state().cards.size)
        assertEquals(0, state().waiting)
    }

    @Test fun aRefusalLeavesTheOutboxAndIsListed() = runTest {
        hearth.refuse = { if (it is io.lldab.ossuary.domain.Command.Gone) "card c9 is gone" else null }
        hearth.reachable = true
        collection.add(draft(printing = null), 1)
        collection.markGone("c9")
        collection.sync()
        val s = state()
        assertEquals(0, s.waiting)
        val r = s.refusals.single()
        assertEquals("card c9 is gone", r.reason)
        assertEquals("c9", r.card)
        assertTrue(r.summary.contains("Gone"))
        collection.dismissRefusal(r.id)
        assertTrue(state().refusals.isEmpty())
    }

    @Test fun aWrongTokenKeepsEverything() = runTest {
        collection.add(draft(printing = null), 1)
        hearth.authorized = false
        assertEquals(HearthStatus.UNAUTHORIZED, collection.sync())
        assertEquals(1, state().waiting)
        assertTrue(hearth.batches.isEmpty())
        assertEquals(HearthStatus.UNAUTHORIZED, state().hearth)
    }

    @Test fun retryKeepsTheRestForLater() = runTest {
        collection.add(draft(printing = null), 3)       // commands id-4, id-5, id-6 (uuids id-1..3)
        hearth.retryFrom = "id-5"
        assertEquals(HearthStatus.OK, collection.sync())
        assertEquals(2, state().waiting)
        hearth.retryFrom = null
        collection.sync()
        assertEquals(0, state().waiting)
        assertEquals(3, hearth.cards.size)
    }

    @Test fun aBadBatchIsSplitAndOnlyTheBadCommandRefused() = runTest {
        collection.add(draft(printing = null), 1)
        collection.addLocation("Deck box")
        hearth.badRequest = { it is io.lldab.ossuary.domain.Command.AddLocation }
        collection.sync()
        val s = state()
        assertEquals(0, s.waiting)
        assertEquals(1, s.cards.size)
        assertEquals("bad command", s.refusals.single().reason)
        assertEquals(listOf("Trade binder"), s.locations.map { it.name })
    }

    @Test fun anAppliedAddSurvivesAFailedPull() = runTest {
        collection.add(draft(printing = null), 1)
        hearth.failPull = true
        assertEquals(HearthStatus.UNREACHABLE, collection.sync())
        assertEquals(1, state().cards.size)                  // still shown: sent, not yet in a snapshot
        assertEquals(0, state().waiting)                     // and not waiting
        hearth.failPull = false
        collection.sync()
        assertEquals(1, state().cards.size)
        assertFalse(state().cards.single().pending)
    }

    @Test fun catalogIsFetchedOnceThenOnlyChecked() = runTest {
        collection.sync()
        collection.sync()
        assertEquals(listOf(null, "v" + hearth.names.hashCode()), hearth.catalogAsks)
        assertEquals(listOf("Dross Harvester", "Opt"), collection.names())
    }

    @Test fun lookupUsesTheSetLineOnlyWhenTheNameAgrees() = runTest {
        hearth.printings += listOf(mh3, clb)
        assertEquals(Lookup(clb, clb), collection.lookup("Dross Harvester", "clb", "750", "en"))
        assertEquals(Lookup(null, mh3), collection.lookup("Dross Harvester", "mh3", "1", "en"))
        hearth.reachable = false
        assertEquals(Lookup(null, null), collection.lookup("Dross Harvester", "mh3", "250", "en"))
    }

    @Test fun aNumberAloneSuggestsOnlyAUniquePrinting() = runTest {
        hearth.printings += listOf(mh3, clb)
        // set unread or misread: the number picks the one Printing of that name with it
        assertEquals(Lookup(clb, clb), collection.lookup("Dross Harvester", null, "750", null))
        assertEquals(Lookup(clb, clb), collection.lookup("Dross Harvester", "sph", "750", "en"))
        assertEquals(Lookup(null, mh3), collection.lookup("Dross Harvester", null, "999", null))
        hearth.printings += mh3.copy(scryfallId = "other-750", set = "pclb", number = "750")
        assertEquals(Lookup(null, mh3), collection.lookup("Dross Harvester", null, "750", null))
    }

    @Test fun aNameWithOnePrintingIsSuggestedWhateverWasRead() = runTest {
        hearth.printings += clb
        // nothing to choose between: a wrong Card is cancelled and scanned again, not reviewed
        assertEquals(Lookup(clb, clb), collection.lookup("Dross Harvester", null, null, null))
        assertEquals(Lookup(clb, clb), collection.lookup("Dross Harvester", "mh3", "1", "en"))
        hearth.printings += mh3
        assertEquals(Lookup(null, clb), collection.lookup("Dross Harvester", null, null, null))   // two: choose, first listed shown
    }

    @Test fun confirmAndFinishCarryThePrintingForThePrice() = runTest {
        hearth.printings += listOf(mh3, clb)
        val (uuid) = collection.add(draft(), 1)
        collection.sync()
        collection.confirm(uuid, clb)
        assertEquals(0.30, state().card(uuid)!!.priceEur!!, 0.0)
        collection.setFinish(uuid, Finish.FOIL)          // hearth answers clb's printing: no foil price
        assertNull(state().card(uuid)!!.priceEur)
        collection.sync()
        assertEquals(Status.CONFIRMED, state().card(uuid)!!.status)
    }

    // D7: nothing becomes Confirmed without a Printing someone chose.
    @Test(expected = IllegalArgumentException::class)
    fun confirmedNeedsAPrinting() {
        draft(printing = null, status = Status.CONFIRMED)
    }

    @Test fun locationsAndTheDefault() = runTest {
        collection.sync()
        val deck = collection.addLocation("  Deck box ")
        collection.setDefaultLocation(deck)
        val s = state()
        assertEquals(deck, s.defaultLocation)
        assertEquals("Deck box", s.locationName(deck))
    }

    @Test fun anInternalErrorIsResentNotRefused() = runTest {
        hearth.transient = { "RuntimeError" }
        collection.add(draft(printing = null), 1)
        collection.sync()
        assertEquals(1, state().waiting)
        assertTrue(state().refusals.isEmpty())
        assertEquals(0, hearth.cards.size)
        hearth.transient = { null }
        collection.sync()
        assertEquals(0, state().waiting)
        assertEquals(1, hearth.cards.size)
    }

    @Test fun setFinishDoesNotWaitOnASlowHearth() = runTest {
        hearth.printings += mh3
        val (uuid) = collection.add(draft(), 1)
        collection.sync()
        hearth.printingDelayMs = 10_000
        collection.setFinish(uuid, Finish.FOIL)
        assertEquals(1, state().waiting)
    }

    @Test fun aFailingNameListStillMeansHearthAnswered() = runTest {
        collection.add(draft(printing = null), 1)
        hearth.catalogFails = true
        assertEquals(HearthStatus.OK, collection.sync())
        assertEquals(1, state().cards.size)
        assertEquals(0, state().waiting)
    }

    // I2: the change is in the outbox before the price hint is asked for.
    @Test fun aFinishChangeSurvivesItsCallerGoingAway() = runTest {
        hearth.printings += mh3
        val (uuid) = collection.add(draft(), 1)
        collection.sync()
        hearth.printingDelayMs = 10_000
        val job = launch { collection.setFinish(uuid, Finish.FOIL) }
        while (hearth.printingCalls == 0) yield()
        job.cancel()
        job.join()
        assertEquals(1, state().waiting)
        assertEquals(Finish.FOIL, state().card(uuid)!!.finish)
        collection.sync()
        assertEquals(Finish.FOIL, hearth.cards.getValue(uuid).finish)
    }

    @Test fun aFinishChangeGetsItsPriceFromTheHint() = runTest {
        hearth.printings += mh3
        val (uuid) = collection.add(draft(), 1)
        collection.sync()
        collection.setFinish(uuid, Finish.FOIL)
        assertEquals(3.10, state().card(uuid)!!.priceEur!!, 0.0)
    }

    // I4: hearth refuses a second Location with the same name, and every Card added to it.
    @Test fun aNewLocationWithAKnownNameIsTheKnownOne() = runTest {
        collection.sync()
        val before = changes
        assertEquals("loc-1", collection.addLocation("  trade BINDER "))
        assertEquals(before, changes)
        assertEquals(0, state().waiting)
        val deck = collection.addLocation("Deck box")
        assertEquals(deck, collection.addLocation("deck box"))
        assertEquals(1, state().waiting)
    }

    @Test fun noAddressIsItsOwnStatusAndSendsNothing() = runTest {
        collection.add(draft(printing = null), 1)
        hearth.noAddress = true
        assertEquals(HearthStatus.NO_ADDRESS, collection.sync())
        assertEquals(HearthStatus.NO_ADDRESS, state().hearth)
        assertTrue(hearth.batches.isEmpty())
        assertEquals(1, state().waiting)
    }

    @Test fun anUnknownCardIsAnUnidentifiedCard() = runTest {
        hearth.refuse = { "no card" }
        collection.markGone("nope")
        collection.sync()
        assertEquals("Unidentified Card: Gone", state().refusals.single().summary)
    }
}
