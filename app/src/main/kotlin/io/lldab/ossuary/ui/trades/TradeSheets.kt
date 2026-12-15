package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.ui.MarkedTitle
import io.lldab.ossuary.ui.TermButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.TradeDraft
import io.lldab.ossuary.domain.finishOptions
import io.lldab.ossuary.domain.label
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.ChoiceRow
import io.lldab.ossuary.ui.LocalNotifier
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.Stepper
import io.lldab.ossuary.ui.picker.PrintingPicker
import io.lldab.ossuary.ui.theme.Bone
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

/** Change one line of the Give side: how many alike Cards, and their Printing. Every change saves at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GiveSheet(
    container: AppContainer, trade: TradeDraft, key: String,
    onChangePrinting: (List<String>, Printing) -> Unit, onDismiss: () -> Unit,
) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    val notifier = LocalNotifier.current
    var picking by remember { mutableStateOf(false) }
    val d = state.draft(trade.uuid)
    val line = d?.takeIf { it.open }?.let { giveRows(it, state).find { r -> r.key == key } }
    val first = line?.cards?.firstOrNull()
    if (line == null || first == null) {   // the line is gone: a pick still open is ignored
        LaunchedEffect(key) { onDismiss() }
        return
    }
    val next = nextAlike(state, line)
    ModalBottomSheet(onDismissRequest = onDismiss, shape = androidx.compose.ui.graphics.RectangleShape) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MarkedTitle(first.name ?: "Unidentified Card", first.finish, style = MaterialTheme.typography.titleMedium,
                rest = cardMeta(first).takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty())
            Amount(Money.totalText(Money.total(line.cards), state.rates))
            val (ask, paid) = sellLines(line.cards, state.rates)
            Text(ask, style = MaterialTheme.typography.titleSmall, color = Bone)
            Text(paid, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            Text("from ${locationNames(line.cards, state)}", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper(line.cards.size, minusEnabled = line.cards.size > 1, plusEnabled = next != null,
                    onMinus = {
                        val last = line.cards.last()
                        scope.launch { container.collection.editTrade(trade.uuid) { it.withoutGive(last.uuid) } }
                    },
                    onPlus = { next?.let { n -> scope.launch { container.collection.give(trade.uuid, n.uuid) } } })
                if (next != null && line.cards.none { it.location == next.location }) {
                    OneLine("next from ${state.locationName(next.location) ?: "an unknown Location"}",
                        Modifier.weight(1f), MaterialTheme.typography.labelSmall, OnSurfaceMuted)
                }
            }
            if (next == null) Text("No more alike Cards free in the Collection.", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            TermButton("Change printing", { picking = true })
            Text("Changes these Cards in the Collection too.", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TermButton("Done", onDismiss)
                TermButton("Remove", {
                    onDismiss()
                    notifier.removedGive(container, trade.uuid, line.cards.map { it.uuid })
                })
            }
        }
    }
    if (picking) {
        PrintingPicker(container, first.name, first.lang, first.scryfallId,
            onPick = { p -> picking = false; onChangePrinting(line.cards.map { it.uuid }, p) },
            onDismiss = { picking = false })
    }
}

/** Change one line of the Get side: quantity, Printing, Finish, condition. Every change saves at once. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GetSheet(container: AppContainer, trade: TradeDraft, entryId: String, onDismiss: () -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    val notifier = LocalNotifier.current
    var picking by remember { mutableStateOf(false) }
    val d = state.draft(trade.uuid)?.takeIf { it.open }
    val e = d?.get?.find { it.id == entryId }
    if (e == null) {
        LaunchedEffect(entryId) { onDismiss() }
        return
    }
    fun edit(change: (GetEntry) -> GetEntry) { scope.launch { container.collection.editTrade(trade.uuid) { it.withGetEntry(e.id, change) } } }
    ModalBottomSheet(onDismissRequest = onDismiss, shape = androidx.compose.ui.graphics.RectangleShape) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MarkedTitle(getTitle(e), e.draft.finish, style = MaterialTheme.typography.titleMedium, rest = getMeta(e).takeIf { it.isNotEmpty() }?.let { " · $it" }.orEmpty())
            Amount(e.price(state.rates)?.let { (if (it.approx) "≈" else "") + Money.both(it.eur * e.quantity, state.rates) } ?: "no price", softWrap = false)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stepper(e.quantity, minusEnabled = e.quantity > 1, plusEnabled = e.quantity < 99,
                    onMinus = { edit { it.withQuantity(it.quantity - 1) } }, onPlus = { edit { it.withQuantity(it.quantity + 1) } })
            }
            TermButton("Change printing", { picking = true })
            ChoiceRow(e.draft.printing?.finishOptions ?: Finish.entries.toList(), e.draft.finish, { it.label }) { f -> edit { it.withFinish(f) } }
            ChoiceRow(Condition.entries.toList(), e.draft.condition, { it.name }) { c -> edit { it.withCondition(c) } }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TermButton("Done", onDismiss)
                TermButton("Remove", {
                    onDismiss()
                    val index = d.get.indexOfFirst { it.id == e.id }
                    notifier.removedGet(container, trade.uuid, e, index, "Removed")
                })
            }
        }
    }
    if (picking) {
        PrintingPicker(container, e.draft.name, e.draft.lang, e.draft.printing?.scryfallId,
            onPick = { p -> picking = false; edit { it.withPrinting(p) } }, onDismiss = { picking = false })
    }
}
