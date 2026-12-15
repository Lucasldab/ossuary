package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.ui.LocalNotifier
import io.lldab.ossuary.ui.Notifier
import io.lldab.ossuary.ui.TermButton
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import io.lldab.ossuary.domain.GetEntry
import io.lldab.ossuary.domain.ListKind
import io.lldab.ossuary.domain.ListView
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.SideTotal
import io.lldab.ossuary.domain.TradeDraft
import io.lldab.ossuary.domain.label
import io.lldab.ossuary.domain.sideText
import io.lldab.ossuary.domain.totals
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardRow
import io.lldab.ossuary.ui.CardTile
import io.lldab.ossuary.ui.ViewMenu
import io.lldab.ossuary.ui.tileRows
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.theme.Bone
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

/** One Trade: open (editable) or completed (its frozen Trade values). Gone from both (deleted, undone): back. */
@Composable
fun TradeScreen(container: AppContainer, uuid: String, onScan: () -> Unit, onBack: () -> Unit) {
    val state by container.state.collectAsState()
    BackHandler(onBack = onBack)
    val done = state.trade(uuid)
    val draft = state.draft(uuid)
    when {
        done != null -> CompletedView(container, state, done, onBack)
        draft != null -> OpenView(container, state, draft, onScan, onBack)
        // deleted, undone, or never there (a restored route): once the database is read, go back
        state.loaded -> LaunchedEffect(uuid) { onBack() }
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

/** What the Give side cost and the gain or loss at its Prices. */
@Composable
private fun CostLine(text: String) = Text(text, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)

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
    val notifier = LocalNotifier.current
    var sheet by remember { mutableStateOf<String?>(null) }
    val totals = d.totals(state.cards, state.rates)
    val view = container.views.collectAsState().value.getValue(ListKind.TRADES)
    fun edit(change: (TradeDraft) -> TradeDraft) { scope.launch { container.collection.editTrade(d.uuid, change) } }
    fun giveTitle(row: GiveRow) = row.cards.firstOrNull()?.let { "${row.cards.size}× ${it.name ?: "Unidentified Card"}" } ?: "A Card no longer in the Collection"
    fun givePrice(row: GiveRow) = if (row.cards.isEmpty()) Money.noPrice() else Money.totalParts(Money.total(row.cards), state.rates)
    fun removeOne(row: GiveRow) {
        val r = giveRemoval(row)
        if (r.undo) notifier.removedGive(container, d.uuid, listOf(r.card), r.message)
        else notifier.done(r.message) { container.collection.editTrade(d.uuid) { it.withoutGive(r.card) } }
    }
    fun giveTap(row: GiveRow) {
        // no Card to open a sheet on: a tap removes the line
        if (row.cards.isEmpty()) removeOne(row) else sheet = "give:${row.key}"
    }
    fun getPrice(e: GetEntry) = e.price(state.rates)?.let { Money.parts(it.eur * e.quantity, it.approx, state.rates) } ?: Money.noPrice()
    fun getImage(e: GetEntry, small: Boolean) = e.draft.printing?.scryfallId?.let { container.imageUrl(it, small) }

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
                    ViewMenu(view) { v -> scope.launch { container.settingsStore.setView(ListKind.TRADES, v) } }
                }
                if (showNote || note.isNotEmpty()) {
                    SlimField(note, { note = it; edit { t -> t.copy(note = it) } }, "Note", Modifier.fillMaxWidth(),
                        singleLine = false, maxLines = 3, enabled = d.open)
                }
            }
        }
        items(tradeNotes(d, state)) { Text(it, style = MaterialTheme.typography.bodySmall, color = Bone) }
        items(d.listed?.left.orEmpty()) { l ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("left out: ${l.text}: ${l.why}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
                val copies = l.offer.mapNotNull(state::card)
                if (copies.isNotEmpty()) TermButton("add ${counted(copies.size, "copy", "copies")} ${copies.map { it.condition }.distinct().joinToString("/")}", enabled = d.open, onClick = {
                    scope.launch { if (!container.collection.takeOffer(d.uuid, l)) notifier.say("That copy is no longer free", short = true) }
                })
            }
        }
        item { SideHeader("Give side", totals.give, state.rates) }
        sideCost(d.give.mapNotNull(state::card).map(::stake), state.rates)?.let { item { CostLine(it) } }
        val give = giveRows(d, state)
        if (view == ListView.GRID) {
            tileRows(give, { it.key }) { row, m ->
                val first = row.cards.firstOrNull()
                CardTile(giveTitle(row), givePrice(row).eur, first?.let { container.cardImage(it, small = false) },
                    if (!d.open) m else m.combinedClickable(onClick = { giveTap(row) }, onLongClick = { removeOne(row) }), first?.finish)
            }
        } else {
            items(give, key = { it.key }) { row ->
                val first = row.cards.firstOrNull()
                val price = givePrice(row)
                val rowsView = view == ListView.ROWS
                CardRow(
                    // the Cost first: the end of the line is what a narrow screen cuts
                    title = giveTitle(row), meta = listOfNotNull(costText(row.cards.map(::stake), state.rates),
                        first?.let(::cardMeta)?.ifEmpty { null }).joinToString(" · "), eur = price.eur, sek = price.sek,
                    modifier = if (d.open) Modifier.clickable { giveTap(row) } else Modifier,
                    thumb = rowsView, imageUrl = if (rowsView) first?.let { container.cardImage(it, small = true) } else null,
                    finish = first?.finish,
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TermButton("Add from Collection", { picking = true }, enabled = d.open, modifier = Modifier.weight(1f))
                CashField(d.giveCashSek, d.open) { v -> edit { it.withCash(Side.GIVE, v) } }
            }
        }
        item { SideHeader("Get side", totals.get, state.rates) }
        if (view == ListView.GRID) {
            tileRows(d.get, { it.id }) { e, m ->
                CardTile(getTitle(e), getPrice(e).eur, getImage(e, small = false),
                    if (!d.open) m else m.combinedClickable(onClick = { sheet = "get:${e.id}" }, onLongClick = {
                        notifier.removedGet(container, d.uuid, e, d.get.indexOfFirst { it.id == e.id }, removedText(getTitle(e)))
                    }), e.draft.finish)
            }
        } else {
            items(d.get, key = { it.id }) { e ->
                val price = getPrice(e)
                val rowsView = view == ListView.ROWS
                CardRow(
                    title = getTitle(e), meta = getMeta(e), eur = price.eur, sek = price.sek,
                    modifier = if (d.open) Modifier.clickable { sheet = "get:${e.id}" } else Modifier,
                    thumb = rowsView, imageUrl = if (rowsView) getImage(e, small = true) else null,
                    finish = e.draft.finish,
                )
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TermButton("Scan Get side", { scope.launch { container.collection.setScanTrade(d.uuid); onScan() } }, enabled = d.open, modifier = Modifier.weight(1f))
                // taking an offered copy changes the cash too: the field starts again from the new amount
                key(d.listed) { CashField(d.getCashSek, d.open) { v -> edit { it.withCash(Side.GET, v) } } }
            }
        }
        item {
            Text(totals.differenceText(state.rates), Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bone)
        }
        item {
            if (state.defaultLocation == null) Text("Sync with hearth first: there is no Location yet.", color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TermButton("Complete", primary = true, enabled = d.open && !d.isEmpty && state.defaultLocation != null, onClick = {
                    notifier.undoable("Trade completed", act = { container.collection.complete(d.uuid) }) { container.collection.reopenTrade(d) }
                })
                TermButton("Delete Trade", enabled = d.open, onClick = {
                    notifier.undoable("Trade deleted", act = { container.collection.deleteTrade(d.uuid); true }) {
                        val why = container.collection.restoreTrade(d)
                        if (why.isNotEmpty()) notifier.say("Trade back, but not on the Give side: " + why.distinct().joinToString("; "))
                    }
                })
            }
        }
    }

    sheet?.let { s ->
        if (s.startsWith("give:")) {
            GiveSheet(container, d, s.removePrefix("give:"),
                onChangePrinting = { ids, p -> scope.launch { container.collection.confirmAll(ids, p) } }) { sheet = null }
        } else GetSheet(container, d, s.removePrefix("get:")) { sheet = null }
    }

    if (picking) GivePicker(container, state, view, onPick = { c -> picking = false; scope.launch { container.collection.give(d.uuid, c) } }, onDismiss = { picking = false })
}

