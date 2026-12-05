package io.lldab.ossuary.ui

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.HearthStatus
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.ListView
import androidx.compose.ui.graphics.Color
import io.lldab.ossuary.ui.settings.digitalLabel
import io.lldab.ossuary.ui.theme.OnBackground
import io.lldab.ossuary.ui.theme.OnSurfaceMuted
import io.lldab.ossuary.ui.theme.OnViolet
import io.lldab.ossuary.ui.theme.Violet
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommonTest {
    @Test fun finishGlyphs() {
        assertEquals("✦", finishGlyph(Finish.FOIL))
        assertEquals("✧", finishGlyph(Finish.ETCHED))
        assertNull(finishGlyph(Finish.NONFOIL))
        assertNull(finishGlyph(null))
    }

    @Test fun banner() {
        assertNull(bannerText(CollectionState(hearth = HearthStatus.OK, waiting = 3)))
        assertNull(bannerText(CollectionState(hearth = HearthStatus.UNKNOWN)))
        assertEquals("hearth unreachable", bannerText(CollectionState(hearth = HearthStatus.UNREACHABLE)))
        assertEquals("hearth unreachable · 1 change waiting", bannerText(CollectionState(hearth = HearthStatus.UNREACHABLE, waiting = 1)))
        assertEquals("hearth unreachable · 4 changes waiting", bannerText(CollectionState(hearth = HearthStatus.UNREACHABLE, waiting = 4)))
        assertEquals("hearth refused the token · see Settings", bannerText(CollectionState(hearth = HearthStatus.UNAUTHORIZED, waiting = 2)))
        assertEquals("Set hearth's address in Settings", bannerText(CollectionState(hearth = HearthStatus.NO_ADDRESS, waiting = 2)))
    }

    @Test fun plurals() {
        assertEquals("1 Card", counted(1, "Card"))
        assertEquals("0 Cards", counted(0, "Card"))
        assertEquals("2 Cards", counted(2, "Card"))
        assertEquals("1 change waiting", waitingText(1))
        assertEquals("3 changes waiting", waitingText(3))
    }

    @Test fun viewMenuLabels() {
        assertEquals(listOf("off", "rows", "grid"), ListView.entries.map { it.label })
        assertEquals("grid ▾", "${ListView.GRID.shown} ▾")
        assertEquals("list", ListView.OFF.shown)
        assertEquals("off", ListView.OFF.label)
    }

    @Test fun aDisabledSelectedToggleKeepsItsTextReadable() {
        assertEquals(Violet to OnViolet, toggleColors(selected = true, enabled = true))
        assertEquals(Color.Transparent to OnBackground, toggleColors(selected = false, enabled = true))
        // a dimmer violet block, the text still the normal dark onPrimary
        assertEquals(Violet.copy(alpha = 0.75f) to OnViolet, toggleColors(selected = true, enabled = false))
        assertEquals(Color.Transparent to OnSurfaceMuted.copy(alpha = 0.5f), toggleColors(selected = false, enabled = false))
    }

    @Test fun digitalLabel() {
        assertEquals("digital printings: off", digitalLabel(false))
        assertEquals("digital printings: on", digitalLabel(true))
    }
}
