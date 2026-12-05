package io.lldab.ossuary.recognize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SequenceMatcherTest {
    // [a, b, Python's SequenceMatcher(None, a, b).ratio()]
    private val vectors = listOf(
        Triple("dross harvester", "dross harvester", 1.0),
        Triple("thoss harvester", "dross harvester", 0.866667),
        Triple("varchild's war-ridere", "varchild's war-riders", 0.952381),
        Triple("modane, he pyrohammer", "imodane, the pyrohammer", 0.954545),
        Triple("abcd", "bcde", 0.75),
        Triple("festival of em", "festival", 0.727273),
        Triple("ma polymorph", "mass polymorph", 0.923077),
        Triple("", "abc", 0.0),
        Triple("harvester", "harvest", 0.875),
        Triple("aaaa bbbb", "bbbb aaaa", 0.444444),
    )

    @Test fun ratiosMatchPython() {
        for ((a, b, want) in vectors) assertEquals("$a / $b", want, SequenceMatcher(a, b).ratio(), 1e-6)
    }

    @Test fun twoEmptyStringsAreEqual() = assertEquals(1.0, SequenceMatcher("", "").ratio(), 0.0)

    @Test fun quickRatiosAreUpperBounds() {
        for ((a, b, _) in vectors) {
            val m = SequenceMatcher(a, b)
            assertTrue(m.quickRatio() >= m.ratio())
            assertTrue(m.realQuickRatio() >= m.quickRatio())
        }
    }

    @Test fun closeMatchesMatchPython() {
        val keys = listOf("dross harvester", "bone harvest", "the harvester", "greater harvester", "harvester of souls")
        assertEquals(listOf("the harvester", "greater harvester"), closeMatches("ge harvester", keys, 3, 0.8))
        assertEquals(listOf("dross harvester", "bone harvest", "the harvester"), closeMatches("dross harvestr", keys, 3, 0.6))
    }

    @Test fun reusedMatcherForgetsTheOldSecondSequence() {
        val m = SequenceMatcher("abc", "abc")
        m.setSeq2("xyz")
        assertEquals(0.0, m.ratio(), 0.0)
        assertEquals(0.0, m.quickRatio(), 0.0)
    }
}
