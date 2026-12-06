package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.ui.MarkedTitle
import io.lldab.ossuary.ui.TermButton
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.parseAmount
import androidx.compose.foundation.clickable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.Role
import io.lldab.ossuary.domain.HistoryRange
import io.lldab.ossuary.domain.PriceDay
import io.lldab.ossuary.domain.historyLine
import java.time.LocalDate
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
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
fun CardDetail(container: AppContainer, card: Card, onFits: ((String) -> Unit)? = null) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }
    var ask by remember { mutableStateOf<Ask?>(null) }
    val c = card
    val giving = state.tradeGiving(c.uuid)

    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            val url = c.scryfallId?.let { container.imageUrl(it) } ?: c.uuid.takeIf { c.hasCrop }?.let { container.cropUrl(it) }
            CardImage(url, Modifier.size(width = 100.dp, height = 140.dp))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MarkedTitle(c.name ?: "Unidentified Card", c.finish, style = MaterialTheme.typography.titleMedium)
                Text(listOfNotNull(c.set?.let { "${it.uppercase()} #${c.number}" }, statusText(c.status),
                    "EN price".takeIf { c.lang != "en" }, "waiting for hearth".takeIf { c.pending }, "in trade".takeIf { giving != null },
                    "kept out".takeIf { c.keepOut }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
                Amount(Money.cardPrice(c, state.rates))
                val id = c.scryfallId
                if (id != null) {
                    var range by rememberSaveable(c.uuid) { mutableStateOf(HistoryRange.D30) }
                    var days by remember(id, c.finish) { mutableStateOf<List<PriceDay>?>(null) }
                    LaunchedEffect(id, c.finish) { days = container.priceHistory(id, c.finish) }
                    days?.let { historyLine(it, range, LocalDate.now()) }?.let { line ->
                        // the only way to 90d and 1y: a 40 dp touch height like TermButton, the text centred in it
                        Text(line, Modifier.heightIn(min = 40.dp).clickable(role = Role.Button) { range = range.next() }
                            .wrapContentHeight(Alignment.CenterVertically),
                            style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted, softWrap = false, maxLines = 1)
                    }
                }
                val cost = costParts(c, state.lots, state.rates)
                // only the label may be cut short; every amount stays whole
                Row {
                    OneLine(cost.label, Modifier.weight(1f, fill = false), MaterialTheme.typography.labelSmall, OnSurfaceMuted)
                    cost.amount?.let { Text(" $it", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted, softWrap = false, maxLines = 1) }
                }
                cost.rest?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted, softWrap = false, maxLines = 1) }
                Money.priceAge(c)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
                Text("scanned ${Money.day(c.scannedAt)}", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            }
        }
        // Gone Cards never open here: the Collection lists owned Cards only (v0.1 has no history screen).
        TermButton(if (c.name == null) "Name it" else "Change printing", { picking = true })
        val fits = fitsQuery(c)
        if (fits != null && onFits != null) TermButton("Fits this commander", { onFits(fits) })
        ChoiceRow(Finish.entries.toList(), c.finish, { it.label }) { f -> scope.launch { container.collection.setFinish(c.uuid, f) } }
        ChoiceRow(Condition.entries.toList(), c.condition, { it.name }) { k -> scope.launch { container.collection.setCondition(c.uuid, k) } }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("decks: ", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            ChoiceRow(listOf(false, true), c.keepOut, { if (it) "keep out" else "use" }) { k -> scope.launch { container.collection.setKeepOut(c.uuid, k) } }
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            LocationMenu(state.locations, c.location, onSelect = { uuid ->
                uuid?.let { scope.launch { container.collection.move(c.uuid, it) } }
            }, allowAll = false, onNew = null)
        }
        var paidText by remember(c.uuid) { mutableStateOf("") }
        val paid = parseAmount(paidText)
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            SlimField(paidText, { paidText = it }, if (c.costSource == CostSource.UNKNOWN) "what it cost: kr, €, R$" else "a new Cost",
                Modifier.weight(1f), prompt = "paid › ", isError = paidText.isNotBlank() && paid == null)
            TermButton("set", { paid?.let { t -> paidText = ""; scope.launch { container.collection.setCost(c.uuid, t) } } }, enabled = paid != null)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            TermButton("Mark Gone", { ask = Ask.GONE })
            TermButton("Discard", { ask = Ask.DISCARD })
            if (giving != null) {
                Text("in trade: ${giving.label}", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
            } else {
                var choose by remember { mutableStateOf(false) }
                Box {
                    TermButton("Add to a Trade", { choose = true })
                    DropdownMenu(expanded = choose, onDismissRequest = { choose = false }) {
                        for (t in state.drafts.filter { it.open }) DropdownMenuItem(text = { Text(t.label) }, onClick = {
                            choose = false
                            scope.launch { container.collection.give(t.uuid, c.uuid) }
                        })
                        DropdownMenuItem(text = { Text("New Trade") }, onClick = {
                            choose = false
                            scope.launch { container.collection.give(container.collection.newTrade(), c.uuid) }
                        })
                    }
                }
            }
        }
    }

    if (picking) {
        PrintingPicker(container, c.name, c.lang, null, onPick = { p ->
            picking = false
            scope.launch { container.collection.confirm(c.uuid, p) }
        }, onDismiss = { picking = false })
    }

    // empty each time the dialog opens: a cancelled sale price is not kept
    var soldText by remember(c.uuid, ask) { mutableStateOf("") }
    ask?.let { a ->
        AlertDialog(
            onDismissRequest = { ask = null }, shape = androidx.compose.ui.graphics.RectangleShape,
            title = { Text(if (a == Ask.GONE) "Mark Gone?" else "Discard?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (a == Ask.GONE) "The Card left the Collection (traded, sold, given away). It stays in history. A sale price gives it a realised Gain under loc: Sold."
                    else "Delete this Card as if it never was: for a wrong scan or a duplicate.")
                    if (a == Ask.GONE) SlimField(soldText, { soldText = it }, "optional: kr, €, R$", Modifier.fillMaxWidth(),
                        prompt = "sold for › ", isError = soldText.isNotBlank() && parseAmount(soldText) == null)
                    val openGiving = state.drafts.find { it.open && c.uuid in it.give }
                    if (openGiving != null) Text("This Card is on the Give side of ${openGiving.label}: completing that Trade will be refused.")
                }
            },
            confirmButton = {
                TextButton(enabled = a != Ask.GONE || soldText.isBlank() || parseAmount(soldText) != null, onClick = {
                    val sold = parseAmount(soldText)
                    ask = null
                    scope.launch { if (a == Ask.GONE) container.collection.markGone(c.uuid, sold) else container.collection.discard(c.uuid) }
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
