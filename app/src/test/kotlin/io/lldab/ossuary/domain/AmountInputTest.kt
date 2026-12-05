package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AmountInputTest {
    @Test fun amounts() {
        assertEquals(Typed(25.0, Currency.SEK), parseAmount("25"))
        assertEquals(Typed(25.0, Currency.SEK), parseAmount(" 25 kr "))
        assertEquals(Typed(25.0, Currency.SEK), parseAmount("25KR"))
        assertEquals(Typed(25.0, Currency.SEK), parseAmount("25 sek"))
        assertEquals(Typed(6.5, Currency.EUR), parseAmount("€6.50"))
        assertEquals(Typed(6.5, Currency.EUR), parseAmount("6,50 €"))
        assertEquals(Typed(6.5, Currency.EUR), parseAmount("6.5 eur"))
        assertEquals(Typed(40.0, Currency.BRL), parseAmount("R$ 40"))
        assertEquals(Typed(40.0, Currency.BRL), parseAmount("40 r$"))
        assertEquals(Typed(40.0, Currency.BRL), parseAmount("40 BRL"))
        assertEquals(Typed(0.0, Currency.SEK), parseAmount("0"))
    }

    @Test fun notAmounts() {
        for (t in listOf("", " ", "abc", "-5", "5 usd", "12.345", "€5 kr", "5 5", "1234567", "R$40,5x")) assertNull(t, parseAmount(t))
    }

    @Test fun lots() {
        assertEquals("1 Play Booster" to Typed(65.0, Currency.SEK), parseLot("1 Play Booster, 65 kr"))
        assertEquals("Collection 2024" to Typed(300.0, Currency.SEK), parseLot("Collection 2024 300 kr"))
        assertEquals("Mixed lot" to Typed(6.5, Currency.EUR), parseLot("Mixed lot, 6,50 €"))
        assertEquals("Box" to Typed(40.0, Currency.BRL), parseLot("Box R$40"))
        assertEquals("Lot" to Typed(65.0, Currency.SEK), parseLot("65 kr"))
        assertNull(parseLot("Play Booster"))
        assertNull(parseLot(""))
    }

    @Test fun aSeparatorEndsTheLabel() {
        assertEquals("Bundle MH3" to Typed(450.0, Currency.SEK), parseLot("Bundle MH3, 450 kr"))
        assertEquals("Lot 2" to Typed(150.0, Currency.SEK), parseLot("Lot 2, 150 kr"))
        assertEquals("Play Booster x3" to Typed(195.0, Currency.SEK), parseLot("Play Booster x3, 195 kr"))
        for (t in listOf("Box 1 200 kr", "1 200,50 kr", "Box 1 200,50 kr")) assertNull(t, parseLot(t))
    }

    @Test fun moreAmounts() {
        assertEquals(Typed(6.0, Currency.EUR), parseAmount("€6"))
        assertEquals(Typed(40.5, Currency.BRL), parseAmount("R$40,5"))
        assertEquals(Typed(999999.0, Currency.SEK), parseAmount("999999"))
        assertEquals(Typed(65.0, Currency.SEK), parseAmount("kr 65"))
    }

    @Test fun lotTailsOfNumbersAreNotAmounts() {
        for (t in listOf("Box 1 200 kr", "Pack 1,234 kr", "Box 1.200,00", "Lot 1234567 kr", "12.345 kr",
            "1 200,50 kr", "Box 1 200,50 kr", "12 345,50 kr", "Pack 3 100,50 kr", "Box 1 200.50 kr", "Box 1 200,5")) assertNull(t, parseLot(t))
        assertEquals("Collection 2024" to Typed(300.0, Currency.SEK), parseLot("Collection 2024 300 kr"))
        assertEquals("Lot 5" to Typed(12.0, Currency.EUR), parseLot("Lot 5 €12"))
        assertEquals(Typed(0.0, Currency.SEK), parseAmount("0"))
        assertEquals("Booster" to Typed(65.0, Currency.SEK), parseLot("Booster 65 kr"))
        assertEquals("Box" to Typed(6.5, Currency.EUR), parseLot("Box: €6,50"))
        assertEquals("Lot" to Typed(0.0, Currency.SEK), parseLot("0"))
    }
}