@Composable
private fun GivePicker(container: AppContainer, state: CollectionState, view: ListView, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss, shape = androidx.compose.ui.graphics.RectangleShape,
        title = { Text("Give side: pick a Card") },
        text = {
            androidx.compose.foundation.layout.Column {
                SlimField(query, { query = it }, "Search by name", Modifier.fillMaxWidth(), prompt = "› ")
                val rows = givable(state, query)
                if (rows.isEmpty()) Text("No free Card matches.", Modifier.padding(8.dp), color = OnSurfaceMuted)
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(rows, key = { it.uuid }) { c ->
                        val price = c.priceEur?.let { Money.parts(it, c.priceApprox, state.rates) } ?: Money.noPrice()
                        // a dialog is too narrow for tiles: grid shows rows here
                        val thumb = view != ListView.OFF
                        CardRow("1× " + (c.name ?: "Unidentified Card"),
                            listOfNotNull(costText(listOf(stake(c)), state.rates), cardMeta(c).ifEmpty { null }).joinToString(" · "), price.eur, price.sek, Modifier.clickable { onPick(c.uuid) },
                            thumb = thumb, imageUrl = if (thumb) container.cardImage(c, small = true) else null, finish = c.finish)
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
    var ask by remember { mutableStateOf(false) }
    val totals = t.totals(state.rates, state.cards)
    val view = container.views.collectAsState().value.getValue(ListKind.TRADES)
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        item { TextButton(onClick = onBack) { OneLine("← Trades") } }
        item {
            // the name wraps as in v0.5; the chip sits at its first line
            Row(verticalAlignment = Alignment.Top) {
                Text(t.label, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                ViewMenu(view) { v -> scope.launch { container.settingsStore.setView(ListKind.TRADES, v) } }
            }
        }
        item {
            Text("completed ${Money.day(t.completedAt)}" + if (t.pending) " · waiting for hearth" else "",
                style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
        }
        t.note?.let { item { Text(it, style = MaterialTheme.typography.bodySmall) } }
        for ((side, title) in listOf(Side.GIVE to "Give side", Side.GET to "Get side")) {
            item { SideHeader(title, if (side == Side.GIVE) totals.give else totals.get, state.rates) }
            if (side == Side.GIVE) sideCost(stakes(t, state::card), state.rates, now = "")?.let { item { CostLine(it) } }
            val cards = t.side(side)
            fun title(card: io.lldab.ossuary.domain.Card?) = card?.let { "1× " + (it.name ?: "Unidentified Card") } ?: "A Card no longer in the Collection"
            fun price(tc: io.lldab.ossuary.domain.TradeCard) = tc.valueEur?.let { Money.parts(it, tc.valueApprox, state.rates) } ?: Money.noPrice()
            if (view == ListView.GRID) {
                tileRows(cards, { "${side.name}-${it.card}" }) { tc, m ->
                    val card = state.card(tc.card)
                    CardTile(title(card), price(tc).eur, card?.let { container.cardImage(it, small = false) }, m, card?.finish)
                }
            } else {
                items(cards, key = { "${side.name}-${it.card}" }) { tc ->
                    val card = state.card(tc.card)
                    val price = price(tc)
                    val rowsView = view == ListView.ROWS
                    CardRow(title(card), card?.let(::cardMeta).orEmpty(), price.eur, price.sek,
                        thumb = rowsView, imageUrl = if (rowsView) card?.let { container.cardImage(it, small = true) } else null, finish = card?.finish)
                }
            }
        }
        item {
            Text(totals.differenceText(state.rates), Modifier.padding(vertical = 12.dp),
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Bone)
        }
        item { Text("Trade values are the Prices of the day the Trade completed.", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
        if (canUndo(t, state, localNow())) item { TermButton("Undo Trade", { ask = true }) }
    }
    if (ask) {
        AlertDialog(
            onDismissRequest = { ask = false }, shape = androidx.compose.ui.graphics.RectangleShape,
            title = { Text("Undo this Trade?") },
            text = { Text("The Give side comes back to the Collection and the Get side's Cards are discarded. Only possible on the day it completed.") },
            confirmButton = { TextButton(onClick = { ask = false; scope.launch { container.collection.undoTrade(t.uuid) } }) { Text("Undo") } },
            dismissButton = { TextButton(onClick = { ask = false }) { Text("Cancel") } },
        )
    }
}

/** Remove [cards] from the Give side of [trade]; the snackbar's Undo puts them back. */
internal fun Notifier.removedGive(container: AppContainer, trade: String, cards: List<String>, message: String = "Removed") = undoable(
    message,
    act = { container.collection.editTrade(trade) { t -> cards.fold(t) { acc, c -> acc.withoutGive(c) } } },
) {
    // the Card may have gone Gone or onto another Trade meanwhile: the same checks as adding it
    val why = cards.mapNotNull { container.collection.giveWhy(trade, it) }
    if (why.isNotEmpty()) say("Not put back: " + why.distinct().joinToString("; "))
}

/** Remove the Get line [entry] (at [index]) from [trade]; the snackbar's Undo puts it back where it was. */
internal fun Notifier.removedGet(container: AppContainer, trade: String, entry: GetEntry, index: Int, message: String) = undoable(
    message,
    act = { container.collection.editTrade(trade) { it.withoutGet(entry.id) } },
) { container.collection.editTrade(trade) { it.withGetBack(entry, index) } }
