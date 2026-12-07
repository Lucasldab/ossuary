package io.lldab.ossuary.data

import io.lldab.ossuary.domain.CatalogAnswer
import io.lldab.ossuary.domain.Board
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CommandResult
import io.lldab.ossuary.domain.CostSource
import io.lldab.ossuary.domain.Costs
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.Paid
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckLine
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.PriceDay
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Side
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeCard

class FakeHearth : Hearth {
    var reachable = true
    /** Settings has no address: every call fails before anything is sent. */
    var noAddress = false
    var printingCalls = 0
    var authorized = true
    var failPull = false
    /** Apply the next N batches, then lose the answer (a dropped connection). */
    var loseAnswers = 0
    /** From this command id on, answer "retry" (Scryfall down). */
    var retryFrom: String? = null
    /** A refusal reason for a command, or null to apply it. */
    var refuse: (Command) -> String? = { null }
    /** A whole batch containing such a command is answered 400. */
    var badRequest: (Command) -> Boolean = { false }
    /** A reason to answer "internal error" once for a command (nothing recorded), or null. */
    var transient: (Command) -> String? = { null }
    private val transientDone = mutableSetOf<String>()
    var catalogFails = false
    var printingDelayMs = 0L
    var names = listOf("Dross Harvester", "Opt")
    val printings = mutableListOf<Printing>()
    val batches = mutableListOf<List<Command>>()
    val catalogAsks = mutableListOf<String?>()
    var rates = Rates("2026-12-04", 1.0801, 11.236)
    val cards = linkedMapOf<String, Card>()
    val trades = linkedMapOf<String, CompletedTrade>()
    val decks = linkedMapOf<String, Deck>()
    val lots = linkedMapOf<String, Lot>()
    var digital = false
    private fun eur(p: Paid) = Costs.toEur(p.amount, p.currency, rates)
    var archidektCards = listOf(DeckLine("Sol Ring", priceEur = 1.5), DeckLine("Mohiam, Imperial Truthsayer", board = Board.COMMANDER, priceEur = 0.4))
    val locations = mutableListOf(Location("loc-1", "Trade binder"))
    private val outcomes = mutableMapOf<String, CommandResult>()

    /** Cards on open Trades as hearth has them; null: a hearth older than v0.10. */
    var held: List<String>? = null

    private fun gate() {
        if (noAddress) throw HearthException(null, "no address", noAddress = true)
        if (!reachable) throw HearthException(null, "unreachable")
        if (!authorized) throw HearthException(401, "unauthorized")
    }

    override suspend fun collection(): Snapshot {
        gate()
        if (failPull) throw HearthException(null, "connection reset")
        return Snapshot(cards.values.toList(), locations.toList(), rates, "loc-1", trades = trades.values.reversed(), decks = decks.values.toList(), lots = lots.values.toList(), digital = digital, held = held)
    }

    override suspend fun send(commands: List<Command>): List<CommandResult> {
        gate()
        if (commands.any(badRequest)) throw HearthException(400, "bad command")
        batches += commands
        var retrying = false
        val out = commands.map { c ->
            if (c.id == retryFrom) retrying = true
            when {
                transient(c) != null && transientDone.add(c.id) -> CommandResult(c.id, "refused", "internal error: " + transient(c))
                retrying -> CommandResult(c.id, "retry", "scryfall unavailable")
                c.id in outcomes -> outcomes.getValue(c.id).let { if (it.status == "applied") CommandResult(c.id, "duplicate") else it }
                else -> (refuse(c)?.let { CommandResult(c.id, "refused", it) } ?: apply(c).let { CommandResult(c.id, "applied") })
                    .also { outcomes[c.id] = it }
            }
        }
        if (loseAnswers > 0) {
            loseAnswers--
            throw HearthException(null, "connection reset")
        }
        return out
    }

