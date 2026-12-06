package io.lldab.ossuary.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.lldab.ossuary.ui.theme.OnBackground
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.ListView
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.appendInlineContent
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import coil3.compose.AsyncImage
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.HearthStatus
import io.lldab.ossuary.data.HttpHearth
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.ui.theme.Bone
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.ui.theme.SurfaceVariant
import io.lldab.ossuary.ui.theme.OnViolet
import io.lldab.ossuary.ui.theme.Violet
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

fun finishGlyph(f: Finish?): String? = when (f) { Finish.FOIL -> "✦"; Finish.ETCHED -> "✧"; else -> null }

val FoilBrush = Brush.horizontalGradient(listOf(
    Color(0xFFFF4D4D), Color(0xFFFFA64D), Color(0xFFFFF04D), Color(0xFF4DFF88),
    Color(0xFF4DE1FF), Color(0xFF4D7BFF), Color(0xFFB04DFF),
))
val EtchedBrush = Brush.horizontalGradient(listOf(Color(0xFFB8B8C0), Color.White, Color(0xFFB8B8C0)))

/** The finish mark after a Card's name: a rainbow ✦ for foil, a silver ✧ for etched, nothing for non-foil. */
@Composable
fun FinishMark(f: Finish?, style: TextStyle = LocalTextStyle.current, modifier: Modifier = Modifier) {
    if (finishGlyph(f) == null) return
    MarkGlyph(f, style, modifier.padding(start = 4.dp))
}

/** The bare glyph of [FinishMark], no gap before it. */
@Composable
private fun MarkGlyph(f: Finish?, style: TextStyle, modifier: Modifier = Modifier) {
    val glyph = finishGlyph(f) ?: return
    Text(glyph, modifier, style = style.copy(brush = if (f == Finish.FOIL) FoilBrush else EtchedBrush),
        maxLines = 1, softWrap = false)
}

/** [OneLine] with the [finish] mark after it: only the text is cut with …, the mark always shows. */
@Composable
fun MarkedLine(
    text: String, finish: Finish?, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium,
    color: Color = Color.Unspecified,
) {
    if (finishGlyph(finish) == null) return OneLine(text, modifier, style, color)
    Row(modifier) {
        OneLine(text, Modifier.weight(1f, fill = false).alignByBaseline(), style, color)
        FinishMark(finish, style, Modifier.alignByBaseline())
    }
}

/** A title that wraps, the [finish] mark right after [name] (in the text flow), then [rest] ("· MH3 #250 · foil"). */
@Composable
fun MarkedTitle(name: String, finish: Finish?, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.titleMedium, rest: String = "") {
    if (finishGlyph(finish) == null) return Text(name + rest, modifier, style = style)
    val text = buildAnnotatedString { append(name); appendInlineContent("mark", finishGlyph(finish)!!); append(rest) }
    // the slot is wider and taller than the glyph (a gap either side), and the glyph is never clipped to it
    val mark = InlineTextContent(Placeholder(1.6.em, 1.3.em, PlaceholderVerticalAlign.TextCenter)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            MarkGlyph(finish, style.copy(lineHeight = 1.em), Modifier.wrapContentSize(unbounded = true))
        }
    }
    Text(text, modifier, style = style, inlineContent = mapOf("mark" to mark))
}

/** A card image from hearth (cached by Coil), or an empty card-shaped box. */
@Composable
fun CardImage(url: String?, modifier: Modifier = Modifier) {
    // Scryfall's JPGs fill the area outside a card's rounded corners with white: round the picture
    // a little more than the card (about 3.3% of the width) so none of it shows
    val m = modifier.clip(CARD_CORNERS).background(SurfaceVariant)
    if (url == null) {
        Box(m)
    } else {
        AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Fit, modifier = m)
    }
}

private val CARD_CORNERS = RoundedCornerShape(percent = 5)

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
        !enabled -> MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        isError -> MaterialTheme.colorScheme.error
        focused -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outline
    }
    val text = MaterialTheme.typography.bodyMedium.copy(
        color = textColor.takeOrElse { MaterialTheme.colorScheme.onSurface }.let { if (enabled) it else it.copy(alpha = 0.5f) },
    )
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
        // no weight: inside a horizontally scrolling row a weighted label is measured at zero width
        Text(label, style = style, color = color, maxLines = 1, softWrap = false)
        Text(" ]", Modifier.clearAndSetSemantics {}, style = style, color = color, softWrap = false)
    }
}

