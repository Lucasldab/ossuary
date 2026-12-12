package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TradeDraftTest {
    private val rates = Rates("2026-12-04", 1.0801, 11.236)
    private val mh3 = Printing("s1", "Dross Harvester", "mh3", "Modern Horizons 3", "250", prices = Prices(eur = "1.36", eurFoil = "3.10"))
    private val opt = Printing("s9", "Opt", "xln", "Ixalan", "65", prices = Prices(eur = "0.20"))
    private val owned = Card(uuid = "c1", status = Status.CONFIRMED, name = "Dross Harvester", location = "loc-1",
        priceEur = 1.36, scannedAt = "2026-12-05T12:00:00")
    private val cheap = owned.copy(uuid = "c2", priceEur = 0.50, status = Status.UNCONFIRMED)

    private fun entry(id: String, p: Printing?, status: Status = Status.CONFIRMED, quantity: Int = 1, finish: Finish = Finish.NONFOIL) =
        GetEntry(id, CardDraft(p?.name ?: "Opt", p, status, finish, Condition.NM, "en", ""), quantity)

    private val empty = TradeDraft(uuid = "t1", createdAt = "2026-12-05T15:00:00")

    @Test fun anEmptyDraftIsOpenAndEmpty() {
        assertTrue(empty.open)
        assertTrue(empty.isEmpty)
        assertEquals("Trade of 5 Dec", empty.label)
        assertEquals("Erik", empty.copy(name = "  Erik ").label)
    }

    @Test fun aCardJoinsTheGiveSideOnce() {
        val d = empty.withGive("c1").withGive("c1")
        assertEquals(listOf("c1"), d.give)
        assertEquals(emptyList<String>(), d.withoutGive("c1").give)
    }

    @Test fun aRemovedGetLineComesBackWhereItWas() {
        val a = entry("e1", opt); val b = entry("e2", opt); val c = entry("e3", opt)
        val d = empty.withGet(a).withGet(b).withGet(c)
        val back = d.withoutGet("e2").withGetBack(b, 1)
        assertEquals(listOf("e1", "e2", "e3"), back.get.map { it.id })
        assertEquals(back, back.withGetBack(b, 0))
        assertEquals(listOf("e1", "e3", "e2"), d.withoutGet("e2").withGetBack(b, 99).get.map { it.id })
    }

    @Test fun changingTheSidesClearsAnOldRefusal() {
        val refused = empty.copy(refusal = "Opt is already gone")
        assertNull(refused.withGive("c1").refusal)
        assertNull(refused.withGet(entry("e1", opt)).refusal)
        assertNull(refused.withGive("c1").copy(refusal = "x").withoutGive("c1").refusal)
        assertNull(refused.withGet(entry("e1", opt)).copy(refusal = "x").withoutGet("e1").refusal)
    }

    @Test fun cashIsWholeKronorNeverNegative() {
        assertEquals(50L, empty.withCash(Side.GET, 50).getCashSek)
        assertEquals(20L, empty.withCash(Side.GIVE, 20).giveCashSek)
        assertThrows(IllegalArgumentException::class.java) { empty.withCash(Side.GIVE, -1) }
    }

    @Test fun totalsAndTheDifference() {
        val d = empty.withGive("c1").withGet(entry("e1", opt, quantity = 3)).withCash(Side.GET, 10)
        val t = d.totals(listOf(owned, cheap), rates)
        assertEquals(1.36, t.give.cards.eur, 0.0)
        assertEquals(1, t.give.count)
        assertEquals(0.60, t.get.cards.eur, 1e-9)
        assertEquals(3, t.get.count)
        // get 0.60 + 10 kr (0.89 €) − give 1.36 = 0.13
        assertEquals(0.13, t.differenceEur!!, 0.005)
        assertFalse(t.approx)
        assertEquals("You give them: €0.13 · 1 kr", t.differenceText(rates))
    }

    @Test fun anUnconfirmedCardMakesTheTotalApproximate() {
        val t = empty.withGive("c2").withGet(entry("e1", opt, status = Status.UNCONFIRMED)).totals(listOf(cheap), rates)
        assertTrue(t.give.cards.approx)
        assertTrue(t.get.cards.approx)
        assertEquals("They give you: ≈€0.30 · 3 kr", t.differenceText(rates))
    }

    @Test fun aCompletedTradeIsApproximateWhileAGetCardIsUnconfirmed() {
        val done = CompletedTrade("t1", completedAt = "2026-12-05T16:00:00", cards = listOf(TradeCard("c2", Side.GET, 0.5)))
        assertFalse(done.totals(rates).approx)
        assertFalse(done.totals(rates, listOf(cheap.copy(status = Status.CONFIRMED))).approx)
        assertTrue(done.totals(rates, listOf(cheap)).approx)
    }

    @Test fun evenAndCashWithoutRates() {
        val even = empty.withGive("c2").withCash(Side.GET, 0).withGet(entry("e1", Printing("s3", "Opt", "dom", number = "60", prices = Prices(eur = "0.50"))))
        assertEquals("Even", even.totals(listOf(cheap.copy(status = Status.CONFIRMED)), rates).differenceText(rates))
        val cash = empty.withGive("c1").withCash(Side.GET, 15)
        assertNull(cash.totals(listOf(owned), null).differenceEur)
        assertEquals("The difference needs ECB rates: sync with hearth", cash.totals(listOf(owned), null).differenceText(null))
        assertEquals("They give you: €1.36", empty.withGive("c1").totals(listOf(owned), null).differenceText(null))
    }

    @Test fun aGiveCardTheCollectionNoLongerHasCountsAsNothing() {
        val t = empty.withGive("gone-from-view").totals(listOf(owned), rates)
        assertEquals(0, t.give.count)
        assertEquals(0.0, t.give.cards.eur, 0.0)
    }

    @Test fun sideTextShowsCashAfterTheCards() {
        val t = empty.withGive("c1").withCash(Side.GIVE, 20).totals(listOf(owned), rates)
        assertEquals("€1.36 · 15 kr + 20 kr", sideText(t.give, rates))
        assertEquals("€0.00 · 0 kr", sideText(t.get, rates))
    }

    @Test fun completeMakesOneCommandWithEveryGetCardInTheLocation() {
        var n = 0
        val d = empty.copy(name = " Erik ", note = "").withGive("c1").withGet(entry("e1", opt, quantity = 2)).withCash(Side.GET, 50)
        val c = d.complete("k1", "loc-2") { "n${++n}" }
        assertEquals("k1", c.id)
        assertEquals(TradeSpec(uuid = "t1", name = "Erik", note = null, giveCashSek = 0, getCashSek = 50, give = listOf("c1"),
            get = listOf("n1", "n2").map { NewCard(it, "Opt", Status.CONFIRMED, Finish.NONFOIL, Condition.NM, "en", "loc-2", scryfallId = "s9", set = "xln", number = "65") }),
            c.trade)
        assertEquals(mapOf("n1" to opt, "n2" to opt), d.hints(c))
    }

    @Test fun onlyAnOpenNonEmptyDraftCompletes() {
        assertThrows(IllegalArgumentException::class.java) { empty.complete("k1", "loc-1") { "x" } }
        assertThrows(IllegalStateException::class.java) { empty.withGive("c1").copy(sentAs = "k0").complete("k1", "loc-1") { "x" } }
    }

    @Test fun aCardOnOneGiveSideIsTakenForEveryOther() {
        val a = empty.withGive("c1")
        val b = TradeDraft(uuid = "t2", createdAt = "2026-12-05T15:05:00").withGive("c2")
        assertEquals(setOf("c1", "c2"), TradeDraft.givenElsewhere(listOf(a, b)))
        assertEquals(setOf("c2"), TradeDraft.givenElsewhere(listOf(a, b), except = "t1"))
    }

    @Test fun aCompletedTradeUsesItsFrozenValues() {
        val t = CompletedTrade(uuid = "t1", completedAt = "2026-12-05T16:02:11", getCashSek = 0, cards = listOf(
            TradeCard("c1", Side.GIVE, 0.50), TradeCard("n1", Side.GET, 0.30, valueApprox = true), TradeCard("n2", Side.GET, null)))
        val totals = t.totals(rates)
        assertEquals(0.50, totals.give.cards.eur, 0.0)
        assertEquals(2, totals.get.count)
        assertEquals(-0.20, totals.differenceEur!!, 1e-9)
        assertTrue(totals.approx)
        assertEquals("Trade of 5 Dec", t.label)
    }

    private fun editPrinting(id: String, set: String, number: String, finishes: List<String> = listOf("nonfoil", "foil"), name: String = "Opt") =
        Printing(scryfallId = id, name = name, set = set, number = number, finishes = finishes)

    private fun editEntry(status: Status = Status.UNCONFIRMED, finish: Finish = Finish.NONFOIL, quantity: Int = 1) = GetEntry(
        id = "e1", quantity = quantity, draft = CardDraft(name = "Opt", printing = editPrinting("p1", "xln", "65"), status = status,
            finish = finish, condition = Condition.NM, lang = "en", location = "", suggestedSet = "xln", suggestedNumber = "65"))

    @Test fun quantityStaysBetweenOneAndNinetyNine() {
        assertEquals(3, editEntry().withQuantity(3).quantity)
        assertEquals(1, editEntry().withQuantity(0).quantity)
        assertEquals(99, editEntry().withQuantity(120).quantity)
    }

    @Test fun pickingAPrintingConfirmsTheLine() {
        val e = editEntry().withPrinting(editPrinting("p2", "sld", "2068", name = "Opt"))
        assertEquals("p2", e.draft.printing?.scryfallId)
        assertEquals(Status.CONFIRMED, e.draft.status)
        assertEquals("Opt", e.draft.name)
        assertNull(e.draft.suggestedSet)
    }

    @Test fun aPrintingWithoutTheFinishMovesToOneItHas() {
        val e = editEntry(finish = Finish.FOIL).withPrinting(editPrinting("p3", "mh3", "1", finishes = listOf("nonfoil")))
        assertEquals(Finish.NONFOIL, e.draft.finish)
        val etched = editEntry(finish = Finish.ETCHED).withPrinting(editPrinting("p4", "mh3", "2", finishes = emptyList()))
        assertEquals(Finish.ETCHED, etched.draft.finish)   // a Printing listing no Finishes allows all three
    }

    @Test fun finishAndConditionChangeOnlyThemselves() {
        val e = editEntry().withFinish(Finish.FOIL).withCondition(Condition.LP)
        assertEquals(Finish.FOIL, e.draft.finish)
        assertEquals(Condition.LP, e.draft.condition)
        assertEquals(Status.UNCONFIRMED, e.draft.status)   // D7: only a picked Printing confirms
    }

    @Test fun editingAGetLineClearsTheRefusalAndTouchesOnlyThatLine() {
        val other = editEntry().copy(id = "e2")
        val d = TradeDraft(uuid = "t", createdAt = "2026-12-05T10:00:00", get = listOf(editEntry(), other), refusal = "x is already gone")
        val after = d.withGetEntry("e1") { it.withQuantity(4) }
        assertEquals(listOf(4, 1), after.get.map { it.quantity })
        assertNull(after.refusal)
        assertEquals(d.get, d.withGetEntry("nope") { it.withQuantity(4) }.get)
    }

    @Test fun finishOptions() {
        assertEquals(listOf(Finish.NONFOIL, Finish.FOIL), editPrinting("p", "s", "1").finishOptions)
        assertEquals(Finish.entries.toList(), editPrinting("p", "s", "1", finishes = emptyList()).finishOptions)
    }

    @Test fun aDifferenceUnderOneKronaIsExact() {
        val r = Rates("2026-12-07", 1.0865, 11.214)
        fun text(eur: Double, cash: Long) = empty.withGive("c1").withCash(Side.GET, cash).totals(listOf(owned.copy(priceEur = eur)), r).differenceText(r)
        assertEquals("You give them: €0.04 · 0.46 kr", text(65.68, 737))   // 736.54 kr of Cards
        assertEquals("They give you: €0.01 · 0.14 kr", text(0.28, 3))      // 3.14 kr: not a whole cent turned into kronor
        assertEquals("They give you: €0.00 · 0.03 kr", text(0.27, 3))      // 3.03 kr: under a cent is still not even
    }
}
