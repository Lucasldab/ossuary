package io.lldab.ossuary.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.lldab.ossuary.BuildConfig
import io.lldab.ossuary.domain.ListKind
import io.lldab.ossuary.domain.ListView
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.runBlocking

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Where hearth is and the token for it. The verify build ships its throwaway token. */
data class AppSettings(
    val serverUrl: String = Urls.DEFAULT_SERVER,
    val token: String = BuildConfig.DEFAULT_TOKEN,
) {
    val configured: Boolean get() = token.isNotBlank()
}

class SettingsStore(context: Context) {
    private val store = context.applicationContext.settingsStore

    private object Keys {
        val server = stringPreferencesKey("server_url")
        val token = stringPreferencesKey("token")
        val lotLine = booleanPreferencesKey("lot_line")
    }

    val settings: Flow<AppSettings> = store.data.map { p ->
        AppSettings(
            serverUrl = p[Keys.server] ?: Urls.DEFAULT_SERVER,
            token = p[Keys.token] ?: BuildConfig.DEFAULT_TOKEN,
        )
    }

    /** How each list shows Card art; [ListView.OFF] until picked. */
    val views: Flow<Map<ListKind, ListView>> = store.data.map(::viewsOf)
    suspend fun setView(kind: ListKind, v: ListView) = store.edit { it[stringPreferencesKey(kind.key)] = v.label }

    /** Whether a Card shows its Lot line; on until switched off. */
    val lotLine: Flow<Boolean> = store.data.map { it[Keys.lotLine] ?: true }
    suspend fun setLotLine(on: Boolean) = store.edit { it[Keys.lotLine] = on }

    suspend fun current(): AppSettings = settings.first()
    suspend fun setServer(url: String) = store.edit { it[Keys.server] = url }
    suspend fun setToken(token: String) = store.edit { it[Keys.token] = cleanToken(token) }
}

/** Every list's view in [p]; unknown or missing: [ListView.OFF]. */
fun viewsOf(p: Preferences): Map<ListKind, ListView> =
    ListKind.values().associateWith { ListView.parse(p[stringPreferencesKey(it.key)]) }

/**
 * [this] held for the app's life, its first value read now (blocking, a small preferences file),
 * so no screen draws a default first and every screen collects the same StateFlow.
 */
fun <T> Flow<T>.held(scope: CoroutineScope): StateFlow<T> = stateIn(scope, SharingStarted.Eagerly, runBlocking { first() })

/** Only printable ASCII without spaces can go in an HTTP header. */
fun cleanToken(s: String): String = s.filter { it.code in 33..126 }
