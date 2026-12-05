package io.lldab.ossuary.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SettingsTest {
    @Test fun cleanTokenKeepsPrintableAsciiOnly() {
        assertEquals("abcd", cleanToken(" ab\ncd\u00e9 "))
    }
}
