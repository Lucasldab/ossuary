package io.lldab.ossuary.ui.scan

import io.lldab.ossuary.ui.MarkedTitle
import io.lldab.ossuary.ui.MenuChip
import io.lldab.ossuary.ui.TermButton
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import io.lldab.ossuary.data.AppContainer
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.recognize.Corners
import io.lldab.ossuary.recognize.MlKitTextSource
import io.lldab.ossuary.recognize.NameCatalog
import io.lldab.ossuary.recognize.Recognition
import io.lldab.ossuary.recognize.Recognizer
import io.lldab.ossuary.ui.Amount
import io.lldab.ossuary.ui.CardImage
import io.lldab.ossuary.ui.ChoiceRow
import io.lldab.ossuary.ui.LocalNotifier
import io.lldab.ossuary.ui.LocationMenu
import io.lldab.ossuary.ui.TextToggle
import io.lldab.ossuary.ui.NewLocationDialog
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.Stepper
import io.lldab.ossuary.ui.counted
import io.lldab.ossuary.ui.picker.NameSearchField
import io.lldab.ossuary.ui.picker.PrintingPicker
import io.lldab.ossuary.ui.theme.Background
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.data.Lookup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

private const val OFFER_SEARCH_AFTER_MS = 4_000L

/** How long a lookup may hold the sheet in `loading`: scanning has to work offline, but hearth
 * fetches an uncached Printing from Scryfall, which took over 3 s on the phone. */
