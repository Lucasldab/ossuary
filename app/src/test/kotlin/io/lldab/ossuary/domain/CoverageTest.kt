package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverageTest {
    private var n = 0
    private fun card(name: String?, location: String = "binder", gone: Boolean = false, status: Status = Status.CONFIRMED) =
        Card(uuid = "c${++n}", status = status, name = name, location = location, scannedAt = "2026-12-05T12:00:00",
            goneAt = if (gone) "2026-12-06T09:00:00" else null)

    private fun deck(uuid: String, name: String, vararg lines: DeckLine, location: String? = null, basics: Boolean = false) =
        Deck(uuid, name, Deck.PASTED, location = location, basicLands = basics, cards = lines.toList())

    private val names = mapOf("binder" to "Trade binder", "box" to "Deckbox")
    private fun cov(d: Deck, cards: List<Card>, others: List<Deck> = emptyList()) = coverage(d, listOf(d) + others, cards) { names[it] }

    @Test fun countsMissingAndOwned() {
        val d = deck("d1", "Mohiam", DeckLine("Sol Ring", 1, priceEur = 1.5), DeckLine("Lightning Bolt", 4, priceEur = 0.8), DeckLine("Opt"))
        val c = cov(d, listOf(card("Sol Ring"), card("Lightning Bolt"), card("Lightning Bolt")))
        assertEquals(3 to 6, c.have to c.want)
        assertEquals(listOf(MissingRow("Lightning Bolt", 4, 2, 0.8), MissingRow("Opt", 1, 0, null)), c.missing)
        assertEquals(2, c.missing[0].short)
        assertEquals(1.6, c.missing[0].costEur!!, 0.0)
        assertEquals(1.6, c.missingEur, 0.0)
        assertEquals(1, c.missingUnpriced)
        assertEquals(listOf("Lightning Bolt", "Sol Ring"), c.owned.map { it.name })
        assertEquals(listOf(Place("binder", "Trade binder", 2)), c.owned[0].places)
        assertTrue(c.shared.isEmpty())
    }

    @Test fun aKeptOutCopyIsNotOwnedUnlessItIsInTheDecksBox() {
        val d = deck("d1", "Mohiam", DeckLine("Sol Ring", 1, priceEur = 1.5), DeckLine("Opt", 1, priceEur = 0.1), location = "box")
        val c = cov(d, listOf(card("Sol Ring").copy(keepOut = true), card("Opt", location = "box").copy(keepOut = true)))
        assertEquals(1 to 2, c.have to c.want)
        assertEquals(listOf(MissingRow("Sol Ring", 1, 0, 1.5)), c.missing)
        assertEquals(listOf("Opt"), c.owned.map { it.name })
    }

    @Test fun aLineShowsTheCopyItWouldUse() {
        val d = deck("d1", "Mohiam", DeckLine("Opt", 1, imageId = "list"))
        val dear = card("Opt").copy(scryfallId = "dear", priceEur = 3.0)
        val cheap = card("Opt").copy(scryfallId = "cheap", priceEur = 0.5)
        assertEquals("cheap", cov(d, listOf(dear, cheap)).owned.single().image)
        assertEquals("dear", cov(d, listOf(dear, cheap.copy(keepOut = true))).owned.single().image)
        val boxed = cov(d.copy(location = "box"), listOf(cheap, dear.copy(location = "box"))).owned.single()
        assertEquals("dear", boxed.image)
    }

    @Test fun copiesListsEveryOwnedCopyCheapestFirst() {
        val dear = card("Opt").copy(priceEur = 3.0)
        val kept = card("opt // Back").copy(priceEur = 0.5, keepOut = true)
        val unpriced = card("Opt")
        assertEquals(listOf(kept, dear, unpriced), copies("Opt", listOf(unpriced, dear, kept, card("Opt", gone = true), card(null), card("Ponder"))))
    }

    @Test fun ownedLinesCarryTheirFinish() {
        val d = deck("d1", "M", DeckLine("Opt", 1), DeckLine("Sol Ring", 1), DeckLine("Bolt", 1), DeckLine("Ponder", 2), DeckLine("Brainstorm", 1),
            DeckLine("Gone Foil", 1))
        val other = deck("d2", "Z", DeckLine("Ponder", 2))
        val cards = listOf(
            card("Opt"),
            card("Sol Ring").copy(finish = Finish.ETCHED),
            card("Bolt").copy(finish = Finish.ETCHED), card("Bolt").copy(finish = Finish.FOIL), card("Bolt"),
            card("Ponder").copy(finish = Finish.FOIL),
            card("Gone Foil", gone = true).copy(finish = Finish.FOIL), card("Gone Foil"),
        )
        val c = cov(d, cards, listOf(other))
        assertEquals(mapOf("Bolt" to Finish.FOIL, "Gone Foil" to null, "Opt" to null, "Sol Ring" to Finish.ETCHED),
            c.owned.associate { it.name to it.finish })
        assertEquals(listOf(Finish.FOIL), c.shared.map { it.finish })
        assertEquals(Finish.FOIL, lineFinish(listOf(Finish.ETCHED, Finish.FOIL)))
        assertEquals(Finish.ETCHED, lineFinish(listOf(Finish.NONFOIL, Finish.ETCHED)))
        assertEquals(null, lineFinish(listOf(Finish.NONFOIL)))
        assertEquals(null, lineFinish(emptyList()))
    }

    @Test fun goneDoesNotCountUnconfirmedAndNamedUnidentifiedDo() {
        val d = deck("d1", "M", DeckLine("Opt", 4))
        val cards = listOf(card("Opt", gone = true), card("Opt", status = Status.UNCONFIRMED),
            card("Opt", status = Status.UNIDENTIFIED), card(null, status = Status.UNIDENTIFIED))
        assertEquals(2, cov(d, cards).have)
    }

    @Test fun namesMatchByFrontFaceAnyCase() {
        val d = deck("d1", "M", DeckLine("Delver of Secrets // Insectile Aberration", 2))
        val cards = listOf(card("Delver of Secrets // Insectile Aberration"), card("delver of secrets", status = Status.UNIDENTIFIED))
        assertEquals(2, cov(d, cards).have)
        assertEquals("delver of secrets", nameKey("Delver of Secrets // Insectile Aberration"))
    }

    @Test fun boardsAddUp() {
        val d = deck("d1", "M", DeckLine("Opt", 1, Board.MAIN), DeckLine("Opt", 2, Board.SIDEBOARD), DeckLine("Zevlor, Elturel Exile", 1, Board.COMMANDER))
        val c = cov(d, listOf(card("Opt")))
        assertEquals(1 to 4, c.have to c.want)
        assertEquals(listOf(MissingRow("Opt", 3, 1, null), MissingRow("Zevlor, Elturel Exile", 1, 0, null)), c.missing)
    }

    @Test fun sharedWhenAnotherDeckWantsTheSameCard() {
        val mohiam = deck("d1", "Mohiam", DeckLine("Sol Ring"))
        val zevlor = deck("d2", "Zevlor", DeckLine("Sol Ring"))
        val one = cov(mohiam, listOf(card("Sol Ring")), listOf(zevlor))
        assertEquals(listOf(SharedRow("Sol Ring", 1, 1, 2, listOf("Zevlor"), listOf(Place("binder", "Trade binder", 1)))), one.shared)
        assertTrue(one.missing.isEmpty() && one.owned.isEmpty())
        assertEquals(1 to 1, one.have to one.want)
        val two = cov(mohiam, listOf(card("Sol Ring"), card("Sol Ring")), listOf(zevlor))
        assertTrue(two.shared.isEmpty())
        assertEquals(listOf("Sol Ring"), two.owned.map { it.name })
    }

    @Test fun sharedAndShort() {
        val mohiam = deck("d1", "Mohiam", DeckLine("Lightning Bolt", 4))
        val zevlor = deck("d2", "Zevlor", DeckLine("Lightning Bolt", 2))
        val c = cov(mohiam, listOf(card("Lightning Bolt"), card("Lightning Bolt")), listOf(zevlor))
        assertEquals(listOf(MissingRow("Lightning Bolt", 4, 2, null)), c.missing)
        assertEquals(listOf(6), c.shared.map { it.wantedAll })
        assertEquals(2 to 4, c.have to c.want)
    }

    @Test fun basicLandsAreCoveredUnlessCounted() {
        val lines = arrayOf(DeckLine("Island", 8, priceEur = 0.1), DeckLine("Snow-Covered Swamp", 2), DeckLine("Sol Ring"))
        val off = cov(deck("d1", "M", *lines), emptyList())
        assertEquals(10 to 11, off.have to off.want)
        assertEquals(listOf("Sol Ring"), off.missing.map { it.name })
        assertEquals(10, off.basicsNotCounted)
        val on = cov(deck("d1", "M", *lines, basics = true), emptyList())
        assertEquals(0 to 11, on.have to on.want)
        assertEquals(setOf("Island", "Snow-Covered Swamp", "Sol Ring"), on.missing.map { it.name }.toSet())
        assertEquals(0, on.basicsNotCounted)
    }

    @Test fun anotherDecksUncountedBasicsAreNotShared() {
        val counts = deck("d1", "A", DeckLine("Island"), basics = true)
        val skips = deck("d2", "B", DeckLine("Island", 8))
        val c = cov(counts, listOf(card("Island")), listOf(skips))
        assertTrue(c.shared.isEmpty())
        assertEquals(listOf("Island"), c.owned.map { it.name })
    }

    @Test fun theDecksLocationFirst() {
        val d = deck("d1", "M", DeckLine("Sol Ring"), DeckLine("Lightning Bolt", 2), DeckLine("Opt"), location = "box")
        val cards = listOf(card("Sol Ring", "box"), card("Lightning Bolt", "binder"), card("Lightning Bolt", "box"), card("Opt", "binder"))
        val c = cov(d, cards)
        assertEquals(listOf("Sol Ring", "Lightning Bolt", "Opt"), c.owned.map { it.name })
        assertEquals(listOf(false, true, true), c.owned.map { it.elsewhere })
        assertEquals(listOf(Place("box", "Deckbox", 1), Place("binder", "Trade binder", 1)), c.owned[1].places)
        assertFalse(cov(d.copy(location = null), cards).owned.any { it.elsewhere })
    }

    @Test fun notCardNamesAreListedNotCounted() {
        val d = deck("d1", "M", DeckLine("Sol Rnig", known = false), DeckLine("Sol Rnig", 1, Board.SIDEBOARD, known = false), DeckLine("Opt"))
        val c = cov(d, emptyList())
        assertEquals(listOf("Sol Rnig"), c.notCardNames)
        assertEquals(0 to 1, c.have to c.want)
    }

    @Test fun missingSortsByCostThenName() {
        val d = deck("d1", "M", DeckLine("B", priceEur = 1.0), DeckLine("A"), DeckLine("C", priceEur = 3.0), DeckLine("D", priceEur = 1.0))
        assertEquals(listOf("C", "B", "D", "A"), cov(d, emptyList()).missing.map { it.name })
    }

    @Test fun missingRowTakesTheLinesImageId() {
        val d = deck("d1", "D", DeckLine("Opt", imageId = "img-opt"))
        assertEquals("img-opt", cov(d, emptyList()).missing[0].image)
    }

    @Test fun ownedAndSharedRowsTakeTheFirstOwnedCardsPrinting() {
        val a = card("Sol Ring").copy(scryfallId = "sf-a")
        val b = card("Sol Ring").copy(scryfallId = "sf-b")
        val bare = card("Opt")
        val d = deck("d1", "D", DeckLine("Sol Ring", 1, imageId = "img-line"), DeckLine("Opt", 1, imageId = "img-opt"))
        val c = cov(d, listOf(a, b, bare))
        assertEquals("sf-a", c.owned.first { it.name == "Sol Ring" }.image)
        assertEquals("img-opt", c.owned.first { it.name == "Opt" }.image)
        val other = deck("d2", "E", DeckLine("Sol Ring", 2))
        val s = cov(d, listOf(a), listOf(other))
        assertEquals("sf-a", s.shared.single().image)
    }

    @Test fun aPartlyOwnedMissingRowTakesTheOwnedCardsPrinting() {
        val mm2 = card("Inkmoth Nexus").copy(scryfallId = "sf-mm2")
        val bare = card("Opt")
        val d = deck("d1", "D", DeckLine("Inkmoth Nexus", 4, imageId = "img-line"), DeckLine("Opt", 3, imageId = "img-opt"))
        val c = cov(d, listOf(mm2, bare))
        assertEquals("sf-mm2", c.missing.first { it.name == "Inkmoth Nexus" }.image)
        assertEquals("img-opt", c.missing.first { it.name == "Opt" }.image)
    }
}
