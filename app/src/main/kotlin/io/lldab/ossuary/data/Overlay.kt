package io.lldab.ossuary.data

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.Costs
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.Paid
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckSpec
import io.lldab.ossuary.domain.deckSourceName
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeCard
import io.lldab.ossuary.domain.TradeSpec

/**
 * A command hearth has not yet reflected in a snapshot, with what the screens need to
 * show it now: the Printing the user saw (hint) and when it was made (at).
 */
data class Pending(val command: Command, val hint: Printing?, val at: String, val hints: Map<String, Printing> = emptyMap())

data class View(val cards: List<Card>, val locations: List<Location>, val trades: List<CompletedTrade> = emptyList(), val decks: List<Deck> = emptyList(), val lots: List<Lot> = emptyList(), val digital: Boolean = false)

/**
 * The snapshot with every pending command applied on top, in order: what the phone
 * shows until hearth's next snapshot. Deck, Cost, Lot, digital-printings and sale price commands show at once, too; a closing Lot is split
 * here with hearth's arithmetic. Trade Costs are not predicted (Decision 5). Pure; hearth's answer always wins at the next pull.
 * hearth refuses every change to a Gone card except discard (ledger._owned), so the
 * overlay does the same.
 */
fun overlay(snapshot: Snapshot, pending: List<Pending>): View {
    val cards = LinkedHashMap<String, Card>()
    snapshot.cards.forEach { cards[it.uuid] = it }
    val trades = LinkedHashMap<String, CompletedTrade>()
    snapshot.trades.forEach { trades[it.uuid] = it }
    val decks = LinkedHashMap<String, Deck>()
    snapshot.decks.forEach { decks[it.uuid] = it }
    val lots = LinkedHashMap<String, Lot>()
    snapshot.lots.forEach { lots[it.uuid] = it }
    val locations = snapshot.locations.toMutableList()
    var digital = snapshot.digital
    val rates = snapshot.rates
    for (p in pending) {
        when (val c = p.command) {
            is Command.Add -> if (c.card.uuid !in cards) cards[c.card.uuid] = withCost(added(c.card, p.hint, rates, p.at), c.card.cost, c.card.lot, rates)
            is Command.Confirm -> cards.change(c.card) { withPrinting(it, p.hint, rates, p.at).copy(status = Status.CONFIRMED) }
            is Command.SetFinish -> cards.change(c.card) { card ->
                val price = p.hint?.let { Money.priceOf(it, c.finish, rates) }
                card.copy(finish = c.finish, priceEur = price?.eur, priceApprox = price?.approx ?: false)
            }
            is Command.SetCondition -> cards.change(c.card) { it.copy(condition = c.condition) }
            is Command.SetKeepOut -> cards.change(c.card) { it.copy(keepOut = c.keepOut) }
            is Command.Move -> {
                val boxes = decks.values.mapNotNull { it.location }.toSet()
                cards.change(c.card) {
                    val came = when {
                        c.location !in boxes -> null
                        it.location in boxes -> it.cameFrom
                        else -> it.location
                    }
                    it.copy(location = c.location, cameFrom = came)
                }
            }
            is Command.Gone -> cards.change(c.card) { it.copy(goneAt = p.at, soldEur = c.sold?.let { s -> Costs.toEur(s.amount, s.currency, rates) }) }
            is Command.Discard -> cards.remove(c.card)
            is Command.AddLocation -> if (locations.none { it.uuid == c.location.uuid }) locations += c.location
            is Command.CompleteTrade -> if (c.trade.uuid !in trades) completed(c.trade, p, cards, rates)?.let { trades[it.uuid] = it }
            is Command.UndoTrade -> trades.remove(c.trade)?.let { t ->
                for (tc in t.cards) when (tc.side) {
                    Side.GIVE -> cards[tc.card]?.let { cards[tc.card] = it.copy(goneAt = null, pending = true) }
                    Side.GET -> cards.remove(tc.card)
                }
            }
            is Command.AddDeck -> if (c.deck.uuid !in decks) decks[c.deck.uuid] = shown(c.deck)
            is Command.RefreshDeck -> decks[c.deck]?.let { decks[c.deck] = it.copy(pending = true) }
            is Command.SetDeck -> decks[c.deck]?.let {
                decks[c.deck] = it.copy(name = c.name, location = c.location, basicLands = c.basicLands, pending = true)
            }
            is Command.DeleteDeck -> decks.remove(c.deck)
            is Command.SetCost -> cards.change(c.card) { withCost(it, c.cost, null, rates) }
            is Command.OpenLot -> if (c.lot.uuid !in lots) lots[c.lot.uuid] = Lot(
                c.lot.uuid, c.lot.label, c.lot.amount, c.lot.currency, Costs.toEur(c.lot.amount, c.lot.currency, rates), p.at, pending = true,
            )
            is Command.SetDigital -> digital = c.on
            is Command.Hold -> {}
            is Command.CloseLot -> lots[c.lot]?.takeIf { it.open }?.let { lot ->
                lots[c.lot] = lot.copy(closedAt = p.at, pending = true)
                closeLot(lot, cards)
            }
        }
    }
    return View(cards.values.toList(), locations, trades.values.sortedByDescending { it.completedAt }, decks.values.toList(), lots.values.toList(), digital)
}

