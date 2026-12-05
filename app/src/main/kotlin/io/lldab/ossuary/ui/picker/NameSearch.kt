package io.lldab.ossuary.ui.picker

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import io.lldab.ossuary.ui.tappable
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
    Column(modifier) {
        OutlinedTextField(
            query, { query = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text(if (emphasised) "Can't read it? Search by name" else "Search by name") },
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = if (emphasised) Violet else MaterialTheme.colorScheme.onSurface),
        )
        // The Scan screen recomposes on every camera frame: filtering 30k names each time
        // starved the main thread and dropped keystrokes. Recompute only when the query changes.
        val hits = remember(names, query) { searchNames(names, query, 8) }
        for (name in hits) {
            Text(name, Modifier.tappable { query = ""; onPick(name) })
        }
    }
}
