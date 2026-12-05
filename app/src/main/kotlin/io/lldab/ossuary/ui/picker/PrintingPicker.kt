package io.lldab.ossuary.ui.picker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.HearthException
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Price
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardImage
import io.lldab.ossuary.ui.tappable
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.ui.theme.Violet

private sealed interface Load {
    data object Loading : Load
    data class Ready(val printings: List<Printing>) : Load
    data class Failed(val why: String) : Load
}

/**
 * Every Printing of a Card name, to pick one (a tap here confirms: D7). Needs hearth;
 * images already cached still show offline. A null name starts with the name search.
 */
@Composable
fun PrintingPicker(
    container: AppContainer,
    name: String?,
    lang: String,
    suggestedId: String?,
    onPick: (Printing) -> Unit,
    onDismiss: () -> Unit,
) {
    val state by container.state.collectAsState()
    var chosenName by remember { mutableStateOf(name) }
    var filter by remember { mutableStateOf("") }
    val names by produceState(emptyList<String>(), chosenName) {
        if (chosenName == null) value = container.collection.names()
    }
    var load by remember { mutableStateOf<Load>(Load.Loading) }
    LaunchedEffect(chosenName) {
        val n = chosenName ?: return@LaunchedEffect
        load = Load.Loading
        load = try {
            Load.Ready(container.collection.printings(n, lang))
        } catch (e: HearthException) {
            Load.Failed(if (e.code == null) "hearth unreachable: picking a Printing needs hearth" else (e.message ?: "hearth failed"))
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(chosenName ?: "Name this Card", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
                val n = chosenName
                if (n == null) {
                    NameSearchField(names, onPick = { chosenName = it })
                    return@Column
                }
                OutlinedTextField(filter, { filter = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Set code") })
                when (val l = load) {
                    Load.Loading -> Text("Asking hearth…", color = OnSurfaceMuted)
                    is Load.Failed -> Text(l.why, color = MaterialTheme.colorScheme.error)
                    is Load.Ready -> {
                        val rows = pickerRows(l.printings, filter, suggestedId, lang, state.rates)
                        if (rows.isEmpty()) Text("No Printing matches", color = OnSurfaceMuted)
                        LazyColumn {
                            items(rows, key = { it.printing.scryfallId }) { row ->
                                PrintingRow(container, row, state.rates, onClick = { onPick(row.printing) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PrintingRow(container: AppContainer, row: PickerRow, rates: Rates?, onClick: () -> Unit) {
    val p = row.printing
    Row(Modifier.tappable(onClick), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        CardImage(container.imageUrl(p.scryfallId), Modifier.size(width = 50.dp, height = 70.dp))
        Column(Modifier.weight(1f)) {
            Text(
                (if (row.suggested) "◆ " else "") + "${p.set.uppercase()} · ${p.setName ?: ""}",
                color = if (row.suggested) Violet else MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(listOfNotNull("#${p.number}", row.year, p.lang.uppercase().takeIf { p.lang != "en" }).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            if (row.offered.isNotEmpty()) {
                for (f in row.offered) Amount(priceLine(f.label, row.price(f), rates), style = MaterialTheme.typography.bodySmall)
            } else {
                Amount(priceLine("non-foil", row.nonfoil, rates), style = MaterialTheme.typography.bodySmall)
                row.foil?.let { Amount(priceLine("foil", it, rates), style = MaterialTheme.typography.bodySmall) }
                if (row.foil == null) row.etched?.let { Amount(priceLine("etched", it, rates), style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
}

private fun priceLine(label: String, price: Price?, rates: Rates?): String =
    "$label " + (price?.let { (if (it.approx) "≈" else "") + Money.both(it.eur, rates) } ?: "no price")
