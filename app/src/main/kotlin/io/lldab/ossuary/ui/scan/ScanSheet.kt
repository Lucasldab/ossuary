package io.lldab.ossuary.ui.scan

import io.lldab.ossuary.data.Lookup
import io.lldab.ossuary.domain.CardDraft
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Price
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.parseAmount
import io.lldab.ossuary.domain.finishOptions
import io.lldab.ossuary.recognize.Corners
import io.lldab.ossuary.recognize.Recognition

/**
 * The sheet over the camera for one recognised (or searched) Card name. It confirms
 * only when the shown Printing is the Suggested printing (the Confirm button) or was
 * picked in the picker: D7.
 */
data class ScanSheet(
    val name: String,
    val printing: Printing? = null,
    val suggested: Boolean = false,
    val picked: Boolean = false,
    val suggestedSet: String? = null,
    val suggestedNumber: String? = null,
    val finish: Finish = Finish.NONFOIL,
    val condition: Condition = Condition.NM,
    val lang: String = "en",
    val quantity: Int = 1,
    /** The Paid field as typed: optional, what each Card cost. */
    val paid: String = "",
    val loading: Boolean = true,
) {
    val confirms: Boolean get() = printing != null && (suggested || picked)
    val addLabel: String get() = if (confirms) "Confirm" else "Add unconfirmed"
    /** False while the Paid field holds something that is not an amount (the add button waits). */
    val paidOk: Boolean get() = paid.isBlank() || parseAmount(paid) != null

    /** The add button while scans go to a Trade's Get side. */
    val tradeLabel: String get() = if (confirms) "Confirm to Get side" else "Get side, unconfirmed"

    /** The Finishes the shown Printing exists in (all three while unknown). */
    val finishes: List<Finish>
        get() = printing?.finishOptions ?: Finish.entries.toList()

    fun withLookup(l: Lookup): ScanSheet =
        if (picked) copy(loading = false) else withPrinting(l.suggested ?: l.default, suggested = l.suggested != null, picked = false)

    fun picked(p: Printing): ScanSheet = withPrinting(p, suggested = false, picked = true)

    /** A known language code (any case, spaces aside) replaces the language; anything else keeps it. */
    fun withLang(input: String): ScanSheet = input.trim().lowercase().takeIf { it in Corners.LANG_CODES }?.let { copy(lang = it) } ?: this

    fun withQuantity(n: Int): ScanSheet = copy(quantity = n.coerceIn(1, 99))

    fun price(rates: Rates?): Price? = printing?.let { Money.priceOf(it, finish, rates) }

    /** The Cards to add; while a Lot is open ([lot]) they join it and Paid is not sent. */
    fun draft(location: String, lot: String? = null) = CardDraft(
        name = name, printing = printing, status = if (confirms) Status.CONFIRMED else Status.UNCONFIRMED,
        finish = finish, condition = condition, lang = lang, location = location,
        suggestedSet = suggestedSet, suggestedNumber = suggestedNumber,
        paid = if (lot == null) parseAmount(paid) else null, lot = lot,
    )

    private fun withPrinting(p: Printing?, suggested: Boolean, picked: Boolean): ScanSheet {
        val next = copy(printing = p, suggested = suggested, picked = picked, loading = false)
        return if (next.finish in next.finishes) next else next.copy(finish = next.finishes.first())
    }

    companion object {
        fun of(rec: Recognition.Card) = ScanSheet(
            name = rec.name, suggestedSet = rec.set, suggestedNumber = rec.number, lang = rec.lang ?: "en",
        )

        fun ofName(name: String) = ScanSheet(name = name)
    }
}

/** The Lot new Cards join: the open one, unless its close is pending (Undo showing), when the Scan screen treats it as closed. */
fun joiningLot(open: io.lldab.ossuary.domain.Lot?, closePending: Boolean): io.lldab.ossuary.domain.Lot? = open.takeUnless { closePending }
