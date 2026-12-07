package io.lldab.ossuary.ui.trades

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import io.lldab.ossuary.ui.Hairline
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.TermButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.awaitState
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.tappable
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

/** Open and completed Trades. */
@Composable
fun TradesScreen(container: AppContainer, onOpen: (String) -> Unit, onScanList: () -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    val rows = tradeRows(state)
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        var opening by remember { mutableStateOf(false) }
        Row {
            TermButton("New Trade", {
                opening = true
                scope.launch {
                    try {
                        val id = container.collection.newTrade()
                        container.state.awaitState { it.draft(id) != null }
                        onOpen(id)
                    } finally { opening = false }
                }
            }, enabled = !opening)
            TermButton("scan list ›", onScanList)
        }
        if (rows.isEmpty()) Text("No Trades yet.", Modifier.padding(12.dp), color = OnSurfaceMuted)
        LazyColumn {
            items(rows, key = { it.uuid }) { r ->
                Column(Modifier.fillMaxWidth().tappable { onOpen(r.uuid) }) {
                    OneLine(r.label, style = MaterialTheme.typography.bodyMedium)
                    Amount(r.difference, style = MaterialTheme.typography.bodySmall, softWrap = false, maxLines = 1)
                    OneLine(r.detail, style = MaterialTheme.typography.labelSmall, color = if (r.old) MaterialTheme.colorScheme.primary else OnSurfaceMuted)
                }
                Hairline()
            }
        }
    }
}
