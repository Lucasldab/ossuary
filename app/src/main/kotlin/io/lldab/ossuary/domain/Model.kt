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
    /** Shown from this phone's outbox, not yet in a snapshot from hearth. */
    @Transient val pending: Boolean = false,
)

@Serializable
data class Location(val uuid: String, val name: String)

/** The ECB reference rates hearth used: EUR → USD and EUR → SEK, and their date. */
@Serializable
data class Rates(val date: String, @SerialName("USD") val usd: Double, @SerialName("SEK") val sek: Double)

@Serializable
data class Snapshot(
    val cards: List<Card> = emptyList(),
    val locations: List<Location> = emptyList(),
    val rates: Rates? = null,
    @SerialName("scan_location") val scanLocation: String? = null,
    val trades: List<CompletedTrade> = emptyList(),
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
