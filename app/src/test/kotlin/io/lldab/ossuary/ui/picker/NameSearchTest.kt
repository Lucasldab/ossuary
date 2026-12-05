package io.lldab.ossuary.ui.picker

import org.junit.Assert.assertEquals
import org.junit.Test

class NameSearchTest {
    private val names = listOf("Opt", "Optimus", "Mass Polymorph", "Polymorph", "Wandering Archaic // Explore the Vastlands")

    @Test fun prefixFirstThenContains() =
        assertEquals(listOf("Polymorph", "Mass Polymorph"), searchNames(names, "poly"))

    @Test fun caseAndBackFaces() =
        assertEquals(listOf("Wandering Archaic // Explore the Vastlands"), searchNames(names, "EXPLORE"))

    @Test fun limitAndBlank() {
        assertEquals(listOf("Opt"), searchNames(names, "op", limit = 1))
        assertEquals(emptyList<String>(), searchNames(names, "  "))
    }
}
