package io.lldab.ossuary.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient

@Serializable
enum class Status {
    @SerialName("confirmed") CONFIRMED,
    @SerialName("unconfirmed") UNCONFIRMED,
    @SerialName("unidentified") UNIDENTIFIED,
}

@Serializable
enum class Finish(val label: String) {
    @SerialName("nonfoil") NONFOIL("non-foil"),
    @SerialName("foil") FOIL("foil"),
    @SerialName("etched") ETCHED("etched"),
}

@Serializable
enum class Condition { NM, LP, MP, HP, DMG }

/** One physical Card, as hearth's /api/collection reports it (serve.card_json). */
@Serializable
data class Card(
    val uuid: String,
    val status: Status,
    val name: String? = null,
    val set: String? = null,
    val number: String? = null,
    @SerialName("scryfall_id") val scryfallId: String? = null,
    val lang: String = "en",
    val finish: Finish = Finish.NONFOIL,
    val condition: Condition = Condition.NM,
    val location: String,
    @SerialName("price_eur") val priceEur: Double? = null,
    @SerialName("price_approx") val priceApprox: Boolean = false,
    @SerialName("priced_at") val pricedAt: String? = null,
    @SerialName("scanned_at") val scannedAt: String,
    @SerialName("gone_at") val goneAt: String? = null,
    @SerialName("has_crop") val hasCrop: Boolean = false,
    /** Colours as W U B R G letters, [] for colourless; null until hearth knows them (v0.3). */
    val colors: List<String>? = null,
    @SerialName("color_identity") val colorIdentity: List<String>? = null,
    val rarity: String? = null,
    @SerialName("type_line") val typeLine: String? = null,
    /** A legendary creature, or its rules text says it can be your commander. */
    val commander: Boolean = false,
    /** The Cost in EUR; null while unknown, or while its Lot is still open (v0.5). */
    @SerialName("cost_eur") val costEur: Double? = null,
    /** The Cost as entered; a Lot share in the Lot's currency, a Trade share in EUR. */
    @SerialName("cost_amount") val costAmount: Double? = null,
    @SerialName("cost_currency") val costCurrency: Currency? = null,
    @SerialName("cost_source") val costSource: CostSource = CostSource.UNKNOWN,
    /** The Lot this Card came in, or null. */
    val lot: String? = null,
    /** What it was sold for when it went Gone, in EUR (a Give side Card: its Trade value). */
    @SerialName("sold_eur") val soldEur: Double? = null,
    /** Where it was before it went into a Deck's box; null when it is in no box. */
    @SerialName("came_from") val cameFrom: String? = null,
    /** Never used for a Deck: no Deck counts it as owned or moves it into its box (v0.9). */
    @SerialName("keep_out") val keepOut: Boolean = false,
    /** Shown from this phone's outbox, not yet in a snapshot from hearth. */
    @Transient val pending: Boolean = false,
)

@Serializable
data class Location(val uuid: String, val name: String)

/** The ECB reference rates hearth used: EUR → USD and EUR → SEK (and EUR → BRL when the ECB had it), and their date. */
@Serializable
data class Rates(val date: String, @SerialName("USD") val usd: Double, @SerialName("SEK") val sek: Double, @SerialName("BRL") val brl: Double? = null)

@Serializable
data class Snapshot(
    val cards: List<Card> = emptyList(),
    val locations: List<Location> = emptyList(),
    val rates: Rates? = null,
    @SerialName("scan_location") val scanLocation: String? = null,
    val trades: List<CompletedTrade> = emptyList(),
    val decks: List<Deck> = emptyList(),
    val lots: List<Lot> = emptyList(),
    val digital: Boolean = false,
    /** The Cards hearth shows as reserved; null: a hearth older than v0.10, which knows no such thing. */
    val held: List<String>? = null,
)

@Serializable
enum class Side {
    @SerialName("give") GIVE,
    @SerialName("get") GET,
}

/** One Card of a completed Trade with its Trade value share: its Price when the Trade completed. */
@Serializable
data class TradeCard(
    val card: String,
    val side: Side,
    @SerialName("value_eur") val valueEur: Double? = null,
    @SerialName("value_approx") val valueApprox: Boolean = false,
)

/** A completed Trade, as hearth's /api/collection reports it (serve.trade_json). */
@Serializable
data class CompletedTrade(
    val uuid: String,
    val name: String? = null,
    val note: String? = null,
    @SerialName("give_cash_sek") val giveCashSek: Long = 0,
    @SerialName("get_cash_sek") val getCashSek: Long = 0,
    @SerialName("completed_at") val completedAt: String,
    val cards: List<TradeCard> = emptyList(),
    /** Shown from this phone's outbox, not yet in a snapshot from hearth. */
    @Transient val pending: Boolean = false,
) {
    fun side(s: Side): List<TradeCard> = cards.filter { it.side == s }
}

