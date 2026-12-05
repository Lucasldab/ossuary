package io.lldab.ossuary.domain

import kotlinx.serialization.Serializable

/** A Card about to be added. Confirmed only with a Printing someone chose (D7). */
@Serializable
data class CardDraft(
    val name: String,
    val printing: Printing?,
    val status: Status,
    val finish: Finish,
    val condition: Condition,
    val lang: String,
    val location: String,
    val suggestedSet: String? = null,
    val suggestedNumber: String? = null,
) {
    init {
        require(status != Status.CONFIRMED || printing != null) { "a Confirmed Card needs a Printing" }
        require(status != Status.UNIDENTIFIED) { "the phone always knows the Card name" }
    }

    fun toNewCard(uuid: String) = NewCard(
        uuid = uuid, name = printing?.name ?: name, status = status, finish = finish, condition = condition,
        lang = lang, location = location, scryfallId = printing?.scryfallId,
        set = printing?.set ?: suggestedSet, number = printing?.number ?: suggestedNumber.takeIf { suggestedSet != null },
    )
}
