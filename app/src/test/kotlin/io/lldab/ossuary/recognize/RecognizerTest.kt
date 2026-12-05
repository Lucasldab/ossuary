package io.lldab.ossuary.recognize

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecognizerTest {
    private val catalog = NameCatalog(
        listOf(
            "Dross Harvester", "Bone Harvest", "The Harvester", "Opt",
            "Wandering Archaic // Explore the Vastlands", "Imodane, the Pyrohammer",
        ),
    )

    /** A card in view: title at the top, type line and rules text, set line at the bottom. */
    private fun card(title: String, vararg setLine: String): List<TextLine> =
        listOf(
            TextLine(title, 10f, 40f),
            TextLine("Creature — Phyrexian Horror", 300f, 330f),
            TextLine("Flying, protection from white", 400f, 430f),
        ) + setLine.mapIndexed { i, s -> TextLine(s, 900f + 30 * i, 925f + 30 * i) }

    private fun recognizer() = Recognizer(TextSource<List<TextLine>> { it }, catalog)

    private suspend fun Recognizer<List<TextLine>>.feedAll(vararg frames: List<TextLine>) = frames.map { feed(it) }

    @Test fun threeAgreeingFramesRecogniseOnce() = runTest {
        val r = recognizer()
        val f = card("in) Dross Harvester; RT", "250/281 R", "MH3 • EN")
        val got = r.feedAll(f, f, f, f)
        assertEquals(listOf(null, null, Recognition.Card("Dross Harvester", "mh3", "250", "en"), null), got)
        assertEquals("Dross Harvester", r.inView)
    }

    @Test fun aNearMissIsNeverRecognised() = runTest {
        val r = recognizer()
        val f = card("Thoss Harvester")
        assertEquals(listOf(null, null, null), r.feedAll(f, f, f))
        assertNull(r.inView)
    }

    @Test fun framesMustAgree() = runTest {
        val r = recognizer()
        val d = card("Dross Harvester")
        val b = card("Bone Harvest")
        assertEquals(listOf(null, null, null, null), r.feedAll(d, d, b, d))
        assertEquals(Recognition.Card("Dross Harvester", null, null, null), r.feedAll(d, d).last())
    }

    @Test fun theSameCardComesBackOnlyAfterLeavingTheFrame() = runTest {
        val r = recognizer()
        val d = card("Dross Harvester")
        val empty = emptyList<TextLine>()
        r.feedAll(d, d, d)
        assertEquals(listOf(null, null, null), r.feedAll(empty, d, d))            // 1 empty frame: still the same card
        r.feedAll(empty, empty, empty, empty, empty)                                // 5 without it: forgotten
        assertEquals(Recognition.Card("Dross Harvester", null, null, null), r.feedAll(d, d, d).last())
    }

    @Test fun aDifferentCardIsRecognisedAtOnce() = runTest {
        val r = recognizer()
        val d = card("Dross Harvester")
        val o = card("Opt")
        r.feedAll(d, d, d)
        assertEquals(Recognition.Card("Opt", null, null, null), r.feedAll(o, o, o).last())
    }

    @Test fun theSetLineFromAnyAgreeingFrameIsKept() = runTest {
        val r = recognizer()
        val got = r.feedAll(card("Dross Harvester", "123/350 U", "M21 • JP"), card("Dross Harvester"), card("Dross Harvester"))
        assertEquals(Recognition.Card("Dross Harvester", "m21", "123", "ja"), got.last())
    }

    @Test fun aBackFaceAnswersWithTheFullName() = runTest {
        val f = card("Explore the Vastlands")
        assertEquals(
            Recognition.Card("Wandering Archaic // Explore the Vastlands", null, null, null),
            recognizer().feedAll(f, f, f).last(),
        )
    }

    // Ruling 3: a token or emblem is recognised as such and adds nothing.
    @Test fun tokensAreNotCards() = runTest {
        val r = recognizer()
        val t = listOf(TextLine("Treasure", 10f, 40f), TextLine("Token Artifact — Treasure", 300f, 330f))
        assertEquals(listOf(null, null, Recognition.Token), r.feedAll(t, t, t))
        assertNull(r.inView)
    }

    @Test fun nothingInView() = runTest {
        val r = recognizer()
        assertEquals(listOf(null, null, null), r.feedAll(emptyList(), emptyList(), emptyList()))
        assertNull(r.inView)
    }

    // Token rule narrowed: a catalog title always wins; a token line only counts when no title matched.
    @Test fun aRealCardWithATokenRulesLineIsStillACard() = runTest {
        val r = recognizer()
        val f = listOf(
            TextLine("Dross Harvester", 10f, 40f),
            TextLine("Creature — Zombie", 300f, 330f),
            TextLine("token with flying", 400f, 430f),
        )
        assertEquals(
            listOf(null, null, Recognition.Card("Dross Harvester", null, null, null)),
            r.feedAll(f, f, f),
        )
    }

    @Test fun aTokenTypeLineWithoutACatalogTitleIsAToken() = runTest {
        val r = recognizer()
        val t = listOf(TextLine("Zombie", 10f, 40f), TextLine("Token Creature — Zombie", 300f, 330f))
        assertEquals(listOf(null, null, Recognition.Token), r.feedAll(t, t, t))
        assertNull(r.inView)
    }

    @Test fun anEmblemWithoutACatalogTitleIsAToken() = runTest {
        val r = recognizer()
        val e = listOf(TextLine("Emblem — Elspeth", 10f, 40f))
        assertEquals(listOf(null, null, Recognition.Token), r.feedAll(e, e, e))
        assertNull(r.inView)
    }

    @Test fun aNonCatalogTitleWithOnlyATokenRulesLineIsNotAToken() = runTest {
        val r = recognizer()
        val f = listOf(
            TextLine("Thoss Harvester", 10f, 40f),
            TextLine("token with flying", 400f, 430f),
        )
        assertEquals(listOf(null, null, null), r.feedAll(f, f, f))
        assertNull(r.inView)
    }
}
