package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ListViewTest {
    @Test fun parseKnowsTheThreeAndFallsBackToOff() {
        assertEquals(ListView.GRID, ListView.parse("grid"))
        assertEquals(ListView.ROWS, ListView.parse("rows"))
        assertEquals(ListView.OFF, ListView.parse(null))
        assertEquals(ListView.OFF, ListView.parse("tiles"))
    }

    @Test fun kindsKeepTheirKeys() {
        assertEquals(listOf("view_collection", "view_decks", "view_trades"), ListKind.values().map { it.key })
    }
}
