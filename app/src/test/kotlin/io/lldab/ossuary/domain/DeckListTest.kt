package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckListTest {
    private fun line(name: String, quantity: Int = 1, board: Board = Board.MAIN) = DeckLine(name, quantity, board)

    @Test fun countsXAndBareNames() = assertEquals(
        listOf(line("Opt"), line("Lightning Bolt", 4), line("Sol Ring"), line("Counterspell", 2)),
        parseDeckList("1 Opt\n4x Lightning Bolt\nSol Ring\n2 X Counterspell"),
    )

    @Test fun aNameStartingWithXKeepsIt() = assertEquals(
        listOf(line("Xenagos, the Reveler"), line("Xira, the Golden Sting", 2)),
        parseDeckList("1 Xenagos, the Reveler\n2x Xira, the Golden Sting"),
    )

    @Test fun headingsMarkBoards() = assertEquals(
        listOf(line("Zevlor, Elturel Exile", 1, Board.COMMANDER), line("Sol Ring"), line("Duress", 2, Board.SIDEBOARD), line("Opt")),
        parseDeckList("Commander\n1 Zevlor, Elturel Exile\nDeck\n1 Sol Ring\nSideboard:\n2 Duress\nMain\nOpt"),
    )

    @Test fun headingsAnyCaseWithCounts() = assertEquals(
        listOf(line("Mohiam, Imperial Truthsayer", 1, Board.COMMANDER), line("Duress", 1, Board.SIDEBOARD)),
        parseDeckList("COMMANDERS (1)\nMohiam, Imperial Truthsayer\nsideboard (1):\nDuress"),
    )

    @Test fun maybeboardIsLeftOut() = assertEquals(
        listOf(line("Sol Ring"), line("Opt")),
        parseDeckList("Sol Ring\nMaybeboard\n1 Psychic Surgery\nDeck\nOpt"),
    )

    @Test fun blankAndCommentLinesAreSkipped() = assertEquals(
        listOf(line("Opt"), line("Sol Ring")),
        parseDeckList("\n# ramp below\n1 Opt\n   \n// the rest\n1 Sol Ring\n"),
    )

    @Test fun doubleFacedNamesStayWhole() = assertEquals(
        listOf(line("Delver of Secrets // Insectile Aberration"), line("Fire/Ice")),
        parseDeckList("1 Delver of Secrets // Insectile Aberration\n1 Fire/Ice"),
    )

    @Test fun setsFoilMarksAndCategoriesAreDropped() = assertEquals(
        listOf(line("Sol Ring", 2), line("Lightning Bolt"), line("B.F.M. (Big Furry Monster)")),
        parseDeckList("1x Sol Ring (C21) 263 *F* [Ramp]\n1 Sol Ring (CMM) 464\n1 Lightning Bolt (M10)\n1 B.F.M. (Big Furry Monster)"),
    )

    @Test fun theSameNameAddsUpPerBoard() = assertEquals(
        listOf(line("Opt", 3), line("Opt", 1, Board.SIDEBOARD)),
        parseDeckList("1 Opt\n2 opt\nSideboard\nOpt"),
    )

    @Test fun zeroAndNothingAreSkipped() {
        assertEquals(listOf(line("Opt")), parseDeckList("0 Sol Ring\n1 Opt\n99999999999 Island"))
        assertEquals(emptyList<DeckLine>(), parseDeckList(""))
        assertEquals(emptyList<DeckLine>(), parseDeckList("Commander\n\nSideboard"))
    }

    @Test fun archidektLinks() {
        assertEquals("28713714", archidektId("28713714"))
        assertEquals("28713714", archidektId(" https://archidekt.com/decks/28713714/mind_powers "))
        assertEquals("28713714", archidektId("archidekt.com/decks/28713714"))
        assertEquals("28713714", archidektId("https://www.archidekt.com/decks/28713714#main"))
        assertEquals("28713714", archidektId("https://archidekt.com/api/decks/28713714/"))
        assertNull(archidektId("https://moxfield.com/decks/abc"))
        assertNull(archidektId("mind powers"))
        assertNull(archidektId("1234567890123"))
        assertNull(archidektId(""))
    }
}