    private fun apply(c: Command) {
        when (c) {
            is Command.Add -> {
                val p = printings.find { it.scryfallId == c.card.scryfallId }
                val price = p?.let { Money.priceOf(it, c.card.finish, rates) }
                cards[c.card.uuid] = Card(
                    uuid = c.card.uuid, status = c.card.status, name = p?.name ?: c.card.name,
                    set = p?.set ?: c.card.set, number = p?.number ?: c.card.number, scryfallId = p?.scryfallId,
                    lang = c.card.lang, finish = c.card.finish, condition = c.card.condition, location = c.card.location,
                    priceEur = price?.eur, scannedAt = "2026-12-06T09:00:00",
                )
                val lot = c.card.lot
                val paid = c.card.cost
                if (lot != null) cards[c.card.uuid] = cards.getValue(c.card.uuid).copy(costSource = CostSource.LOT, lot = lot)
                else if (paid != null) cards[c.card.uuid] = cards.getValue(c.card.uuid).copy(
                    costSource = CostSource.BOUGHT, costEur = eur(paid), costAmount = paid.amount, costCurrency = paid.currency)
            }
            is Command.Confirm -> cards.computeIfPresent(c.card) { _, card ->
                val p = printings.first { it.scryfallId == c.scryfallId }
                card.copy(status = Status.CONFIRMED, set = p.set, number = p.number, scryfallId = p.scryfallId,
                    priceEur = Money.priceOf(p, card.finish, rates)?.eur)
            }
            is Command.SetFinish -> cards.computeIfPresent(c.card) { _, card -> card.copy(finish = c.finish) }
            is Command.SetCondition -> cards.computeIfPresent(c.card) { _, card -> card.copy(condition = c.condition) }
            is Command.SetKeepOut -> cards.computeIfPresent(c.card) { _, card -> card.copy(keepOut = c.keepOut) }
            is Command.Move -> cards.computeIfPresent(c.card) { _, card -> card.copy(location = c.location) }
            is Command.Gone -> cards.computeIfPresent(c.card) { _, card -> card.copy(goneAt = "2026-12-06T09:00:00", soldEur = c.sold?.let { eur(it) }) }
            is Command.Discard -> cards.remove(c.card)
            is Command.AddLocation -> locations += c.location
            is Command.CompleteTrade -> {
                val t = c.trade
                t.give.forEach { u -> cards.computeIfPresent(u) { _, card -> card.copy(goneAt = "2026-12-06T09:00:00") } }
                t.get.forEach { apply(Command.Add("${c.id}-${it.uuid}", it)) }
                trades[t.uuid] = CompletedTrade(t.uuid, t.name, t.note, t.giveCashSek, t.getCashSek, "2026-12-06T09:00:00",
                    t.give.map { TradeCard(it, Side.GIVE, cards[it]?.priceEur) } + t.get.map { TradeCard(it.uuid, Side.GET, cards[it.uuid]?.priceEur) })
            }
            is Command.UndoTrade -> trades.remove(c.trade)?.cards?.forEach { tc ->
                if (tc.side == Side.GIVE) cards.computeIfPresent(tc.card) { _, card -> card.copy(goneAt = null) } else cards.remove(tc.card)
            }
            is Command.AddDeck -> {
                val d = c.deck
                val archidekt = d.source.startsWith(Deck.ARCHIDEKT)
                decks[d.uuid] = Deck(d.uuid, d.name ?: if (archidekt) "Mind Powers" else "Pasted Deck", d.source, d.location,
                    d.basicLands, readAt = "2026-12-06T09:00:00", cards = if (archidekt) archidektCards else d.cards)
            }
            is Command.RefreshDeck -> decks.computeIfPresent(c.deck) { _, d -> d.copy(readAt = "2026-12-07T09:00:00") }
            is Command.SetDeck -> decks.computeIfPresent(c.deck) { _, d -> d.copy(name = c.name, location = c.location, basicLands = c.basicLands) }
            is Command.DeleteDeck -> decks.remove(c.deck)
            is Command.SetCost -> cards.computeIfPresent(c.card) { _, card ->
                val paid = c.cost
                if (paid == null) card.copy(costSource = CostSource.UNKNOWN, costEur = null, costAmount = null, costCurrency = null, lot = null)
                else card.copy(costSource = CostSource.BOUGHT, costEur = eur(paid), costAmount = paid.amount, costCurrency = paid.currency, lot = null)
            }
            is Command.OpenLot -> lots[c.lot.uuid] = Lot(c.lot.uuid, c.lot.label, c.lot.amount, c.lot.currency,
                eur(Paid(c.lot.amount, c.lot.currency, c.lot.on)), "2026-12-06T09:00:00")
            is Command.SetDigital -> digital = c.on
            is Command.Hold -> held = c.cards
            is Command.CloseLot -> lots.computeIfPresent(c.lot) { _, lot ->
                val amountEur = lot.amountEur ?: 0.0
                val members = cards.values.filter { it.lot == lot.uuid }
                Costs.split(amountEur, members.map { it.priceEur }).zip(members).forEach { (share, card) ->
                    cards[card.uuid] = card.copy(costEur = share, costAmount = Costs.shareAmount(share, lot.amount, amountEur), costCurrency = lot.currency)
                }
                lot.copy(closedAt = "2026-12-06T09:00:00")
            }
        }
    }

    override suspend fun catalog(have: String?): CatalogAnswer {
        gate()
        catalogAsks += have
        if (catalogFails) throw HearthException(503, "scryfall unavailable")
        val version = "v" + names.hashCode()
        return if (have == version) CatalogAnswer(version) else CatalogAnswer(version, names)
    }

    override suspend fun printings(name: String, lang: String): List<Printing> {
        gate()
        return printings.filter { it.hasFace(name) }.sortedByDescending { it.lang == lang }
    }

    override suspend fun printing(set: String, number: String): Printing? {
        gate()
        printingCalls++
        if (printingDelayMs > 0) kotlinx.coroutines.delay(printingDelayMs)
        return printings.find { it.set == set && it.number == number }
    }

    /** What [prices] answers. */
    var priceDays = listOf<PriceDay>()

    override suspend fun prices(scryfallId: String, finish: Finish, days: Int): List<PriceDay> {
        gate()
        return priceDays
    }
}
