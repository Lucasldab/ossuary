package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.ui.Hairline
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.TermButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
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
fun TradesScreen(container: AppContainer, onOpen: (String) -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    val rows = tradeRows(state)
    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        TermButton("New Trade", {
            scope.launch {
                val id = container.collection.newTrade()
                container.state.awaitState { it.draft(id) != null }
                onOpen(id)
            }
        })
        if (rows.isEmpty()) Text("No Trades yet.", Modifier.padding(12.dp), color = OnSurfaceMuted)
        LazyColumn {
            items(rows, key = { it.uuid }) { r ->
                Row(Modifier.tappable { onOpen(r.uuid) }, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f)) {
                        OneLine(r.label, style = MaterialTheme.typography.bodyMedium)
                        OneLine(r.detail, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
                    }
                    Amount(r.difference, Modifier.padding(start = 8.dp), MaterialTheme.typography.bodySmall)
                }
                Hairline()
            }
        }
    }
}
