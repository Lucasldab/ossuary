package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PriceHistoryTest {
    private fun days(vararg p: Pair<String, Double>) = p.map { PriceDay(it.first, it.second) }

    @Test fun risingMonthIsEightBlocksAndAPercent() {
        val d = (0 until 30).map { PriceDay(LocalDate.of(2026, 12, 2).plusDays(it.toLong()).toString(), 1.0 + it) }
        assertEquals("30d ▁▂▃▄▅▆▇█ +2900%", historyLine(d, HistoryRange.D30, LocalDate.of(2026, 12, 31)))
    }
    @Test fun flatIsAMiddleLine() =
        assertEquals("since 29 Dec ▄▄▄ +0%", historyLine(days("2026-12-29" to 2.0, "2026-12-30" to 2.0, "2026-12-31" to 2.0), HistoryRange.D30, LocalDate.of(2026, 12, 31)))
    @Test fun fewerDaysThanTheRangeSaysSince() =
        assertEquals("since 5 Dec ▁█ +8%", historyLine(days("2026-12-05" to 2.50, "2026-12-06" to 2.70), HistoryRange.D30, LocalDate.of(2026, 12, 6)))
    @Test fun lessThanTwoDaysIsHidden() {
        assertNull(historyLine(days("2026-12-05" to 2.5), HistoryRange.D30, LocalDate.of(2026, 12, 5)))
        assertNull(historyLine(emptyList(), HistoryRange.Y1, LocalDate.of(2026, 12, 5)))
    }
    @Test fun aFallUsesTheMinusSign() =
        assertEquals("since 30 Dec █▁ −50%", historyLine(days("2026-12-30" to 4.0, "2026-12-31" to 2.0), HistoryRange.D90, LocalDate.of(2026, 12, 31)))
    @Test fun rangeSlicesTheDaysAndCycles() {
        val year = (0 until 365).map { PriceDay(LocalDate.of(2026, 1, 1).plusDays(it.toLong()).toString(), 1.0) }
        assertTrue(historyLine(year, HistoryRange.D90, LocalDate.of(2026, 12, 31))!!.startsWith("90d "))
        assertTrue(historyLine(year, HistoryRange.Y1, LocalDate.of(2026, 12, 31))!!.startsWith("1y "))
        assertEquals(HistoryRange.D30, HistoryRange.Y1.next())
        assertEquals(HistoryRange.D90, HistoryRange.D30.next())
    }
    @Test fun anUnparsableDateIsSkipped() =
        assertEquals("since 30 Dec █▁ −50%", historyLine(days("2026-12-30" to 4.0, "garbage" to 9.0, "" to 1.0, "2026-12-31" to 2.0), HistoryRange.D90, LocalDate.of(2026, 12, 31)))
    @Test fun daysAfterTodayAreDropped() {
        assertEquals("since 30 Dec █▁ −50%", historyLine(days("2026-12-30" to 4.0, "2026-12-31" to 2.0, "2027-01-02" to 99.0), HistoryRange.D90, LocalDate.of(2026, 12, 31)))
        assertNull(historyLine(days("2026-12-30" to 4.0, "2027-01-02" to 99.0), HistoryRange.D30, LocalDate.of(2026, 12, 31)))
    }
}
