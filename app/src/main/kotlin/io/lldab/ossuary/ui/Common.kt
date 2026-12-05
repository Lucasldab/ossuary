package io.lldab.ossuary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import io.lldab.ossuary.ui.theme.OnBackground
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.HearthStatus
import io.lldab.ossuary.data.HttpHearth
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.ui.theme.Bone
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.ui.theme.SurfaceVariant
import io.lldab.ossuary.ui.theme.VioletContainer

/** A Price or total: always bone white. */
@Composable
fun Amount(
    text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium,
    softWrap: Boolean = true, maxLines: Int = Int.MAX_VALUE,
) {
    Text(text, modifier = modifier, style = style, color = Bone, softWrap = softWrap, maxLines = maxLines)
}

/** A one-line label: never wraps, the end is cut with an ellipsis. */
@Composable
fun OneLine(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium, color: Color = Color.Unspecified) {
    Text(text, modifier = modifier, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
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

/**
 * A text field of 40 dp: 1 dp outline, the placeholder inside the box (no floating label), the primary colour
 * on the border while focused.
 */
@Composable
fun SlimField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    enabled: Boolean = true,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    isError: Boolean = false,
    textColor: Color = Color.Unspecified,
    prompt: String? = null,
) {
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val border = when {
        isError -> MaterialTheme.colorScheme.error
        focused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    val text = MaterialTheme.typography.bodyMedium.copy(color = textColor.takeOrElse { MaterialTheme.colorScheme.onSurface })
    BasicTextField(
        value = value, onValueChange = onValueChange, modifier = modifier,
        enabled = enabled, singleLine = singleLine, maxLines = maxLines, textStyle = text,
        keyboardOptions = keyboardOptions, interactionSource = source,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        decorationBox = { inner ->
            Box(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 40.dp)
                    .border(1.dp, border, MaterialTheme.shapes.small).padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = if (singleLine) Alignment.CenterStart else Alignment.TopStart,
            ) {
                Row {
                    if (prompt != null) Text(prompt, Modifier.clearAndSetSemantics {}, style = text, color = OnSurfaceMuted, softWrap = false)
                    Box(Modifier.weight(1f)) {
                        if (value.isEmpty()) Text(placeholder, style = text, color = OnSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        inner()
                    }
                }
            }
        },
    )
}

/** A menu button that reads as text (`loc: All ▾`): one line, never wraps. */
@Composable
fun MenuChip(label: String, onClick: () -> Unit) {
    Box(Modifier.heightIn(min = 36.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 8.dp), contentAlignment = Alignment.CenterStart) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = OnBackground, softWrap = false, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A terminal button: `[ label ]`, violet when [primary], bone otherwise, muted when disabled. */
@Composable
fun TermButton(label: String, onClick: () -> Unit, enabled: Boolean = true, primary: Boolean = false, modifier: Modifier = Modifier) {
    val color = when {
        !enabled -> OnSurfaceMuted.copy(alpha = 0.5f)
        primary -> MaterialTheme.colorScheme.primary
        else -> Bone
    }
    val style = MaterialTheme.typography.labelLarge
    // the brackets are drawn text outside the semantics, so the node's text is exactly the label
    Row(
        modifier.heightIn(min = 40.dp).clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("[ ", Modifier.clearAndSetSemantics {}, style = style, color = color, softWrap = false)
        Text(label, style = style, color = color, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        Text(" ]", Modifier.clearAndSetSemantics {}, style = style, color = color, softWrap = false)
    }
}

/** One option of a toggle row: a violet block with dark text when selected, plain text otherwise. */
@Composable
fun TextToggle(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier.heightIn(min = 32.dp)
            .background(if (selected) MaterialTheme.colorScheme.primary else Color.Transparent)
            .clickable(role = Role.RadioButton, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else OnBackground)
    }
}

/** A hairline between rows. */
@Composable
fun Hairline() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}

/** Shows a snackbar with Undo for an action that already happened; the undo runs only on a tap. */
class Notifier(private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun undoable(message: String, onUndo: suspend () -> Unit) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            if (host.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Short) == SnackbarResult.ActionPerformed) onUndo()
        }
    }
}

val LocalNotifier = staticCompositionLocalOf<Notifier?> { null }

/**
 * A row of two fixed lines: [title] and [eur] on the first, [meta] and [sek] on the second. The texts yield
 * (one line, ellipsis); the prices never wrap. [trailing] sits after both lines, centred.
 */
@Composable
fun CardRow(
    title: String,
    meta: String,
    eur: String,
    sek: String?,
    modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth()) {
    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.Bottom) {
                OneLine(title, Modifier.weight(1f), MaterialTheme.typography.bodyMedium)
                Text(eur, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = Bone, softWrap = false, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                OneLine(meta.ifEmpty { " " }, Modifier.weight(1f), MaterialTheme.typography.labelSmall, OnSurfaceMuted)
                Text(sek ?: " ", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted, softWrap = false, maxLines = 1)
            }
        }
        trailing?.invoke()
    }
    Hairline()
    }
}

/** `− 1 +` close together. */
@Composable
fun Stepper(value: Int, onMinus: () -> Unit, onPlus: () -> Unit, minusEnabled: Boolean = true, plusEnabled: Boolean = true) {
    val tight = PaddingValues(horizontal = 10.dp)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = onMinus, enabled = minusEnabled, contentPadding = tight, modifier = Modifier.defaultMinSize(minWidth = 36.dp)) { Text("−") }
        Text("$value", style = MaterialTheme.typography.titleMedium, maxLines = 1, softWrap = false)
        TextButton(onClick = onPlus, enabled = plusEnabled, contentPadding = tight, modifier = Modifier.defaultMinSize(minWidth = 36.dp)) { Text("+") }
    }
}

/** A Location picker; with allowAll, null means every Location. onNew adds "New Location…". */
@Composable
fun LocationMenu(
    locations: List<Location>,
    selected: String?,
    onSelect: (String?) -> Unit,
    allowAll: Boolean,
    onNew: (() -> Unit)?,
    prefix: String = "loc",
    noneLabel: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    val label = locations.find { it.uuid == selected }?.name ?: noneLabel ?: if (allowAll) "All" else "No Location"
    Box {
        MenuChip("$prefix: $label ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowAll) DropdownMenuItem(text = { Text("All Locations") }, onClick = { open = false; onSelect(null) })
            if (noneLabel != null) DropdownMenuItem(text = { Text("No Location") }, onClick = { open = false; onSelect(null) })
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
        onDismissRequest = onDismiss, shape = RectangleShape,
        title = { Text("New Location") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Deck box, Trade binder…") }) },
        confirmButton = { TextButton(enabled = name.isNotBlank(), onClick = { onCreate(name) }) { Text("Create") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** One choice among a few (Finish, condition): a row of chips. */
@Composable
fun <T> ChoiceRow(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (o in options) TextToggle(label(o), o == selected, { onSelect(o) })
    }
}

/** A row that opens something, with the whole row clickable. */
fun Modifier.tappable(onClick: () -> Unit): Modifier = this.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
