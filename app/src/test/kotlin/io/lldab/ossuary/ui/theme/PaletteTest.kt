package io.lldab.ossuary.ui.theme

import androidx.compose.ui.graphics.toArgb
import org.junit.Assert.assertEquals
import org.junit.Test

class PaletteTest {
    // The spec fixes these three; everything else in the palette is free.
    @Test fun specColours() {
        assertEquals(0xFF0D0D0D.toInt(), OssuaryColorScheme.background.toArgb())
        assertEquals(0xFF9A6DD7.toInt(), OssuaryColorScheme.primary.toArgb())
        assertEquals(0xFFE3DAC9.toInt(), Bone.toArgb())
    }
}