/**
 * One option of a toggle row: a violet block with dark text when selected, plain text otherwise.
 * [minHeight] is the touch target (40 dp; the colour chips use 32 dp).
 */
@Composable
fun TextToggle(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, minHeight: Dp = 40.dp, enabled: Boolean = true) {
    val (block, text) = toggleColors(selected, enabled)
    Box(
        modifier.heightIn(min = minHeight)
            .background(block)
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1, softWrap = false, color = text)
    }
}

/** A [TextToggle]'s block and text colours; disabled while selected: a dimmer violet block, the text still onPrimary. */
fun toggleColors(selected: Boolean, enabled: Boolean): Pair<Color, Color> = when {
    selected -> (if (enabled) Violet else Violet.copy(alpha = 0.75f)) to OnViolet
    enabled -> Color.Transparent to OnBackground
    else -> Color.Transparent to OnSurfaceMuted.copy(alpha = 0.5f)
}

/** A hairline between rows. */
@Composable
fun Hairline() {
    HorizontalDivider(thickness = 1.dp, color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
}

/**
 * The app's one snackbar with Undo. [scope] must outlive every screen (the activity's): [act] and the undo
 * run there, never in a screen's scope, so leaving the screen cannot cancel either.
 */
class Notifier(
    private val host: SnackbarHostState,
    private val scope: CoroutineScope,
    private val durable: CoroutineScope = scope,
) {
    /** A plain message, no Undo. */
    fun say(message: String, short: Boolean = false) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            host.showSnackbar(message, duration = if (short) SnackbarDuration.Short else SnackbarDuration.Long)
        }
    }

    /**
     * Runs [act] (false: it did nothing, no snackbar), then shows [message] with Undo; a tap runs [undo].
     * Both steps are not cancellable once started.
     */
    fun undoable(message: String, act: suspend () -> Boolean = { true }, undo: suspend () -> Unit) {
        scope.launch {
            if (!withContext(NonCancellable) { act() }) return@launch
            host.currentSnackbarData?.dismiss()
            if (host.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) {
                withContext(NonCancellable) { undo() }
            }
        }
    }

    /** Runs [act] (false: it did nothing, no snackbar), then says [message] with no Undo. */
    fun done(message: String, act: suspend () -> Boolean) {
        scope.launch { if (withContext(NonCancellable) { act() }) say(message) }
    }

    private val pending = mutableStateSetOf<String>()

    /** True while any [deferred] action waits: a plain message would replace its Undo. */
    fun anyPending(): Boolean = pending.isNotEmpty()

    /** [say] unless a [deferred] Undo is showing: that snackbar is not replaced. */
    fun sayUnlessPending(message: String, short: Boolean = false) {
        if (!anyPending()) say(message, short)
    }

    /** True from [deferred] until its [commit] has finished. */
    fun isPending(key: String): Boolean = key in pending

    /**
     * For what cannot be taken back once sent: shows [message] with Undo first, and runs [commit] unless Undo is
     * tapped (timeout, replaced, or the screen's scope cancelled). The commit runs in [durable], which outlives the
     * activity. While [key] is pending a second call with it is ignored. [finished] runs after the commit.
     */
    fun deferred(key: String, message: String, finished: () -> Unit = {}, commit: suspend () -> Unit) {
        if (!pending.add(key)) return
        scope.launch {
            var undo = false
            try {
                host.currentSnackbarData?.dismiss()
                undo = host.showSnackbar(message, actionLabel = "Undo", duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed
            } finally {
                durable.launch {
                    try {
                        if (!undo) commit()
                    } finally {
                        pending.remove(key)
                        finished()
                    }
                }
            }
        }
    }
}

/** The snackbar host in terminal style: dark block, 1 dp outline, mono Bone text, violet action, square. */
@Composable
fun TermSnackbarHost(host: SnackbarHostState) {
    SnackbarHost(host) { data ->
        Row(
            Modifier.padding(8.dp).fillMaxWidth().background(Color(0xFF151515))
                .border(1.dp, MaterialTheme.colorScheme.outline).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(data.visuals.message, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = Bone)
            data.visuals.actionLabel?.let { TermButton(it, { data.performAction() }, primary = true) }
        }
    }
}

