package io.lldab.ossuary.ui.collection

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.domain.IdMode
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.parseSearch
import io.lldab.ossuary.domain.readId
import io.lldab.ossuary.domain.toggleId
import io.lldab.ossuary.domain.writeId
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardRow
import io.lldab.ossuary.ui.MenuChip
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.theme.Violet
import io.lldab.ossuary.ui.LocationMenu
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.NewLocationDialog
import io.lldab.ossuary.ui.tappable
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

@Composable
fun CollectionScreen(container: AppContainer, onOpenSettings: () -> Unit = {}) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(Sort.PRICE_HIGH) }
    var idMode by rememberSaveable { mutableStateOf(IdMode.FITS) }
    // A Card, not a group key: changing a Card's Finish or condition changes its group, and the detail stays on it.
    var openUuid by rememberSaveable { mutableStateOf<String?>(null) }
    var newLocation by remember { mutableStateOf(false) }

    val search = parseSearch(query)
    val waiting = waitingForColours(state.cards, location).takeIf { search.usesTraits && it > 0 }
    val rows = groups(state.cards, query, location, sort)
    val open = openUuid?.let { groupContaining(state.cards, query, location, it) }
    // The Card is gone (Marked Gone, discarded, unknown): no stale uuid stays saved.
    LaunchedEffect(openUuid, open == null) { if (openUuid != null && open == null) openUuid = null }
    if (open != null) {
        BackHandler { openUuid = null }
        Column(Modifier.fillMaxSize()) {
            TextButton(onClick = { openUuid = null }) { OneLine("← ${groupLabel(open)}") }
            LazyColumn {
                items(open.cards, key = { it.uuid }) { c ->
                    CardDetail(container, c, onFits = { q -> query = q; location = null; openUuid = null })
                    HorizontalDivider()
                }
            }
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        val shown = rows.flatMap { it.cards }
        val total = Money.total(shown)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Amount(Money.totalText(total, state.rates), Modifier.alignByBaseline(), MaterialTheme.typography.titleMedium, softWrap = false, maxLines = 1)
            OneLine(
                listOfNotNull("", counted(shown.size, "Card"), waiting?.let { counted(it, "Card") + " waiting for colours" },
                    state.rates?.let { Money.rateNote(it) }).joinToString(" · "),
                Modifier.weight(1f).alignByBaseline(), MaterialTheme.typography.labelSmall, OnSurfaceMuted,
            )
            IconButton(onClick = onOpenSettings, Modifier.size(36.dp)) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
        }
        // More menu chips (a Decks chip later) go at the end of this row.
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            LocationMenu(state.locations, location, onSelect = { location = it }, allowAll = true, onNew = { newLocation = true })
            SortMenu(sort) { sort = it }
        }
        SlimField(query, { query = it }, "Search: name, t:, id<=, s:", Modifier.fillMaxWidth().padding(top = 6.dp))
        unknownText(search)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
        val choice = readId(query)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            for (letter in "WUBRGC") FilterChip(
                selected = choice?.letters?.contains(letter) == true,
                onClick = { query = writeId(query, toggleId(choice, letter, idMode)) },
                label = { Text(letter.toString(), style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.height(32.dp),
            )
            TextButton(onClick = {
                if (choice != null) query = writeId(query, choice.copy(mode = choice.mode.next())) else idMode = idMode.next()
            }, Modifier.height(32.dp), contentPadding = PaddingValues(horizontal = 8.dp)) {
                OneLine((choice?.mode ?: idMode).label, style = MaterialTheme.typography.labelMedium, color = Violet)
            }
        }
        if (rows.isEmpty()) Text(if (query.isBlank()) "No Cards here yet." else "No Cards match.", Modifier.padding(12.dp), color = OnSurfaceMuted)
        LazyColumn {
            items(rows, key = { it.key }) { g ->
                val inTrade = g.cards.count { state.tradeGiving(it.uuid) != null }
                val price = Money.totalParts(g.total, state.rates)
                CardRow(groupTitle(g), groupMeta(g) + if (inTrade > 0) " · $inTrade in trade" else "", price.eur, price.sek,
                    Modifier.tappable { openUuid = g.first.uuid })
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

@Composable
private fun SortMenu(sort: Sort, onSelect: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        MenuChip("${sort.label} ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (s in Sort.entries) DropdownMenuItem(text = { Text(s.label) }, onClick = { open = false; onSelect(s) })
        }
    }
}
