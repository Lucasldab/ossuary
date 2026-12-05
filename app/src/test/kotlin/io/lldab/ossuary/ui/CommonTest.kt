package io.lldab.ossuary.ui

import io.lldab.ossuary.data.CollectionState
import io.lldab.ossuary.data.HearthStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CommonTest {
    @Test fun banner() {
        assertNull(bannerText(CollectionState(hearth = HearthStatus.OK, waiting = 3)))
        assertNull(bannerText(CollectionState(hearth = HearthStatus.UNKNOWN)))
        assertEquals("hearth unreachable", bannerText(CollectionState(hearth = HearthStatus.UNREACHABLE)))
        assertEquals("hearth unreachable · 1 change waiting", bannerText(CollectionState(hearth = HearthStatus.UNREACHABLE, waiting = 1)))
        assertEquals("hearth unreachable · 4 changes waiting", bannerText(CollectionState(hearth = HearthStatus.UNREACHABLE, waiting = 4)))
        assertEquals("hearth refused the token · see Settings", bannerText(CollectionState(hearth = HearthStatus.UNAUTHORIZED, waiting = 2)))
    }
}
