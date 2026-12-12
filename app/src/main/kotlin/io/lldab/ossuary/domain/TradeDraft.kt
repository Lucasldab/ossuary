package io.lldab.ossuary.domain

import kotlinx.serialization.Serializable
import kotlin.math.abs

/** One line of the Get side: [quantity] Cards like [draft]. Their Location is chosen when the Trade completes. */
@Serializable
data class GetEntry(val id: String, val draft: CardDraft, val quantity: Int = 1) {
    init {
        require(quantity >= 1) { "quantity must be at least 1" }
    }

    /** The Price of one of these Cards, from the Printing shown when it was scanned. */
    fun price(rates: Rates?): Price? = draft.printing?.let { Money.priceOf(it, draft.finish, rates) }

    fun withQuantity(n: Int): GetEntry = copy(quantity = n.coerceIn(1, 99))

    /** A Printing picked in the picker: a tap, so the line is Confirmed (D7). The Finish moves to one the Printing has. */
    fun withPrinting(p: Printing): GetEntry {
        val finish = draft.finish.takeIf { it in p.finishOptions } ?: p.finishOptions.first()
        return copy(draft = draft.copy(name = p.name, printing = p, status = Status.CONFIRMED, finish = finish,
            suggestedSet = null, suggestedNumber = null))
    }

    fun withFinish(f: Finish): GetEntry = copy(draft = draft.copy(finish = f))
    fun withCondition(c: Condition): GetEntry = copy(draft = draft.copy(condition = c))
}

/** One side: its Cards' total, its cash, how many Cards. */
data class SideTotal(val cards: Total, val cashSek: Long, val count: Int)

/** Both sides, and the Get side minus the Give side in EUR, cash included (null: cash without ECB rates). */
data class TradeTotals(val give: SideTotal, val get: SideTotal, val differenceEur: Double?, val approx: Boolean) {
    /** Who settles the gap: getting more than you give ([differenceEur] > 0) means "You give them: €0.13 · 1 kr",
     *  giving more means "They give you: …"; "Even" when nothing is left to show; ≈ while approximate. */
    fun differenceText(rates: Rates?): String {
        val d = differenceEur ?: return "The difference needs ECB rates: sync with hearth"
        val prefix = if (approx) "≈" else ""
        if (abs(d) * maxOf(1.0, rates?.sek ?: 1.0) < 0.005) return prefix + "Even"
        return (if (d > 0) "You give them: " else "They give you: ") + prefix + Money.exact(abs(d), rates)
    }

    /** [differenceText] for a list row: the missing-rates message is shortened. */
    fun listText(rates: Rates?): String = if (differenceEur == null) "no rates yet" else differenceText(rates)
}

/** "€1.36 · 15 kr + 20 kr": a side's Cards, then its cash when there is some. */
fun sideText(side: SideTotal, rates: Rates?): String =
    Money.totalText(side.cards, rates) + if (side.cashSek > 0) " + ${side.cashSek} kr" else ""

/** A Trade's name, or "Trade of 5 Dec" from when it began or completed. */
fun tradeLabel(name: String?, at: String): String = name?.trim()?.takeIf { it.isNotEmpty() } ?: "Trade of ${Money.day(at)}"

private fun round2(v: Double) = Math.round(v * 100) / 100.0

private fun totals(give: SideTotal, get: SideTotal, rates: Rates?): TradeTotals {
    fun cashEur(sek: Long): Double? = if (sek == 0L) 0.0 else rates?.takeIf { it.sek > 0 }?.let { sek / it.sek }
    val giveCash = cashEur(give.cashSek)
    val getCash = cashEur(get.cashSek)
    val diff = if (giveCash == null || getCash == null) null else get.cards.eur + getCash - give.cards.eur - giveCash
    return TradeTotals(give, get, diff, give.cards.approx || get.cards.approx)
}

/** What a Trade made from a Pick list still has to say: the total on the visitor's screen, and what was left out. */
@Serializable
data class Listed(val saidSek: Long, val left: List<LeftOut> = emptyList())

/**
 * A Trade being put together (spec "TradeDraft"): only on this phone until Complete sends it as one
 * command. [sentAs] is that command's id until hearth answers; [refusal] is hearth's reason when it refused.
 */
