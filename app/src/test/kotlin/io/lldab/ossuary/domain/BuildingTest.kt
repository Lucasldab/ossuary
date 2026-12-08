package io.lldab.ossuary.domain

import io.lldab.ossuary.ui.decks.buildMissingTotal
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BuildingTest {
    private fun card(u: String, n: String, loc: String, price: Double? = null, finish: Finish = Finish.NONFOIL, gone: String? = null, keepOut: Boolean = false) =
        Card(uuid = u, status = Status.CONFIRMED, name = n, location = loc, priceEur = price, finish = finish, scannedAt = "2026-12-06T10:00:00", goneAt = gone, keepOut = keepOut)
    private fun deck(u: String, n: String, box: String?, vararg lines: DeckLine, basics: Boolean = false) =
        Deck(uuid = u, name = n, source = "pasted", location = box, basicLands = basics, cards = lines.toList())
    private val names = mapOf("binder" to "Binder", "box" to "Deck: Mohiam", "zbox" to "Deck: Zevlor")::get

    @Test fun noBoxNoBuild() = assertNull(build(deck("d", "Mohiam", null, DeckLine("Opt")), emptyList(), emptyList(), names))

    @Test fun statesAndHeader() {
        val d = deck("d", "Mohiam", "box", DeckLine("Sol Ring", 1), DeckLine("Opt", 3), DeckLine("Island", 5), DeckLine("Duress", 1, Board.SIDEBOARD))
        val z = deck("z", "Zevlor", "zbox", DeckLine("Sol Ring", 1))
        val cards = listOf(
            card("o1", "Opt", "box"), card("o2", "Opt", "binder", 0.10), card("s1", "Sol Ring", "zbox"),
            card("i1", "Island", "binder"),
        )
        val b = build(d, listOf(d, z), cards, names)!!
        val opt = b.lines.single { it.name == "Opt" }
        assertEquals(Triple(3, 1, 1), Triple(opt.wanted, opt.built, opt.missing))
        assertEquals(listOf(Place("binder", "Binder", 1)), opt.elsewhere)
        assertEquals(listOf(Place("zbox", "Zevlor", 1)), b.lines.single { it.name == "Sol Ring" }.inDecks)
        assertTrue(b.lines.none { it.name == "Island" })            // basics not counted
        assertEquals(1 to 4, b.mainBuilt to b.mainWanted)
        assertEquals(0 to 1, b.sideBuilt to b.sideWanted)
        assertEquals(2, b.elsewhere)                                 // o2 in the binder + the Sol Ring in Zevlor's box
        assertEquals(1, b.movable)                                   // build all takes only o2
        assertEquals(1, b.missing)                                   // one Opt; the sideboard Duress counts only in side 0/1
        assertEquals(b.mainWanted, b.mainBuilt + b.elsewhere + b.missing)
    }

    @Test fun mainLinesTakeBoxCopiesBeforeSideboard() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 1), DeckLine("Opt", 1, Board.SIDEBOARD))
        val b = build(d, listOf(d), listOf(card("o1", "Opt", "box")), names)!!
        assertEquals(listOf(false to 1, true to 0), b.lines.map { it.side to it.built })
    }

    @Test fun outListsUnwantedAndExtraCopiesMostValuableFirst() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 1))
        val cards = listOf(card("o1", "Opt", "box", 0.10), card("o2", "Opt", "box", 2.0), card("x", "Duress", "box", 0.5), card("i", "Island", "box"))
        assertEquals(listOf("o2", "x"), build(d, listOf(d), cards, names)!!.out.map { it.uuid })   // Island stays: basics not counted
    }

    @Test fun goneCardsCountNowhere() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 1))
        val b = build(d, listOf(d), listOf(card("o1", "Opt", "box", gone = "2026-12-01")), names)!!
        assertEquals(0, b.lines.single().built); assertTrue(b.out.isEmpty())
    }

    @Test fun pickInTakesTheCheapestOutsideEveryBox() {
        val cards = listOf(card("a", "Opt", "binder", 1.0), card("b", "Opt", "binder", 0.2), card("c", "Opt", "binder"), card("d", "Opt", "zbox", 0.01))
        assertEquals("b", pickIn("Opt", cards, setOf("box", "zbox"))?.uuid)
        assertNull(pickIn("Opt", cards.filter { it.location == "zbox" }, setOf("box", "zbox")))
    }

    @Test fun pickAllMovesWhatEachLineStillNeedsNeverFromAnotherDeck() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 2), DeckLine("Sol Ring", 1))
        val z = deck("z", "Zevlor", "zbox")
        val cards = listOf(card("o1", "Opt", "binder", 0.3), card("o2", "Opt", "binder", 0.1), card("o3", "Opt", "binder", 0.2), card("s", "Sol Ring", "zbox"))
        val b = build(d, listOf(d, z), cards, names)!!
        assertEquals(listOf("o2", "o3"), pickAll(b, cards, boxes(listOf(d, z))).map { it.uuid })
    }

    @Test fun pickFromTakesTheCheapestInThatBox() =
        assertEquals("s2", pickFrom("Sol Ring", listOf(card("s1", "Sol Ring", "zbox", 2.0), card("s2", "Sol Ring", "zbox", 1.0)), "zbox")?.uuid)

    private fun locs(vararg n: Pair<String, String>) = n.map { Location(it.first, it.second) }

    @Test fun returnToPrefersWhereItCameFrom() {
        val c = card("o", "Opt", "box").copy(cameFrom = "binder")
        val all = locs("binder" to "Binder", "scan" to "Scan", "box" to "Deck: Mohiam")
        assertEquals("binder", returnTo(c, all, setOf("box"), "scan"))
        assertEquals("scan", returnTo(c.copy(cameFrom = "gone-loc"), all, setOf("box"), "scan"))
        assertEquals("scan", returnTo(c.copy(cameFrom = "zbox"), all + locs("zbox" to "Deck: Zevlor"), setOf("box", "zbox"), "scan"))
        assertEquals("scan", returnTo(c.copy(cameFrom = null), all, setOf("box"), "scan"))
    }

    @Test fun returnToSkipsAScanLocationThatIsABox() {
        val c = card("o", "Opt", "box")
        val all = locs("box" to "Deck: Mohiam", "z" to "Zeta", "a" to "Alpha")
        assertEquals("a", returnTo(c, all, setOf("box"), "box"))
        assertEquals("a", returnTo(c.copy(cameFrom = "box"), all, setOf("box"), "box"))
    }

    @Test fun returnToIsNullWhenEveryLocationIsABox() =
        assertNull(returnTo(card("o", "Opt", "box"), locs("box" to "Deck: Mohiam", "b2" to "Deck: B"), setOf("box", "b2"), "box"))

    @Test fun decksSharingABoxDoNotListEachOthersCardsOut() {
        val a = deck("a", "A", "box", DeckLine("Opt"))
        val b = deck("b", "B", "box", DeckLine("Duress"))
        val cards = listOf(card("o", "Opt", "box"), card("d", "Duress", "box"), card("s", "Shock", "box"))
        assertEquals(listOf("s"), build(a, listOf(a, b), cards, names)!!.out.map { it.uuid })
        assertEquals(listOf("s"), build(b, listOf(a, b), cards, names)!!.out.map { it.uuid })
    }


    @Test fun aCopyOutsideTheBoxIsClaimedByOneLineMainFirst() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 3), DeckLine("Opt", 1, Board.SIDEBOARD))
        val cards = listOf(card("o1", "Opt", "box"), card("o2", "Opt", "binder"))
        val b = build(d, listOf(d), cards, names)!!
        val main = b.lines.single { !it.side }; val side = b.lines.single { it.side }
        assertEquals(Triple(1, listOf(Place("binder", "Binder", 1)), 1), Triple(main.built, main.elsewhere, main.missing))
        assertEquals(Triple(0, emptyList<Place>(), 1), Triple(side.built, side.elsewhere, side.missing))
        assertEquals(1, b.movable)
        assertEquals(1, pickAll(b, cards, boxes(listOf(d))).size)
    }

    @Test fun aFullyBuiltMainLineLeavesTheBinderCopyToTheSideLine() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 1), DeckLine("Opt", 1, Board.SIDEBOARD))
        val cards = listOf(card("o1", "Opt", "box"), card("o2", "Opt", "binder"))
        val b = build(d, listOf(d), cards, names)!!
        val side = b.lines.single { it.side }
        assertEquals(listOf(Place("binder", "Binder", 1)), side.elsewhere); assertEquals(0, side.missing)
        assertEquals(1, b.movable)
        assertEquals(1, pickAll(b, cards, boxes(listOf(d))).size)
    }

    @Test fun twoDecksSharingOneBoxDoNotCountEachOther() {
        val a = deck("a", "A", "box", DeckLine("Opt", 2)); val c = deck("b", "B", "box")
        val l = build(a, listOf(a, c), listOf(card("o1", "Opt", "box")), names)!!.lines.single()
        assertEquals(Triple(1, emptyList<Place>(), 1), Triple(l.built, l.inDecks, l.missing))
    }

    @Test fun basicsCountWhenTheDeckCountsThem() {
        val d = deck("d", "Mohiam", "box", DeckLine("Island", 3), basics = true)
        val b = build(d, listOf(d), listOf(card("i1", "Island", "box"), card("i2", "Island", "binder")), names)!!
        assertEquals(1 to 3, b.mainBuilt to b.mainWanted); assertEquals(1, b.movable)
    }

    @Test fun unknownLinesAreIgnored() {
        val d = deck("d", "Mohiam", "box", DeckLine("Nonsense", 2, known = false), DeckLine("Opt"))
        assertEquals(listOf("Opt"), build(d, listOf(d), emptyList(), names)!!.lines.map { it.name })
    }

    @Test fun aNamelessCardInTheBoxIsNeitherBuiltNorOut() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt"))
        val nameless = Card(uuid = "n", status = Status.UNIDENTIFIED, location = "box", scannedAt = "2026-12-06T10:00:00")
        val b = build(d, listOf(d), listOf(nameless), names)!!
        assertEquals(0, b.mainBuilt); assertTrue(b.out.isEmpty())
    }

    @Test fun aKeptOutCopyElsewhereIsNotOwned() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 1, priceEur = 0.25), DeckLine("Sol Ring", 1, priceEur = 1.5))
        val cards = listOf(card("o", "Opt", "binder", keepOut = true), card("s", "Sol Ring", "binder"))
        val b = build(d, listOf(d), cards, names)!!
        val opt = b.lines.single { it.name == "Opt" }
        assertEquals(emptyList<Place>(), opt.elsewhere); assertEquals(1, opt.missing)
        assertEquals(1, b.missing); assertEquals(1, b.elsewhere); assertEquals(1, b.movable)
        assertEquals(0.25, buildMissingTotal(b), 1e-9)   // the missing total counts its price
    }

    @Test fun aKeptOutCopyInAnotherDecksBoxIsNotInDecks() {
        val d = deck("d", "Mohiam", "box", DeckLine("Sol Ring"))
        val z = deck("z", "Zevlor", "zbox")
        val l = build(d, listOf(d, z), listOf(card("s", "Sol Ring", "zbox", keepOut = true)), names)!!.lines.single()
        assertEquals(emptyList<Place>(), l.inDecks); assertEquals(1, l.missing)
    }

    @Test fun picksSkipKeptOutCopies() {
        val kept = card("k", "Opt", "binder", 0.01, keepOut = true)
        val other = card("o", "Opt", "binder", 0.5)
        assertEquals("o", pickIn("Opt", listOf(kept, other), setOf("box"))?.uuid)
        assertNull(pickIn("Opt", listOf(kept), setOf("box")))
        val d = deck("d", "Mohiam", "box", DeckLine("Opt", 2))
        val b = build(d, listOf(d), listOf(kept, other), names)!!
        assertEquals(listOf("o"), pickAll(b, listOf(kept, other), setOf("box")).map { it.uuid })
        val zk = card("zk", "Opt", "zbox", 0.01, keepOut = true); val zo = card("zo", "Opt", "zbox", 0.5)
        assertEquals("zo", pickFrom("Opt", listOf(zk, zo), "zbox")?.uuid)
        assertNull(pickFrom("Opt", listOf(zk), "zbox"))
    }

    @Test fun aKeptOutCopyInThisBoxIsStillBuilt() {
        val d = deck("d", "Mohiam", "box", DeckLine("Opt"))
        val b = build(d, listOf(d), listOf(card("o", "Opt", "box", keepOut = true)), names)!!
        assertEquals(1 to 0, b.mainBuilt to b.missing); assertTrue(b.out.isEmpty())
    }

    @Test fun aLineShowsTheBuiltCopyThenTheCheapestUsableOne() {
        val d = Deck("d", "D", Deck.PASTED, location = "box", cards = listOf(DeckLine("Opt", 1, imageId = "list")))
        val kept = card("k", "Opt", "binder", 0.1, Finish.FOIL, keepOut = true).copy(scryfallId = "kept")
        val cheap = card("c", "Opt", "binder", 0.5).copy(scryfallId = "cheap")
        val dear = card("e", "Opt", "binder", 3.0).copy(scryfallId = "dear")
        fun line(vararg cards: Card) = build(d, listOf(d), cards.toList()) { it }!!.lines.single()
        assertEquals("cheap" to null, line(kept, dear, cheap).let { it.image to it.finish })
        assertEquals("dear", line(kept, cheap, dear.copy(location = "box")).image)
        assertEquals("list" to null, line(kept).let { it.image to it.finish })
    }
}
