package io.lldab.ossuary.ui.trades

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.localNow
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.GetEntry
import io.lldab.ossuary.domain.LeftOut
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeDraft
import io.lldab.ossuary.domain.label
import io.lldab.ossuary.domain.totals
import io.lldab.ossuary.ui.collection.alikeKey
import io.lldab.ossuary.ui.counted
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** [old]: open for [OLD_DAYS] or more, so its Cards have been reserved that long. */
data class TradeRow(val uuid: String, val label: String, val detail: String, val difference: String, val old: Boolean = false)

private const val OLD_DAYS = 14L

/** The Trades list: Trades on this phone (newest first), then completed ones (newest first). A sent one appears once. */
fun tradeRows(state: CollectionState, now: String = localNow()): List<TradeRow> {
    val completed = state.trades.map { it.uuid }.toSet()
    val drafts = state.drafts.filter { it.uuid !in completed }.map { d ->
        val t = d.totals(state.cards, state.rates)
        val days = ChronoUnit.DAYS.between(LocalDate.parse(d.createdAt.take(10)), LocalDate.parse(now.take(10)))
        val age = if (days > 0) " " + counted(days.toInt(), "day") else ""
        val detail = if (d.open) "open$age · Give side ${counted(t.give.count, "Card")} · Get side ${counted(t.get.count, "Card")}" else "waiting for hearth"
        TradeRow(d.uuid, d.label, detail, t.listText(state.rates), old = d.open && days >= OLD_DAYS)
    }
    val done = state.trades.map { t ->
        TradeRow(t.uuid, t.label, "completed ${Money.day(t.completedAt)}" + if (t.pending) " · waiting for hearth" else "",
            t.totals(state.rates, state.cards).listText(state.rates))
    }
    return drafts + done
}

/** What to know before agreeing on an open Trade: the total its Pick list showed, worn Cards, Cards without a Price. */
fun tradeNotes(d: TradeDraft, state: CollectionState): List<String> {
    val give = d.give.mapNotNull(state::card)
    val worn = give.filter { it.condition != Condition.NM }
    val unpriced = give.count { it.priceEur == null }
    return listOfNotNull(
        d.listed?.saidSek?.takeIf { it != d.getCashSek }?.let { "list said $it kr" },
        if (worn.isEmpty()) null else "${counted(worn.size, "worn Card")} (${worn.map { it.condition }.distinct().sorted().joinToString(", ")}): Prices don't account for wear",
        if (unpriced == 0) null else "${counted(unpriced, "Card")} without a Price: not in the total",
    )
}

/** Why a Pick list made no Trade, for a message: the first two reasons. */
fun nothingFreeText(left: List<LeftOut>): String =
    "No Trade made: " + left.take(2).joinToString("; ") { "${it.text}: ${it.why}" } + if (left.size > 2) "; and ${left.size - 2} more" else ""

/** Cards that can join a Trade's Give side, name containing [query]: owned, on no Trade's Give side; most valuable first. */
fun givable(state: CollectionState, query: String): List<Card> {
    val taken = TradeDraft.givenElsewhere(state.drafts)
    val q = query.trim().lowercase()
    return state.owned
        .filter { it.uuid !in taken && (q.isEmpty() || it.name?.lowercase()?.contains(q) == true) }
        .sortedWith(compareByDescending<Card> { it.priceEur ?: -1.0 }.thenBy { it.name ?: "￿" })
}

/** One line of the Give side: alike Cards in the order they were added, or one Card no longer in the Collection ([missing]). */
data class GiveRow(val key: String, val cards: List<Card>, val missing: String? = null)

fun giveRows(d: TradeDraft, state: CollectionState): List<GiveRow> {
    val rows = linkedMapOf<String, MutableList<Card>>()
    val missing = mutableListOf<String>()
    for (u in d.give) {
        val c = state.card(u)
        if (c == null) missing += u else rows.getOrPut(alikeKey(c)) { mutableListOf() } += c
    }
    return rows.map { (k, cs) -> GiveRow(k, cs) } + missing.map { GiveRow("missing:$it", emptyList(), it) }
}

