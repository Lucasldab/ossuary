package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickListTest {
    private val rates = Rates("2026-12-07", 1.08, 10.0)
    private val link = "https://cards.example.com/#L1/412/1.DSK.407.F.NM.EN/2.PLST.DKA-33.N.LP.PT"
    private val locations = listOf(Location("binder", "Trade binder"), Location("box", "Black deckbox"), Location("old", "Deck: Zevlor"))
    private val decks = listOf(Deck("d1", "Brew", "pasted", location = "box"))

    private fun card(uuid: String, condition: Condition = Condition.NM, finish: Finish = Finish.FOIL, lang: String = "en",
        number: String = "407", eur: Double? = 5.0, location: String = "binder", gone: Boolean = false, status: Status = Status.CONFIRMED) =
        Card(uuid = uuid, status = status, name = "Overlord", set = "dsk", number = number, lang = lang, finish = finish, condition = condition,
            location = location, priceEur = eur, scannedAt = "2026-12-05T12:00:00", goneAt = if (gone) "2026-12-06T12:00:00" else null)

    private fun pick(entries: String, vararg cards: Card, taken: Set<String> = emptySet(), said: Long = 50) =
        PickList.parse("#L1/$said/$entries")!!.pick(cards.toList(), locations, decks, taken, rates)

    @Test fun readsTheLink() {
        assertEquals(PickList(412, listOf(
            PickEntry(1, "dsk", "407", Finish.FOIL, Condition.NM, "en"),
            PickEntry(2, "plst", "DKA-33", Finish.NONFOIL, Condition.LP, "pt"),
        )), PickList.parse(link))
    }

    @Test fun readsTheUpperCaseCodeAndALinkInsideAMessage() {
        assertEquals(PickList.parse(link), PickList.parse(link.uppercase()))
        assertEquals(PickList.parse(link), PickList.parse("Hi! These please:\n$link\nthanks"))
        assertEquals(PickList.parse(link), PickList.parse("($link)"))
        assertEquals(PickList.parse(link), PickList.parse("I want $link."))
    }

    @Test fun readsAStarInTheNumber() {
        assertEquals("12★", PickList.parse("#L1/5/1.SLD.12%E2%98%85.N.NM.EN")!!.entries.single().number)
    }

    @Test fun refusesDamagedAndHostileCodes() {
        val one = "1.DSK.407.F.NM.EN"
        for (bad in listOf(
            "", "https://example.com", "#L1", "#L1/412", "#L1/412/", "#L2/412/$one", "#L1/x/$one", "#L1/-5/$one", "#L1/12345678/$one",
            "#L1/412/$one/", "#L1/412/$one/1.DSK.40", "#L1/412/$one//$one", "#L1/412/0.DSK.407.F.NM.EN", "#L1/412/100.DSK.407.F.NM.EN",
            "#L1/412/1.DSK.407.X.NM.EN", "#L1/412/1.DSK.407.F.XX.EN", "#L1/412/1.DSK.407.F.NM.ENGLISH", "#L1/412/1.D'K.407.F.NM.EN",
            "#L1/412/1.DSK..F.NM.EN", "#L1/412/1.DSK.%FF.F.NM.EN", "#L1/412/1.DSK.%2.F.NM.EN", "#L1/412/1.DSK.%00.F.NM.EN",
            "#L1/412/1.DSK.${"1".repeat(41)}.F.NM.EN", "#L1/412/$one<script>", "#L1/٤١٢/$one",
            "#L1/412" + "/$one".repeat(501), " ".repeat(20_001) + link,
        )) assertNull(bad.take(60), PickList.parse(bad))
    }

    @Test fun takesFreeCopiesAndCountsTheCash() {
        val p = pick("2.DSK.407.F.NM.EN", card("a"), card("b"), card("c"))
        assertEquals(listOf("a", "b"), p.give)
        assertEquals(100L, p.sek)
        assertTrue(p.left.isEmpty())
    }

    @Test fun theSameEntryTwiceNeverTakesACopyTwice() {
        val p = pick("1.DSK.407.F.NM.EN/1.DSK.407.F.NM.EN", card("a"))
        assertEquals(listOf("a"), p.give)
        assertEquals(1, p.left.size)
    }

    @Test fun matchesTheNumberWithoutCase() {
        assertEquals(listOf("a"), pick("1.DSK.242P.F.NM.EN", card("a", number = "242p")).give)
    }

    @Test fun roundsEachCardAsThePageDoes() {
        assertEquals(2L, pick("2.DSK.407.F.NM.EN", card("a", eur = 0.02), card("b", eur = 0.02)).sek)
    }

    @Test fun aCardWithoutAPriceAddsNothing() {
        val p = pick("1.DSK.407.F.NM.EN", card("a", eur = null))
        assertEquals(listOf("a") to 0L, p.give to p.sek)
    }

    @Test fun saysWhyACardIsLeftOut() {
        fun why(vararg cards: Card, taken: Set<String> = emptySet()) = pick("1.DSK.407.F.NM.EN", *cards, taken = taken).left.single()
        assertEquals(LeftOut("Overlord · DSK #407 · foil · NM", "gone"), why(card("a", gone = true)))
        assertEquals("in another Trade", why(card("a"), taken = setOf("a")).why)
        assertEquals("in a Deck", why(card("a", location = "box")).why)
        assertEquals("in a Deck", why(card("a", location = "old")).why)
        assertEquals("not Confirmed", why(card("a", status = Status.UNCONFIRMED)).why)
        assertEquals(LeftOut("DSK #407 · foil · NM", "not in the Collection"), why())
        assertEquals("in another Trade", why(card("a", gone = true), card("b"), taken = setOf("b")).why)
    }

    @Test fun saysWhenThereAreFewerCopiesThanAsked() {
        assertEquals("no more copies", pick("2.DSK.407.F.NM.EN", card("a")).left.single().why)
    }

    @Test fun roundsHalvesAsThePageDoes() {
        // Python's round() on the page: halves to the even number
        assertEquals(32L to 34L, card("a", eur = 3.25).pageSek(rates) to card("a", eur = 3.35).pageSek(rates))
    }

    @Test fun countsSeveralMissingCopiesOnOneLine() {
        val p = pick("3.DSK.407.F.NM.EN", card("a"), card("b", gone = true))
        assertEquals(listOf("a"), p.give)
        assertEquals(LeftOut("2× Overlord · DSK #407 · foil · NM", "gone"), p.left.single())
    }

    @Test fun offersTheSamePrintingInAnotherCondition() {
        val left = pick("1.DSK.407.F.NM.EN", card("a", condition = Condition.LP)).left.single()
        assertEquals(LeftOut("Overlord · DSK #407 · foil · NM", "not in the Collection", listOf("a")), left)
    }

    @Test fun neverOffersAnotherFinishLanguageOrATakenCopy() {
        val p = pick("1.DSK.407.F.NM.EN", card("a", finish = Finish.NONFOIL), card("b", lang = "pt"),
            card("c", condition = Condition.LP), card("d", condition = Condition.LP, location = "box"), taken = setOf("c"))
        assertTrue(p.left.single().offer.isEmpty())
    }

    @Test fun aCopyAnotherEntryTakesIsNotOffered() {
        val p = pick("1.DSK.407.F.NM.EN/1.DSK.407.F.LP.EN", card("a", condition = Condition.LP))
        assertEquals(listOf("a"), p.give)
        assertTrue(p.left.single().offer.isEmpty())
    }

    @Test fun withoutRatesThereIsNoCash() {
        val p = PickList.parse("#L1/50/1.DSK.407.F.NM.EN")!!.pick(listOf(card("a")), locations, decks, emptySet(), null)
        assertEquals(listOf("a") to 0L, p.give to p.sek)
    }
}