@Serializable
data class TradeDraft(
    val uuid: String,
    val createdAt: String,
    val name: String = "",
    val note: String = "",
    val give: List<String> = emptyList(),
    val get: List<GetEntry> = emptyList(),
    val giveCashSek: Long = 0,
    val getCashSek: Long = 0,
    val sentAs: String? = null,
    val refusal: String? = null,
    val listed: Listed? = null,
) {
    val open: Boolean get() = sentAs == null
    val isEmpty: Boolean get() = give.isEmpty() && get.isEmpty()
    val label: String get() = tradeLabel(name, createdAt)

    fun withGive(card: String): TradeDraft = if (card in give) this else copy(give = give + card, refusal = null)
    fun withoutGive(card: String): TradeDraft = copy(give = give - card, refusal = null)
    fun withGet(entry: GetEntry): TradeDraft = copy(get = get + entry, refusal = null)
    /** [entry] back at [index] (clamped; an Undo of its removal); nothing when it is already there. */
    fun withGetBack(entry: GetEntry, index: Int): TradeDraft =
        if (get.any { it.id == entry.id }) this else copy(get = get.toMutableList().also { it.add(index.coerceIn(0, it.size), entry) }, refusal = null)
    fun withoutGet(entryId: String): TradeDraft = copy(get = get.filterNot { it.id == entryId }, refusal = null)
    fun withGetEntry(id: String, change: (GetEntry) -> GetEntry): TradeDraft =
        copy(get = get.map { if (it.id == id) change(it) else it }, refusal = null)

    fun withCash(side: Side, sek: Long): TradeDraft {
        require(sek >= 0) { "cash is never negative" }
        return if (side == Side.GIVE) copy(giveCashSek = sek) else copy(getCashSek = sek)
    }

    /** [cards]: the Collection's Cards; the Give side's Prices are theirs, the Get side's come from the scanned Printings. */
    fun totals(cards: List<Card>, rates: Rates?): TradeTotals {
        val byUuid = cards.associateBy { it.uuid }
        val giving = give.mapNotNull { byUuid[it] }
        val prices = get.map { it to it.price(rates) }
        val getting = Total(
            eur = round2(prices.sumOf { (e, p) -> (p?.eur ?: 0.0) * e.quantity }),
            approx = get.any { it.draft.status != Status.CONFIRMED } || prices.any { it.second?.approx == true },
        )
        return totals(SideTotal(Money.total(giving), giveCashSek, giving.size), SideTotal(getting, getCashSek, get.sumOf { it.quantity }), rates)
    }

    /** The command that completes this Trade; the Get side's Cards go to [location], each with a uuid from [newId]. */
    fun complete(commandId: String, location: String, newId: () -> String): Command.CompleteTrade {
        require(!isEmpty) { "a Trade needs at least one Card" }
        check(open) { "this Trade was already sent" }
        return Command.CompleteTrade(commandId, TradeSpec(
            uuid = uuid,
            name = name.trim().ifEmpty { null },
            note = note.trim().ifEmpty { null },
            giveCashSek = giveCashSek,
            getCashSek = getCashSek,
            give = give,
            get = get.flatMap { e -> List(e.quantity) { e.draft.copy(location = location).toNewCard(newId()) } },
        ))
    }

    /** The Printing each new Get Card was scanned with, by Card uuid: its Price shows before hearth answers. */
    fun hints(command: Command.CompleteTrade): Map<String, Printing> {
        val printings = get.mapNotNull { it.draft.printing }.associateBy { it.scryfallId }
        return command.trade.get.mapNotNull { n -> n.scryfallId?.let(printings::get)?.let { n.uuid to it } }.toMap()
    }

    companion object {
        /** Cards on the Give side of any Trade on this phone but [except]: a Card joins one Trade at a time. */
        fun givenElsewhere(drafts: List<TradeDraft>, except: String? = null): Set<String> =
            drafts.filter { it.uuid != except }.flatMap { it.give }.toSet()
    }
}

val CompletedTrade.label: String get() = tradeLabel(name, completedAt)

/** A completed Trade's totals from its frozen Trade values; a side is approximate while any of its [cards] is Unconfirmed. */
fun CompletedTrade.totals(rates: Rates?, cards: List<Card> = emptyList()): TradeTotals {
    val byUuid = cards.associateBy { it.uuid }
    fun side(s: Side, cash: Long): SideTotal {
        val cs = side(s)
        val approx = cs.any { it.valueApprox || byUuid[it.card]?.let { c -> c.status != Status.CONFIRMED } == true }
        return SideTotal(Total(round2(cs.sumOf { it.valueEur ?: 0.0 }), approx), cash, cs.size)
    }
    return totals(side(Side.GIVE, giveCashSek), side(Side.GET, getCashSek), rates)
}
