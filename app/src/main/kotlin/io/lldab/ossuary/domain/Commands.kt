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

    @Serializable @SerialName("move")
    data class Move(override val id: String, val card: String, val location: String) : Command

    @Serializable @SerialName("gone")
    data class Gone(override val id: String, val card: String) : Command

    @Serializable @SerialName("discard")
    data class Discard(override val id: String, val card: String) : Command

    @Serializable @SerialName("add_location")
    data class AddLocation(override val id: String, val location: Location) : Command

    @Serializable @SerialName("complete_trade")
    data class CompleteTrade(override val id: String, val trade: TradeSpec) : Command

    @Serializable @SerialName("undo_trade")
    data class UndoTrade(override val id: String, val trade: String) : Command
}

/** The Card a command is about, or null for a Location or Trade command. */
val Command.cardUuid: String?
    get() = when (this) {
        is Command.Add -> card.uuid
        is Command.Confirm -> card
        is Command.SetFinish -> card
        is Command.SetCondition -> card
        is Command.Move -> card
        is Command.Gone -> card
        is Command.Discard -> card
        is Command.AddLocation, is Command.CompleteTrade, is Command.UndoTrade -> null
    }

/** hearth's answer to one command: applied | duplicate | refused (with reason) | retry. */
@Serializable
data class CommandResult(val id: String? = null, val status: String, val reason: String? = null)

@Serializable
data class CommandsAnswer(val results: List<CommandResult>)

/** The name list; names is null when the phone already has this version. */
@Serializable
data class CatalogAnswer(val version: String, val names: List<String>? = null)
