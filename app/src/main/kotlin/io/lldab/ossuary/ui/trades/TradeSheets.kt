package io.lldab.ossuary.ui.trades

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.GetEntry
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.TradeDraft
import io.lldab.ossuary.domain.finishOptions
import io.lldab.ossuary.domain.label
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.ChoiceRow
import io.lldab.ossuary.ui.picker.PrintingPicker
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

/** The line's text as the Get side shows it. */
fun getLineText(e: GetEntry): String = listOfNotNull("${e.quantity}× ${e.draft.printing?.name ?: e.draft.name}",
    e.draft.printing?.let { "${it.set.uppercase()} #${it.number}" },
    "Unconfirmed".takeIf { e.draft.status != io.lldab.ossuary.domain.Status.CONFIRMED }).joinToString(" · ")

/** Change one line of the Give side: how many alike Cards, and their Printing. Every change saves at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GiveSheet(container: AppContainer, trade: TradeDraft, row: GiveRow, onDismiss: () -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    val d = state.draft(trade.uuid)
    val now = d?.takeIf { it.open }?.let { giveRows(it, state).find { r -> r.key == row.key } }
    if (now == null || now.cards.isEmpty()) {
        LaunchedEffect(row.key, picking) { if (!picking) onDismiss() }
        if (!picking) return
    }
    val line = now ?: row
    val first = line.cards.firstOrNull() ?: return
    val next = nextAlike(state, line)
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(cardLine(first), style = MaterialTheme.typography.titleMedium)
            Amount(Money.totalText(Money.total(line.cards), state.rates))
            Text("from ${locationNames(line.cards, state)}", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = line.cards.size > 1, onClick = {
                    val last = line.cards.last()
                    scope.launch { container.collection.editTrade(trade.uuid) { it.withoutGive(last.uuid) } }
                }) { Text("−") }
                Text("${line.cards.size}", style = MaterialTheme.typography.titleMedium)
                TextButton(enabled = next != null, onClick = {
                    next?.let { n -> scope.launch { container.collection.give(trade.uuid, n.uuid) } }
                }) { Text("+") }
                if (next != null && line.cards.none { it.location == next.location }) {
                    Text("next from ${state.locationName(next.location) ?: "an unknown Location"}",
                        style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
                }
            }
            if (next == null) Text("No more alike Cards free in the Collection.", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            OutlinedButton(onClick = { picking = true }) { Text("Change printing") }
            Text("Changes these Cards in the Collection too.", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    }
    if (picking) {
        val cards = line.cards
        PrintingPicker(container, first.name, first.lang, first.scryfallId,
            onPick = { p -> picking = false; scope.launch { cards.forEach { container.collection.confirm(it.uuid, p) } } },
            onDismiss = { picking = false })
    }
}

/** Change one line of the Get side: quantity, Printing, Finish, condition. Every change saves at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GetSheet(container: AppContainer, trade: TradeDraft, entry: GetEntry, onDismiss: () -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    val d = state.draft(trade.uuid)?.takeIf { it.open }
    val e = d?.get?.find { it.id == entry.id }
    if (e == null) {
        LaunchedEffect(entry.id) { onDismiss() }
        return
    }
    fun edit(change: (GetEntry) -> GetEntry) { scope.launch { container.collection.editTrade(trade.uuid) { it.withGetEntry(e.id, change) } } }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(getLineText(e), style = MaterialTheme.typography.titleMedium)
            Amount(e.price(state.rates)?.let { (if (it.approx) "≈" else "") + Money.both(it.eur * e.quantity, state.rates) } ?: "no price")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(enabled = e.quantity > 1, onClick = { edit { it.withQuantity(it.quantity - 1) } }) { Text("−") }
                Text("${e.quantity}", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = { edit { it.withQuantity(it.quantity + 1) } }) { Text("+") }
            }
            OutlinedButton(onClick = { picking = true }) { Text("Change printing") }
            ChoiceRow(e.draft.printing?.finishOptions ?: Finish.entries.toList(), e.draft.finish, { it.label }) { f -> edit { it.withFinish(f) } }
            ChoiceRow(Condition.entries.toList(), e.draft.condition, { it.name }) { c -> edit { it.withCondition(c) } }
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    }
    if (picking) {
        PrintingPicker(container, e.draft.name, e.draft.lang, e.draft.printing?.scryfallId,
            onPick = { p -> picking = false; edit { it.withPrinting(p) } }, onDismiss = { picking = false })
    }
}
