package io.lldab.ossuary.data

import androidx.room.withTransaction
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.CardDraft
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CommandResult
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.CompletedTrade
import io.lldab.ossuary.domain.Deck
import io.lldab.ossuary.domain.DeckLine
import io.lldab.ossuary.domain.DeckSpec
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.GetEntry
import io.lldab.ossuary.domain.LeftOut
import io.lldab.ossuary.domain.Listed
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.Lot
import io.lldab.ossuary.domain.LotSpec
import io.lldab.ossuary.domain.Money
import io.lldab.ossuary.domain.Paid
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.OssuaryJson
import io.lldab.ossuary.domain.PickList
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.TradeDraft
import io.lldab.ossuary.domain.Typed
import io.lldab.ossuary.domain.boxes
import io.lldab.ossuary.domain.build
import io.lldab.ossuary.domain.cardUuid
import io.lldab.ossuary.domain.deckLocations
import io.lldab.ossuary.domain.deckSourceName
import io.lldab.ossuary.domain.label
import io.lldab.ossuary.domain.pageSek
import io.lldab.ossuary.domain.pickAll
import io.lldab.ossuary.domain.pickFrom
import io.lldab.ossuary.domain.pickIn
import io.lldab.ossuary.domain.returnTo
import io.lldab.ossuary.domain.whyNotFree
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** NO_ADDRESS: Settings has no usable address for hearth, so nothing is sent. */
enum class HearthStatus { UNKNOWN, OK, UNREACHABLE, UNAUTHORIZED, NO_ADDRESS }

data class Refusal(val id: String, val card: String?, val summary: String, val reason: String, val at: String)

data class CollectionState(
    /** Every Card, Gone ones included (for history). */
    val cards: List<Card> = emptyList(),
    val locations: List<Location> = emptyList(),
    val rates: Rates? = null,
    /** Where new Cards go: the one chosen on Scan, else hearth's scan Location. */
    val defaultLocation: String? = null,
    /** Commands not yet accepted by hearth. */
    val waiting: Int = 0,
    val refusals: List<Refusal> = emptyList(),
    val hearth: HearthStatus = HearthStatus.UNKNOWN,
    /** Trades on this phone, newest first: open ones, and sent ones until hearth's snapshot has them. */
    val drafts: List<TradeDraft> = emptyList(),
    /** Completed Trades: hearth's, and sent ones shown from the outbox. Newest first. */
    val trades: List<CompletedTrade> = emptyList(),
    /** hearth's Decks, with the outbox on top. */
    val decks: List<Deck> = emptyList(),
    /** Lots, oldest first; at most one open. */
    val lots: List<Lot> = emptyList(),
    /** Whether hearth offers digital-only Printings; the phone's own choice shows until hearth answers. */
    val digital: Boolean = false,
    /** The open Trade whose Get side Scan adds to; null: Scan adds to the Collection. */
    val scanTrade: String? = null,
    /** False only until the first read of the database: "not found" is not known yet. */
    val loaded: Boolean = false,
) {
    val owned: List<Card> get() = cards.filter { it.goneAt == null }
    fun card(uuid: String): Card? = cards.find { it.uuid == uuid }
    fun locationName(uuid: String?): String? = locations.find { it.uuid == uuid }?.name
    fun draft(uuid: String): TradeDraft? = drafts.find { it.uuid == uuid }
    fun trade(uuid: String): CompletedTrade? = trades.find { it.uuid == uuid }
    fun deck(uuid: String): Deck? = decks.find { it.uuid == uuid }
    /** The Lot new Cards join, or null. */
    val openLot: Lot? get() = lots.find { it.open }
    fun lot(uuid: String): Lot? = lots.find { it.uuid == uuid }
    /** The Cards that came in [lot], Gone ones included. */
    fun lotSize(lot: String): Int = cards.count { it.lot == lot }
    /** The Trade on this phone whose Give side holds [card] ("in trade"), or null. */
    fun tradeGiving(card: String): TradeDraft? = drafts.find { card in it.give }
}

/** Cards a building action moved: (Card uuid, Location it was in), for Undo. */
data class Moved(val moves: List<Pair<String, String>>)

/** For a scanned Card name: the Suggested printing when hearth's agrees with the name, else the default Printing. Both null offline. */
data class Lookup(val suggested: Printing?, val default: Printing?)