/** Scryfall's prices as strings (they are, in Scryfall's JSON), null when unknown. */
@Serializable
data class Prices(
    val eur: String? = null,
    @SerialName("eur_foil") val eurFoil: String? = null,
    @SerialName("usd_etched") val usdEtched: String? = null,
)

/** One Printing of a Card name (serve.printing_json). */
@Serializable
data class Printing(
    @SerialName("scryfall_id") val scryfallId: String,
    val name: String,
    val set: String,
    @SerialName("set_name") val setName: String? = null,
    val number: String,
    val lang: String = "en",
    val released: String? = null,
    val finishes: List<String> = emptyList(),
    val prices: Prices = Prices(),
) {
    /** True when [cardName] is this Printing's name or one of its faces. */
    fun hasFace(cardName: String): Boolean =
        (listOf(name) + name.split(" // ")).any { it.equals(cardName, ignoreCase = true) }
}

/** The Finishes this Printing exists in; all three when Scryfall lists none. */
val Printing.finishOptions: List<Finish>
    get() = finishes.mapNotNull { f -> Finish.entries.find { it.name.lowercase() == f } }.ifEmpty { Finish.entries.toList() }

@Serializable
enum class Board {
    @SerialName("main") MAIN,
    @SerialName("commander") COMMANDER,
    @SerialName("sideboard") SIDEBOARD,
}

/**
 * One line of a Deck: a Card name, how many, which board. From hearth, [known] is false for a name
 * Scryfall's catalog lacks ("not a Card name") and [priceEur] is the cheapest EN non-foil Price among
 * its Printings. In an add_deck command only name, quantity and board matter.
 */
@Serializable
data class DeckLine(
    val name: String,
    val quantity: Int = 1,
    val board: Board = Board.MAIN,
    val known: Boolean = true,
    @SerialName("price_eur") val priceEur: Double? = null,
    /** A Scryfall id whose picture stands for this line, when hearth has one. */
    @SerialName("image_id") val imageId: String? = null,
)

/** A Deck, as hearth's /api/collection reports it (serve.deck_json): what is wanted, not what is owned. */
@Serializable
data class Deck(
    val uuid: String,
    val name: String,
    /** "archidekt:<id>" or "pasted". */
    val source: String,
    /** Its deck box, or null. */
    val location: String? = null,
    @SerialName("basic_lands") val basicLands: Boolean = false,
    /** Its commanders' Colour identity as W U B R G letters, [] for colourless; null without a commander. */
    @SerialName("color_identity") val colorIdentity: List<String>? = null,
    @SerialName("read_at") val readAt: String? = null,
    /** Why the last Archidekt read failed; the list is the one read at [readAt]. */
    @SerialName("read_error") val readError: String? = null,
    val cards: List<DeckLine> = emptyList(),
    /** Shown from this phone's outbox, not yet in a snapshot from hearth. */
    @Transient val pending: Boolean = false,
) {
    /** The Archidekt deck id, or null for a pasted Deck. */
    val archidektId: String? get() = if (source.startsWith(ARCHIDEKT)) source.removePrefix(ARCHIDEKT) else null

    companion object {
        const val ARCHIDEKT = "archidekt:"
        const val PASTED = "pasted"
    }
}

/** A Deck's name before it has one of its own: "Archidekt 28713714" or "Pasted Deck". */
fun deckSourceName(source: String): String =
    if (source.startsWith(Deck.ARCHIDEKT)) "Archidekt ${source.removePrefix(Deck.ARCHIDEKT)}" else "Pasted Deck"

/** The currency a Cost, a Lot or a sale price was typed in; kr and R$ convert at the ECB rate of their day. */
@Serializable
enum class Currency(val symbol: String) {
    @SerialName("EUR") EUR("€"),
    @SerialName("SEK") SEK("kr"),
    @SerialName("BRL") BRL("R$"),
}

/** Where a Card's Cost came from (cards.cost_source). */
@Serializable
enum class CostSource {
    @SerialName("bought") BOUGHT,
    @SerialName("lot") LOT,
    @SerialName("trade") TRADE,
    @SerialName("unknown") UNKNOWN,
}

/** An amount as typed: "65 kr" is Typed(65.0, SEK). */
@Serializable
data class Typed(val amount: Double, val currency: Currency)

/** An amount and the day (yyyy-MM-dd) it was typed, whose ECB rate hearth converts it at. */
@Serializable
data class Paid(val amount: Double, val currency: Currency, val on: String)

/** A Lot, as hearth's /api/collection reports it (serve.lot_json): one amount for the Cards added while it was open. */
@Serializable
data class Lot(
    val uuid: String,
    val label: String,
    val amount: Double,
    val currency: Currency,
    @SerialName("amount_eur") val amountEur: Double? = null,
    @SerialName("opened_at") val openedAt: String,
    @SerialName("closed_at") val closedAt: String? = null,
    /** Shown from this phone's outbox, not yet in a snapshot from hearth. */
    @Transient val pending: Boolean = false,
) {
    val open: Boolean get() = closedAt == null
}
