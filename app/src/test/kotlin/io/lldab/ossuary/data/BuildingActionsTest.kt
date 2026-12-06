package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckLine
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Status
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BuildingActionsTest {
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
    private suspend fun outbox() = db.dao().outbox().first().map { it.command() }
    private suspend fun rows() = db.dao().outbox().first()
    private fun card(uuid: String, name: String, location: String, price: Double? = null) =
        Card(uuid, Status.CONFIRMED, name = name, location = location, priceEur = price, scannedAt = "2026-12-01T00:00:00")

    /** Binder holds two Sol Rings and a Mana Crypt; Zevlor has a box "zbox" with a Sol Ring; Mind has no box. */
    private suspend fun seed(deckBox: String? = null) {
        hearth.locations += Location("binder", "Binder")
        hearth.locations += Location("zbox", "Deck: Zevlor")
        hearth.locations += Location("mbox", "Mind box")
        listOf(card("r1", "Sol Ring", "binder", 2.0), card("r2", "Sol Ring", "binder", 1.0), card("mc", "Mana Crypt", "binder", 50.0),
            card("zr", "Sol Ring", "zbox", 3.0)).forEach { hearth.cards[it.uuid] = it }
        hearth.decks["z"] = Deck("z", "Zevlor", Deck.PASTED, "zbox", cards = listOf(DeckLine("Sol Ring")))
        hearth.decks["m"] = Deck("m", "Mind", Deck.PASTED, deckBox,
            cards = listOf(DeckLine("Sol Ring"), DeckLine("Mana Crypt")))
        collection.sync()
        hearth.reachable = false
    }

    @Test fun startBuildingCreatesTheBoxAndSetsItInOneEnqueue() = runTest {
        seed()
        val box = collection.startBuilding("m")!!
        val cmds = outbox()
        assertEquals(2, cmds.size)
        val add = cmds[0] as Command.AddLocation
        assertEquals(Location(box, "Deck: Mind"), add.location)
        assertEquals(Command.SetDeck(cmds[1].id, "m", "Mind", box, false), cmds[1])
        assertEquals(1, rows().map { it.summary }.distinct().size)
        assertEquals("Build Mind", rows().first().summary)
        assertEquals(box, state().deck("m")!!.location)
        assertEquals("Deck: Mind", state().locationName(box))
    }

    @Test fun startBuildingKeepsTheBasicLandSetting() = runTest {
        seed()
        hearth.decks["m"] = hearth.decks.getValue("m").copy(basicLands = true)
        collection.sync(); hearth.reachable = true; collection.sync(); hearth.reachable = false
        collection.startBuilding("m")
        assertEquals(true, outbox().filterIsInstance<Command.SetDeck>().single().basicLands)
    }

    @Test fun startBuildingReusesALocationNamedExactly() = runTest {
        seed()
        hearth.locations += Location("old", "Deck: Mind")
        hearth.reachable = true; collection.sync(); hearth.reachable = false
        assertEquals("old", collection.startBuilding("m"))
        val cmds = outbox()
        assertEquals(1, cmds.size)
        assertEquals(Command.SetDeck(cmds[0].id, "m", "Mind", "old", false), cmds[0])
    }

    @Test fun startBuildingWithABoxEnqueuesNothing() = runTest {
        seed(deckBox = "mbox")
        assertEquals("mbox", collection.startBuilding("m"))
        assertEquals(0, outbox().size)
    }

    @Test fun startBuildingUnknownDeckIsNull() = runTest {
        seed()
        assertNull(collection.startBuilding("nope"))
        assertEquals(0, outbox().size)
    }

    @Test fun moveInTakesTheCheapestCopy() = runTest {
        seed(deckBox = "mbox")
        val m = collection.moveIn("m", "Sol Ring")!!
        assertEquals(listOf("r2" to "binder"), m.moves)
        val cmds = outbox()
        assertEquals(1, cmds.size)
        assertEquals(Command.Move(cmds[0].id, "r2", "mbox"), cmds[0])
        assertEquals("Move 1× Sol Ring to Mind", rows().single().summary)
        assertEquals("mbox", state().card("r2")!!.location)
        assertEquals("binder", state().card("r2")!!.cameFrom)
    }

    @Test fun moveInNothingToMoveOrNoBoxIsNull() = runTest {
        seed(deckBox = "mbox")
        assertNull(collection.moveIn("m", "Black Lotus"))
        assertNull(collection.moveIn("z-none", "Sol Ring"))
        assertEquals(0, outbox().size)
    }

    @Test fun offlineStartThenMoveInShowsTheNewBoxAndCameFrom() = runTest {
        seed()
        val box = collection.startBuilding("m")!!
        val m = collection.moveIn("m", "Mana Crypt")!!
        assertEquals(listOf("mc" to "binder"), m.moves)
        val c = state().card("mc")!!
        assertEquals(box, c.location)
        assertEquals("binder", c.cameFrom)
    }

    @Test fun moveAllInMovesWhatEveryLineNeedsInOneEnqueue() = runTest {
        seed(deckBox = "mbox")
        val m = collection.moveAllIn("m")!!
        assertEquals(setOf("r2" to "binder", "mc" to "binder"), m.moves.toSet())
        val cmds = outbox()
        assertEquals(2, cmds.size)
        assertEquals(setOf("r2", "mc"), cmds.filterIsInstance<Command.Move>().map { it.card }.toSet())
        assertEquals(1, rows().map { it.summary }.distinct().size)
        assertEquals("Move 2 Cards to Mind", rows().first().summary)
        assertEquals("mbox", state().card("r2")!!.location)
        assertEquals("zbox", state().card("zr")!!.location)   // never from another Deck's box
    }

    @Test fun moveAllInWithNothingToMoveIsNull() = runTest {
        seed(deckBox = "mbox")
        collection.moveAllIn("m")
        val before = outbox().size
        assertNull(collection.moveAllIn("m"))
        assertEquals(before, outbox().size)
    }

    @Test fun undoMovesRestoresEveryLocation() = runTest {
        seed(deckBox = "mbox")
        val m = collection.moveAllIn("m")!!
        collection.undoMoves(m)
        assertEquals("binder", state().card("r2")!!.location)
        assertEquals("binder", state().card("mc")!!.location)
        assertNull(state().card("mc")!!.cameFrom)
        // one enqueue for the undo
        assertEquals(2, rows().map { it.summary }.distinct().size)
    }

    @Test fun takeFromAnotherDecksBox() = runTest {
        seed(deckBox = "mbox")
        val m = collection.takeFrom("m", "Sol Ring", "zbox")!!
        assertEquals(listOf("zr" to "zbox"), m.moves)
        val cmds = outbox()
        assertEquals(Command.Move(cmds.single().id, "zr", "mbox"), cmds.single())
        assertEquals("mbox", state().card("zr")!!.location)
    }

    @Test fun takeFromBoxToBoxKeepsCameFromNotTheOtherBox() = runTest {
        hearth.locations += Location("binder", "Binder")
        hearth.locations += Location("zbox", "Deck: Zevlor")
        hearth.locations += Location("mbox", "Mind box")
        hearth.cards["a"] = card("a", "Sol Ring", "binder")
        hearth.decks["z"] = Deck("z", "Zevlor", Deck.PASTED, "zbox")
        hearth.decks["m"] = Deck("m", "Mind", Deck.PASTED, "mbox")
        collection.sync(); hearth.reachable = false
        collection.moveIn("z", "Sol Ring")
        assertEquals("binder", state().card("a")!!.cameFrom)
        collection.takeFrom("m", "Sol Ring", "zbox")
        val c = state().card("a")!!
        assertEquals("mbox", c.location)
        assertEquals("binder", c.cameFrom)
    }

    @Test fun takeOutSendsCardsBackWhereTheyCameFrom() = runTest {
        seed(deckBox = "mbox")
        collection.moveIn("m", "Mana Crypt")
        val m = collection.takeOut(listOf("mc", "zr"))!!
        assertEquals(setOf("mc" to "mbox", "zr" to "zbox"), m.moves.toSet())
        val last = outbox().filterIsInstance<Command.Move>().filter { it.card in setOf("mc", "zr") }.takeLast(2)
        assertEquals("binder", last.single { it.card == "mc" }.location)
        assertEquals(state().defaultLocation, last.single { it.card == "zr" }.location)   // no cameFrom: the Scan Location
        assertEquals("binder", state().card("mc")!!.location)
        collection.undoMoves(m)
        assertEquals("mbox", state().card("mc")!!.location)
        assertEquals("zbox", state().card("zr")!!.location)
    }

    @Test fun takeOutOfNothingIsNull() = runTest {
        seed(deckBox = "mbox")
        assertNull(collection.takeOut(emptyList()))
    }

    @Test fun takeOutGoesToTheFirstNonBoxLocationWhenScanIsABox() = runTest {
        seed(deckBox = "mbox")
        collection.setDefaultLocation("zbox")
        val m = collection.takeOut(listOf("zr"))!!
        assertEquals(listOf("zr" to "zbox"), m.moves)
        assertEquals("binder", state().card("zr")!!.location)
    }

    @Test fun takeOutIsNullWhenEveryLocationIsABox() = runTest {
        hearth.locations.clear()
        hearth.locations += Location("zbox", "Deck: Zevlor")
        hearth.cards["zr"] = card("zr", "Sol Ring", "zbox")
        hearth.decks["z"] = Deck("z", "Zevlor", Deck.PASTED, "zbox", cards = listOf(DeckLine("Opt")))
        collection.sync(); hearth.reachable = false
        collection.setDefaultLocation("zbox")
        assertNull(collection.takeOut(listOf("zr")))
        assertEquals(0, outbox().size)
    }

    @Test fun doubleStartBuildingEnqueuesOnce() = runTest {
        seed()
        val both = listOf(async { collection.startBuilding("m") }, async { collection.startBuilding("m") }).awaitAll()
        assertEquals(1, both.toSet().size)
        assertEquals(1, outbox().filterIsInstance<Command.AddLocation>().size)
        assertEquals(1, outbox().filterIsInstance<Command.SetDeck>().size)
    }
}
