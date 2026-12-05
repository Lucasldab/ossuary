package io.lldab.ossuary.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.Command
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), OssuaryDb::class.java)
        .allowMainThreadQueries().build()
    private val dao = db.dao()

    @After fun close() = db.close()

    private fun row(id: String) = OutboxRow.of(Command.Gone(id, "c1"), null, "Gone $id", "2026-12-06T09:00:00")

    @Test fun outboxKeepsOrderAndSentRowsWaitForTheSnapshot() = runTest {
        dao.enqueue(listOf(row("a"), row("b"), row("c")))
        assertEquals(listOf("a", "b"), dao.unsent(2).map { it.id })
        dao.markSent(listOf("a"))
        assertEquals(listOf("b", "c"), dao.unsent(10).map { it.id })
        assertEquals(listOf("a", "b", "c"), dao.outbox().first().map { it.id })
        dao.deleteSent()
        assertEquals(listOf("b", "c"), dao.outbox().first().map { it.id })
        assertEquals(Command.Gone("b", "c1"), dao.outbox().first().first().command())
    }

    @Test fun snapshotAndKv() = runTest {
        assertNull(dao.snapshot().first())
        dao.putSnapshot(SnapshotRow(json = "{}"))
        dao.putSnapshot(SnapshotRow(json = """{"cards":[]}"""))
        assertEquals("""{"cards":[]}""", dao.snapshot().first())
        dao.put(KvRow("catalog_version", "v1"))
        assertEquals("v1", dao.get("catalog_version"))
    }

    @Test fun refusals() = runTest {
        dao.refuse(RefusalRow("k1", "c1", "Gone Opt", "card c1 is gone", "2026-12-06T09:00:00"))
        assertEquals("card c1 is gone", dao.refusals().first().single().reason)
        dao.dismiss("k1")
        assertEquals(0, dao.refusals().first().size)
    }
}
