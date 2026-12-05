package io.lldab.ossuary.ui.trades

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.localNow
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.SideTotal
import io.lldab.ossuary.domain.TradeDraft
import io.lldab.ossuary.domain.label
import io.lldab.ossuary.domain.sideText
import io.lldab.ossuary.domain.totals
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardRow
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.tappable
import io.lldab.ossuary.ui.theme.Bone
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

private enum class Ask { COMPLETE, DELETE, UNDO }

/** One Trade: open (editable) or completed (its frozen Trade values). Gone from both (deleted, undone): back. */
@Composable
fun TradeScreen(container: AppContainer, uuid: String, onScan: () -> Unit, onBack: () -> Unit) {
    val state by container.state.collectAsState()
    BackHandler(onBack = onBack)
    val done = state.trade(uuid)
    val draft = state.draft(uuid)
    var seen by remember(uuid) { mutableStateOf(false) }
    if (done != null || draft != null) seen = true
    when {
        done != null -> CompletedView(container, state, done, onBack)
        draft != null -> OpenView(container, state, draft, onScan, onBack)
        seen -> LaunchedEffect(uuid) { onBack() }
        else -> Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            TextButton(onClick = onBack) { OneLine("← Trades") }
            Text("Opening the Trade…", color = OnSurfaceMuted)
        }
    }
}

@Composable
private fun SideHeader(title: String, side: SideTotal, rates: io.lldab.ossuary.domain.Rates?) {
    Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        OneLine("$title · ${counted(side.count, "Card")}", Modifier.weight(1f), MaterialTheme.typography.titleSmall)
        Amount(sideText(side, rates), Modifier.padding(start = 8.dp), MaterialTheme.typography.bodyMedium, softWrap = false, maxLines = 1)
    }
}

@Composable
private fun CashField(sek: Long, enabled: Boolean, onChange: (Long) -> Unit) {
    var text by remember { mutableStateOf(if (sek == 0L) "" else sek.toString()) }
    SlimField(
        text, { v -> val digits = v.filter(Char::isDigit).take(7); text = digits; onChange(digits.toLongOrNull() ?: 0L) },
        "+ kr", Modifier.width(110.dp), enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
    )
}

@Composable
private fun OpenView(container: AppContainer, state: CollectionState, d: TradeDraft, onScan: () -> Unit, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    var sheet by remember { mutableStateOf<String?>(null) }
    val totals = d.totals(state.cards, state.rates)
    fun edit(change: (TradeDraft) -> TradeDraft) { scope.launch { container.collection.editTrade(d.uuid, change) } }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { TextButton(onClick = onBack) { OneLine("← Trades") } }
        d.refusal?.let { item { Text("hearth refused it: $it", color = MaterialTheme.colorScheme.error) } }
        if (!d.open) item { Text("Waiting for hearth", color = OnSurfaceMuted) }
        item {
            var name by remember(d.uuid) { mutableStateOf(d.name) }
            var note by remember(d.uuid) { mutableStateOf(d.note) }
            var showNote by remember(d.uuid) { mutableStateOf(d.note.isNotEmpty()) }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    SlimField(name, { name = it; edit { t -> t.copy(name = it) } }, "Trade name", Modifier.weight(1f), enabled = d.open)
                    if (!showNote && note.isEmpty()) TextButton(enabled = d.open, onClick = { showNote = true }) { OneLine("+ note") }
                }
                if (showNote || note.isNotEmpty()) {
                    SlimField(note, { note = it; edit { t -> t.copy(note = it) } }, "Note", Modifier.fillMaxWidth(),
                        singleLine = false, maxLines = 3, enabled = d.open)
                }
            }
        }
        item { SideHeader("Give side", totals.give, state.rates) }
        items(giveRows(d, state), key = { it.key }) { row ->
            val first = row.cards.firstOrNull()
            val price = if (first != null) Money.totalParts(Money.total(row.cards), state.rates) else Money.noPrice()
            CardRow(
                title = first?.let { "${row.cards.size}× ${it.name ?: "Unidentified Card"}" } ?: "A Card no longer in the Collection",
                meta = first?.let(::cardMeta).orEmpty(), eur = price.eur, sek = price.sek,
                modifier = if (d.open && first != null) Modifier.clickable { sheet = "give:${row.key}" } else Modifier,
                trailing = if (d.open) ({
                    TextButton(onClick = {
                        edit { t -> row.missing?.let { t.withoutGive(it) } ?: row.cards.fold(t) { acc, c -> acc.withoutGive(c.uuid) } }
                    }) { Text("×") }
                }) else null,
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = d.open, onClick = { picking = true }, modifier = Modifier.weight(1f)) { OneLine("Add from Collection") }
                CashField(d.giveCashSek, d.open) { v -> edit { it.withCash(Side.GIVE, v) } }
            }
        }
        item { SideHeader("Get side", totals.get, state.rates) }
        items(d.get, key = { it.id }) { e ->
            val price = e.price(state.rates)?.let { Money.parts(it.eur * e.quantity, it.approx, state.rates) } ?: Money.noPrice()
            CardRow(
                title = getTitle(e), meta = getMeta(e), eur = price.eur, sek = price.sek,
                modifier = if (d.open) Modifier.clickable { sheet = "get:${e.id}" } else Modifier,
                trailing = if (d.open) ({ TextButton(onClick = { edit { it.withoutGet(e.id) } }) { Text("×") } }) else null,
            )
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(enabled = d.open, onClick = { scope.launch { container.collection.setScanTrade(d.uuid); onScan() } }, modifier = Modifier.weight(1f)) { OneLine("Scan Get side") }
                CashField(d.getCashSek, d.open) { v -> edit { it.withCash(Side.GET, v) } }
            }
        }
        item {
            Text(totals.differenceText(state.rates), Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bone)
        }
        item {
            if (state.defaultLocation == null) Text("Sync with hearth first: there is no Location yet.", color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(enabled = d.open && !d.isEmpty && state.defaultLocation != null, onClick = { ask = Ask.COMPLETE }) { Text("Complete") }
                OutlinedButton(enabled = d.open, onClick = { ask = Ask.DELETE }) { Text("Delete Trade") }
            }
        }
    }

    sheet?.let { s ->
        if (s.startsWith("give:")) {
            GiveSheet(container, d, s.removePrefix("give:"),
                onChangePrinting = { ids, p -> scope.launch { container.collection.confirmAll(ids, p) } }) { sheet = null }
        } else GetSheet(container, d, s.removePrefix("get:")) { sheet = null }
    }

    if (picking) GivePicker(state, d.uuid, onPick = { c -> picking = false; scope.launch { container.collection.give(d.uuid, c) } }, onDismiss = { picking = false })

    when (ask) {
        Ask.COMPLETE -> AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Complete this Trade?") },
            text = {
                Text("Give side: ${counted(totals.give.count, "Card")} (they become Gone). Get side: ${counted(totals.get.count, "Card")}, into " +
                    "${state.locationName(state.defaultLocation) ?: "the default Location"}. Each side's Trade value is frozen at today's Prices.")
            },
            confirmButton = { TextButton(onClick = { ask = null; scope.launch { container.collection.complete(d.uuid) } }) { Text("Complete") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } },
        )
        Ask.DELETE -> AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Delete this Trade?") },
            text = { Text("It was never sent: no Card changes.") },
            confirmButton = { TextButton(onClick = { ask = null; scope.launch { container.collection.deleteTrade(d.uuid) } }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } },
        )
        else -> {}
    }
}

