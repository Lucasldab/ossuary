package io.lldab.ossuary.ui.collection

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardImage
import io.lldab.ossuary.ui.ChoiceRow
import io.lldab.ossuary.ui.LocationMenu
import io.lldab.ossuary.ui.picker.PrintingPicker
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

private enum class Ask { GONE, DISCARD }

/** One Card and everything that can be done to it. */
@Composable
fun CardDetail(container: AppContainer, card: Card) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val c = card

    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val url = c.scryfallId?.let { container.imageUrl(it) } ?: c.uuid.takeIf { c.hasCrop }?.let { container.cropUrl(it) }
            CardImage(url, Modifier.size(width = 100.dp, height = 140.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(c.name ?: "Unidentified card", style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(c.set?.let { "${it.uppercase()} #${c.number}" }, statusText(c.status),
                    "EN price".takeIf { c.lang != "en" }, "waiting for hearth".takeIf { c.pending }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
                Amount(Money.cardPrice(c, state.rates))
                Money.priceAge(c)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
                Text("scanned ${Money.day(c.scannedAt)}", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            }
        }
        val gone = c.goneAt
        if (gone != null) {
            Text("Gone since ${Money.day(gone)}", color = OnSurfaceMuted)
            OutlinedButton(onClick = { ask = Ask.DISCARD }) { Text("Discard") }
        } else {
            OutlinedButton(onClick = { picking = true }) { Text(if (c.name == null) "Name it" else "Change printing") }
            ChoiceRow(Finish.entries.toList(), c.finish, { it.label }) { f -> scope.launch { container.collection.setFinish(c.uuid, f) } }
            ChoiceRow(Condition.entries.toList(), c.condition, { it.name }) { k -> scope.launch { container.collection.setCondition(c.uuid, k) } }
            Row {
                Text("Location", Modifier.padding(top = 12.dp), color = OnSurfaceMuted)
                LocationMenu(state.locations, c.location, onSelect = { uuid ->
                    uuid?.let { scope.launch { container.collection.move(c.uuid, it) } }
                }, allowAll = false, onNew = null)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { ask = Ask.GONE }) { Text("Mark Gone") }
                OutlinedButton(onClick = { ask = Ask.DISCARD }) { Text("Discard") }
            }
        }
    }

    if (picking) {
        PrintingPicker(container, c.name, c.lang, null, onPick = { p ->
            picking = false
            scope.launch { container.collection.confirm(c.uuid, p) }
        }, onDismiss = { picking = false })
    }

    ask?.let { a ->
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text(if (a == Ask.GONE) "Mark Gone?" else "Discard?") },
            text = {
                Text(if (a == Ask.GONE) "The Card left the Collection (traded, sold, given away). It stays in history."
                else "Delete this Card as if it never was: for a wrong scan or a duplicate.")
            },
            confirmButton = {
                TextButton(onClick = {
                    ask = null
                    scope.launch { if (a == Ask.GONE) container.collection.markGone(c.uuid) else container.collection.discard(c.uuid) }
                }) { Text(if (a == Ask.GONE) "Mark Gone" else "Discard") }
            },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } },
        )
    }
}

fun statusText(s: Status): String = when (s) {
    Status.CONFIRMED -> "Confirmed"
    Status.UNCONFIRMED -> "Unconfirmed"
    Status.UNIDENTIFIED -> "Unidentified"
}
