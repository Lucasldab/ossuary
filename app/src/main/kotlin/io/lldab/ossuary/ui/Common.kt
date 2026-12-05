package io.lldab.ossuary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.HearthStatus
import io.lldab.ossuary.data.HttpHearth
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.ui.theme.Bone
import io.lldab.ossuary.ui.theme.SurfaceVariant
import io.lldab.ossuary.ui.theme.VioletContainer

/** A Price or total: always bone white. */
@Composable
fun Amount(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium) {
    Text(text, modifier = modifier, style = style, color = Bone)
}

/** A card image from hearth (cached by Coil), or an empty card-shaped box. */
@Composable
fun CardImage(url: String?, modifier: Modifier = Modifier) {
    if (url == null) {
        Box(modifier.background(SurfaceVariant))
    } else {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Fit, modifier = modifier.background(SurfaceVariant))
    }
}

/** "1 Card", "3 Cards". */
fun counted(n: Int, one: String, many: String = one + "s"): String = "$n ${if (n == 1) one else many}"

fun waitingText(n: Int): String = counted(n, "change") + " waiting"

fun bannerText(state: CollectionState): String? = when (state.hearth) {
    HearthStatus.UNREACHABLE -> if (state.waiting == 0) "hearth unreachable" else "hearth unreachable · ${waitingText(state.waiting)}"
    HearthStatus.UNAUTHORIZED -> "hearth refused the token · see Settings"
    HearthStatus.NO_ADDRESS -> HttpHearth.NO_ADDRESS
    HearthStatus.OK, HearthStatus.UNKNOWN -> null
}

/** The banner under the top bar; a tap opens Settings, where every banner is fixed. */
@Composable
fun HearthBanner(state: CollectionState, onOpenSettings: () -> Unit) {
    val text = bannerText(state) ?: return
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenSettings).background(VioletContainer)
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** A Location picker; with allowAll, null means every Location. onNew adds "New Location…". */
@Composable
fun LocationMenu(
    locations: List<Location>,
    selected: String?,
    onSelect: (String?) -> Unit,
    allowAll: Boolean,
    onNew: (() -> Unit)?,
) {
    var open by remember { mutableStateOf(false) }
    val label = locations.find { it.uuid == selected }?.name ?: if (allowAll) "All Locations" else "No Location"
    Box {
        TextButton(onClick = { open = true }) { Text("$label ▾") }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowAll) DropdownMenuItem(text = { Text("All Locations") }, onClick = { open = false; onSelect(null) })
            for (loc in locations) {
                DropdownMenuItem(text = { Text(loc.name) }, onClick = { open = false; onSelect(loc.uuid) })
            }
            if (onNew != null) DropdownMenuItem(text = { Text("New Location…") }, onClick = { open = false; onNew() })
        }
    }
}

@Composable
fun NewLocationDialog(onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Location") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Deck box, Trade binder…") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One choice among a few (Finish, condition): a row of chips. */
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (o in options) FilterChip(selected = o == selected, onClick = { onSelect(o) }, label = { Text(label(o)) })
    }
}

/** A row that opens something, with the whole row clickable. */
fun Modifier.tappable(onClick: () -> Unit): Modifier = this.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
