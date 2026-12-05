package io.lldab.ossuary.recognize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NameCatalogTest {
    private val names = listOf(
        "Anger", "Opt", "Eye of the Storm", "Imodane, the Pyrohammer", "Varchild's War-Riders",
        "Wandering Archaic // Explore the Vastlands", "Enchantmentize", "Sire of the Storm",
        "Dross Harvester", "Bone Harvest", "The Harvester", "Greater Harvester",
        "Festival", "Festival of Embers", "Polymorph", "Mass Polymorph",
    )
    private val catalog = NameCatalog(names)

    private fun check(read: String, ratio: Double, name: String?) {
        val got = catalog.match(read)
        assertEquals(read, name, got.name)
        assertEquals(read, ratio, got.ratio, 1e-6)
    }

    // Reads gathered by the photo scanner on 2026-12-05 and the ocr.py test cases;
    // expected values are Python's Catalog.match on the same names.
    @Test fun noisyTitlesMatch() {
        check("( Eye of the Storm : |", 1.0, "Eye of the Storm")
        check("4 modane, (he Pyrohammer_ *", 0.954545, "Imodane, the Pyrohammer")
        check("| Varchild’s War-Ridere", 0.952381, "Varchild's War-Riders")
        check("<&@») Wandering Archaic", 1.0, "Wandering Archaic // Explore the Vastlands")
        check("in) Dross Harvester; RT", 0.833333, "Dross Harvester")
        check("A Imodane, \$i Pyrohammer Zi", 0.851064, "Imodane, the Pyrohammer")
        check("Mass Polymorph |", 1.0, "Mass Polymorph")
    }

    @Test fun shortNamesOnlyMatchExactly() {
        check("Opt", 1.0, "Opt")
        check("Aner", 0.0, null)
    }

    @Test fun aTypeLineIsNotAName() = check("| Enchantment", 0.0, null)

    @Test fun nearMissesMatchNothing() {
        check("Thoss Harvester", 0.0, null)
        check("| OE Harvester ;", 0.0, null)
        check("| Ge Harvester :", 0.0, null)
        check("| Festival of Em", 0.0, null)
        check("~~ |", 0.0, null)
    }

    @Test fun trimmingIsScoredAgainstTheWholeRead() {
        check("Ma Polymorph", 0.857143, "Polymorph")
    }

    // Ruling 2: unlike hearth's Catalog, back faces are indexed (the spec says both faces).
    @Test fun backFaceAnswersWithTheFullName() {
        check("Explore the Vastlands 2G", 1.0, "Wandering Archaic // Explore the Vastlands")
    }

    @Test fun cleanTitleDropsNoiseAndManaCost() {
        assertEquals("in Dross Harvester", cleanTitle("in) Dross Harvester 1BB"))   // "in" has two letters: kept; trim() drops it later
        assertEquals("Varchild's War-Ridere", cleanTitle("| Varchild’s War-Ridere"))
        assertNull(cleanTitle("~~ |"))
        assertNull(cleanTitle("Op"))
    }
}
