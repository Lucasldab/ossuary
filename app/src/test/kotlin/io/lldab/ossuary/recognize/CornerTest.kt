package io.lldab.ossuary.recognize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CornerTest {
    // Expected values are Python's ocr.parse_corner on the same text.
    @Test fun modernSetLine() = assertEquals(Corner("mh3", "250", "en"), Corners.parse("250/281 R\nMH3 • EN"))
    @Test fun leadingZerosAndArtist() = assertEquals(Corner("stx", "145", "en"), Corners.parse("0145 C\nSTX • EN  ANNA STEINBAUER"))
    @Test fun printedJpIsScryfallJa() = assertEquals(Corner("m21", "123", "ja"), Corners.parse("123/350 U\nM21 • JP"))
    @Test fun rarityBeforeNumber() = assertEquals(Corner("mh3", "250", "en"), Corners.parse("R 0250\nMH3 EN"))
    @Test fun noSetLine() = assertNull(Corners.parse("Dross Harvester"))
    @Test fun powerToughnessIsNotASetLine() = assertNull(Corners.parse("1/1"))
}
