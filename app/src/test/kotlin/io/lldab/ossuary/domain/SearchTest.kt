package io.lldab.ossuary.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private var n = 0
    /** colors / identity as letter strings: "UB"; "" = colourless; null = unknown. */
    private fun card(
        name: String? = "Opt", colors: String? = "U", identity: String? = "U", rarity: String? = "common",
        type: String? = "Instant", set: String? = "xln", status: Status = Status.CONFIRMED,
    ) = Card(uuid = "c${++n}", status = status, name = name, set = set, number = "65", location = "l",
        scannedAt = "2026-12-05T12:00:00", colors = colors?.map { it.toString() },
        colorIdentity = identity?.map { it.toString() }, rarity = rarity, typeLine = type)

    private fun hits(text: String, vararg cards: Card): List<Card> = cards.filter { parseSearch(text).matches(it) }

    private val mono = card(identity = "U")
    private val ub = card(identity = "UB")
    private val colourless = card(colors = "", identity = "", type = "Artifact")
    private val ubr = card(identity = "UBR")
    private val red = card(colors = "R", identity = "R")
    private val unknown = card(colors = null, identity = null, rarity = null, type = null)
    private val unidentified = card(name = null, colors = null, identity = null, rarity = null, type = null, set = null,
        status = Status.UNIDENTIFIED)

    @Test fun identityFits() = assertEquals(listOf(mono, ub, colourless), hits("id<=ub", mono, ub, colourless, ubr, red, unknown))
    @Test fun identityColonIsFits() = assertEquals(hits("id<=ub", mono, ub, colourless, ubr), hits("id:ub", mono, ub, colourless, ubr))
    @Test fun identityExactly() = assertEquals(listOf(ub), hits("id=ub", mono, ub, colourless, ubr))
    @Test fun identityIncludes() = assertEquals(listOf(ub, ubr), hits("id>=ub", mono, ub, colourless, ubr, unknown))
    @Test fun identityColourless() {
        assertEquals(listOf(colourless), hits("id<=c", mono, colourless, unknown))
        assertEquals(listOf(colourless), hits("id=c", mono, colourless))
    }
    @Test fun identityLetterOrderAndCase() = assertEquals(hits("id<=ub", mono, ub, ubr), hits("ID<=BU", mono, ub, ubr))
    @Test fun identityCAmongColoursAddsNothing() = assertEquals(hits("id<=u", mono, ub), hits("id<=uc", mono, ub))

    @Test fun coloursInclude() {
        val ur = card(colors = "UR", identity = "UR")
        assertEquals(listOf(red, ur), hits("c:r", mono, red, ur, unknown))
    }
    @Test fun coloursExactly() {
        val ur = card(colors = "UR", identity = "UR")
        assertEquals(listOf(ur), hits("c=ur", red, ur, card(colors = "UBR")))
        assertEquals(listOf(ur), hits("C=RU", red, ur))
    }
    @Test fun coloursMulticolour() {
        val ur = card(colors = "UR")
        assertEquals(listOf(ur), hits("c:m", mono, ur, colourless, unknown))
    }
    @Test fun coloursNone() {
        assertEquals(listOf(colourless), hits("c:c", mono, colourless, unknown))
        assertEquals(listOf(colourless), hits("c=c", mono, colourless))
    }

    @Test fun setCode() {
        val spm = card(set = "spm")
        assertEquals(listOf(spm), hits("s:spm", mono, spm, unidentified))
        assertEquals(listOf(spm), hits("set:SPM", mono, spm))
    }

    @Test fun rarity() {
        val m = card(rarity = "mythic")
        val r = card(rarity = "rare")
        val u = card(rarity = "uncommon")
        assertEquals(listOf(m), hits("r:mythic", m, r, mono, unknown))
        assertEquals(listOf(m), hits("r:m", m, r))
        assertEquals(listOf(r), hits("rarity:rare", m, r))
        assertEquals(listOf(r), hits("r:r", m, r))
        assertEquals(listOf(u), hits("r:u", u, m))
        assertEquals(listOf(u), hits("r:uncommon", u, m))
        assertEquals(listOf(mono), hits("r:c", m, r, mono))
        assertEquals(listOf(mono), hits("r:common", mono, m))
    }

    @Test fun typeWord() {
        val elf = card(type = "Legendary Creature — Elf Druid")
        assertEquals(listOf(elf), hits("t:creature", elf, mono, unknown))
        assertEquals(listOf(elf), hits("type:ELF", elf, mono))
        assertEquals(listOf(elf), hits("t:crea", elf))
        assertEquals(listOf(elf), hits("t:legend", elf))
        assertEquals(emptyList<Card>(), hits("t:end", elf))
    }

    @Test fun negation() {
        val land = card(name = "Island", colors = "", identity = "U", type = "Basic Land — Island")
        val elf = card(name = "Llanowar Elves", colors = "G", identity = "G", type = "Creature — Elf Druid")
        assertEquals(listOf(mono, elf), hits("-t:land", mono, land, elf))
        assertEquals(listOf(land), hits("-c:u -c:g", land, mono, elf))   // colourless, known: neither blue nor green
        assertEquals(listOf(mono, land), hits("-s:zzz id<=u", mono, land, elf))
        assertEquals(emptyList<Card>(), hits("-c:r", unknown, unidentified))   // unknown traits never match, negated or not
        assertEquals(listOf("-x:1"), parseSearch("-x:1").unknown)
        val dash = card(name = "Lim-Dûl's Vault")
        assertEquals(listOf(dash), hits("-dûl", dash, mono))   // a plain word keeps its dash: part of the name
        assertTrue(parseSearch("-t:land").usesTraits)
    }

    @Test fun nameWordsAllMatch() {
        val poly = card(name = "Mass Polymorph")
        assertEquals(listOf(poly), hits("poly", poly, mono))
        assertEquals(listOf(poly), hits("MASS poly", poly, mono))
        assertEquals(emptyList<Card>(), hits("mass opt", poly, mono))
    }

    @Test fun termsCombineWithAnd() {
        val dross = card(name = "Dross Harvester", colors = "B", identity = "B", type = "Creature — Phyrexian Horror", rarity = "rare")
        val opt = mono
        assertEquals(listOf(dross), hits("t:creature id<=ub harvester r:r", dross, opt))
        assertEquals(emptyList<Card>(), hits("t:creature id=u", dross, opt))
    }

    @Test fun unknownTermsAreListedAndIgnored() {
        val s = parseSearch("x:1 opt c=m r:x s: t: id<=q")
        assertEquals(listOf("x:1", "c=m", "r:x", "s:", "t:", "id<=q"), s.unknown)
        assertEquals(listOf(mono), hits("x:1 opt", mono))
        assertEquals(listOf(mono, ub), hits("x:1", mono, ub))   // never empties the result
    }

    @Test fun unknownAndUnidentifiedNeverMatchTraitTerms() {
        for (t in listOf("id<=wubrg", "id>=c", "c:c", "c:m", "r:c", "t:instant")) {
            assertEquals(t, emptyList<Card>(), hits(t, unknown, unidentified))
        }
    }

    @Test fun usesTraits() {
        assertTrue(parseSearch("id<=u").usesTraits)
        assertTrue(parseSearch("c:r").usesTraits)
        assertTrue(parseSearch("r:m").usesTraits)
        assertTrue(parseSearch("t:elf").usesTraits)
        assertFalse(parseSearch("s:spm opt").usesTraits)
        assertFalse(parseSearch("x:1").usesTraits)
    }

    @Test fun colourlessValueMeansEmptyForEveryOperator() {
        val all = arrayOf(mono, ub, colourless, red, unknown)
        for (t in listOf("id>=c", "id:c", "id<=c", "id=c", "id>=cc", "c:c", "c:cc", "c=c", "c=cc"))
            assertEquals(t, listOf(colourless), hits(t, *all))
    }
    @Test fun negatedSetRarityIdentity() {
        val spm = card(set = "spm")
        val mythic = card(rarity = "mythic")
        assertEquals(listOf(mono), hits("-s:spm", spm, mono))
        assertEquals(listOf(mono), hits("-id>=r", red, mono))
        assertEquals(listOf(mono), hits("-r:m", mythic, mono))
    }
    @Test fun anEmptyColourValueIsUnknown() {
        for (token in listOf("c:", "c=", "-c:")) {
            val s = parseSearch(token)
            assertEquals(token, listOf(token), s.unknown)
            assertTrue(token, s.matches(mono))
        }
    }

    @Test fun aBareDashIsIgnored() {
        val s = parseSearch("opt -")
        assertEquals(listOf("opt"), s.names)
        assertTrue(s.unknown.isEmpty())
        assertTrue(s.matches(mono))
    }

    @Test fun emptyMatchesEverything() = assertEquals(listOf(mono, unidentified), hits("  ", mono, unidentified))

    @Test fun colourLettersNormalise() {
        assertEquals("UB", colourLetters("bu"))
        assertEquals("WUBRG", colourLetters("GRBUW"))
        assertEquals("C", colourLetters("c"))
        assertEquals("U", colourLetters("uc"))
    }
}
