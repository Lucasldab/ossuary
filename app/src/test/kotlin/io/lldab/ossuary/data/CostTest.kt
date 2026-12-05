package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.CardDraft
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.Currency
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Paid
import io.lldab.ossuary.domain.Prices
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.Typed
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
class CostTest {
    @get:Rule val tmp = TemporaryFolder()

    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OssuaryDb::class.java)
        .allowMainThreadQueries().build()
    private val hearth = FakeHearth()
    private var ids = 0
    private val collection by lazy {
        CardCollection(db, hearth, File(tmp.root, "catalog.txt"), clock = { "2026-12-06T09:00:00" }, newId = { "id-${++ids}" })
    }
    private val mh3 = Printing("s1", "Dross Harvester", "mh3", "Modern Horizons 3", "250", prices = Prices(eur = "1.36"))
    private val clb = Printing("s2", "Dross Harvester", "clb", "Battle for Baldur's Gate", "750", prices = Prices(eur = "0.30"))

    @After fun close() = db.close()

    private suspend fun state() = collection.state.first()

    private fun draft(p: Printing, paid: Typed? = null, lot: String? = null) =
        CardDraft("Dross Harvester", p, Status.CONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-1", paid = paid, lot = lot)

    @Test fun aPaidCardSendsItsDayAndShowsItsCost() = runTest {
        hearth.printings += mh3
        collection.sync()   // hearth's rates: 1 EUR = 11.236 SEK
        val (uuid) = collection.add(draft(mh3, Typed(112.36, Currency.SEK)), 1)
        assertEquals(10.0, state().card(uuid)!!.costEur!!, 0.0)
        collection.sync()
        val sent = hearth.batches.flatten().filterIsInstance<Command.Add>().single()
        assertEquals(Paid(112.36, Currency.SEK, "2026-12-06"), sent.card.cost)
        val c = state().card(uuid)!!
        assertEquals(CostSource.BOUGHT, c.costSource)
        assertEquals(10.0, c.costEur!!, 0.0)
    }

    @Test fun aLotGathersCardsUntilItCloses() = runTest {
        hearth.printings += listOf(mh3, clb)
        collection.sync()
        val lot = collection.openLot(" Play Booster ", Typed(65.0, Currency.SEK))!!
        assertNull(collection.openLot("Another", Typed(1.0, Currency.EUR)))   // one open Lot at a time
        assertEquals("Play Booster", state().openLot!!.label)
        val (a) = collection.add(draft(mh3, lot = lot), 1)
        val (b) = collection.add(draft(clb, lot = lot), 1)
        assertEquals(2, state().lotSize(lot))
        collection.closeLot(lot)
        assertNull(state().openLot)
        // 65 kr = EUR 5.78, split by 1.36 and 0.30
        assertEquals(listOf(4.74, 1.04), listOf(a, b).map { state().card(it)!!.costEur })
        collection.sync()
        assertEquals(listOf(4.74, 1.04), listOf(a, b).map { state().card(it)!!.costEur })
        assertEquals(listOf(CostSource.LOT, CostSource.LOT), listOf(a, b).map { state().card(it)!!.costSource })
    }

    @Test fun aCostLaterClearedAndASalePrice() = runTest {
        hearth.printings += mh3
        collection.sync()
        val (uuid) = collection.add(draft(mh3), 1)
        collection.setCost(uuid, Typed(2.5, Currency.EUR))
        assertEquals(2.5, state().card(uuid)!!.costEur!!, 0.0)
        collection.setCost(uuid, null)
        assertEquals(CostSource.UNKNOWN, state().card(uuid)!!.costSource)
        collection.markGone(uuid, Typed(60.0, Currency.SEK))
        collection.sync()
        val c = state().card(uuid)!!
        assertEquals(5.34, c.soldEur!!, 0.0)
        assertEquals(CostSource.UNKNOWN, c.costSource)
    }
}
