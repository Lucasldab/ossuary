package io.lldab.ossuary.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking
import java.io.File

class AppContainer(context: Context, scope: CoroutineScope) {
    private val app = context.applicationContext
    val settingsStore = SettingsStore(app)

    // Interceptors read settings synchronously: one blocking read of a small
    // preferences file at start-up, so the first request already has the token.
    val settings: StateFlow<AppSettings> = settingsStore.settings.stateIn(
        scope, SharingStarted.Eagerly, runBlocking { settingsStore.current() },
    )

    val http = buildHttpClient { settings.value }
    private val hearth = HttpHearth(http) { settings.value }
    private val db = OssuaryDb.open(app)

    val collection = CardCollection(db, hearth, File(app.filesDir, "catalog.txt"), onChange = { SyncWorker.schedule(app) })
    val state: StateFlow<CollectionState> = collection.state.stateIn(scope, SharingStarted.Eagerly, CollectionState())

    fun imageUrl(scryfallId: String): String = Urls.resolve(settings.value.serverUrl, "/api/image/$scryfallId")
    fun cropUrl(cardUuid: String): String = Urls.resolve(settings.value.serverUrl, "/api/crop/$cardUuid")
}