private const val LOOKUP_TIMEOUT_MS = 8_000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(container: AppContainer) {
    val context = LocalContext.current
    val state by container.state.collectAsState()
    val scope = rememberCoroutineScope()
    val lotOn by container.lotLine.collectAsState()
    val lotShowing = state.openLot != null
    val notifier = LocalNotifier.current

    var hasCamera by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val askCamera = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { hasCamera = it }
    LaunchedEffect(Unit) { if (!hasCamera) askCamera.launch(Manifest.permission.CAMERA) }

    // The name list is on the phone (refreshed by sync whenever hearth's version changes).
    val catalogVersion by container.collection.catalogVersion.collectAsState(initial = null)
    val names by produceState(emptyList<String>(), catalogVersion) { value = container.collection.names() }
    val source = remember { MlKitTextSource() }
    val recognizer = remember { AtomicReference<Recognizer<ImageProxy>?>(null) }
    LaunchedEffect(names) {
        recognizer.set(if (names.isEmpty()) null else withContext(Dispatchers.Default) { Recognizer(source, NameCatalog(names)) })
    }

    // Frames arrive on the camera's thread; results reach Compose through flows.
    val paused = remember { AtomicBoolean(false) }
    val inView = remember { MutableStateFlow<String?>(null) }
    val lastSeen = remember { MutableStateFlow(System.currentTimeMillis()) }
    val recognitions = remember { MutableSharedFlow<Recognition>(extraBufferCapacity = 4) }
    val analyzer = remember {
        ImageAnalysis.Analyzer { frame ->
            try {
                val r = recognizer.get()
                if (r != null && !paused.get()) {
                    val got = runBlocking { r.feed(frame) }
                    inView.value = r.inView
                    if (r.inView != null) lastSeen.value = System.currentTimeMillis()
                    if (got != null) recognitions.tryEmit(got)
                }
            } catch (e: Exception) {
                // a failed frame is just a dropped frame
            } finally {
                frame.close()
            }
        }
    }

    var sheet by remember { mutableStateOf<ScanSheet?>(null) }
    var picking by remember { mutableStateOf(false) }
    var newLocation by remember { mutableStateOf(false) }
    // set from the Add tap until the Cards are in: a second tap must not add them twice
    var adding by remember { mutableStateOf(false) }
    // A Lot closes only when its snackbar goes without Undo: the close cannot be taken back once sent.
    val focus = LocalFocusManager.current
    fun closeLot(lot: Lot) {
        // the keyboard would cover the snackbar and its Undo
        focus.clearFocus()
        notifier.deferred(lot.uuid, "Closing Lot ${lot.label}: ${counted(state.lotSize(lot.uuid), "Card")}") {
            container.collection.closeLot(lot.uuid)
        }
    }
    // while a close waits on its Undo the Lot counts as closed: new Cards do not join it
    val joining = joiningLot(state.openLot, state.openLot?.let { notifier.isPending(it.uuid) } == true)
    val reading by inView.collectAsState()
    val seenAt by lastSeen.collectAsState()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(1_000); now = System.currentTimeMillis() } }

    var lookupJob by remember { mutableStateOf<Job?>(null) }

    fun open(s: ScanSheet) {
        paused.set(true)
        sheet = s
        lookupJob?.cancel()
        lookupJob = scope.launch {
            val l = withTimeoutOrNull(LOOKUP_TIMEOUT_MS) {
                container.collection.lookup(s.name, s.suggestedSet, s.suggestedNumber, s.lang)
            } ?: Lookup(null, null)
            sheet = sheet?.takeIf { it.name == s.name }?.withLookup(l)
        }
    }

    fun close() {
        lookupJob?.cancel()
        sheet = null
        paused.set(false)
    }

    LaunchedEffect(Unit) {
        recognitions.collect { rec ->
            when (rec) {
                is Recognition.Card -> if (sheet == null) open(ScanSheet.of(rec))
                Recognition.Token -> notifier.sayUnlessPending("Tokens and emblems are not Cards", short = true)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (hasCamera) {
            CameraPreview(analyzer, Modifier.fillMaxSize(), onClosed = { source.close() })
        } else {
            Text("No camera permission: add Cards by name.", Modifier.align(Alignment.Center), color = OnSurfaceMuted)
        }
        Column(Modifier.fillMaxWidth().background(Background.copy(alpha = 0.85f)).padding(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                LocationMenu(state.locations, state.defaultLocation, onSelect = { uuid ->
                    uuid?.let { scope.launch { container.collection.setDefaultLocation(it) } }
                }, allowAll = false, onNew = { newLocation = true }, prefix = "to")
                if (state.scanTrade == null) TextToggle("lot", selected = lotOn || lotShowing, enabled = !lotShowing,
                    onClick = { scope.launch { container.settingsStore.setLotLine(!lotOn) } })
            }
            // the Lot line is for the Collection; scans to a Trade's Get side are costed by the Trade
            if (showLotLine(lotOn, lotShowing, state.scanTrade != null)) LotLine(state, closing = state.openLot?.let { notifier.isPending(it.uuid) } == true,
                onOpen = { label, cost ->
                    scope.launch {
                        if (container.collection.openLot(label, cost) == null) notifier.sayUnlessPending("Close the open Lot first", short = true)
                    }
                },
                onClose = { closeLot(it) })
            val openTrades = state.drafts.filter { it.open }
            if (openTrades.isNotEmpty()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Switch(checked = state.scanTrade != null, onCheckedChange = { on ->
                        scope.launch { container.collection.setScanTrade(if (on) openTrades.first().uuid else null) }
                    })
                    if (state.scanTrade == null) {
                        OneLine("Scans go to the Collection", style = MaterialTheme.typography.labelMedium)
                    } else {
                        var open by remember { mutableStateOf(false) }
                        Box {
                            MenuChip("to: Get side of ${state.draft(state.scanTrade!!)?.label ?: "a Trade"} ▾") { open = true }
                            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                                for (t in openTrades) DropdownMenuItem(text = { Text(t.label) }, onClick = {
                                    open = false
                                    scope.launch { container.collection.setScanTrade(t.uuid) }
                                })
                            }
                        }
                    }
                }
            }
            val offerSearch = hasCamera && now - seenAt > OFFER_SEARCH_AFTER_MS
            NameSearchField(names, onPick = { open(ScanSheet.ofName(it)) }, emphasised = offerSearch || !hasCamera)
            if (names.isEmpty()) Text("No name list yet: sync with hearth (Settings).", color = OnSurfaceMuted)
        }
        reading?.let {
            Text(it, style = MaterialTheme.typography.titleLarge, modifier = Modifier.align(Alignment.Center)
                .background(Background.copy(alpha = 0.7f)).padding(8.dp))
        }
    }

    if (newLocation) {
        NewLocationDialog(onDismiss = { newLocation = false }, onCreate = { name ->
            newLocation = false
            scope.launch { container.collection.setDefaultLocation(container.collection.addLocation(name)) }
        })
    }

    val s = sheet ?: return
    ModalBottomSheet(onDismissRequest = { close() }, shape = androidx.compose.ui.graphics.RectangleShape) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CardImage(s.printing?.let { container.imageUrl(it.scryfallId) }, Modifier.size(width = 110.dp, height = 153.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    MarkedTitle(s.name, s.finish, style = MaterialTheme.typography.titleMedium)
                    Text(
                        when {
                            s.loading -> "Asking hearth…"
                            s.printing == null -> "Printing unknown (no answer from hearth)" +
                                (s.suggestedSet?.let { " · read ${it.uppercase()} #${s.suggestedNumber}" } ?: "")
                            else -> "${s.printing.set.uppercase()} #${s.printing.number}" +
                                (if (s.suggested) " · Suggested printing" else if (!s.picked) " · default Printing" else "")
                        },
                        style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted,
                    )
                    Amount(s.price(state.rates)?.let { (if (it.approx) "≈" else "") + Money.both(it.eur, state.rates) } ?: "no price", softWrap = false)
                    if (s.lang != "en") Text("EN price", style = MaterialTheme.typography.labelSmall, color = OnSurfaceMuted)
                }
            }
            ChoiceRow(s.finishes, s.finish, { it.label }) { sheet = s.copy(finish = it) }
            ChoiceRow(Condition.entries.toList(), s.condition, { it.name }) { sheet = s.copy(condition = it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // only a known code reaches the sheet: hearth refuses an empty one
                var langText by remember(s.name) { mutableStateOf(s.lang) }
                SlimField(langText, { v -> val t = v.take(3); langText = t; sheet = sheet?.withLang(t) }, "Lang",
                    Modifier.width(64.dp), isError = langText.trim().lowercase() !in Corners.LANG_CODES)
                if (state.scanTrade == null) {
                    val lot = joining
                    if (lot != null) {
                        OneLine("lot: ${lot.label}", Modifier.weight(1f), MaterialTheme.typography.labelMedium, OnSurfaceMuted)
                    } else {
                        SlimField(s.paid, { v -> sheet = sheet?.copy(paid = v) }, if (s.quantity > 1) "each, optional" else "optional",
                            Modifier.weight(1f), isError = !s.paidOk, prompt = "paid › ")
                    }
                }
                Stepper(s.quantity, onMinus = { sheet = s.withQuantity(s.quantity - 1) }, onPlus = { sheet = s.withQuantity(s.quantity + 1) })
            }
            val location = state.defaultLocation
            if (location == null && state.scanTrade == null) Text("Sync with hearth first: there is no Location yet.", color = MaterialTheme.colorScheme.error)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val trade = state.scanTrade
                TermButton(if (trade != null) s.tradeLabel else s.addLabel, primary = true, enabled = (trade != null || location != null) && !s.loading && !adding && (state.scanTrade != null || joining != null || s.paidOk), onClick = {
                    adding = true
                    scope.launch {
                        var added = true
                        try {
                            if (trade != null) added = container.collection.addGet(trade, s.draft(""), s.quantity)
                            else container.collection.add(s.draft(location ?: return@launch, joining?.uuid), s.quantity)
                            close()
                        } finally {
                            adding = false
                        }
                        // the app's one snackbar: a Lot close's Undo is never hidden under a second one
                        notifier.sayUnlessPending(short = true, message =
                            if (!added) "That Trade is no longer open"
                            else "Added ${s.quantity}× ${s.name}" + (if (trade != null) " to the Get side" else joining?.let { " to Lot ${it.label}" } ?: "") +
                                if (s.confirms) "" else " (Unconfirmed)")
                    }
                })
                TermButton("Change printing", { picking = true }, enabled = !s.loading)
            }
        }
    }

    if (picking) {
        PrintingPicker(container, s.name, s.lang, s.printing?.takeIf { s.suggested }?.scryfallId,
            onPick = { p -> picking = false; sheet = s.picked(p) }, onDismiss = { picking = false })
    }
}
