package io.lldab.ossuary.data

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Status

/**
 * A command hearth has not yet reflected in a snapshot, with what the screens need to
 * show it now: the Printing the user saw (hint) and when it was made (at).
 */
data class Pending(val command: Command, val hint: Printing?, val at: String)

data class View(val cards: List<Card>, val locations: List<Location>)

/**
 * The snapshot with every pending command applied on top, in order: what the phone
 * shows until hearth's next snapshot. Pure; hearth's answer always wins at the next pull.
 * hearth refuses every change to a Gone card except discard (ledger._owned), so the
 * overlay does the same.
 */
fun overlay(snapshot: Snapshot, pending: List<Pending>): View {
    val cards = LinkedHashMap<String, Card>()
    snapshot.cards.forEach { cards[it.uuid] = it }
    val locations = snapshot.locations.toMutableList()
    val rates = snapshot.rates
    for (p in pending) {
        when (val c = p.command) {
            is Command.Add -> if (c.card.uuid !in cards) cards[c.card.uuid] = added(c.card, p.hint, rates, p.at)
            is Command.Confirm -> cards.change(c.card) { withPrinting(it, p.hint, rates, p.at).copy(status = Status.CONFIRMED) }
            is Command.SetFinish -> cards.change(c.card) { card ->
                val price = p.hint?.let { Money.priceOf(it, c.finish, rates) }
                card.copy(finish = c.finish, priceEur = price?.eur, priceApprox = price?.approx ?: false)
            }
            is Command.SetCondition -> cards.change(c.card) { it.copy(condition = c.condition) }
            is Command.Move -> cards.change(c.card) { it.copy(location = c.location) }
            is Command.Gone -> cards.change(c.card) { it.copy(goneAt = p.at) }
            is Command.Discard -> cards.remove(c.card)
            is Command.AddLocation -> if (locations.none { it.uuid == c.location.uuid }) locations += c.location
            is Command.CompleteTrade, is Command.UndoTrade -> Unit // Task 5
        }
    }
    return View(cards.values.toList(), locations)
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

private fun withPrinting(card: Card, p: Printing?, rates: Rates?, at: String): Card {
    if (p == null) return card
    val price = Money.priceOf(p, card.finish, rates)
    return card.copy(
        name = p.name, set = p.set, number = p.number, scryfallId = p.scryfallId,
        priceEur = price?.eur, priceApprox = price?.approx ?: false, pricedAt = at,
    )
}
