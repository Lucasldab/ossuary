package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.LeftOut
import io.lldab.ossuary.domain.Listed
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Status
import kotlinx.coroutines.flow.first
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

/** Trades made from a Pick list, and telling hearth which Cards are on open Trades. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PickListTradesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OssuaryDb::class.java)
        .allowMainThreadQueries().build()
    private val hearth = FakeHearth().also { it.held = emptyList(); it.rates = Rates("2026-12-07", 1.08, 10.0) }
    private var ids = 0
    private var changes = 0
    private val collection by lazy {
        CardCollection(db, hearth, File(tmp.root, "catalog.txt"), onChange = { changes++ },
            clock = { "2026-12-07T09:00:00" }, newId = { "id-${++ids}" })
    }

    @After fun close() = db.close()

    private suspend fun state() = collection.state.first()
    private fun holds() = hearth.batches.flatten().filterIsInstance<Command.Hold>().map { it.cards }

    private suspend fun owned() {
        for ((id, condition) in listOf("c1" to Condition.NM, "c2" to Condition.NM, "c3" to Condition.LP)) {
            hearth.cards[id] = Card(uuid = id, status = Status.CONFIRMED, name = "Overlord", set = "dsk", number = "407",
                condition = condition, location = "loc-1", priceEur = 4.0, scannedAt = "2026-12-05T12:00:00")
        }
        collection.sync()
    }

    private suspend fun made(text: String): String = (collection.tradeFromList(text) as FromList.Made).trade

    @Test fun aListBecomesAnOpenTradeOffline() = runTest {
        owned()
        hearth.reachable = false
        val d = made("#L1/80/2.DSK.407.N.NM.EN").let { state().draft(it)!! }
        assertTrue(d.open)
        assertEquals(listOf("c1", "c2"), d.give)
        assertEquals(80L to 0L, d.getCashSek to d.giveCashSek)
        assertNull(d.listed)   // everything there, same total: nothing to say
        assertEquals(1, changes)
        assertEquals(0, state().waiting)
    }

    @Test fun thePriceIsOssuarysAndTheListsTotalIsShown() = runTest {
        owned()
        val d = made("#L1/5/1.DSK.407.N.NM.EN").let { state().draft(it)!! }
        assertEquals(40L, d.getCashSek)
        assertEquals(Listed(5, emptyList()), d.listed)
    }

    @Test fun textThatIsNoListMakesNothing() = runTest {
        owned()
        assertEquals(FromList.NotAList, collection.tradeFromList("https://example.com"))
        assertTrue(state().drafts.isEmpty())
    }

    @Test fun theSameListTwiceMakesOneTrade() = runTest {
        owned()
        made("#L1/80/2.DSK.407.N.NM.EN")
        hearth.cards.remove("c3")
        collection.sync()
        assertEquals(FromList.NothingFree(listOf(LeftOut("2× Overlord · DSK #407 · NM", "in another Trade"))),
            collection.tradeFromList("#L1/80/2.DSK.407.N.NM.EN"))
        assertEquals(1, state().drafts.size)
    }

    @Test fun anOfferJoinsTheGiveSideWithItsPrice() = runTest {
        owned()
        val t = made("#L1/120/3.DSK.407.N.NM.EN")
        val left = state().draft(t)!!.listed!!.left.single()
        assertEquals(listOf("c3"), left.offer)
        assertTrue(collection.takeOffer(t, left))
        val d = state().draft(t)!!
        assertEquals(listOf("c1", "c2", "c3"), d.give)
        assertEquals(120L, d.getCashSek)
        assertTrue(d.listed!!.left.isEmpty())
        assertFalse(collection.takeOffer(t, left))   // a second tap adds nothing
        assertEquals(120L, state().draft(t)!!.getCashSek)
    }

    @Test fun anOfferOfACopyThatWentGoneIsRefused() = runTest {
        owned()
        val t = made("#L1/120/3.DSK.407.N.NM.EN")
        val left = state().draft(t)!!.listed!!.left.single()
        collection.markGone("c3")
        assertFalse(collection.takeOffer(t, left))
        assertEquals(listOf("c1", "c2"), state().draft(t)!!.give)
    }

    @Test fun anOfferMovedIntoADeckIsRefusedAndNoLongerOffered() = runTest {
        owned()
        val t = made("#L1/120/3.DSK.407.N.NM.EN")
        collection.move("c3", collection.addLocation("Deck: Brew"))
        assertFalse(collection.takeOffer(t, state().draft(t)!!.listed!!.left.single()))
        val d = state().draft(t)!!
        assertEquals(listOf("c1", "c2") to 80L, d.give to d.getCashSek)
        assertTrue(d.listed!!.left.single().offer.isEmpty())
    }

    @Test fun ofTwoOfferedCopiesTheFreeOneJoins() = runTest {
        owned()
        hearth.cards["c4"] = hearth.cards.getValue("c3").copy(uuid = "c4")
        collection.sync()
        val t = made("#L1/160/4.DSK.407.N.NM.EN")
        collection.markGone("c3")
        assertTrue(collection.takeOffer(t, state().draft(t)!!.listed!!.left.single()))
        assertEquals(listOf("c1", "c2", "c4") to 120L, state().draft(t)!!.let { it.give to it.getCashSek })
    }

    @Test fun aHoldHearthCouldNotStoreIsDueUntilItIs() = runTest {
        owned()
        collection.give(collection.newTrade(), "c1")
        hearth.transient = { if (it is Command.Hold) "OperationalError" else null }
        collection.sync()
        // FakeHearth fails each command id once; the next sync sends a new one
        assertTrue(collection.heldDue)
        hearth.transient = { null }
        collection.sync()
        assertFalse(collection.heldDue)
        assertEquals(listOf("c1"), hearth.held)
    }

    @Test fun aHoldHearthRefusesForGoodIsNotRetried() = runTest {
        owned()
        collection.give(collection.newTrade(), "c1")
        hearth.refuse = { if (it is Command.Hold) "bad cards" else null }
        collection.sync()
        assertFalse(collection.heldDue)
    }

    @Test fun hearthLearnsWhichCardsAreOnOpenTrades() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c2")
        collection.sync()
        assertEquals(listOf("c2"), hearth.held)
        collection.sync()
        assertEquals(1, holds().size)   // nothing changed: nothing sent
        collection.editTrade(t) { it.withoutGive("c2") }
        collection.sync()
        assertEquals(emptyList<String>(), hearth.held)
    }

    @Test fun aDeletedOrCompletedTradeFreesItsCards() = runTest {
        owned()
        val a = collection.newTrade()
        val b = collection.newTrade()
        collection.give(a, "c1")
        collection.give(b, "c2")
        collection.sync()
        assertEquals(listOf("c1", "c2"), hearth.held)
        collection.deleteTrade(a)
        collection.complete(b)
        collection.sync()
        assertEquals(emptyList<String>(), hearth.held)
    }

    @Test fun reservationsClearedOnHearthComeBackWhileTheTradeIsOpen() = runTest {
        owned()
        collection.give(collection.newTrade(), "c1")
        collection.sync()
        hearth.held = emptyList()
        collection.sync()
        assertEquals(listOf("c1"), hearth.held)
    }

    @Test fun anOlderHearthIsToldNothing() = runTest {
        hearth.held = null
        owned()
        collection.give(collection.newTrade(), "c1")
        assertEquals(HearthStatus.OK, collection.sync())
        assertTrue(holds().isEmpty())
    }

    @Test fun onlyAChangedGiveSideSchedulesASync() = runTest {
        owned()
        val t = collection.newTrade()
        collection.editTrade(t) { it.copy(name = "Erik") }
        assertEquals(0, changes)
        collection.give(t, "c1")
        collection.give(t, "c1")
        assertEquals(1, changes)
        collection.editTrade(t) { it.withoutGive("c1") }
        assertEquals(2, changes)
        collection.deleteTrade(t)   // empty: nothing was reserved
        assertEquals(2, changes)
        val u = collection.newTrade()
        collection.give(u, "c1")
        val d = state().draft(u)!!
        collection.deleteTrade(u)
        collection.restoreTrade(d)
        assertEquals(5, changes)
    }
}