val LocalNotifier = staticCompositionLocalOf<Notifier> { error("no Notifier provided") }

/**
 * A row of two fixed lines: [title] and [eur] on the first, [meta] and [sek] on the second; every row is
 * the same height, and the hairline runs the full width. The texts yield (one line, ellipsis); the prices
 * never wrap. Make it tappable with `Modifier.clickable`, not [tappable], so the hairline stays full width.
 */
@Composable
fun CardRow(
    title: String,
    meta: String,
    eur: String,
    sek: String?,
    modifier: Modifier = Modifier,
    thumb: Boolean = false,
    imageUrl: String? = null,
    finish: Finish? = null,
) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = if (thumb) 52.dp else 44.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
          if (thumb) {
            CardImage(imageUrl, Modifier.size(width = 34.dp, height = 48.dp))
            Spacer(Modifier.width(8.dp))
          }
          Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.Bottom) {
                MarkedLine(title, finish, Modifier.weight(1f), MaterialTheme.typography.bodyMedium)
                Text(eur, Modifier.padding(start = 8.dp), style = MaterialTheme.typography.bodySmall, color = Bone, softWrap = false, maxLines = 1)
            }
            Row(verticalAlignment = Alignment.Bottom) {
                OneLine(meta.ifEmpty { " " }, Modifier.weight(1f), MaterialTheme.typography.labelSmall, OnSurfaceMuted)
                Text(sek ?: " ", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted, softWrap = false, maxLines = 1)
            }
          }
        }
        Hairline()
    }
}

/** `view: rows ▾` with off, rows and grid. */
@Composable
fun ViewMenu(view: ListView, onSelect: (ListView) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        MenuChip("${view.shown} ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (v in ListView.entries) DropdownMenuItem(text = { Text(v.shown) }, onClick = { open = false; onSelect(v) })
        }
    }
}

/** A grid tile: the Card's face, its title and its Price, each on one line. */
@Composable
fun CardTile(title: String, eur: String, imageUrl: String?, modifier: Modifier = Modifier, finish: Finish? = null) {
    Column(modifier) {
        CardImage(imageUrl, Modifier.fillMaxWidth().aspectRatio(488f / 680f))
        MarkedLine(title, finish, style = MaterialTheme.typography.labelSmall)
        Text(eur, style = MaterialTheme.typography.labelSmall, color = Bone, softWrap = false, maxLines = 1)
    }
}

/** Three tiles to a row, inside a LazyColumn; a short last row leaves its empty cells. */
fun <T> LazyListScope.tileRows(items: List<T>, key: (T) -> Any, tile: @Composable (T, Modifier) -> Unit) {
    items(items.chunked(3), key = { key(it.first()) }) { chunk ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (x in chunk) tile(x, Modifier.weight(1f))
            repeat(3 - chunk.size) { Spacer(Modifier.weight(1f)) }
        }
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

/** A Location picker; with allowAll, null means every Location. onNew adds "New Location…". [chip] replaces the `loc: X ▾` label. */
@Composable
fun LocationMenu(
    locations: List<Location>,
    selected: String?,
    onSelect: (String?) -> Unit,
    allowAll: Boolean,
    onNew: (() -> Unit)?,
    prefix: String = "loc",
    noneLabel: String? = null,
    extras: List<Location> = emptyList(),
    chip: String? = null,
) {
    var open by remember { mutableStateOf(false) }
    val label = (locations + extras).find { it.uuid == selected }?.name ?: noneLabel ?: if (allowAll) "All" else "No Location"
    Box {
        MenuChip(chip ?: "$prefix: $label ▾") { open = true }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (allowAll) DropdownMenuItem(text = { Text("All Locations") }, onClick = { open = false; onSelect(null) })
            if (noneLabel != null) DropdownMenuItem(text = { Text("No Location") }, onClick = { open = false; onSelect(null) })
            for (loc in locations) {
                DropdownMenuItem(text = { Text(loc.name) }, onClick = { open = false; onSelect(loc.uuid) })
            }
            for (x in extras) DropdownMenuItem(text = { Text(x.name) }, onClick = { open = false; onSelect(x.uuid) })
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
