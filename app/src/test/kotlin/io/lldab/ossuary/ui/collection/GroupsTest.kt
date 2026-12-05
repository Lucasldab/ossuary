package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupsTest {
    private var n = 0
    private fun card(
        name: String?, id: String? = name?.let { "s-$it" }, eur: Double? = 1.0, finish: Finish = Finish.NONFOIL,
        condition: Condition = Condition.NM, lang: String = "en", location: String = "binder", gone: Boolean = false,
        status: Status = Status.CONFIRMED, set: String = "mh3", number: String = "1", scanned: String = "2026-12-05T12:00:00",
        identity: String? = null, type: String? = null,
    ) = Card(uuid = "c${++n}", status = status, name = name, set = set, number = number, scryfallId = id, lang = lang,
        finish = finish, condition = condition, location = location, priceEur = eur, scannedAt = scanned,
        colorIdentity = identity?.map { it.toString() }, typeLine = type,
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

    @Test fun searchTermsFilterGroups() {
        val cards = listOf(card("Opt", identity = "U", type = "Instant"), card("Dross Harvester", identity = "B", type = "Creature — Horror"))
        assertEquals(listOf("Dross Harvester"), groups(cards, "t:creature", null).map { it.first.name })
        assertEquals(listOf("Opt"), groups(cards, "id<=u x:1", null).map { it.first.name })
    }

    @Test fun sortPriceLowToHighPutsUnpricedLast() {
        val cards = listOf(card("Bolt", eur = 2.0), card("Opt", eur = 0.1), card("Nothing", eur = null))
        assertEquals(listOf("Opt", "Bolt", "Nothing"), groups(cards, "", null, Sort.PRICE_LOW).map { it.first.name })
        assertEquals(listOf("Bolt", "Opt", "Nothing"), groups(cards, "", null, Sort.PRICE_HIGH).map { it.first.name })
    }

    @Test fun sortByName() {
        val cards = listOf(card("opt"), card("Bolt"), card(null, id = null, status = Status.UNIDENTIFIED))
        assertEquals(listOf("Bolt", "opt", null), groups(cards, "", null, Sort.NAME).map { it.first.name })
    }

    @Test fun sortNewestScanned() {
        val cards = listOf(card("Old", scanned = "2026-12-01T10:00:00"), card("New", scanned = "2026-12-05T10:00:00"))
        assertEquals(listOf("New", "Old"), groups(cards, "", null, Sort.NEWEST).map { it.first.name })
    }

    @Test fun sortSetAndNumber() {
        val cards = listOf(
            card("A", set = "spm", number = "258"), card("B", set = "spm", number = "60s"), card("C", set = "spm", number = "60"),
            card("D", set = "spm", number = "7"), card("E", set = "mh3", number = "300"), card("F", set = "spm", number = "★1"),
        )
        assertEquals(listOf("E", "D", "C", "B", "A", "F"), groups(cards, "", null, Sort.SET_NUMBER).map { it.first.name })
        assertEquals(listOf("D", "C", "B", "A", "F"), groups(cards, "s:spm", null, Sort.SET_NUMBER).map { it.first.name })
    }

    @Test fun collectorNumbers() {
        assertTrue(compareNumbers("60", "258") < 0)
        assertTrue(compareNumbers("60", "60s") < 0)
        assertTrue(compareNumbers("60s", "61") < 0)
        assertTrue(compareNumbers("999", "★1") < 0)
        assertTrue(compareNumbers("1", null) < 0)
        assertEquals(0, compareNumbers("60", "60"))
        assertTrue(compareNumbers("1a", "10") < 0)
        assertTrue(compareNumbers("63", "63a") < 0)
        assertTrue(compareNumbers("★1", null) < 0)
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

    @Test fun titleAndMetaOfAGroup() {
        val g = groups(listOf(card("Opt", finish = Finish.FOIL, condition = Condition.LP, lang = "ja"), card("Opt", finish = Finish.FOIL, condition = Condition.LP, lang = "ja")), "", null).single()
        assertEquals("2× Opt", groupTitle(g))
        assertEquals("MH3 #1 · foil · LP · JA", groupMeta(g))
        val plain = groups(listOf(card(null, id = null, status = Status.UNIDENTIFIED, set = "", number = "")), "", null).single()
        assertEquals("1× Unidentified Card", groupTitle(plain))
    }

    @Test fun soldListsGoneCardsWithASalePrice() {
        val owned = Card(uuid = "a", status = Status.CONFIRMED, name = "Opt", location = "l", scannedAt = "2026-12-05T12:00:00")
        val sold = owned.copy(uuid = "b", goneAt = "2026-12-06T09:00:00", soldEur = 5.0)
        val given = owned.copy(uuid = "c", goneAt = "2026-12-06T09:00:00")
        assertEquals(listOf("b"), groups(listOf(owned, sold, given), "", SOLD).flatMap { it.cards }.map { it.uuid })
        assertEquals(listOf("a"), groups(listOf(owned, sold, given), "", null).flatMap { it.cards }.map { it.uuid })
        assertEquals(listOf("a"), groups(listOf(owned, sold, given), "", "l").flatMap { it.cards }.map { it.uuid })
    }
}
