package io.lldab.ossuary.ui.settings

import io.lldab.ossuary.ui.TermButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.HearthStatus
import io.lldab.ossuary.data.HttpHearth
import io.lldab.ossuary.data.Urls
import io.lldab.ossuary.data.cleanToken
import io.lldab.ossuary.ui.TextToggle
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.ui.theme.ErrorRed
import io.lldab.ossuary.ui.waitingText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
fun SettingsScreen(container: AppContainer) {
    val settings by container.settings.collectAsState()
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var server by remember(settings.serverUrl) { mutableStateOf(settings.serverUrl) }
    var token by remember { mutableStateOf("") }
    var problem by remember { mutableStateOf<String?>(null) }

    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("hearth", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(server, { server = it }, label = { Text("Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            token, { token = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text(if (settings.configured) "Token (set; type to replace)" else "Token") },
            visualTransformation = PasswordVisualTransformation(),
        )
        problem?.let { Text(it, color = ErrorRed) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TermButton("Save", primary = true, onClick = {
                val url = Urls.normaliseServer(server)
                if (url == null) {
                    problem = "Not an http(s) address"
                } else {
                    problem = null
                    val newToken = token.takeIf { it.isNotBlank() }?.let(::cleanToken)
                    scope.launch {
                        container.settingsStore.setServer(url)
                        if (newToken != null) container.settingsStore.setToken(newToken)
                        token = ""
                        // hearth reads settings through a StateFlow: sync once it has the new ones
                        withTimeoutOrNull(2_000) {
                            container.settings.first { it.serverUrl == url && (newToken == null || it.token == newToken) }
                        }
                        container.collection.sync()
                    }
                }
            })
            TermButton("Sync now", { scope.launch { container.collection.sync() } })
        }
        Text(
            when (state.hearth) {
                HearthStatus.OK -> "Connected"
                HearthStatus.UNREACHABLE -> "hearth unreachable"
                HearthStatus.UNAUTHORIZED -> "The token is wrong: hearth refused it"
                HearthStatus.UNKNOWN -> "Not synced yet"
                HearthStatus.NO_ADDRESS -> HttpHearth.NO_ADDRESS
            },
            color = if (state.hearth == HearthStatus.UNAUTHORIZED || state.hearth == HearthStatus.NO_ADDRESS) ErrorRed else MaterialTheme.colorScheme.onBackground,
        )
        Text("${waitingText(state.waiting)} · ${counted(state.owned.size, "Card")}", style = MaterialTheme.typography.bodySmall)
        TextToggle(digitalLabel(state.digital), state.digital, { scope.launch { container.collection.setDigital(!state.digital); container.collection.sync() } })
        Text("Magic Online and Arena-only printings, and Alchemy cards", style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
    }
}

fun digitalLabel(on: Boolean) = "digital printings: " + if (on) "on" else "off"
