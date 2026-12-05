package io.lldab.ossuary.ui.collection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.LocationMenu
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.NewLocationDialog
import io.lldab.ossuary.ui.tappable
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

@Composable
fun CollectionScreen(container: AppContainer) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf<String?>(null) }
    // A Card, not a group key: changing a Card's Finish or condition changes its group, and the detail stays on it.
    var openUuid by rememberSaveable { mutableStateOf<String?>(null) }
    var newLocation by remember { mutableStateOf(false) }

    val rows = groups(state.cards, query, location)
    val open = openUuid?.let { groupContaining(state.cards, query, location, it) }
    // The Card is gone (Marked Gone, discarded, unknown): no stale uuid stays saved.
    LaunchedEffect(openUuid, open == null) { if (openUuid != null && open == null) openUuid = null }
    if (open != null) {
        BackHandler { openUuid = null }
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = { openUuid = null }) { Text("← ${groupLabel(open)}") }
            LazyColumn {
                items(open.cards, key = { it.uuid }) { c ->
                    CardDetail(container, c)
                    HorizontalDivider()
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        val shown = rows.flatMap { it.cards }
        val total = Money.total(shown)
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Column {
                Amount(Money.totalText(total, state.rates), style = MaterialTheme.typography.titleLarge)
                Text(listOfNotNull(counted(shown.size, "Card"), state.rates?.let { Money.rateNote(it) }).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            }
            LocationMenu(state.locations, location, onSelect = { location = it }, allowAll = true, onNew = { newLocation = true })
        }
        OutlinedTextField(query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), placeholder = { Text("Search by name") })
        if (rows.isEmpty()) Text("No Cards here yet.", Modifier.padding(12.dp), color = OnSurfaceMuted)
        LazyColumn {
            items(rows, key = { it.key }) { g ->
                Row(Modifier.tappable { openUuid = g.first.uuid }, horizontalArrangement = Arrangement.SpaceBetween) {
                    val inTrade = g.cards.count { state.tradeGiving(it.uuid) != null }
                    Text(groupLabel(g) + if (inTrade > 0) " · $inTrade in trade" else "", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Amount(Money.totalText(g.total, state.rates), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (newLocation) {
        NewLocationDialog(onDismiss = { newLocation = false }, onCreate = { name ->
            newLocation = false
            scope.launch { location = container.collection.addLocation(name) }
        })
    }
}
