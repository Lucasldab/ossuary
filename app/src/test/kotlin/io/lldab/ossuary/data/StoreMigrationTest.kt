package io.lldab.ossuary.data

import androidx.room.testing.MigrationTestHelper
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StoreMigrationTest {
    @get:Rule val helper = MigrationTestHelper(InstrumentationRegistry.getInstrumentation(), OssuaryDb::class.java)

    @Test fun version1KeepsTheOutboxAndGainsTradeDrafts() {
        helper.createDatabase("m.db", 1).use { db ->
            db.execSQL("INSERT INTO outbox (id, json, hint, summary, at, sent) VALUES ('k1', '{}', NULL, 'Add 1× Opt', '2026-12-05T10:00:00', 0)")
        }
        helper.runMigrationsAndValidate("m.db", 2, true).use { db ->
            db.query("SELECT id, hints FROM outbox").use { c ->
                assertTrue(c.moveToFirst())
                assertEquals("k1", c.getString(0))
                assertTrue(c.isNull(1))
            }
            db.query("SELECT count(*) FROM trade_drafts").use { c -> c.moveToFirst(); assertEquals(0, c.getInt(0)) }
        }
    }
}
