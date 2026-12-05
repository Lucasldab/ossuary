package io.lldab.ossuary.data

import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import io.lldab.ossuary.domain.ListKind
import io.lldab.ossuary.domain.ListView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SettingsTest {
    @Test fun cleanTokenKeepsPrintableAsciiOnly() {
        assertEquals("abcd", cleanToken(" ab\ncdé "))
    }

    @Test fun viewsOfGivesEveryKindOffUntilPicked() {
        val p = mutablePreferencesOf(stringPreferencesKey(ListKind.DECKS.key) to "grid", stringPreferencesKey(ListKind.TRADES.key) to "junk")
        assertEquals(mapOf(ListKind.COLLECTION to ListView.OFF, ListKind.DECKS to ListView.GRID, ListKind.TRADES to ListView.OFF), viewsOf(p))
    }

    // One test for the store: the DataStore delegate is one per process.
    @Test fun heldSettingsHaveTheStoredValueAtOnceAndFollowChanges(): Unit = runBlocking {
        val store = SettingsStore(ApplicationProvider.getApplicationContext())
        store.setView(ListKind.DECKS, ListView.GRID)
        store.setLotLine(false)
        val scope = CoroutineScope(Job())
        try {
            val views = store.views.held(scope)
            val lot = store.lotLine.held(scope)
            // no frame with the defaults: the first value is the stored one
            assertEquals(ListView.GRID, views.value[ListKind.DECKS])
            assertEquals(ListView.OFF, views.value[ListKind.COLLECTION])
            assertFalse(lot.value)
            store.setView(ListKind.COLLECTION, ListView.ROWS)
            store.setLotLine(true)
            withTimeout(5_000) {
                views.first { it[ListKind.COLLECTION] == ListView.ROWS }
                lot.first { it }
            }
        } finally {
            scope.cancel()
        }
    }
}
