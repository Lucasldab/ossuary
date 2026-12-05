package io.lldab.ossuary.ui.scan

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LotLineTest {
    @Test fun lotLineFollowsTheToggleButNeverHidesAnOpenLot() {
        assertTrue(showLotLine(toggleOn = true, lotShowing = false, toTrade = false))
        assertFalse(showLotLine(toggleOn = false, lotShowing = false, toTrade = false))
        assertTrue(showLotLine(toggleOn = false, lotShowing = true, toTrade = false))
        assertFalse(showLotLine(toggleOn = true, lotShowing = true, toTrade = true))
    }
}
