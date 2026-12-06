package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Status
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
class MoveCardsTest {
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
    private fun card(uuid: String, name: String, location: String) =
        Card(uuid, Status.CONFIRMED, name = name, location = location, scannedAt = "2026-12-01T00:00:00")

    /** Binder holds two Sol Rings, Shoebox an Opt, Box a Mana Crypt. */
    private suspend fun seed() {
        hearth.locations += Location("binder", "Binder")
        hearth.locations += Location("shoebox", "Shoebox")
        hearth.locations += Location("box", "Box")
        listOf(card("r1", "Sol Ring", "binder"), card("r2", "Sol Ring", "binder"), card("o", "Opt", "shoebox"),
            card("mc", "Mana Crypt", "box")).forEach { hearth.cards[it.uuid] = it }
        collection.sync()
        hearth.reachable = false
    }

    @Test fun movesEveryCardInOneEnqueue() = runTest {
        seed()
        val m = collection.moveCards(listOf("r1", "r2", "o"), "box")!!
        assertEquals(setOf("r1" to "binder", "r2" to "binder", "o" to "shoebox"), m.moves.toSet())
        val cmds = outbox()
        assertEquals(3, cmds.size)
        assertEquals(setOf("r1", "r2", "o"), cmds.map { (it as Command.Move).card }.toSet())
        assertEquals(setOf("box"), cmds.map { (it as Command.Move).location }.toSet())
        assertEquals(listOf("Move 3 Cards to Box"), rows().map { it.summary }.distinct())
        assertEquals("box", state().card("o")!!.location)
    }

    @Test fun oneCardSaysItsName() = runTest {
        seed()
        collection.moveCards(listOf("o"), "box")
        assertEquals("Move 1× Opt to Box", rows().single().summary)
    }

    @Test fun skipsCardsAlreadyThereAndUnknownOnes() = runTest {
        seed()
        val m = collection.moveCards(listOf("r1", "mc", "nope"), "box")!!
        assertEquals(listOf("r1" to "binder"), m.moves)
        assertEquals(listOf("r1"), outbox().map { (it as Command.Move).card })
    }

    @Test fun skipsGoneCards() = runTest {
        seed()
        collection.markGone("o")
        val before = outbox().size
        assertNull(collection.moveCards(listOf("o"), "box"))
        assertEquals(before, outbox().size)
    }

    @Test fun nullWhenNothingMoves() = runTest {
        seed()
        assertNull(collection.moveCards(listOf("mc"), "box"))
        assertNull(collection.moveCards(emptyList(), "box"))
        assertEquals(0, outbox().size)
    }

    @Test fun undoPutsEachCardBack() = runTest {
        seed()
        val m = collection.moveCards(listOf("r1", "o", "mc"), "box")!!
        collection.undoMoves(m)
        assertEquals("binder", state().card("r1")!!.location)
        assertEquals("shoebox", state().card("o")!!.location)
        assertEquals("box", state().card("mc")!!.location)
        assertEquals(2, rows().map { it.summary }.distinct().size)
    }
}
