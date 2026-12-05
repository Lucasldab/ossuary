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
        for (t in listOf("", " ", "abc", "-5", "5 usd", "12.345", "€5 kr", "5 5", "1234567")) assertNull(t, parseAmount(t))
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
}
