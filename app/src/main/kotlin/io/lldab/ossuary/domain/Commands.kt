package io.lldab.ossuary.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Wire format shared with hearth: "type" names the command, null fields are left out. */
val OssuaryJson = Json {
    classDiscriminator = "type"
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

/** A Card as the phone first records it; hearth fills in the rest (ledger._add). */
@Serializable
data class NewCard(
    val uuid: String,
    val name: String,
    val status: Status,
    val finish: Finish,
    val condition: Condition,
    val lang: String,
    val location: String,
    @SerialName("scryfall_id") val scryfallId: String? = null,
    val set: String? = null,
    val number: String? = null,
    /** A Cost typed on the Scan sheet, or the open Lot the Card joins; never both. */
    val cost: Paid? = null,
    val lot: String? = null,
)

/** A completed Trade as the phone sends it: the Give side by Card uuid, the Get side as new Cards (ledger._complete_trade). */
@Serializable
data class TradeSpec(
    val uuid: String,
    val name: String? = null,
    val note: String? = null,
    @SerialName("give_cash_sek") val giveCashSek: Long = 0,
    @SerialName("get_cash_sek") val getCashSek: Long = 0,
    val give: List<String> = emptyList(),
    val get: List<NewCard> = emptyList(),
)

/** A new Deck as the phone sends it (ledger._add_deck): cards only for a pasted one; hearth reads Archidekt itself. */
@Serializable
data class DeckSpec(
    val uuid: String,
    val name: String? = null,
    val source: String,
    val location: String? = null,
    @SerialName("basic_lands") val basicLands: Boolean = false,
    val cards: List<DeckLine> = emptyList(),
)

/** A new Lot as the phone sends it (ledger._open_lot). */
@Serializable
data class LotSpec(val uuid: String, val label: String, val amount: Double, val currency: Currency, val on: String)

/** One change, with its own id: hearth applies an id at most once (spec D6). */
@Serializable
sealed interface Command {
    val id: String

    @Serializable @SerialName("add")
    data class Add(override val id: String, val card: NewCard) : Command

    @Serializable @SerialName("confirm")
    data class Confirm(override val id: String, val card: String, @SerialName("scryfall_id") val scryfallId: String) : Command

    @Serializable @SerialName("set_finish")
    data class SetFinish(override val id: String, val card: String, val finish: Finish) : Command

    @Serializable @SerialName("set_condition")
    data class SetCondition(override val id: String, val card: String, val condition: Condition) : Command

    @Serializable @SerialName("set_keep_out")
    data class SetKeepOut(override val id: String, val card: String, @SerialName("keep_out") val keepOut: Boolean) : Command

    @Serializable @SerialName("move")
    data class Move(override val id: String, val card: String, val location: String) : Command

    @Serializable @SerialName("gone")
    data class Gone(override val id: String, val card: String, val sold: Paid? = null) : Command

    @Serializable @SerialName("discard")
    data class Discard(override val id: String, val card: String) : Command

    @Serializable @SerialName("add_location")
    data class AddLocation(override val id: String, val location: Location) : Command

    @Serializable @SerialName("complete_trade")
    data class CompleteTrade(override val id: String, val trade: TradeSpec) : Command

    @Serializable @SerialName("undo_trade")
    data class UndoTrade(override val id: String, val trade: String) : Command

    @Serializable @SerialName("add_deck")
    data class AddDeck(override val id: String, val deck: DeckSpec) : Command

    @Serializable @SerialName("refresh_deck")
    data class RefreshDeck(override val id: String, val deck: String) : Command

    /** Every setting at once; a null location clears it (ledger: absent means none). */
    @Serializable @SerialName("set_deck")
    data class SetDeck(
        override val id: String,
        val deck: String,
        val name: String,
        val location: String? = null,
        @SerialName("basic_lands") val basicLands: Boolean = false,
    ) : Command

    @Serializable @SerialName("delete_deck")
    data class DeleteDeck(override val id: String, val deck: String) : Command

    /** What was paid for a Card; no cost: its Cost becomes unknown. */
    @Serializable @SerialName("set_cost")
    data class SetCost(override val id: String, val card: String, val cost: Paid? = null) : Command

    @Serializable @SerialName("open_lot")
    data class OpenLot(override val id: String, val lot: LotSpec) : Command

    @Serializable @SerialName("close_lot")
    data class CloseLot(override val id: String, val lot: String) : Command

    @Serializable @SerialName("set_digital")
    data class SetDigital(override val id: String, val on: Boolean) : Command

    /** Every Card on a Give side on this phone, all of them each time; never in the outbox (CardCollection.tellHeld). */
    @Serializable @SerialName("hold")
    data class Hold(override val id: String, val cards: List<String>) : Command
}

/** The Card a command is about, or null for a Location, Trade, Deck or Lot command. */
val Command.cardUuid: String?
    get() = when (this) {
        is Command.Add -> card.uuid
        is Command.Confirm -> card
        is Command.SetFinish -> card
        is Command.SetCondition -> card
        is Command.SetKeepOut -> card
        is Command.Move -> card
        is Command.Gone -> card
        is Command.Discard -> card
        is Command.SetCost -> card
        is Command.AddLocation, is Command.CompleteTrade, is Command.UndoTrade, is Command.AddDeck, is Command.RefreshDeck, is Command.SetDeck, is Command.DeleteDeck,
        is Command.OpenLot, is Command.CloseLot, is Command.SetDigital, is Command.Hold -> null
    }

/** hearth's answer to one command: applied | duplicate | refused (with reason) | retry. */
@Serializable
data class CommandResult(val id: String? = null, val status: String, val reason: String? = null)

@Serializable
data class CommandsAnswer(val results: List<CommandResult>)

/** The name list; names is null when the phone already has this version. */
@Serializable
data class CatalogAnswer(val version: String, val names: List<String>? = null)
