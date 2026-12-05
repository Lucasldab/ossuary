package io.lldab.ossuary.ui.picker

import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Price
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates

data class PickerRow(
    val printing: Printing,
    val suggested: Boolean,
    val year: String?,
    val nonfoil: Price?,
    val foil: Price?,
    val etched: Price?,
    /** The Finishes this Printing exists in, hearth's order; empty when hearth did not say. */
    val offered: List<Finish> = emptyList(),
) {
    fun price(f: Finish): Price? = when (f) {
        Finish.NONFOIL -> nonfoil
        Finish.FOIL -> foil
        Finish.ETCHED -> etched
    }
}

/**
 * The picker's rows: hearth's order, but the Suggested printing first, then the Card's
 * language. A filter matches a set code from its start, or anywhere in the set name.
 */
fun pickerRows(printings: List<Printing>, filter: String, suggestedId: String?, lang: String, rates: Rates?): List<PickerRow> {
    val f = filter.trim().lowercase()
    return printings
        .filter { f.isEmpty() || it.set.lowercase().startsWith(f) || it.setName?.lowercase()?.contains(f) == true }
        .sortedWith(compareByDescending<Printing> { it.scryfallId == suggestedId }.thenByDescending { it.lang == lang })
        .map {
            PickerRow(
                printing = it,
                suggested = it.scryfallId == suggestedId,
                year = it.released?.take(4),
                nonfoil = Money.priceOf(it, Finish.NONFOIL, rates),
                foil = Money.priceOf(it, Finish.FOIL, rates),
                etched = Money.priceOf(it, Finish.ETCHED, rates),
                offered = it.finishes.mapNotNull { f -> Finish.entries.find { e -> e.name.lowercase() == f } },
            )
        }
}
