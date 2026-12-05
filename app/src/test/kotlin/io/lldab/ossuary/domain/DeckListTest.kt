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
        assertEquals(listOf(line("Opt")), parseDeckList("0 Sol Ring\n1 Opt\n99999999999x Island"))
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

    @Test fun aBlankLineEndsTheCommanderSection() {
        assertEquals(listOf(line("X", 1, Board.COMMANDER), line("Y")), parseDeckList("Commander\n1 X\n\n1 Y"))
        assertEquals(listOf(line("X", 1, Board.COMMANDER), line("P", 1, Board.COMMANDER), line("Y")), parseDeckList("Commander\n1 X\n1 P\n\n1 Y"))
    }

    @Test fun hugeCountsAreSkippedAndSumsCapped() {
        assertEquals(listOf(line("Opt")), parseDeckList("1000x Island\n1 Opt"))
        assertEquals(listOf(line("Island", 999)), parseDeckList("600 Island\n600 island"))
    }

    @Test fun commentedHeadingsStillSwitchTheBoard() = assertEquals(
        listOf(line("Opt"), line("Duress", 1, Board.SIDEBOARD), line("Sol Ring", 1, Board.SIDEBOARD)),
        parseDeckList("1 Opt\n// Sideboard\n1 Duress\n# a note\n1 Sol Ring"),
    )

    @Test fun archidektTagsAreDropped() = assertEquals(
        listOf(line("Sol Ring"), line("Opt")),
        parseDeckList("1 Sol Ring ^Have,#37d67a^\n1 Opt [Draw] ^Want,#ff0000^"),
    )

    @Test fun xGluedToTheCountParses() = assertEquals(
        listOf(line("Opt"), line("Sol Ring", 2), line("Xenagos, God of Revels")),
        parseDeckList("1xOpt\n2X Sol Ring\n1 Xenagos, God of Revels"),
    )

    @Test fun aBareNumberOver999StaysInTheName() = assertEquals(
        listOf(line("1996 World Champion"), line("Opt")),
        parseDeckList("1996 World Champion\n1000x Opt\n1 Opt"),
    )

    @Test fun onlyAWholeBoxLineIsABadLink() {
        assertEquals(true, isBadArchidektLink("https://archidekt.com/nope"))
        assertEquals(false, isBadArchidektLink("https://archidekt.com/decks/12/x"))
        assertEquals(false, isBadArchidektLink("// from archidekt.com\n1 Opt\n1 Sol Ring"))
        assertEquals(false, isBadArchidektLink("1 Opt"))
    }
}
