package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.parseSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchTextTest {
    private var n = 0
    private fun card(
        identity: String?, scryfallId: String? = "s", commander: Boolean = false, location: String = "binder",
        gone: Boolean = false, status: Status = Status.CONFIRMED, name: String? = "X",
    ) = Card(uuid = "c${++n}", status = status, name = name, scryfallId = scryfallId, location = location,
        scannedAt = "2026-12-05T12:00:00", goneAt = if (gone) "2026-12-06T09:00:00" else null,
        colorIdentity = identity?.map { it.toString() }, commander = commander)

    @Test fun unknownTermsLine() {
        assertNull(unknownText(parseSearch("opt t:elf")))
        assertEquals("not a search term: x:1", unknownText(parseSearch("x:1 opt")))
        assertEquals("not a search term: x:1, c=m", unknownText(parseSearch("x:1 c=m")))
    }

    @Test fun waitingCountsOwnedCardsWithAPrintingButNoIdentity() {
        val cards = listOf(
            card(identity = null),                                   // waiting
            card(identity = null, location = "deck"),                // other Location
            card(identity = null, gone = true),                      // Gone
            card(identity = null, scryfallId = null),                // no Printing: hearth cannot know
            card(identity = null, scryfallId = null, name = null, status = Status.UNIDENTIFIED),
            card(identity = ""),                                     // colourless, known
        )
        assertEquals(1, waitingForColours(cards, "binder"))
        assertEquals(2, waitingForColours(cards, null))
    }

    @Test fun fitsThisCommander() {
        assertEquals("id<=ub", fitsQuery(card(identity = "UB", commander = true)))
        assertEquals("id<=c", fitsQuery(card(identity = "", commander = true)))
        assertNull(fitsQuery(card(identity = "UB", commander = false)))
        assertNull(fitsQuery(card(identity = null, commander = true)))
    }
}