@Composable
private fun GivePicker(state: CollectionState, trade: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Give side: pick a Card") },
        text = {
            androidx.compose.foundation.layout.Column {
                SlimField(query, { query = it }, "Search by name", Modifier.fillMaxWidth())
                val rows = givable(state, query)
                if (rows.isEmpty()) Text("No free Card matches.", Modifier.padding(8.dp), color = OnSurfaceMuted)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(rows, key = { it.uuid }) { c ->
                        val price = c.priceEur?.let { Money.parts(it, c.priceApprox, state.rates) } ?: Money.noPrice()
                        CardRow(c.name ?: "Unidentified Card", cardMeta(c), price.eur, price.sek, Modifier.tappable { onPick(c.uuid) })
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun CompletedView(container: AppContainer, state: CollectionState, t: CompletedTrade, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var ask by remember { mutableStateOf<Ask?>(null) }
    val totals = t.totals(state.rates, state.cards)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { TextButton(onClick = onBack) { OneLine("← Trades") } }
        item { Text(t.label, style = MaterialTheme.typography.titleMedium) }
        item {
            Text("completed ${Money.day(t.completedAt)}" + if (t.pending) " · waiting for hearth" else "",
                style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
        }
        t.note?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
        for ((side, title) in listOf(Side.GIVE to "Give side", Side.GET to "Get side")) {
            item { SideHeader(title, if (side == Side.GIVE) totals.give else totals.get, state.rates) }
            items(t.side(side), key = { "${side.name}-${it.card}" }) { tc ->
                val card = state.card(tc.card)
                val price = tc.valueEur?.let { Money.parts(it, tc.valueApprox, state.rates) } ?: Money.noPrice()
                CardRow(card?.let { it.name ?: "Unidentified Card" } ?: "A Card no longer in the Collection",
                    card?.let(::cardMeta).orEmpty(), price.eur, price.sek)
            }
        }
        item {
            Text(totals.differenceText(state.rates), Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bone)
        }
        item { Text("Trade values are the Prices of the day the Trade completed.", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
        if (canUndo(t, state, localNow())) item { OutlinedButton(onClick = { ask = Ask.UNDO }) { Text("Undo Trade") } }
    }
    if (ask == Ask.UNDO) {
        AlertDialog(
            onDismissRequest = { ask = null },
            title = { Text("Undo this Trade?") },
            text = { Text("The Give side comes back to the Collection and the Get side's Cards are discarded. Only possible on the day it completed.") },
            confirmButton = { TextButton(onClick = { ask = null; scope.launch { container.collection.undoTrade(t.uuid) } }) { Text("Undo") } },
            dismissButton = { TextButton(onClick = { ask = null }) { Text("Cancel") } },
        )
    }
}