/** What became of a scanned or shared Pick list. */
sealed interface FromList {
    data class Made(val trade: String) : FromList
    data object NotAList : FromList
    /** No Card on it is free, and none can be offered instead: no Trade was made. */
    data class NothingFree(val left: List<LeftOut>) : FromList
}

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

/** Local time to the second, the format hearth uses. */
fun localNow(): String = LocalDateTime.now().format(STAMP)

/**
 * The Collection module (spec "Modules"): every change becomes a command with its own
 * id in the outbox, shown at once through [overlay], and sent to hearth by [sync], which
 * hearth applies at most once (D6). [onChange] is called after every new command; the
 * app schedules a sync with it.
 */
class CardCollection(
    private val db: OssuaryDb,
    private val hearth: Hearth,
    private val catalogFile: File,
    private val onChange: () -> Unit = {},
    private val clock: () -> String = ::localNow,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val dao = db.dao()
    /** hearth could not store the reserved Cards just now: SyncWorker tries again. */
    @Volatile var heldDue = false
        private set
    private val syncing = Mutex()
    private val building = Mutex()
    private val status = MutableStateFlow(HearthStatus.UNKNOWN)

    val state: Flow<CollectionState> = combine(
        combine(dao.snapshot(), dao.outbox(), ::Pair),
        dao.refusals(),
        dao.watch(DEFAULT_LOCATION),
        status,
        combine(dao.tradeDrafts(), dao.watch(SCAN_TRADE), ::Pair),
    ) { (snapJson, outbox), refusals, chosen, hearthStatus, (draftRows, scanTrade) ->
        val snapshot = snapJson?.let { OssuaryJson.decodeFromString(Snapshot.serializer(), it) } ?: Snapshot()
        val view = overlay(snapshot, outbox.map { it.pending() })
        val drafts = draftRows.map { it.draft() }.sortedByDescending { it.createdAt }
        CollectionState(
            cards = view.cards,
            locations = view.locations,
            rates = snapshot.rates,
            defaultLocation = chosen?.takeIf { c -> view.locations.any { it.uuid == c } }
                ?: snapshot.scanLocation ?: view.locations.firstOrNull()?.uuid,
            waiting = outbox.count { !it.sent },
            refusals = refusals.map { Refusal(it.id, it.card, it.summary, it.reason, it.at) },
            hearth = hearthStatus,
            drafts = drafts,
            trades = view.trades,
            decks = view.decks,
            lots = view.lots,
            digital = view.digital,
            scanTrade = scanTrade?.takeIf { s -> drafts.any { it.uuid == s && it.open } },
            loaded = true,
        )
    }

    val catalogVersion: Flow<String?> = dao.watch(CATALOG_VERSION)

    /** Adds [quantity] Cards; returns their new uuids. */
    suspend fun add(draft: CardDraft, quantity: Int): List<String> {
        require(quantity >= 1) { "quantity must be at least 1" }
        val uuids = List(quantity) { newId() }
        val label = draft.printing?.let { "${draft.name} (${it.set.uppercase()} #${it.number})" } ?: draft.name
        enqueue(uuids.map { Command.Add(newId(), draft.toNewCard(it, today())) }, draft.printing, "Add ${quantity}× $label")
        return uuids
    }

    suspend fun confirm(card: String, printing: Printing) =
        enqueue(listOf(Command.Confirm(newId(), card, printing.scryfallId)), printing,
            "Confirm ${nameOf(card)} as ${printing.set.uppercase()} #${printing.number}")

    /** Confirm every Card in [cards] as [printing] in one change: one outbox write, one sync, one summary line. */
    suspend fun confirmAll(cards: List<String>, printing: Printing) {
        if (cards.isEmpty()) return
        enqueue(cards.map { Command.Confirm(newId(), it, printing.scryfallId) }, printing,
            "Confirm ${cards.size} ${nameOf(cards.first())} as ${printing.set.uppercase()} #${printing.number}")
    }

    /**
     * The new Finish's Price needs the Printing: asked of hearth after the change is in the
     * outbox (a caller that goes away meanwhile loses only the price), or none until the next snapshot.
     */
    suspend fun setFinish(card: String, finish: Finish) {
        val command = Command.SetFinish(newId(), card, finish)
        enqueue(listOf(command), null, "${nameOf(card)}: ${finish.label}")
        val c = current().card(card) ?: return
        if (c.set == null || c.number == null) return
        val hint = withTimeoutOrNull(HINT_WAIT_MS) { quietly { hearth.printing(c.set, c.number) } } ?: return
        dao.setHint(command.id, OssuaryJson.encodeToString(Printing.serializer(), hint))
    }

    suspend fun setCondition(card: String, condition: Condition) =
        enqueue(listOf(Command.SetCondition(newId(), card, condition)), null, "${nameOf(card)}: $condition")

    suspend fun setKeepOut(card: String, keepOut: Boolean) =
        enqueue(listOf(Command.SetKeepOut(newId(), card, keepOut)), null, "${nameOf(card)}: ${if (keepOut) "kept out of Decks" else "used in Decks"}")

    suspend fun move(card: String, location: String) =
        enqueue(listOf(Command.Move(newId(), card, location)), null,
            "Move ${nameOf(card)} to ${current().locationName(location) ?: "another Location"}")

    /** Today on this phone (yyyy-MM-dd): the day a typed amount converts at. */
    fun today(): String = clock().take(10)

    /** Mark a Card Gone, with what it was sold for when known. */
    suspend fun markGone(card: String, sold: Typed? = null) = enqueue(
        listOf(Command.Gone(newId(), card, sold?.let { Paid(it.amount, it.currency, today()) })), null,
        "${nameOf(card)}: Gone" + (sold?.let { ", sold for ${Money.typed(it.amount, it.currency)}" } ?: ""),
    )

    suspend fun discard(card: String) = enqueue(listOf(Command.Discard(newId(), card)), null, "Discard ${nameOf(card)}")

    /** Whether hearth offers digital-only Printings (Magic Online, Arena) and Alchemy names. */
    suspend fun setDigital(on: Boolean) =
        enqueue(listOf(Command.SetDigital(newId(), on)), null, "Digital printings " + if (on) "on" else "off")

    /** What was paid for a Card, or (null) its Cost is unknown. A Cost set here takes the Card out of its Lot. */
    suspend fun setCost(card: String, cost: Typed?) = enqueue(
        listOf(Command.SetCost(newId(), card, cost?.let { Paid(it.amount, it.currency, today()) })), null,
        "${nameOf(card)}: " + (cost?.let { "paid ${Money.typed(it.amount, it.currency)}" } ?: "Cost unknown"),
    )

    /** Open a Lot; every Card added until it closes joins it. Null while another Lot is open. */
    suspend fun openLot(label: String, cost: Typed): String? {
        if (current().openLot != null) return null
        val uuid = newId()
        val name = label.trim().ifEmpty { "Lot" }
        enqueue(listOf(Command.OpenLot(newId(), LotSpec(uuid, name, cost.amount, cost.currency, today()))), null,
            "Open Lot $name, ${Money.typed(cost.amount, cost.currency)}")
        return uuid
    }

    /** Close a Lot: hearth splits its amount across its Cards by their Prices today. */
    suspend fun closeLot(lot: String) =
        enqueue(listOf(Command.CloseLot(newId(), lot)), null, "Close Lot ${current().lot(lot)?.label ?: "a Lot"}")

    /**
     * A new Location; returns its uuid. A Location with the same name (case and surrounding
     * spaces aside) is that Location: hearth refuses a second one, and every Card added to it.
     */
    suspend fun addLocation(name: String): String {
        val clean = name.trim()
        current().locations.find { it.name.trim().equals(clean, ignoreCase = true) }?.let { return it.uuid }
        val uuid = newId()
        enqueue(listOf(Command.AddLocation(newId(), Location(uuid, clean))), null, "New Location $clean")
        return uuid
    }

    /** A new, empty open Trade; returns its uuid. Nothing is sent until it completes. */
    suspend fun newTrade(): String {
        val d = TradeDraft(uuid = newId(), createdAt = clock())
        dao.putTradeDraft(TradeDraftRow.of(d))
        return d.uuid
    }

    /** Change an open Trade (name, note, cash, removing a Card); a sent or unknown Trade is left as it is (false). */
    suspend fun editTrade(uuid: String, change: (TradeDraft) -> TradeDraft): Boolean {
        val (before, after) = db.withTransaction {
            val d = dao.tradeDraft(uuid)?.draft()?.takeIf { it.open }
            val to = d?.let(change)
            if (to != null) dao.putTradeDraft(TradeDraftRow.of(to))
            d to to
        }
        if (before?.give != after?.give) onChange()
        return before != null
    }

    /** A Pick list ([text]: its QR code, or a message with its link) as a new open Trade, at this phone's Prices. Works offline. */
    suspend fun tradeFromList(text: String): FromList {
        val list = PickList.parse(text) ?: return FromList.NotAList
        val s = current()
        val made = db.withTransaction {
            val taken = TradeDraft.givenElsewhere(dao.allTradeDrafts().map { it.draft() })
            val p = list.pick(s.cards, s.locations, s.decks, taken, s.rates)
            if (p.give.isEmpty() && p.left.all { it.offer.isEmpty() }) return@withTransaction FromList.NothingFree(p.left)
            val d = TradeDraft(uuid = newId(), createdAt = clock(), give = p.give, getCashSek = p.sek,
                listed = Listed(list.saidSek, p.left).takeIf { p.left.isNotEmpty() || p.sek != list.saidSek })
            dao.putTradeDraft(TradeDraftRow.of(d))
            FromList.Made(d.uuid)
        }
        if (made is FromList.Made) onChange()
        return made
    }

    /** Put the copies offered for [left] that are still free on [trade]'s Give side, and their Prices on its cash. False when none is. */
    suspend fun takeOffer(trade: String, left: LeftOut): Boolean {
        val s = current()
        val inDecks = deckLocations(s.locations, s.decks)
        val done = db.withTransaction {
            val drafts = dao.allTradeDrafts().map { it.draft() }
            val d = drafts.find { it.uuid == trade }?.takeIf { it.open } ?: return@withTransaction false
            val listed = d.listed?.takeIf { left in it.left } ?: return@withTransaction false
            val taken = TradeDraft.givenElsewhere(drafts)
            val free = left.offer.mapNotNull(s::card).filter { whyNotFree(it, inDecks, taken) == null }
            // whatever was not free is no longer offered; the line goes only when every copy joined
            val rest = listed.left.mapNotNull { if (it != left) it else if (free.size == left.offer.size) null else it.copy(offer = emptyList()) }
            dao.putTradeDraft(TradeDraftRow.of(d.copy(give = d.give + free.map { it.uuid }, getCashSek = d.getCashSek + free.sumOf { it.pageSek(s.rates) },
                listed = listed.copy(left = rest), refusal = null)))
            free.isNotEmpty()
        }
        if (done) onChange()
        return done
    }

    /** Put an owned Card on [trade]'s Give side. False when it is Gone, unknown, or on another Trade's Give side. */
    suspend fun give(trade: String, card: String): Boolean = giveWhy(trade, card) == null

    /** Like [give]: null when the Card joined the Give side, else why it could not (words for a snackbar). */
    suspend fun giveWhy(trade: String, card: String): String? {
        val c = current().card(card)
        if (c == null) return "a Card is no longer in the Collection"
        if (c.goneAt != null) return "${c.name ?: "a Card"} is Gone"
        var added = false
        val why = db.withTransaction {
            val drafts = dao.allTradeDrafts().map { it.draft() }
            val d = drafts.find { it.uuid == trade }?.takeIf { it.open }
            when {
                d == null -> "the Trade is no longer open"
                card in TradeDraft.givenElsewhere(drafts, except = trade) -> "${c.name ?: "a Card"} is on another Trade's Give side"
                else -> { added = card !in d.give; dao.putTradeDraft(TradeDraftRow.of(d.withGive(card))); null }
            }
        }
        if (added) onChange()
        return why
    }

    /** [quantity] Cards like [draft] onto [trade]'s Get side; Confirmed only as the Scan sheet allowed (D7). False when the Trade is not open. */
    suspend fun addGet(trade: String, draft: CardDraft, quantity: Int): Boolean {
        require(quantity >= 1) { "quantity must be at least 1" }
        return editTrade(trade) { it.withGet(GetEntry(newId(), draft, quantity)) }
    }

    /** Delete an open Trade; no Card changes. */
    suspend fun deleteTrade(uuid: String) {
        val deleted = db.withTransaction {
            dao.tradeDraft(uuid)?.draft()?.takeIf { it.open }?.also { dao.deleteTradeDrafts(listOf(uuid)) }
        }
        if (deleted?.give?.isNotEmpty() == true) onChange()
    }

    /**
     * Put back an open Trade [deleteTrade] removed, with the same uuid and contents; a no-op when that uuid exists
     * again. Give Cards that went Gone or onto another Trade meanwhile stay off; returns why for each (empty: all back).
     */
    suspend fun restoreTrade(d: TradeDraft): List<String> {
        // read before the transaction, as give() does: collecting the state flow inside it can stall
        val cards = current().cards.associateBy { it.uuid }
        return db.withTransaction { restoreTradeIn(d, cards) }.also { if (d.give.isNotEmpty()) onChange() }
    }

    private suspend fun restoreTradeIn(d: TradeDraft, cards: Map<String, Card>): List<String> {
        if (!d.open || dao.tradeDraft(d.uuid) != null) return emptyList()
        val elsewhere = TradeDraft.givenElsewhere(dao.allTradeDrafts().map { it.draft() }, except = d.uuid)
        val why = mutableListOf<String>()
        var kept = d
        for (u in d.give) {
            val c = cards[u]
            val reason = when {
                c == null -> "a Card is no longer in the Collection"
                c.goneAt != null -> "${c.name ?: "a Card"} is Gone"
                u in elsewhere -> "${c.name ?: "a Card"} is on another Trade's Give side"
                else -> null
            }
            if (reason != null) { why += reason; kept = kept.withoutGive(u) }
        }
        dao.putTradeDraft(TradeDraftRow.of(kept))
        return why
    }

    /**
     * Send an open Trade to hearth as one command; its Get side goes to the default Location. It shows as
     * completed at once (overlay) and opens again with hearth's reason if hearth refuses it. False when the
     * Trade is empty, already sent, unknown, or there is no Location yet.
     */
    suspend fun complete(trade: String): Boolean {
        val location = current().defaultLocation ?: return false
        val sent = db.withTransaction {
            val d = dao.tradeDraft(trade)?.draft()?.takeIf { it.open && !it.isEmpty }
            if (d == null) {
                false
            } else {
                val command = d.complete(newId(), location, newId)
                dao.enqueue(listOf(OutboxRow.of(command, null, "Complete ${d.label}", clock(), d.hints(command))))
                dao.putTradeDraft(TradeDraftRow.of(d.copy(sentAs = command.id, refusal = null)))
                if (dao.get(SCAN_TRADE) == trade) dao.put(KvRow(SCAN_TRADE, ""))
                true
            }
        }
        if (sent) onChange()
        return sent
    }

    /** Undo a completed Trade (hearth accepts it only on the day it completed). */
    suspend fun undoTrade(trade: String) {
        val label = current().trade(trade)?.label ?: "a Trade"
        enqueue(listOf(Command.UndoTrade(newId(), trade)), null, "Undo $label")
    }

    /**
     * Undo a Trade just completed and open it again as it was ([d], the draft that was sent): name, note, cash and
     * Get entries. hearth removes the Trade on undo, so completing the same uuid again is accepted.
     */
    suspend fun reopenTrade(d: TradeDraft) {
        // One transaction, draft first: a pull never sees the Trade without the Undo behind it (it would delete the
        // draft), and the Trade screen never sees neither (it would go back).
        val label = current().trade(d.uuid)?.label ?: "a Trade"
        val row = OutboxRow.of(Command.UndoTrade(newId(), d.uuid), null, "Undo $label", clock())
        db.withTransaction {
            dao.putTradeDraft(TradeDraftRow.of(d.copy(sentAs = null, refusal = null)))
            dao.enqueue(listOf(row))
        }
        onChange()
    }

    /**
     * A new Deck; returns its uuid. [source] is "archidekt:<id>" (hearth reads it when the command
     * arrives) or "pasted" with [cards]. hearth maps every name to a Card name. A blank name is not sent.
     */
    suspend fun addDeck(name: String?, source: String, location: String?, basicLands: Boolean, cards: List<DeckLine> = emptyList()): String {
        val uuid = newId()
        val spec = DeckSpec(uuid, name?.trim()?.ifEmpty { null }, source, location, basicLands, cards)
        enqueue(listOf(Command.AddDeck(newId(), spec)), null, "New Deck ${spec.name ?: deckSourceName(source)}")
        return uuid
    }

    /** Put back a Deck [deleteDeck] removed: the same uuid, name, source and Location, through the outbox. */
    suspend fun restoreDeck(d: Deck) {
        val cards = if (d.archidektId == null) d.cards.map { DeckLine(it.name, it.quantity, it.board) } else emptyList()
        val spec = DeckSpec(d.uuid, d.name.trim().ifEmpty { null }, d.source, d.location, d.basicLands, cards)
        enqueue(listOf(Command.AddDeck(newId(), spec)), null, "New Deck ${d.name}")
    }

    /** Read an Archidekt Deck again (hearth refuses a pasted one). */
    suspend fun refreshDeck(deck: String) = enqueue(listOf(Command.RefreshDeck(newId(), deck)), null, "Refresh ${deckName(deck)}")

    /** Change a Deck's name, Location and basic-land setting. A blank name is refused: no command (false). */
    suspend fun setDeck(deck: String, name: String, location: String?, basicLands: Boolean): Boolean {
        val clean = name.trim()
        if (clean.isEmpty()) return false
        enqueue(listOf(Command.SetDeck(newId(), deck, clean, location, basicLands)), null, "$clean: Deck settings")
        return true
    }

    /**
     * The box [deck] is built in: its Location; else a Location named exactly `Deck: <name>`; else a new one. A Deck
     * without a box gets it in one change. Null for an unknown Deck.
     */
    suspend fun startBuilding(deck: String): String? = building.withLock {
        val s = current()
        val d = s.deck(deck) ?: return@withLock null
        d.location?.let { return@withLock it }
        val name = "Deck: ${d.name}"
        val existing = s.locations.find { it.name == name }
        val box = existing?.uuid ?: newId()
        val commands = listOfNotNull(
            if (existing == null) Command.AddLocation(newId(), Location(box, name)) else null,
            Command.SetDeck(newId(), d.uuid, d.name, box, d.basicLands),
        )
        enqueue(commands, null, "Build ${d.name}")
        box
    }

    /** The cheapest copy of [name] outside every box into [deck]'s box. Null when there is no box or no such Card. */
    suspend fun moveIn(deck: String, name: String): Moved? {
        val s = current()
        val d = s.deck(deck) ?: return null
        val box = d.location ?: return null
        val card = pickIn(name, s.cards, boxes(s.decks)) ?: return null
        return moveAll(listOf(card), box, "Move 1× ${card.name} to ${d.name}")
    }

    /** `build all ›`: every Card [deck]'s lines still need, never from another Deck's box. Null when there is none. */
    suspend fun moveAllIn(deck: String): Moved? {
        val s = current()
        val d = s.deck(deck) ?: return null
        val b = build(d, s.decks, s.cards, s::locationName) ?: return null
        val picked = pickAll(b, s.cards, boxes(s.decks))
        return moveAll(picked, b.box, "Move ${picked.size} Cards to ${d.name}")
    }

    /** The cheapest copy of [name] in [otherBox] (another Deck's) into [deck]'s box. */
    suspend fun takeFrom(deck: String, name: String, otherBox: String): Moved? {
        val s = current()
        val d = s.deck(deck) ?: return null
        val box = d.location ?: return null
        val card = pickFrom(name, s.cards, otherBox) ?: return null
        return moveAll(listOf(card), box, "Move 1× ${card.name} to ${d.name} from ${s.decks.find { it.location == otherBox }?.name ?: "another Deck"}")
    }

    /** Each of [cards] out of its box to where it came from (else the Scan Location). */
    suspend fun takeOut(cards: List<String>): Moved? {
        val s = current()
        val scan = s.defaultLocation
        val boxes = boxes(s.decks)
        val picked = cards.mapNotNull { s.card(it) }.filter { it.goneAt == null }
        if (picked.isEmpty()) return null
        val moves = picked.mapNotNull { c -> returnTo(c, s.locations, boxes, scan)?.let { c to it } }
        if (moves.isEmpty()) return null
        enqueue(moves.map { (c, to) -> Command.Move(newId(), c.uuid, to) }, null,
            if (moves.size == 1) "Take out 1× ${moves.single().first.name ?: "Card"}" else "Take out ${moves.size} Cards")
        return Moved(moves.map { (c, _) -> c.uuid to c.location })
    }

    /** The Collection's `move ›`: [cards] to [to] in one change. Unknown, Gone and already-there Cards are left; null when none moves. */
    suspend fun moveCards(cards: List<String>, to: String): Moved? {
        val s = current()
        val picked = cards.distinct().mapNotNull { s.card(it) }.filter { it.goneAt == null && it.location != to }
        val where = s.locationName(to) ?: "another Location"
        val what = picked.singleOrNull()?.let { "1× ${it.name ?: "Unidentified Card"}" } ?: "${picked.size} Cards"
        return moveAll(picked, to, "Move $what to $where")
    }

    /** Move every Card in [m] back to the Location it was in. */
    suspend fun undoMoves(m: Moved) {
        if (m.moves.isEmpty()) return
        enqueue(m.moves.map { (card, was) -> Command.Move(newId(), card, was) }, null,
            if (m.moves.size == 1) "Undo move" else "Undo ${m.moves.size} moves")
    }

    private suspend fun moveAll(cards: List<Card>, to: String, summary: String): Moved? {
        if (cards.isEmpty()) return null
        enqueue(cards.map { Command.Move(newId(), it.uuid, to) }, null, summary)
        return Moved(cards.map { it.uuid to it.location })
    }

    /** Delete a Deck; no Card changes. */
    suspend fun deleteDeck(deck: String) = enqueue(listOf(Command.DeleteDeck(newId(), deck)), null, "Delete Deck ${deckName(deck)}")

    /** Send scans to [uuid]'s Get side, or (null) to the Collection. */
    suspend fun setScanTrade(uuid: String?) = dao.put(KvRow(SCAN_TRADE, uuid ?: ""))

    suspend fun setDefaultLocation(uuid: String) = dao.put(KvRow(DEFAULT_LOCATION, uuid))

    suspend fun dismissRefusal(id: String) = dao.dismiss(id)

    suspend fun lookup(name: String, set: String?, number: String?, lang: String?): Lookup = try {
        val read = if (set != null && number != null) hearth.printing(set, number)?.takeIf { it.hasFace(name) } else null
        val all = if (read == null) hearth.printings(name, lang ?: "en") else emptyList()
        // set unread or misread: the number counts when exactly one Printing of the name has it;
        // a name with one Printing needs no choosing (a wrong Card is cancelled and scanned again)
        val suggested = read ?: number?.let { n -> all.filter { it.number.equals(n, ignoreCase = true) }.singleOrNull() }
            ?: all.singleOrNull()
        Lookup(suggested, suggested ?: all.firstOrNull())
    } catch (e: IOException) {
        Lookup(null, null)
    }

    /** Every Printing of a Card name (throws HearthException when hearth is unreachable). */
    suspend fun printings(name: String, lang: String): List<Printing> = hearth.printings(name, lang)

    /** The name list from the last sync, empty before the first one. */
    suspend fun names(): List<String> = withContext(Dispatchers.IO) {
        if (catalogFile.exists()) catalogFile.readLines().filter { it.isNotBlank() } else emptyList()
    }

    /** Send the outbox, then store hearth's snapshot and name list. Never throws. */
    suspend fun sync(): HearthStatus = syncing.withLock {
        val result = try {
            flush()
            tellHeld(pull())
            try {
                refreshCatalog()
            } catch (e: IOException) {
                // the name list is a convenience: keep the old one, hearth did answer
            }
            HearthStatus.OK
        } catch (e: HearthException) {
            when {
                e.noAddress -> HearthStatus.NO_ADDRESS
                e.unauthorized -> HearthStatus.UNAUTHORIZED
                else -> HearthStatus.UNREACHABLE
            }
        } catch (e: IOException) {
            HearthStatus.UNREACHABLE
        }
        status.value = result
        result
    }

    private suspend fun flush() {
        while (true) {
            val head = dao.unsent(BATCH)
            if (head.isEmpty()) return
            val answers = sendOrSplit(head)
            val accepted = mutableListOf<String>()
            val refused = mutableListOf<RefusalRow>()
            var stop = false
            for (row in head) {
                val a = answers[row.id]
                when (a?.status) {
                    "applied", "duplicate" -> accepted += row.id
                    "refused" -> if (a.reason?.startsWith("internal error") == true) stop = true   // hearth recorded nothing: resendable
                    else refused += RefusalRow(row.id, row.command().cardUuid, row.summary, a.reason ?: "refused", clock())
                    else -> stop = true      // "retry" or no answer: keep it and everything after it
                }
                if (stop) break
            }
            db.withTransaction {
                for (r in refused) {
                    val trade = (head.first { it.id == r.id }.command() as? Command.CompleteTrade)?.trade?.uuid ?: continue
                    dao.tradeDraft(trade)?.draft()?.let { dao.putTradeDraft(TradeDraftRow.of(it.copy(sentAs = null, refusal = r.reason))) }
                }
                refused.forEach { dao.refuse(it) }
                if (refused.isNotEmpty()) dao.delete(refused.map { it.id })
                if (accepted.isNotEmpty()) dao.markSent(accepted)
            }
            if (stop) return
        }
    }

    /** Ruling 6: a batch hearth calls malformed (400/413) is sent one command at a time. */
    private suspend fun sendOrSplit(rows: List<OutboxRow>): Map<String, CommandResult> = try {
        hearth.send(rows.map { it.command() }).mapNotNull { r -> r.id?.let { it to r } }.toMap()
    } catch (e: HearthException) {
        if (e.code != 400 && e.code != 413) throw e
        if (rows.size == 1) {
            mapOf(rows[0].id to CommandResult(rows[0].id, "refused", e.message ?: "HTTP ${e.code}"))
        } else {
            rows.flatMap { sendOrSplit(listOf(it)).entries }.associate { it.key to it.value }
        }
    }

    /**
     * Cards on a Give side are reserved on the public page. hearth gets only their uuids, and only when its set
     * differs, so a lost answer or a cleared set is put right by the next sync.
     */
    private suspend fun tellHeld(snapshot: Snapshot) {
        val known = snapshot.held ?: return
        val mine = TradeDraft.givenElsewhere(dao.allTradeDrafts().map { it.draft() })
        heldDue = false
        if (mine == known.toSet()) return
        val answer = hearth.send(listOf(Command.Hold(newId(), mine.sorted()))).firstOrNull()
        // as in flush: an internal error stored nothing and is worth another try, a real refusal is not
        heldDue = answer == null || answer.status == "retry" || answer.reason?.startsWith("internal error") == true
    }

    private suspend fun pull(): Snapshot {
        val snapshot = hearth.collection()
        db.withTransaction {
            dao.putSnapshot(SnapshotRow(json = OssuaryJson.encodeToString(Snapshot.serializer(), snapshot)))
            dao.deleteSent()
            // a Trade being undone still shows in the snapshot until hearth has applied the undo: its reopened draft stays
            val undoing = dao.unsent(Int.MAX_VALUE).map { it.command() }.filterIsInstance<Command.UndoTrade>().map { it.trade }.toSet()
            dao.deleteTradeDrafts(snapshot.trades.map { it.uuid }.filter { it !in undoing })
            // hearth answered every sent Trade whose command left the outbox (applied, then maybe undone): its snapshot is the truth
            val waiting = dao.outboxIds().toSet()
            dao.deleteTradeDrafts(dao.allTradeDrafts().map { it.draft() }.filter { !it.open && it.sentAs !in waiting }.map { it.uuid })
        }
        return snapshot
    }

    private suspend fun refreshCatalog() {
        val have = dao.get(CATALOG_VERSION)?.takeIf { catalogFile.exists() }
        val answer = hearth.catalog(have)
        val names = answer.names ?: return
        withContext(Dispatchers.IO) {
            val tmp = File(catalogFile.path + ".tmp")
            tmp.writeText(names.joinToString("\n"))
            if (!tmp.renameTo(catalogFile)) throw IOException("could not store the name list")
        }
        dao.put(KvRow(CATALOG_VERSION, answer.version))
    }

    private suspend fun enqueue(commands: List<Command>, hint: Printing?, summary: String) {
        val at = clock()
        dao.enqueue(commands.map { OutboxRow.of(it, hint, summary, at) })
        onChange()
    }

    private suspend fun current(): CollectionState = state.first()

    private suspend fun deckName(deck: String): String = current().deck(deck)?.name ?: "a Deck"

    private suspend fun nameOf(card: String): String = current().card(card)?.name ?: "Unidentified Card"

    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (e: IOException) {
        null
    }

    companion object {
        const val BATCH = 50
        const val HINT_WAIT_MS = 2_000L
        const val DEFAULT_LOCATION = "default_location"
        const val CATALOG_VERSION = "catalog_version"
        const val SCAN_TRADE = "scan_trade"
    }
}

/**
 * Wait until [state] holds what [found] looks for, for at most [timeoutMs]; true when it does. A screen opened for a
 * thing just written must not compose before the state has it, or its "gone: go back" rule fires at once.
 */
suspend fun StateFlow<CollectionState>.awaitState(timeoutMs: Long = 3000, found: (CollectionState) -> Boolean): Boolean =
    kotlinx.coroutines.withTimeoutOrNull(timeoutMs) { first(found) } != null
