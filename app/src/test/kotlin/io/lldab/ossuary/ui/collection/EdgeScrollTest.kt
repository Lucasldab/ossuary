package io.lldab.ossuary.ui.collection

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EdgeScrollTest {
    // a 1000 px list, 100 px edge bands, at most 20 px a frame
    private fun v(y: Float) = edgeSpeed(y, height = 1000f, edge = 100f, max = 20f)

    @Test fun stillAwayFromTheEdges() {
        assertEquals(0f, v(100f), 0f)
        assertEquals(0f, v(500f), 0f)
        assertEquals(0f, v(900f), 0f)
    }

    @Test fun downNearTheBottomFasterDeeper() {
        assertEquals(10f, v(950f), 0.001f)
        assertEquals(20f, v(1000f), 0.001f)
        assertTrue(v(990f) > v(950f))
    }

    @Test fun upNearTheTop() {
        assertEquals(-10f, v(50f), 0.001f)
        assertEquals(-20f, v(0f), 0.001f)
    }

    @Test fun pastTheListIsFullSpeed() {
        assertEquals(20f, v(1300f), 0.001f)
        assertEquals(-20f, v(-80f), 0.001f)
    }

    @Test fun noListNoScroll() {
        assertEquals(0f, edgeSpeed(10f, height = 0f, edge = 100f, max = 20f), 0f)
    }
}
