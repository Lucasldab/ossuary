package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IdChipsTest {
    @Test fun readsTheFirstIdTerm() {
        assertNull(readId("opt t:instant"))
        assertEquals(IdChoice("UB", IdMode.FITS), readId("t:elf id<=bu id=r"))
        assertEquals(IdChoice("UB", IdMode.FITS), readId("id:ub"))
        assertEquals(IdChoice("R", IdMode.EXACTLY), readId("ID=R"))
        assertEquals(IdChoice("WG", IdMode.INCLUDES), readId("id>=gw"))
        assertEquals(IdChoice("C", IdMode.FITS), readId("id<=c"))
        assertEquals(IdChoice("U", IdMode.FITS), readId("id<=uc"))
        assertNull(readId("id<=q"))   // not an id term: the chips show nothing
    }

    @Test fun negatedIdIsNotAChoice() {
        assertNull(readId("-id<=u"))
        assertEquals("-id>=r id<=u", writeId("-id>=r", IdChoice("U", IdMode.FITS)))
        assertEquals("-id>=r", writeId("-id>=r id<=u", null))
    }

    @Test fun writesInPlace() {
        assertEquals("t:elf id<=ub opt", writeId("t:elf id=r opt", IdChoice("UB", IdMode.FITS)))
    }

    @Test fun appendsWhenThereIsNone() {
        assertEquals("opt id=wg", writeId("opt", IdChoice("WG", IdMode.EXACTLY)))
        assertEquals("id>=c", writeId("", IdChoice("C", IdMode.INCLUDES)))
    }

    @Test fun removesOnNull() {
        assertEquals("t:elf opt", writeId("t:elf id<=u opt", null))
        assertEquals("opt", writeId("opt", null))
    }

    @Test fun toggleAddsAndRemovesInWubrgOrder() {
        val u = toggleId(null, 'U', IdMode.FITS)
        assertEquals(IdChoice("U", IdMode.FITS), u)
        val wu = toggleId(u, 'W', IdMode.EXACTLY)
        assertEquals(IdChoice("WU", IdMode.FITS), wu)   // the term's own mode wins over the switch
        assertEquals(IdChoice("W", IdMode.FITS), toggleId(wu, 'U', IdMode.FITS))
        assertNull(toggleId(IdChoice("W", IdMode.FITS), 'W', IdMode.FITS))
    }

    @Test fun colourlessStandsAlone() {
        assertEquals(IdChoice("C", IdMode.FITS), toggleId(IdChoice("UB", IdMode.FITS), 'C', IdMode.FITS))
        assertEquals(IdChoice("R", IdMode.FITS), toggleId(IdChoice("C", IdMode.FITS), 'R', IdMode.FITS))
        assertNull(toggleId(IdChoice("C", IdMode.FITS), 'C', IdMode.FITS))
    }

    @Test fun modeCycles() {
        assertEquals(IdMode.EXACTLY, IdMode.FITS.next())
        assertEquals(IdMode.INCLUDES, IdMode.EXACTLY.next())
        assertEquals(IdMode.FITS, IdMode.INCLUDES.next())
    }

    @Test fun whatTheChipsWriteTheySearchFor() {
        for (mode in IdMode.entries) for (letters in listOf("U", "UB", "WUBRG", "C")) {
            val q = writeId("opt", IdChoice(letters, mode))
            assertEquals(IdChoice(letters, mode), readId(q))
            assertTrue(q, parseSearch(q).unknown.isEmpty())
        }
    }
}
