package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.Board
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckLine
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DecksTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OssuaryDb::class.java)
        .allowMainThreadQueries().build()
    private val hearth = FakeHearth()
    private var ids = 0
    private val collection by lazy {
        CardCollection(db, hearth, File(tmp.root, "catalog.txt"), clock = { "2026-12-06T09:00:00" }, newId = { "id-${++ids}" })
    }

    @After fun close() = db.close()

    private suspend fun state() = collection.state.first()

    @Test fun anOfflinePastedDeckShowsAtOnce() = runTest {
        hearth.reachable = false
        val uuid = collection.addDeck("Zevlor", Deck.PASTED, null, false, listOf(DeckLine("Sol Ring")))
        val d = state().deck(uuid)!!
        assertTrue(d.pending)
        assertEquals("Zevlor", d.name)
        assertEquals(listOf(DeckLine("Sol Ring")), d.cards)
        assertEquals(1, state().waiting)
    }

    @Test fun anArchidektDeckIsNamedByItsIdUntilHearthReadsIt() = runTest {
        hearth.reachable = false
        val uuid = collection.addDeck(" ", "archidekt:28713714", null, false)
        assertEquals("Archidekt 28713714", state().deck(uuid)!!.name)
        hearth.reachable = true
        assertEquals(HearthStatus.OK, collection.sync())
        val d = state().deck(uuid)!!
        assertFalse(d.pending)
        assertEquals("Mind Powers", d.name)
        assertEquals(listOf("Sol Ring", "Mohiam, Imperial Truthsayer"), d.cards.map { it.name })
        assertNull((hearth.batches.single().single() as Command.AddDeck).deck.name)   // a blank name is not sent
    }

    @Test fun settingsRefreshAndDelete() = runTest {
        val uuid = collection.addDeck(null, "archidekt:28713714", null, false)
        collection.sync()
        hearth.reachable = false
        collection.setDeck(uuid, " Mohiam ", "loc-1", true)
        collection.refreshDeck(uuid)
        val d = state().deck(uuid)!!
        assertEquals(Triple("Mohiam", "loc-1", true), Triple(d.name, d.location, d.basicLands))
        assertTrue(d.pending)
        collection.deleteDeck(uuid)
        assertNull(state().deck(uuid))
        hearth.reachable = true
        collection.sync()
        assertNull(state().deck(uuid))
        assertTrue(hearth.decks.isEmpty())
    }

    @Test fun aRefusedDeckIsListedInReview() = runTest {
        hearth.refuse = { if (it is Command.AddDeck) "bad source 'x'" else null }
        collection.addDeck("X", "x", null, false)
        collection.sync()
        assertTrue(state().decks.isEmpty())
        assertEquals("New Deck X", state().refusals.single().summary)
        assertEquals("bad source 'x'", state().refusals.single().reason)
    }

    @Test fun decksStayWhenHearthIsAway() = runTest {
        val uuid = collection.addDeck(null, "archidekt:28713714", null, false)
        collection.sync()
        hearth.reachable = false
        assertEquals(HearthStatus.UNREACHABLE, collection.sync())
        assertEquals("Mind Powers", state().deck(uuid)!!.name)
    }

    @Test fun aBlankNameIsNotSent() = runTest {
        val uuid = collection.addDeck("Mohiam", "archidekt:28713714", null, false)
        collection.sync()
        assertFalse(collection.setDeck(uuid, "   ", null, true))
        assertEquals(0, state().waiting)
        assertEquals("Mohiam", state().deck(uuid)!!.name)
        assertTrue(collection.setDeck(uuid, " Mind ", null, true))
        assertEquals(1, state().waiting)
    }

    @Test fun restoreDeckKeepsTheUuidAndSendsCardsOnlyForPastedDecks() = runTest {
        val lines = listOf(DeckLine("Sol Ring", 1, Board.MAIN), DeckLine("Mohiam, Imperial Truthsayer", 1, Board.COMMANDER))
        val pasted = collection.addDeck("Pile", Deck.PASTED, null, false, lines)
        val linked = collection.addDeck("Mohiam", "archidekt:28713714", "loc-1", true)
        collection.sync()
        val pastedDeck = state().deck(pasted)!!
        val linkedDeck = state().deck(linked)!!
        collection.deleteDeck(pasted)
        collection.deleteDeck(linked)
        hearth.reachable = false
        collection.restoreDeck(pastedDeck)
        collection.restoreDeck(linkedDeck)
        hearth.reachable = true
        hearth.batches.clear()
        collection.sync()
        val adds = hearth.batches.flatten().filterIsInstance<Command.AddDeck>().associateBy { it.deck.uuid }
        assertEquals(lines, adds[pasted]!!.deck.cards)
        assertEquals(emptyList<DeckLine>(), adds[linked]!!.deck.cards)
        assertEquals(Triple("Mohiam", "loc-1", true), adds[linked]!!.deck.let { Triple(it.name, it.location, it.basicLands) })
        assertEquals(Deck.PASTED, adds[pasted]!!.deck.source)
    }
}
