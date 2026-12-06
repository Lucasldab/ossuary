package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.ui.TextToggle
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.semantics.Role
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
import io.lldab.ossuary.domain.Costs
import io.lldab.ossuary.domain.IdMode
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.parseSearch
import io.lldab.ossuary.domain.readId
import io.lldab.ossuary.domain.toggleId
import io.lldab.ossuary.domain.writeId
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardRow
import io.lldab.ossuary.ui.CardTile
import io.lldab.ossuary.ui.ViewMenu
import io.lldab.ossuary.ui.tileRows
import io.lldab.ossuary.domain.ListKind
import io.lldab.ossuary.domain.ListView
import io.lldab.ossuary.ui.MenuChip
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.theme.Violet
import io.lldab.ossuary.ui.LocationMenu
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.NewLocationDialog
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.ui.theme.VioletContainer
import io.lldab.ossuary.ui.LocalNotifier
import io.lldab.ossuary.data.Moved
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch

@Composable
fun CollectionScreen(container: AppContainer, initialQuery: String? = null, onOpenSettings: () -> Unit = {}, onDecks: () -> Unit = {}) {
    val state by container.state.collectAsState()
    val view = container.views.collectAsState().value.getValue(ListKind.COLLECTION)
    val scope = rememberCoroutineScope()
    var query by rememberSaveable(initialQuery) { mutableStateOf(initialQuery.orEmpty()) }
    var location by rememberSaveable(initialQuery) { mutableStateOf<String?>(null) }
    var sort by rememberSaveable { mutableStateOf(Sort.PRICE_HIGH) }
    var idMode by rememberSaveable { mutableStateOf(IdMode.FITS) }
    // A Card, not a group key: changing a Card's Finish or condition changes its group, and the detail stays on it.
    var openUuid by rememberSaveable { mutableStateOf<String?>(null) }
    var newLocation by remember { mutableStateOf(false) }
    var selection by remember { mutableStateOf(Selection()) }
    val notifier = LocalNotifier.current

    val search = parseSearch(query)
    val waiting = waitingForColours(state.cards, location).takeIf { search.usesTraits && it > 0 }
    val rows = groups(state.cards, query, location, sort)
    val sold = location == SOLD
    val open = openUuid?.let { groupContaining(state.cards, query, location, it) }
    val keys = rows.map { it.key }
    // never move Cards the user cannot see: a new search, Location, Sold view or sort starts over
    LaunchedEffect(query, location, sort) { selection = selection.clear() }
    LaunchedEffect(keys) { selection = selection.retain(keys) }
    val selecting = selection.active && !sold
    // The Card is gone (Marked Gone, discarded, unknown): no stale uuid stays saved.
    LaunchedEffect(openUuid, open == null) { if (openUuid != null && open == null) openUuid = null }
    // A Sold view with nothing left (the last sale price removed by a discard) falls back to every Location.
    // leave Sold when its last sale price is gone (a discard), not when a search matches nothing
    val anySold = state.cards.any { it.goneAt != null && it.soldEur != null }
    LaunchedEffect(sold, anySold, state.loaded) { if (state.loaded && sold && !anySold) location = null }
    // above the card detail's early return: closing the detail comes back to the same place in the list.
    // The grid keeps its own: a list row's index is no grid line's (3 tiles a line).
    val rowsState = rememberLazyListState()
    val gridState = rememberLazyListState()
    val listState = if (view == ListView.GRID) gridState else rowsState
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

    BackHandler(enabled = selecting) { selection = selection.clear() }
    fun moveTo(to: String) {
        val picked = rows.filter { it.key in selection.keys }.flatMap { it.cards }
        selection = selection.clear()
        val n = picked.count { it.location != to }
        if (n == 0) return notifier.say("Already there", short = true)
        var moved: Moved? = null
        notifier.undoable("Moved ${counted(n, "Card")} to ${state.locationName(to) ?: "another Location"}",
            act = { moved = container.collection.moveCards(picked.map { it.uuid }, to); moved != null },
        ) { moved?.let { container.collection.undoMoves(it) } }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        val shown = rows.flatMap { it.cards }
        val total = Money.total(shown)
        // both lines as tall as the bar's chips: the list must not jump under a finger that has just long-pressed
        if (selecting) Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            val chosen = rows.filter { it.key in selection.keys }
            OneLine("${counted(chosen.size, "row")} · ${counted(chosen.sumOf { it.cards.size }, "Card")}",
                Modifier.weight(1f), MaterialTheme.typography.titleMedium)
            LocationMenu(state.locations, null, onSelect = { it?.let(::moveTo) }, allowAll = false, onNew = null, chip = "move ›")
            MenuChip("cancel") { selection = selection.clear() }
        } else Row(Modifier.fillMaxWidth().heightIn(min = 36.dp), verticalAlignment = Alignment.CenterVertically) {
            Amount(if (sold) Money.both(Costs.cents(shown.sumOf { it.soldEur ?: 0.0 }), state.rates) else Money.totalText(total, state.rates),
                Modifier.alignByBaseline(), MaterialTheme.typography.titleMedium, softWrap = false, maxLines = 1)
            OneLine(
                listOfNotNull("", counted(shown.size, "Card"), waiting?.let { counted(it, "Card") + " waiting for colours" },
                    state.rates?.let { Money.rateNote(it) }).joinToString(" · "),
                Modifier.weight(1f).alignByBaseline(), MaterialTheme.typography.labelSmall, OnSurfaceMuted,
            )
        }
        headerCost(Costs.summary(shown), sold)?.let {
            OneLine(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
        }
        // the gear sits in the chip row (36 dp anyway), so it never sets the total's line height
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Row(Modifier.weight(1f).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically) {
                LocationMenu(state.locations, location, onSelect = { location = it }, allowAll = true, onNew = { newLocation = true },
                    extras = if (anySold) listOf(Location(SOLD, "Sold")) else emptyList())
                SortMenu(sort) { sort = it }
                MenuChip("Decks", onDecks)
                ViewMenu(view) { v -> scope.launch { container.settingsStore.setView(ListKind.COLLECTION, v) } }
            }
            IconButton(onClick = onOpenSettings, Modifier.size(40.dp)) { Icon(Icons.Filled.Settings, contentDescription = "Settings") }
        }
        SlimField(query, { query = it }, "Search: name, t:, id<=, s:", Modifier.fillMaxWidth().padding(top = 2.dp), prompt = "› ")
        unknownText(search)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
        val choice = readId(query)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            for (letter in "WUBRGC") TextToggle(
                letter.toString(), choice?.letters?.contains(letter) == true,
                { query = writeId(query, toggleId(choice, letter, idMode)) }, minHeight = 32.dp,
            )
            // never truncated: no fixed width, no wrapping; the row scrolls instead
            Box(
                Modifier.heightIn(min = 32.dp).clickable(role = Role.Button, onClick = {
                    if (choice != null) query = writeId(query, choice.copy(mode = choice.mode.next())) else idMode = idMode.next()
                }).padding(horizontal = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text((choice?.mode ?: idMode).label, style = MaterialTheme.typography.labelMedium, color = Violet, softWrap = false, maxLines = 1)
            }
        }
        if (rows.isEmpty()) Text(if (query.isBlank()) "No Cards here yet." else "No Cards match.", Modifier.padding(12.dp), color = OnSurfaceMuted)
        var finger by remember { mutableStateOf<Offset?>(null) }
        val haptics = LocalHapticFeedback.current
        val grid = view == ListView.GRID
        val order by rememberUpdatedState(keys)
        val drag = if (sold) Modifier else Modifier.pointerInput(grid) {
            longPressDrag(
                onStart = { at ->
                    rowAt(listState, at, size.width, grid, order.size, exact = true)?.let { i ->
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        selection = selection.dragStart(order, i)
                    } != null
                },
                onDrag = { at ->
                    finger = at
                    rowAt(listState, at, size.width, grid, order.size, exact = false)?.let { selection = selection.dragTo(order, it) }
                },
                onEnd = { finger = null; selection = selection.dragEnd() },
            )
        }
        // a finger held near the top or bottom scrolls the list, and the range follows the row now under it
        val density = LocalDensity.current
        LaunchedEffect(finger != null) {
            val edge = with(density) { EDGE_BAND.toPx() }
            val max = with(density) { EDGE_MAX_STEP.toPx() }
            while (true) {
                val at = finger ?: break
                val view = listState.layoutInfo.viewportSize
                val v = edgeSpeed(at.y, view.height.toFloat(), edge, max)
                if (v != 0f && listState.scrollBy(v) != 0f) {
                    rowAt(listState, at, view.width, grid, order.size, exact = false)?.let { selection = selection.dragTo(order, it) }
                }
                withFrameNanos { }
            }
        }
        LazyColumn(drag, state = listState) {
            fun price(g: Group) = if (sold) Money.parts(Costs.cents(g.cards.sumOf { it.soldEur ?: 0.0 }), false, state.rates)
                else Money.totalParts(g.total, state.rates)
            fun meta(g: Group): String {
                if (sold) return soldMeta(g)
                val inTrade = g.cards.count { state.tradeGiving(it.uuid) != null }
                return groupMeta(g) + if (inTrade > 0) " · $inTrade in trade" else ""
            }
            fun click(g: Group): Modifier = when {
                sold -> Modifier
                selecting -> Modifier.clickable { selection = selection.toggle(g.key) }
                else -> Modifier.clickable { openUuid = g.first.uuid }
            }
            fun picked(g: Group) = !sold && g.key in selection.keys
            if (grid) {
                tileRows(rows, { it.key }) { g, m ->
                    val look = if (picked(g)) Modifier.border(2.dp, Violet).background(VioletContainer) else Modifier
                    CardTile(groupTitle(g), price(g).eur, container.cardImage(g.first, small = false), m.then(look).then(click(g)), g.first.finish)
                }
            } else {
                items(rows, key = { it.key }) { g ->
                    val p = price(g)
                    val rowsView = view == ListView.ROWS
                    val look = if (picked(g)) Modifier.background(VioletContainer) else Modifier
                    CardRow(groupTitle(g), meta(g), p.eur, p.sek, look.then(click(g)), thumb = rowsView,
                        imageUrl = if (rowsView) container.cardImage(g.first, small = true) else null, finish = g.first.finish)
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

@Composable
private fun SortMenu(sort: Sort, onSelect: (Sort) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        MenuChip("sort: ${sort.label.lowercase()} ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (s in Sort.entries) DropdownMenuItem(text = { Text(s.label) }, onClick = { open = false; onSelect(s) })
        }
    }
}

private val EDGE_BAND = 72.dp
private val EDGE_MAX_STEP = 18.dp

/**
 * The row (or, in [grid], the tile in list order) under [at]. [exact]: only a row really under the finger, else the
 * nearest shown one, so a drag past the last row still reaches it.
 */
private fun rowAt(list: LazyListState, at: Offset, width: Int, grid: Boolean, count: Int, exact: Boolean): Int? {
    val items = list.layoutInfo.visibleItemsInfo
    if (items.isEmpty() || count == 0) return null
    val y = at.y.toInt()
    val item = items.find { y >= it.offset && y < it.offset + it.size }
        ?: if (exact) return null else if (y < items.first().offset) items.first() else items.last()
    val i = if (grid) item.index * 3 + (at.x / (width / 3f)).toInt().coerceIn(0, 2) else item.index
    return if (i < count) i else if (exact) null else count - 1
}

/**
 * Long-press, then drag in the same touch. Once the press holds, every change is taken in the Initial pass:
 * the list does not scroll and the row's own click does not fire on release. [onStart] false: not ours.
 */
private suspend fun PointerInputScope.longPressDrag(onStart: (Offset) -> Boolean, onDrag: (Offset) -> Unit, onEnd: () -> Unit) =
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val long = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        if (!onStart(long.position)) return@awaitEachGesture
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.find { it.id == long.id } ?: break
                val up = !change.pressed
                change.consume()
                if (up) break
                onDrag(change.position)
            }
        } finally {
            onEnd()
        }
    }
