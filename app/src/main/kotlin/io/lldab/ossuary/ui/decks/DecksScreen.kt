package io.lldab.ossuary.ui.decks

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import io.lldab.ossuary.data.awaitState
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.archidektId
import io.lldab.ossuary.domain.coverage
import io.lldab.ossuary.domain.parseDeckList
import io.lldab.ossuary.ui.CardRow
import io.lldab.ossuary.ui.LocationMenu
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.TermButton
import io.lldab.ossuary.ui.TextToggle
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

/** The Decks, each with how much of it the Collection covers; a new Deck comes from one box. */
@Composable
fun DecksScreen(container: AppContainer, onOpen: (String) -> Unit, onBack: () -> Unit) {
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    var adding by rememberSaveable { mutableStateOf(false) }
    BackHandler { if (adding) adding = false else onBack() }

    if (adding) {
        var text by rememberSaveable { mutableStateOf("") }
        var name by rememberSaveable { mutableStateOf("") }
        var location by rememberSaveable { mutableStateOf<String?>(null) }
        var basics by rememberSaveable { mutableStateOf(false) }
        val id = archidektId(text)
        val lines = remember(text) { if (id == null) parseDeckList(text) else emptyList() }
        val badLink = id == null && text.contains("archidekt.com", ignoreCase = true)
        val ready = if (id != null) true else !badLink && name.isNotBlank() && lines.isNotEmpty()
        var busy by remember { mutableStateOf(false) }
        Column(Modifier.fillMaxSize().padding(horizontal = 8.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            TermButton("← Decks", { adding = false })
            SlimField(text, { text = it }, "Archidekt link or deck id, or paste a list", Modifier.fillMaxWidth(), singleLine = false, prompt = "› ")
            val hint = when {
                text.isBlank() -> null
                id != null -> "Archidekt deck $id"
                badLink -> "Not an Archidekt link or deck id"
                else -> listPreview(lines)
            }
            hint?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted) }
            SlimField(name, { name = it }, if (id != null) "Name (Archidekt's if empty)" else "Name", Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                DeckLocationMenu(state.locations, location) { location = it }
                TextToggle("count basic lands", basics, { basics = !basics })
            }
            TermButton("Add", primary = true, enabled = ready && !busy, onClick = {
                if (busy) return@TermButton
                busy = true   // a second tap while the first is saving would make a second Deck
                scope.launch {
                    val uuid = if (id != null) container.collection.addDeck(name, Deck.ARCHIDEKT + id, location, basics)
                    else container.collection.addDeck(name, Deck.PASTED, location, basics, lines)
                    container.state.awaitState { it.deck(uuid) != null }
                    adding = false
                    onOpen(uuid)
                }
            })
        }
        return
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TermButton("← Collection", onBack)
            TermButton("New Deck", { adding = true }, primary = true)
        }
        if (state.decks.isEmpty()) Text("No Decks yet.", Modifier.padding(12.dp), color = OnSurfaceMuted)
        LazyColumn {
            items(state.decks.sortedBy { it.name.lowercase() }, key = { it.uuid }) { d ->
                val c = remember(d, state.decks, state.cards) { coverage(d, state.decks, state.cards) { state.locationName(it) } }
                val row = deckRow(d, c, state.rates)
                CardRow(row.title, row.meta, row.eur, row.sek, Modifier.clickable { onOpen(d.uuid) })
            }
        }
    }
}

/** `Location: name ▾`, or `Location: none ▾`; the first item clears it. */
@Composable
internal fun DeckLocationMenu(locations: List<Location>, selected: String?, onSelect: (String?) -> Unit) {
    LocationMenu(locations, selected, onSelect, allowAll = false, onNew = null, prefix = "Location", noneLabel = "none")
}
