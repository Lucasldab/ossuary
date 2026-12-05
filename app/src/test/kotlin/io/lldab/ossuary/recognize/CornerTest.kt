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

    // Read on the phone at 1920x1440 (SPM #60): the set line comes through garbled, the number does not.
    @Test fun garbledSetLineKeepsThePaddedNumber() = assertEquals(Corner(null, "60", null), Corners.parse("R 0060\nSPNENA a"))
    @Test fun numberAboveRarityStillReads() = assertEquals(Corner(null, "60", null), Corners.parse("MAHVEL\n0060\nR"))
    @Test fun numberOverTotalWithoutSet() = assertEquals(Corner(null, "250", null), Corners.parse("250/281 R\nMH8 EM"))
    @Test fun copyrightYearIsNotANumber() = assertNull(Corners.parse("TM & © 2025 Wizards of the Coast"))
    // Seen on the phone: "read SPM #2025" when the number line was missed.
    @Test fun copyrightYearAfterTheSetLineIsNotANumber() =
        assertNull(Corners.parse("SPM • EN RAOUL VITALE\nTM & © 2025 Wizards of the Coast"))
    @Test fun paddedNumberAfterTheSetLineStillReads() =
        assertEquals(Corner("spm", "60", "en"), Corners.parse("SPM • EN RAOUL VITALE\nR 0060 MARVEL\n2025 Wizards"))
    @Test fun powerToughnessIsNotANumber() = assertNull(Corners.parse("4/4\nSPNENA"))

    // A creature's power/toughness box sits near the corner; it is never the collector number.
    @Test fun powerToughnessAboveTheNumberIsSkipped() =
        assertEquals(Corner("mh3", "250", "en"), Corners.parse("4/4\n250/281 R\nMH3 • EN"))
    @Test fun twoDigitPowerToughnessIsSkipped() =
        assertEquals(Corner("mh3", "250", "en"), Corners.parse("10/10\n250/281 R\nMH3 • EN"))
    @Test fun powerToughnessAloneBeforeTheSetLineIsNoNumber() = assertNull(Corners.parse("4/4\nMH3 • EN"))
    @Test fun powerToughnessAfterTheSetLineIsNoNumber() {
        assertNull(Corners.parse("MH3 • EN\n4/4"))
        assertNull(Corners.parse("MH3 • EN\n10/10"))
    }
    @Test fun twoDigitPowerToughnessWithoutSetIsNoNumber() = assertNull(Corners.parse("10/10\nSPNENA"))
}