/** What removing one Card of a Give line does: which [card], the snackbar [message], whether it has an Undo. */
data class GiveRemoval(val card: String, val message: String, val undo: Boolean)

/**
 * A long press on [row] (or a tap when it has no Card) removes its last Card with Undo. A line whose Card
 * is no longer in the Collection just goes: its Undo could never put it back.
 */
fun giveRemoval(row: GiveRow): GiveRemoval = row.cards.lastOrNull()
    ?.let { GiveRemoval(it.uuid, removedText("1× ${it.name ?: "Unidentified Card"}"), undo = true) }
    ?: GiveRemoval(row.missing!!, "Removed", undo = false)

/** The snackbar after a long press: "Removed 1× Inkmoth Nexus". */
fun removedText(title: String): String = "Removed $title"

/**
 * One more Card for [row]: owned, alike, on no Trade's Give side; null when there is none. A Card in a
 * Location the line already takes from comes first, so a deck box is not emptied while the Trade binder has one.
 */
fun nextAlike(state: CollectionState, row: GiveRow): Card? {
    if (row.missing != null) return null
    val free = givable(state, "").filter { alikeKey(it) == row.key }
    val here = row.cards.map { it.location }.toSet()
    return free.firstOrNull { it.location in here } ?: free.firstOrNull()
}

/**
 * hearth undoes a Trade only on the day it completed, only once it has it, and only while every Get Card is
 * still here: owned and not on any open Trade's Give side.
 */
fun canUndo(t: CompletedTrade, state: CollectionState, now: String): Boolean {
    if (t.pending || t.completedAt.take(10) != now.take(10)) return false
    val taken = TradeDraft.givenElsewhere(state.drafts)
    return t.side(Side.GET).all { tc -> state.card(tc.card)?.let { it.goneAt == null && it.uuid !in taken } == true }
}

private fun cardMetaParts(c: Card): List<String> = listOfNotNull(
    c.set?.let { "${it.uppercase()} #${c.number}" },
    c.finish.takeIf { it != Finish.NONFOIL }?.label,
    c.condition.name,
    c.lang.uppercase().takeIf { c.lang != "en" },
)

/** "Dross Harvester · MH3 #250 · foil · LP". */
fun cardLine(c: Card): String = (listOf(c.name ?: "Unidentified Card") + cardMetaParts(c)).joinToString(" · ")

/** "MH3 #250 · foil · LP": [cardLine] without the name. */
fun cardMeta(c: Card): String = cardMetaParts(c).joinToString(" · ")

/** The line's text as the Get side shows it, like [cardLine] for the Give side. */
fun getLineText(e: GetEntry): String = (listOf(getTitle(e)) + getMetaParts(e)).joinToString(" · ")

/** "2× Dross Harvester". */
fun getTitle(e: GetEntry): String = "${e.quantity}× ${e.draft.printing?.name ?: e.draft.name}"

private fun getMetaParts(e: GetEntry): List<String> = listOfNotNull(
    e.draft.printing?.let { "${it.set.uppercase()} #${it.number}" },
    e.draft.finish.takeIf { it != Finish.NONFOIL }?.label,
    e.draft.condition.name,
    e.draft.lang.uppercase().takeIf { e.draft.lang != "en" },
    "Unconfirmed".takeIf { e.draft.status != Status.CONFIRMED },
)

fun getMeta(e: GetEntry): String = getMetaParts(e).joinToString(" · ")

/** "Trade binder" or "Trade binder, Deck box": the Locations of [cards], in the order they first appear. */
fun locationNames(cards: List<Card>, state: CollectionState): String =
    cards.map { state.locationName(it.location) ?: "an unknown Location" }.distinct().joinToString(", ")
