package io.lldab.ossuary.ui.scan

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.Typed
import io.lldab.ossuary.domain.parseLot
import io.lldab.ossuary.ui.OneLine
import io.lldab.ossuary.ui.SlimField
import io.lldab.ossuary.ui.TermButton
import io.lldab.ossuary.ui.collection.lotLineText

/**
 * One line on the Scan screen. No open Lot: `lot › 1 Play Booster, 65 kr  [ open ]`.
 * An open Lot: `lot: 1 Play Booster · 65 kr · 3 Cards  [ close ]`; every Card added meanwhile joins it.
 */
@Composable
fun LotLine(state: CollectionState, closing: Boolean, onOpen: (String, Typed) -> Unit, onClose: (Lot) -> Unit) {
    val lot = state.openLot
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (lot == null) {
            var text by remember { mutableStateOf("") }
            val parsed = parseLot(text)
            SlimField(text, { text = it }, "1 Play Booster, 65 kr", Modifier.weight(1f), prompt = "lot › ",
                isError = text.isNotBlank() && parsed == null)
            TermButton("open", { parsed?.let { (label, cost) -> text = ""; onOpen(label, cost) } }, enabled = parsed != null)
        } else {
            OneLine(lotLineText(lot, state.lotSize(lot.uuid)), Modifier.weight(1f), MaterialTheme.typography.labelMedium)
            TermButton(if (closing) "closing…" else "close", { onClose(lot) }, enabled = !closing)
        }
    }
}

/** The Lot line shows while the toggle is on, and always while a Lot is open (or closing); never on a Trade. */
fun showLotLine(toggleOn: Boolean, lotShowing: Boolean, toTrade: Boolean): Boolean = !toTrade && (toggleOn || lotShowing)
