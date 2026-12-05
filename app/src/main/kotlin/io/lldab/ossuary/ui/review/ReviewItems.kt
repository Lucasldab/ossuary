package io.lldab.ossuary.ui.review

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.Refusal
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Status

sealed interface ReviewItem {
    data class Refused(val refusal: Refusal) : ReviewItem
    data class ToIdentify(val card: Card) : ReviewItem
}

/** Review: what hearth refused (to read and dismiss), then Unidentified and Unconfirmed Cards, oldest first. */
fun reviewItems(state: CollectionState): List<ReviewItem> =
    state.refusals.map { ReviewItem.Refused(it) } +
        state.owned.filter { it.status != Status.CONFIRMED }
            .sortedWith(compareBy<Card>({ it.scannedAt }, { it.uuid }))
            .map { ReviewItem.ToIdentify(it) }
