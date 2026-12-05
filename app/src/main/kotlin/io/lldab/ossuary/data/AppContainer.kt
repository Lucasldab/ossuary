package io.lldab.ossuary.data

import android.content.Context
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.ListKind
import io.lldab.ossuary.domain.ListView
import io.lldab.ossuary.domain.PriceDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import java.io.File

class AppContainer(context: Context, scope: CoroutineScope) {
    private val app = context.applicationContext
    val settingsStore = SettingsStore(app)

    // Interceptors read settings synchronously: one blocking read of a small
    // preferences file at start-up, so the first request already has the token.
    val settings: StateFlow<AppSettings> = settingsStore.settings.held(scope)
    // Screens read these from their first frame: a stored grid or a hidden Lot line never flashes the default.
    val views: StateFlow<Map<ListKind, ListView>> = settingsStore.views.held(scope)
    val lotLine: StateFlow<Boolean> = settingsStore.lotLine.held(scope)

    val http = buildHttpClient { settings.value }
    private val hearth = HttpHearth(http) { settings.value }
    private val db = OssuaryDb.open(app)

    val collection = CardCollection(db, hearth, File(app.filesDir, "catalog.txt"), onChange = { SyncWorker.schedule(app) })
    val state: StateFlow<CollectionState> = collection.state.stateIn(scope, SharingStarted.Eagerly, CollectionState())

    fun imageUrl(scryfallId: String, small: Boolean = false): String =
        Urls.resolve(settings.value.serverUrl, "/api/image/$scryfallId" + if (small) "?size=small" else "")
    fun cropUrl(cardUuid: String): String = Urls.resolve(settings.value.serverUrl, "/api/crop/$cardUuid")

    /** The picture of [c]: its Printing, else its crop; null when it has neither. */
    fun cardImage(c: Card, small: Boolean): String? =
        c.scryfallId?.let { imageUrl(it, small) } ?: c.uuid.takeIf { c.hasCrop }?.let { cropUrl(it) }

    /** The last year of one Card's Price, or null when hearth cannot say. */
    suspend fun priceHistory(scryfallId: String, finish: Finish): List<PriceDay>? =
        runCatching { hearth.prices(scryfallId, finish, 365) }.getOrNull()
}
