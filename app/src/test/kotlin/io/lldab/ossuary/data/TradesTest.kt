package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CardDraft
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeDraft
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
class TradesTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OssuaryDb::class.java)
        .allowMainThreadQueries().build()
    private val hearth = FakeHearth()
    private var ids = 0
    private var changes = 0
    private val collection by lazy {
        CardCollection(db, hearth, File(tmp.root, "catalog.txt"), onChange = { changes++ },
            clock = { "2026-12-06T09:00:00" }, newId = { "id-${++ids}" })
    }
    private val opt = Printing("s9", "Opt", "xln", "Ixalan", "65", prices = Prices(eur = "0.20"))

    @After fun close() = db.close()

    private suspend fun state() = collection.state.first()

    /** Two owned Cards on hearth, c1 (€1.36) and c2, synced to the phone. */
    private suspend fun owned() {
        listOf("c1", "c2").forEach {
            hearth.cards[it] = Card(uuid = it, status = Status.CONFIRMED, name = "Dross Harvester", set = "mh3", number = "250",
                scryfallId = "s1", location = "loc-1", priceEur = 1.36, scannedAt = "2026-12-05T12:00:00")
        }
        hearth.printings += opt
        collection.sync()
    }

    private fun optDraft(status: Status = Status.CONFIRMED) = CardDraft("Opt", opt, status, Finish.NONFOIL, Condition.NM, "en", "")

    @Test fun confirmAllQueuesEveryCardInOneChange() = runTest {
        owned()
        val before = changes
        collection.confirmAll(listOf("c1", "c2"), opt)
        val s = state()
        assertEquals(2, s.waiting)
        assertEquals(before + 1, changes)   // one sync schedule
        assertEquals(listOf("xln", "xln"), listOf("c1", "c2").map { s.card(it)!!.set })
        collection.sync()
        assertEquals("65", hearth.cards.getValue("c2").number)
    }

    @Test fun aNewTradeIsAnEmptyOpenDraft() = runTest {
        val t = collection.newTrade()
        val d = state().draft(t)!!
        assertTrue(d.open && d.isEmpty)
        assertEquals("2026-12-06T09:00:00", d.createdAt)
        assertEquals(0, changes)   // nothing for hearth yet
    }

    @Test fun aTradeCompletesOfflineAndShowsAtOnce() = runTest {
        owned()
        hearth.reachable = false
        val t = collection.newTrade()
        assertTrue(collection.give(t, "c1"))
        collection.addGet(t, optDraft(), 2)
        assertTrue(collection.complete(t))
        val s = state()
        assertNotNull(s.card("c1")!!.goneAt)
        val got = s.cards.filter { it.name == "Opt" }
        assertEquals(2, got.size)
        assertTrue(got.all { it.pending && it.location == "loc-1" && it.priceEur == 0.20 })
        val shown = s.trade(t)!!
        assertTrue(shown.pending)
        assertEquals(listOf("c1"), shown.side(Side.GIVE).map { it.card })
        assertFalse(s.draft(t)!!.open)
        assertEquals(1, s.waiting)
        assertEquals(2, changes)   // the Give side, then the completed Trade
    }

    @Test fun afterSyncTheTradeComesFromHearthAndTheDraftGoes() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.complete(t)
        collection.sync()
        val s = state()
        assertNull(s.draft(t))
        assertFalse(s.trade(t)!!.pending)
        assertNotNull(s.card("c1")!!.goneAt)
    }

    @Test fun aRefusedTradeOpensAgainWithHearthsReason() = runTest {
        owned()
        hearth.refuse = { c -> if (c is Command.CompleteTrade) "Dross Harvester (MH3 #250) is already gone" else null }
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.complete(t)
        collection.sync()
        val s = state()
        val d = s.draft(t)!!
        assertTrue(d.open)
        assertEquals("Dross Harvester (MH3 #250) is already gone", d.refusal)
        assertNull(s.trade(t))
        assertNull(s.card("c1")!!.goneAt)
        assertEquals("Dross Harvester (MH3 #250) is already gone", s.refusals.single().reason)
    }

    @Test fun aCardIsOnOneGiveSideAtATime() = runTest {
        owned()
        val a = collection.newTrade()
        val b = collection.newTrade()
        assertTrue(collection.give(a, "c1"))
        assertFalse(collection.give(b, "c1"))
        assertEquals(a, state().tradeGiving("c1")!!.uuid)
        assertTrue(collection.give(b, "c2"))
    }

    @Test fun aGoneOrUnknownCardCannotBeGiven() = runTest {
        owned()
        collection.markGone("c2")
        val t = collection.newTrade()
        assertFalse(collection.give(t, "c2"))
        assertFalse(collection.give(t, "nope"))
    }

    @Test fun aSentTradeCannotBeEditedOrDeleted() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c1")
        hearth.reachable = false
        collection.complete(t)
        collection.editTrade(t) { it.copy(name = "changed") }
        collection.deleteTrade(t)
        assertEquals("", state().draft(t)!!.name)
        assertFalse(collection.complete(t))
    }

    @Test fun anEmptyTradeDoesNotComplete() = runTest {
        val t = collection.newTrade()
        assertFalse(collection.complete(t))
        assertEquals(0, state().waiting)
    }

    @Test fun anOpenTradeCanBeDeleted() = runTest {
        val t = collection.newTrade()
        collection.deleteTrade(t)
        assertNull(state().draft(t))
    }

    @Test fun aDeletedTradeComesBackWithTheSameContents() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.addGet(t, optDraft(), 2)
        collection.editTrade(t) { it.copy(name = "Erik") }
        val d = state().draft(t)!!
        collection.deleteTrade(t)
        assertNull(state().draft(t))
        collection.restoreTrade(d)
        assertEquals(d, state().draft(t))
        collection.restoreTrade(d.copy(name = "other"))
        assertEquals("Erik", state().draft(t)!!.name)
    }

    @Test fun undoBringsTheGiveSideBack() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.addGet(t, optDraft(), 1)
        collection.complete(t)
        collection.sync()
        collection.undoTrade(t)
        val s = state()
        assertNull(s.trade(t))
        assertNull(s.card("c1")!!.goneAt)
        assertTrue(s.cards.none { it.name == "Opt" })
        collection.sync()
        assertTrue(hearth.trades.isEmpty())
        assertNull(hearth.cards["c1"]!!.goneAt)
    }

    @Test fun scansGoToAnOpenTradeOnly() = runTest {
        owned()
        val t = collection.newTrade()
        collection.setScanTrade(t)
        assertEquals(t, state().scanTrade)
        collection.give(t, "c1")
        hearth.reachable = false
        collection.complete(t)
        assertNull(state().scanTrade)
        collection.setScanTrade(null)
        assertNull(state().scanTrade)
    }

    @Test fun aRefusedTradeIsNotTheScanTargetAgain() = runTest {
        owned()
        hearth.refuse = { c -> if (c is Command.CompleteTrade) "Dross Harvester (MH3 #250) is already gone" else null }
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.setScanTrade(t)
        collection.complete(t)
        collection.sync()
        assertTrue(state().draft(t)!!.open)
        assertNull(state().scanTrade)
    }

    @Test fun addGetOnASentTradeReturnsFalse() = runTest {
        owned()
        val t = collection.newTrade()
        assertTrue(collection.addGet(t, optDraft(), 1))
        collection.give(t, "c1")
        hearth.reachable = false
        collection.complete(t)
        assertFalse(collection.addGet(t, optDraft(), 1))
        assertFalse(collection.addGet("nope", optDraft(), 1))
    }

    @Test fun getEntriesKeepD7() = runTest {
        val t = collection.newTrade()
        collection.addGet(t, optDraft(Status.UNCONFIRMED), 1)
        assertEquals(Status.UNCONFIRMED, state().draft(t)!!.get.single().draft.status)
    }

    @Test fun aTradeUndoneBeforeTheNextPullLeavesNoStuckDraft() = runTest {
        owned()
        hearth.reachable = false
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.addGet(t, optDraft(), 1)
        collection.complete(t)
        collection.undoTrade(t)
        hearth.reachable = true
        collection.sync()
        assertNull(state().draft(t))
        assertNull(state().tradeGiving("c1"))
        assertTrue(collection.give(collection.newTrade(), "c1"))
        assertTrue(hearth.trades.isEmpty())
        assertTrue(state().cards.none { it.name == "Opt" })
    }

    @Test fun deletingARefusedTradeFreesItsCards() = runTest {
        owned()
        hearth.refuse = { c -> if (c is Command.CompleteTrade) "nope" else null }
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.complete(t)
        collection.sync()
        collection.deleteTrade(t)
        assertTrue(collection.give(collection.newTrade(), "c1"))
    }

    @Test fun undoingTheSnackbarReopensTheTradeAsItWas() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.addGet(t, optDraft(), 2)
        collection.editTrade(t) { it.copy(name = "Erik", note = "n", getCashSek = 50) }
        val d = state().draft(t)!!
        collection.complete(t)
        collection.sync()
        collection.reopenTrade(d)
        assertEquals(d, state().draft(t))
        assertNull(state().trade(t))
        collection.sync()
        assertEquals(d, state().draft(t))
        assertTrue(hearth.trades.isEmpty())
        assertTrue(collection.complete(t))
        collection.sync()
        assertEquals(1, hearth.trades.size)
    }

    @Test fun reopeningWritesTheDraftAndTheUndoTogether() = runTest {
        owned()
        val t = collection.newTrade()
        collection.give(t, "c1")
        collection.complete(t)
        collection.sync()
        val d = TradeDraft(uuid = t, createdAt = "2026-12-05T10:00:00", name = "Erik")
        val seen = java.util.Collections.synchronizedList(mutableListOf<Boolean>())
        // every database state a pull could read: the draft is never there without the Undo behind it
        val watcher = launch(Dispatchers.IO) {
            db.dao().tradeDrafts().collect { rows ->
                if (rows.any { it.uuid == t }) {
                    seen += db.dao().unsent(100).any { r -> r.command().let { it is Command.UndoTrade && it.trade == t } }
                }
            }
        }
        collection.reopenTrade(d)
        withContext(Dispatchers.IO) { while (seen.isEmpty()) delay(10) }
        assertTrue(seen.all { it })
        watcher.cancel()
    }

    @Test fun awaitStateWaitsForTheDraftAndGivesUp() = runTest {
        val flow = kotlinx.coroutines.flow.MutableStateFlow(CollectionState())
        assertFalse(flow.awaitState(timeoutMs = 50) { it.draft("x") != null })
        val d = TradeDraft(uuid = "x", createdAt = "2026-12-05T10:00:00")
        val waiter = async { flow.awaitState { it.draft("x") != null } }
        flow.value = CollectionState(drafts = listOf(d))
        assertTrue(waiter.await())
    }

    @Test fun giveWhySaysWhyACardCannotJoin() = runTest {
        owned()
        val a = collection.newTrade()
        val b = collection.newTrade()
        assertNull(collection.giveWhy(a, "c1"))
        assertEquals("Dross Harvester is on another Trade's Give side", collection.giveWhy(b, "c1"))
        assertEquals("a Card is no longer in the Collection", collection.giveWhy(b, "nope"))
    }

    @Test fun restoringADeletedTradeLeavesOutCardsTakenMeanwhile() = runTest {
        owned()
        val a = collection.newTrade()
        collection.give(a, "c1")
        collection.give(a, "c2")
        val d = state().draft(a)!!
        collection.deleteTrade(a)
        val b = collection.newTrade()
        collection.give(b, "c1")
        val why = collection.restoreTrade(d)
        assertEquals(listOf("Dross Harvester is on another Trade's Give side"), why)
        assertEquals(listOf("c2"), state().draft(a)!!.give)
        assertEquals(listOf("c1"), state().draft(b)!!.give)
    }
}
