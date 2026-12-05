package io.lldab.ossuary.domain

private const val WUBRG = "WUBRG"

/** One understood search term: a test on a Card. */
fun interface Term {
    fun matches(card: Card): Boolean
}

/**
 * The Collection's search box, parsed: name words (each must appear in the Card name), understood
 * terms (all must match), and the tokens it did not understand (shown, ignored). [usesTraits]: a
 * term reads the Colours, Colour identity, rarity or type line hearth fills in.
 */
data class Search(val names: List<String>, val terms: List<Term>, val unknown: List<String>, val usesTraits: Boolean) {
    fun matches(card: Card): Boolean =
        names.all { w -> card.name?.lowercase()?.contains(w) == true } && terms.all { it.matches(card) }
}

private val TOKEN = Regex("""^([a-zA-Z]+)(<=|>=|:|=)(.*)$""")
private val RARITY = mapOf("c" to "common", "common" to "common", "u" to "uncommon", "uncommon" to "uncommon",
    "r" to "rare", "rare" to "rare", "m" to "mythic", "mythic" to "mythic")

/** Scryfall-style terms combined with AND; see the plan's term table. */
fun parseSearch(text: String): Search {
    val names = mutableListOf<String>()
    val terms = mutableListOf<Term>()
    val unknown = mutableListOf<String>()
    var traits = false
    for (token in text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        if (token == "-") continue
        val negated = token.length > 1 && token.startsWith("-")
        val m = TOKEN.matchEntire(if (negated) token.drop(1) else token)
        if (m == null) {
            names += token.lowercase()
            continue
        }
        val (key, op, value) = m.destructured
        val t = term(key.lowercase(), op, value.lowercase())
        if (t == null) unknown += token else {
            terms += if (negated) not(t.first, t.second) else t.first
            traits = traits || t.second
        }
    }
    return Search(names, terms, unknown, traits)
}

/** W U B R G letters of [value] in that order, uppercase; "C" when it names no colour. */
fun colourLetters(value: String): String = WUBRG.filter { it in value.uppercase() }.ifEmpty { "C" }

/** The colour letters of a term's value as a set (C adds nothing), or null if it holds anything else. */
private fun colourSet(value: String): Set<Char>? =
    if (value.isNotEmpty() && value.all { it in "wubrgc" }) value.uppercase().filter { it in WUBRG }.toSet() else null

private fun List<String>.letters(): Set<Char> = mapNotNull { it.firstOrNull()?.uppercaseChar() }.toSet()

/** A negated term. A trait term stays false for a Card whose trait is unknown (Unidentified, or waiting for hearth). */
private fun not(t: Term, trait: Boolean): Term = Term { c -> (!trait || known(c)) && !t.matches(c) }

private fun known(c: Card): Boolean = c.colors != null && c.colorIdentity != null && c.rarity != null && c.typeLine != null

private fun words(typeLine: String): Set<String> = typeLine.lowercase().split(Regex("[^\\p{L}]+")).filter { it.isNotEmpty() }.toSet()

/** A term and whether it reads a trait; null when not understood. */
private fun term(key: String, op: String, value: String): Pair<Term, Boolean>? = when (key) {
    "id" -> colourSet(value)?.let { want -> identity(op, want) }?.let { it to true }
    "c" -> colours(op, value)?.let { it to true }
    "s", "set" -> if (op == ":" && value.isNotEmpty()) Term { it.set.equals(value, ignoreCase = true) } to false else null
    "r", "rarity" -> RARITY[value]?.takeIf { op == ":" }?.let { r -> Term { it.rarity == r } to true }
    "t", "type" -> if (op == ":" && value.isNotEmpty()) Term { c -> c.typeLine?.let { tl -> words(tl).any { it.startsWith(value) } } == true } to true else null
    else -> null
}

private fun identity(op: String, want: Set<Char>): Term? {
    fun of(c: Card) = c.colorIdentity?.letters()
    if (want.isEmpty()) return Term { c -> of(c)?.isEmpty() == true }   // only "c": colourless for every operator
    return when (op) {
        ":", "<=" -> Term { c -> of(c)?.let { want.containsAll(it) } == true }
        "=" -> Term { c -> of(c) == want }
        ">=" -> Term { c -> of(c)?.containsAll(want) == true }
        else -> null
    }
}

private fun colours(op: String, value: String): Term? {
    fun of(c: Card) = c.colors?.letters()
    if (op == ":" && value == "m") return Term { c -> (of(c)?.size ?: 0) >= 2 }
    if (value.isNotEmpty() && value.all { it == 'c' }) return if (op == ":" || op == "=") Term { c -> of(c)?.isEmpty() == true } else null
    val want = colourSet(value) ?: return null
    return when (op) {
        ":" -> Term { c -> of(c)?.containsAll(want) == true }
        "=" -> Term { c -> of(c) == want }
        else -> null
    }
}
