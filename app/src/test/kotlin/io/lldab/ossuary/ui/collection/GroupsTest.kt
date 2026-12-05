package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupsTest {
    private var n = 0
    private fun card(
        name: String?, id: String? = name?.let { "s-$it" }, eur: Double? = 1.0, finish: Finish = Finish.NONFOIL,
        condition: Condition = Condition.NM, lang: String = "en", location: String = "binder", gone: Boolean = false,
        status: Status = Status.CONFIRMED,
    ) = Card(uuid = "c${++n}", status = status, name = name, set = "mh3", number = "1", scryfallId = id, lang = lang,
        finish = finish, condition = condition, location = location, priceEur = eur, scannedAt = "2026-12-05T12:00:00",
        goneAt = if (gone) "2026-12-06T09:00:00" else null)

    @Test fun groupedByPrintingFinishConditionAndLanguage() {
        val cards = listOf(card("Opt"), card("Opt"), card("Opt", finish = Finish.FOIL), card("Opt", condition = Condition.LP),
            card("Opt", lang = "ja"))
        assertEquals(listOf(2, 1, 1, 1), groups(cards, "", null).map { it.cards.size }.sortedDescending())
    }

    @Test fun goneLeaveAndLocationFilters() {
        val cards = listOf(card("Opt"), card("Opt", gone = true), card("Bolt", location = "deck"))
        assertEquals(listOf("Opt"), groups(cards, "", "binder").map { it.first.name })
        assertEquals(1, groups(cards, "", "binder").single().cards.size)
    }

    @Test fun searchByName() =
        assertEquals(listOf("Mass Polymorph"), groups(listOf(card("Mass Polymorph"), card("Opt")), "poly", null).map { it.first.name })

    @Test fun sortedByValueUnidentifiedApart() {
        val cards = listOf(card("Opt", eur = 0.1), card("Bolt", eur = 2.0), card(null, id = null, eur = null, status = Status.UNIDENTIFIED),
            card(null, id = null, eur = null, status = Status.UNIDENTIFIED))
        val g = groups(cards, "", null)
        assertEquals(listOf("Bolt", "Opt", null, null), g.map { it.first.name })
    }

    @Test fun openGroupFollowsTheLocationFilter() {
        val inBinder = listOf(card("Opt", location = "binder"), card("Opt", location = "binder"))
        val cards = inBinder + card("Opt", location = "deck")
        val g = groupContaining(cards, "", "binder", inBinder[0].uuid)!!
        assertEquals(2, g.cards.size)
        assertEquals(setOf("binder"), g.cards.map { it.location }.toSet())
    }

    @Test fun movedOutOfTheFilterFallsBackToItsGroup() {
        val cards = listOf(card("Opt", location = "binder"), card("Opt", location = "binder"), card("Opt", location = "deck"))
        val g = groupContaining(cards, "", "deck", cards[0].uuid)!!
        assertEquals(3, g.cards.size)
    }

    @Test fun goneOrUnknownCardHasNoGroup() {
        val cards = listOf(card("Opt"), card("Opt", gone = true))
        assertNull(groupContaining(cards, "", null, cards[1].uuid))
        assertNull(groupContaining(cards, "", null, "nope"))
    }

    @Test fun labels() {
        val g = groups(listOf(card("Opt", finish = Finish.FOIL, condition = Condition.LP, lang = "ja"), card("Opt", finish = Finish.FOIL, condition = Condition.LP, lang = "ja")), "", null).single()
        assertEquals("2× Opt · MH3 #1 · foil · LP · JA", groupLabel(g))
        assertEquals(2.0, g.total.eur, 0.0)
    }
}