private inline fun MutableMap<String, Card>.change(uuid: String, f: (Card) -> Card) {
    get(uuid)?.takeIf { it.goneAt == null }?.let { put(uuid, f(it).copy(pending = true)) }
}

private fun added(n: NewCard, hint: Printing?, rates: Rates?, at: String): Card {
    val base = Card(
        uuid = n.uuid, status = n.status, name = n.name, set = n.set, number = n.number,
        lang = n.lang, finish = n.finish, condition = n.condition, location = n.location,
        scannedAt = at, pending = true,
    )
    return withPrinting(base, hint, rates, at)
}

/** A Cost as sent: the open Lot (no EUR until it closes), money paid (EUR at today's rates until hearth answers), or unknown. */
private fun withCost(card: Card, cost: Paid?, lot: String?, rates: Rates?): Card = when {
    lot != null -> card.copy(costSource = CostSource.LOT, lot = lot, costEur = null, costAmount = null, costCurrency = null)
    cost != null -> card.copy(costSource = CostSource.BOUGHT, lot = null, costEur = Costs.toEur(cost.amount, cost.currency, rates),
        costAmount = cost.amount, costCurrency = cost.currency)
    else -> card.copy(costSource = CostSource.UNKNOWN, lot = null, costEur = null, costAmount = null, costCurrency = null)
}

/** A closing Lot's amount split across its Cards (in the order hearth adds them) by their Prices, as ledger._close_lot does. */
private fun closeLot(lot: Lot, cards: MutableMap<String, Card>) {
    val members = cards.values.filter { it.lot == lot.uuid }
    val eur = lot.amountEur ?: run {
        // no rate to convert the Lot's amount: the shares stay unknown until hearth's snapshot, but the Cards leave the open Lot
        members.forEach { cards[it.uuid] = it.copy(costSource = CostSource.UNKNOWN, lot = null, costEur = null, costAmount = null, costCurrency = null, pending = true) }
        return
    }
    Costs.split(eur, members.map { it.priceEur }).zip(members).forEach { (share, c) ->
        cards[c.uuid] = c.copy(costEur = share, costAmount = Costs.shareAmount(share, lot.amount, eur), costCurrency = lot.currency, pending = true)
    }
}

/** A Deck sent but not yet answered: a pasted list as typed; an Archidekt one empty until hearth reads it. */
private fun shown(d: DeckSpec) = Deck(
    uuid = d.uuid, name = d.name ?: deckSourceName(d.source), source = d.source, location = d.location,
    basicLands = d.basicLands, cards = d.cards, pending = true,
)

private fun withPrinting(card: Card, p: Printing?, rates: Rates?, at: String): Card {
    if (p == null) return card
    val price = Money.priceOf(p, card.finish, rates)
    // A different Printing has other colours, rarity and type: unknown again until hearth answers.
    val reset = if (p.scryfallId != card.scryfallId)
        card.copy(colors = null, colorIdentity = null, rarity = null, typeLine = null, commander = false) else card
    return reset.copy(
        name = p.name, set = p.set, number = p.number, scryfallId = p.scryfallId,
        priceEur = price?.eur, priceApprox = price?.approx ?: false, pricedAt = at,
    )
}

/**
 * A sent Trade as hearth will store it: Give side Gone, Get side added, values as shown now. hearth refuses
 * a Trade with a Gone or unknown Give Card, so such a Trade changes nothing here either (null).
 */
private fun completed(t: TradeSpec, p: Pending, cards: MutableMap<String, Card>, rates: Rates?): CompletedTrade? {
    val giving = t.give.map { cards[it]?.takeIf { c -> c.goneAt == null } ?: return null }
    giving.forEach { cards[it.uuid] = it.copy(goneAt = p.at, pending = true) }
    val getting = t.get.map { n -> added(n, p.hints[n.uuid], rates, p.at).also { cards[n.uuid] = it } }
    return CompletedTrade(
        uuid = t.uuid, name = t.name, note = t.note, giveCashSek = t.giveCashSek, getCashSek = t.getCashSek,
        completedAt = p.at, pending = true,
        cards = giving.map { TradeCard(it.uuid, Side.GIVE, it.priceEur, it.priceApprox) } +
            getting.map { TradeCard(it.uuid, Side.GET, it.priceEur, it.priceApprox) },
    )
}
