package io.lldab.ossuary.ui.review

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.Refusal
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Test

class ReviewItemsTest {
    private fun card(uuid: String, status: Status, at: String, gone: Boolean = false) =
        Card(uuid = uuid, status = status, name = "x", location = "l", scannedAt = at, goneAt = if (gone) at else null)

    @Test fun refusalsFirstThenOldestCardsNeedingAPrinting() {
        val state = CollectionState(
            cards = listOf(
                card("new", Status.UNCONFIRMED, "2026-12-05T12:00:00"),
                card("done", Status.CONFIRMED, "2026-12-01T12:00:00"),
                card("old", Status.UNIDENTIFIED, "2026-12-01T12:00:00"),
                card("gone", Status.UNCONFIRMED, "2026-11-01T12:00:00", gone = true),
            ),
            refusals = listOf(Refusal("k1", "c9", "Opt: Gone", "card c9 is gone", "2026-12-06T09:00:00")),
        )
        val items = reviewItems(state)
        assertEquals("k1", (items[0] as ReviewItem.Refused).refusal.id)
        assertEquals(listOf("old", "new"), items.drop(1).map { (it as ReviewItem.ToIdentify).card.uuid })
    }

    @Test fun emptyWhenEveryCardHasAnExactPrinting() =
        assertEquals(0, reviewItems(CollectionState(cards = listOf(card("a", Status.CONFIRMED, "2026-12-01T12:00:00")))).size)
}
