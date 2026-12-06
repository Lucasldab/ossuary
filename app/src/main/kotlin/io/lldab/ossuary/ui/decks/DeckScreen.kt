package io.lldab.ossuary.ui.decks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.data.Moved
import io.lldab.ossuary.domain.ListKind
import io.lldab.ossuary.domain.ListView
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.BuildLine
import io.lldab.ossuary.domain.Place
import io.lldab.ossuary.domain.boxes
import io.lldab.ossuary.domain.build
import io.lldab.ossuary.domain.pickAll
import io.lldab.ossuary.domain.pickIn
import io.lldab.ossuary.domain.coverage
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardRow
import io.lldab.ossuary.ui.CardTile
import io.lldab.ossuary.ui.ViewMenu
import io.lldab.ossuary.ui.tileRows
import io.lldab.ossuary.ui.Hairline
import io.lldab.ossuary.ui.LocalNotifier
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.TermButton
import io.lldab.ossuary.ui.TextToggle
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

/**
 * One Deck: what the Collection covers of it, what is missing, owned, shared. A Deck with a box (v0.7): each line's
 * state, moving Cards in and taking them `out`. Deleted: back.
 */
@Composable
fun DeckScreen(container: AppContainer, uuid: String, onFind: (String) -> Unit, onBack: () -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    val view = container.views.collectAsState().value.getValue(ListKind.DECKS)
    val notifier = LocalNotifier.current
    BackHandler(onBack = onBack)
    val deck = state.deck(uuid)
    var settings by remember(uuid) { mutableStateOf(false) }
    // `take from Zevlor?`: the line's name and the other Deck's box
    var taking by remember(uuid) { mutableStateOf<Pair<String, Place>?>(null) }
    if (deck == null) {
        // deleted, or never there (a restored route): once the database is read, go back
        if (state.loaded) LaunchedEffect(uuid) { onBack() }
        else Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
            TermButton("← Decks", onBack)
            Text("Opening the Deck…", color = OnSurfaceMuted)
        }
        return
    }
    val c = remember(deck, state.decks, state.cards) { coverage(deck, state.decks, state.cards) { state.locationName(it) } }
    val b = remember(deck, state.decks, state.cards) { build(deck, state.decks, state.cards) { state.locationName(it) } }
    val cards = container.collection
    /** Runs a building move with one Undo for all it moved; nothing moved: no snackbar. */
    fun moving(message: String, act: suspend () -> Moved?) {
        var moved: Moved? = null
        notifier.undoable(message, act = { moved = act(); moved != null }) { moved?.let { cards.undoMoves(it) } }
    }
    val rates = state.rates
    val body = MaterialTheme.typography.bodyMedium
    val small = MaterialTheme.typography.labelSmall
    val rowsView = view == ListView.ROWS
    fun image(id: String?, thumb: Boolean) = id?.let { container.imageUrl(it, small = thumb) }

    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        item { TermButton("← Decks", onBack) }
        item {
            Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                OneLine(deck.name, style = MaterialTheme.typography.titleLarge)
                OneLine(sourceText(deck), style = small, color = OnSurfaceMuted)
                errorText(deck)?.let { Text(it, style = small, color = MaterialTheme.colorScheme.error) }
                if (b == null) coverageParts(c, rates).let { (label, amount) -> LabelAmount(label, amount, MaterialTheme.typography.titleMedium) }
                else LabelAmount(buildHeader(b), buildMissingTotal(b).takeIf { b.lines.any { it.missing > 0 } }?.let { "≈" + Money.both(it, rates) }.orEmpty(),
                    MaterialTheme.typography.titleMedium)
                deck.location?.let { OneLine("loc: ${state.locationName(it) ?: "another Location"}", style = small, color = OnSurfaceMuted) }
                basicsText(c)?.let { OneLine(it, style = small, color = OnSurfaceMuted) }
            }
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                if (deck.archidektId != null) TermButton("Refresh", enabled = !deck.pending, onClick = { scope.launch { container.collection.refreshDeck(uuid) } })
                findQuery(deck)?.let { q -> TermButton("Find in Collection", { onFind(q) }) }
                TermButton("Settings", { settings = true })
                TermButton("Delete Deck", onClick = {
                    notifier.undoable("Deck deleted", act = { container.collection.deleteDeck(uuid); true }) { container.collection.restoreDeck(deck) }
                })
                ViewMenu(view) { v -> scope.launch { container.settingsStore.setView(ListKind.DECKS, v) } }
            }
            if (b == null) TermButton("build ›", { scope.launch { cards.startBuilding(uuid) } })
            else if (b.movable > 0) TermButton("build all ›", {
                moving(movedText(pickAll(b, state.cards, boxes(state.decks)).size, null, null)) { cards.moveAllIn(uuid) }
            })
        }
        if (b != null) {
            fun tap(l: BuildLine) {
                val from = l.elsewhere.firstOrNull()
                val deckBox = l.inDecks.firstOrNull()
                when {
                    from != null -> {
                        val card = pickIn(l.name, state.cards, boxes(state.decks)) ?: return
                        moving(movedText(1, card.name, state.locationName(card.location) ?: "another Location")) { cards.moveIn(uuid, l.name) }
                    }
                    deckBox != null -> taking = l.name to deckBox
                }
            }
            fun eur(l: BuildLine) = if (l.missing == 0) "" else buildMissingEur(l)?.let { "≈" + Money.eur(it) } ?: "no price"
            if (view == ListView.GRID) tileRows(b.lines, { "b:${it.side}:${it.name}" }) { l, m ->
                CardTile(wantedTitle(l.name, l.wanted), if (l.missing > 0) eur(l) else lineState(l), image(l.image, false), m.clickable { tap(l) }, l.finish)
            }
            else items(b.lines, key = { "b:${it.side}:${it.name}" }) { l ->
                CardRow(wantedTitle(l.name, l.wanted), lineState(l), eur(l), buildMissingEur(l)?.let { rates?.let { x -> Money.sek(it, x) } },
                    Modifier.clickable { tap(l) }, thumb = rowsView, imageUrl = if (rowsView) image(l.image, true) else null, finish = l.finish)
            }
            if (b.out.isNotEmpty()) {
                item { OneLine("out", Modifier.padding(top = 12.dp, start = 6.dp), MaterialTheme.typography.titleSmall) }
                items(b.out, key = { "x:" + it.uuid }) { card ->
                    CardRow(card.name ?: "Unidentified Card", "take out ›", card.priceEur?.let { Money.eur(it) }.orEmpty(),
                        card.priceEur?.let { rates?.let { x -> Money.sek(it, x) } },
                        Modifier.clickable { moving(tookText(1, card.name)) { cards.takeOut(listOf(card.uuid)) } }, finish = card.finish)
                }
                item { TermButton("take all out ›", { moving(tookText(b.out.size, null)) { cards.takeOut(b.out.map { it.uuid }) } }) }
            }
        }
        if (b == null && c.missing.isNotEmpty()) {
            item {
                Column(Modifier.padding(top = 12.dp, start = 6.dp)) {
                    missingHeaderParts(c, rates).let { (label, amount) -> LabelAmount(label, amount, MaterialTheme.typography.titleSmall) }
                    missingUnpricedText(c)?.let { OneLine(it, style = small, color = OnSurfaceMuted) }
                    rates?.let { OneLine(Money.rateNote(it), style = small, color = OnSurfaceMuted) }
                }
            }
            fun eur(r: io.lldab.ossuary.domain.MissingRow) = r.costEur?.let { "≈" + Money.eur(it) } ?: "no price"
            if (view == ListView.GRID) tileRows(c.missing, { "m:" + it.name }) { r, m -> CardTile(missingText(r), eur(r), image(r.image, false), m) }
            else items(c.missing, key = { "m:" + it.name }) { r ->
                val cost = r.costEur
                CardRow(missingText(r), "", eur(r), cost?.let { rates?.let { x -> Money.sek(it, x) } },
                    thumb = rowsView, imageUrl = if (rowsView) image(r.image, true) else null)
            }
        }
        if (b == null && c.owned.isNotEmpty()) {
            item { OneLine("Owned", Modifier.padding(top = 12.dp, start = 6.dp), MaterialTheme.typography.titleSmall) }
            if (view == ListView.GRID) tileRows(c.owned, { "o:" + it.name }) { r, m -> CardTile(wantedTitle(r.name, r.wanted), "", image(r.image, false), m, r.finish) }
            else items(c.owned, key = { "o:" + it.name }) {
                CardRow(wantedTitle(it.name, it.wanted), ownedMeta(it), "", null, thumb = rowsView, imageUrl = if (rowsView) image(it.image, true) else null,
                    finish = it.finish)
            }
        }
        if (b == null && c.shared.isNotEmpty()) {
            item { OneLine("Shared", Modifier.padding(top = 12.dp, start = 6.dp), MaterialTheme.typography.titleSmall) }
            if (view == ListView.GRID) tileRows(c.shared, { "s:" + it.name }) { r, m -> CardTile(wantedTitle(r.name, r.wanted), "", image(r.image, false), m, r.finish) }
            else items(c.shared, key = { "s:" + it.name }) {
                CardRow(wantedTitle(it.name, it.wanted), sharedMeta(it), "", null, thumb = rowsView, imageUrl = if (rowsView) image(it.image, true) else null,
                    finish = it.finish)
            }
        }
        if (c.notCardNames.isNotEmpty()) {
            item { OneLine("Not a Card name", Modifier.padding(top = 12.dp, start = 6.dp), MaterialTheme.typography.titleSmall) }
            items(c.notCardNames, key = { "u:$it" }) { n -> OneLine(n, Modifier.padding(horizontal = 6.dp, vertical = 4.dp), body); Hairline() }
        }
        if (deck.cards.isEmpty()) item {
            Text(if (deck.pending) "Waiting for hearth to read the Deck." else "No list yet. Refresh to read it again.",
                Modifier.padding(12.dp), color = OnSurfaceMuted)
        }
    }

    taking?.let { (name, place) ->
        AlertDialog(
            onDismissRequest = { taking = null }, shape = RectangleShape,
            text = { Text("take from ${place.name}?") },
            confirmButton = {
                TermButton("Take", primary = true, onClick = {
                    taking = null
                    moving(movedText(1, name, "Deck: ${place.name}")) { cards.takeFrom(uuid, name, place.location) }
                })
            },
            dismissButton = { TermButton("Cancel", { taking = null }) },
        )
    }

    if (settings) {
        var name by remember { mutableStateOf(deck.name) }
        var location by remember { mutableStateOf(deck.location) }
        var basics by remember { mutableStateOf(deck.basicLands) }
        AlertDialog(
            onDismissRequest = { settings = false }, shape = RectangleShape,
            title = { Text("Deck settings") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SlimField(name, { name = it }, "Name", Modifier.padding(top = 4.dp), isError = name.isBlank())
                    DeckLocationMenu(state.locations, location) { location = it }
                    TextToggle("count basic lands", basics, { basics = !basics }, Modifier.align(Alignment.Start))
                }
            },
            confirmButton = {
                TermButton("Save", primary = true, enabled = name.isNotBlank(), onClick = {
                    // nothing changed: no command
                    if (name.trim() != deck.name || location != deck.location || basics != deck.basicLands) {
                        scope.launch { container.collection.setDeck(uuid, name, location, basics) }
                    }
                    settings = false
                })
            },
            dismissButton = { TermButton("Cancel", { settings = false }) },
        )
    }
}

/** A label that gives way (ellipsis) and an amount that never does: its own unweighted slot. */
@Composable
private fun LabelAmount(label: String, amount: String, style: androidx.compose.ui.text.TextStyle) {
    Row(verticalAlignment = Alignment.Bottom) {
        OneLine(label, Modifier.weight(1f, fill = false), style)
        if (amount.isNotEmpty()) Amount(amount, Modifier.padding(start = 6.dp), style, softWrap = false, maxLines = 1)
    }
}
