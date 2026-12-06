package io.lldab.ossuary.ui.picker

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.tappable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import io.lldab.ossuary.ui.theme.Violet

/** Card names for a typed query: names starting with it first, then names containing it. */
fun searchNames(names: List<String>, query: String, limit: Int = 20): List<String> {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return emptyList()
    val (starts, rest) = names.filter { it.lowercase().contains(q) }.partition { it.lowercase().startsWith(q) }
    return (starts + rest).take(limit)
}

/** Adds a card by name: non-Latin cards, cards the camera cannot read, Unidentified Cards. */
@Composable
fun NameSearchField(names: List<String>, onPick: (String) -> Unit, modifier: Modifier = Modifier, emphasised: Boolean = false) {
    var query by remember { mutableStateOf("") }
    val focus = LocalFocusManager.current
    Column(modifier) {
        SlimField(
            query, { query = it }, if (emphasised) "Can't read it? Search by name" else "Search by name",
            Modifier.fillMaxWidth(), prompt = "› ", textColor = if (emphasised) Violet else Color.Unspecified,
        )
        // Filtering 30k names on the main thread for every keystroke, while the camera
        // analysis kept the other cores busy, dropped and misplaced typed letters on the
        // phone: filter off the main thread, once typing pauses.
        var hits by remember { mutableStateOf(emptyList<String>()) }
        LaunchedEffect(names, query) {
            if (query.isBlank()) {
                hits = emptyList()
            } else {
                delay(SEARCH_PAUSE_MS)
                hits = withContext(Dispatchers.Default) { searchNames(names, query, 8) }
            }
        }
        for (name in hits) {
            // a pick ends the typing: a focused field kept the keyboard up under the sheet and after it
            Text(name, Modifier.tappable { query = ""; focus.clearFocus(); onPick(name) })
        }
    }
}

private const val SEARCH_PAUSE_MS = 150L
