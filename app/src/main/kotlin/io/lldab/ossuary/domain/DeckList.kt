package io.lldab.ossuary.domain

private val HEADING = Regex("""^(commanders?|sideboard|deck|main|mainboard|maybeboard|maybe)\s*(\(\d+\))?\s*:?$""", RegexOption.IGNORE_CASE)
private val COUNTED = Regex("""^(\d+)\s*[xX]?\s+(.+)$""")
private val TAILS = listOf(
    Regex("""\s+\[[^\]]*]$"""),                    // Archidekt categories: [Ramp]
    Regex("""\s+\*[A-Za-z]+\*$"""),                 // foil marks: *F*
    Regex("""\s+\([A-Za-z0-9]{2,6}\)(\s+\S+)?$"""), // Set and collector number: (C21) 263
)
private val ID = Regex("""^\d{1,12}$""")
private val LINK = Regex("""^(?:https?://)?(?:www\.)?archidekt\.com/(?:api/)?decks/(\d{1,12})(?:[/?#].*)?$""", RegexOption.IGNORE_CASE)

/**
 * A pasted Deck: `1 Opt`, `1x Opt` or `Opt` per line. A `Commander`, `Sideboard` or `Deck` heading
 * switches the board; lines under `Maybeboard` are left out. Blank lines and lines starting with `#`
 * or `//` are skipped. A Set code and number, a foil mark or an Archidekt category after the name is
 * dropped. The same name on the same board adds up (any case; the first spelling stays). Names stay
 * as typed: hearth maps them to Card names.
 */
fun parseDeckList(text: String): List<DeckLine> {
    val merged = LinkedHashMap<Pair<String, Board>, DeckLine>()
    var board: Board? = Board.MAIN
    for (raw in text.lines()) {
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#") || line.startsWith("//")) continue
        val heading = HEADING.matchEntire(line)
        if (heading != null) {
            board = when (heading.groupValues[1].lowercase()) {
                "commander", "commanders" -> Board.COMMANDER
                "sideboard" -> Board.SIDEBOARD
                "maybeboard", "maybe" -> null
                else -> Board.MAIN
            }
            continue
        }
        val b = board ?: continue
        val counted = COUNTED.matchEntire(line)
        val quantity = if (counted == null) 1 else counted.groupValues[1].toIntOrNull() ?: continue
        val name = stripTails(counted?.groupValues?.get(2) ?: line)
        if (quantity < 1 || name.isEmpty()) continue
        val key = name.lowercase() to b
        val prev = merged[key]
        merged[key] = DeckLine(prev?.name ?: name, quantity + (prev?.quantity ?: 0), b)
    }
    return merged.values.toList()
}

private fun stripTails(name: String): String {
    var s = name.trim()
    while (true) {
        val next = TAILS.fold(s) { acc, r -> r.replace(acc, "") }.trim()
        if (next == s) return s
        s = next
    }
}

/** The deck id in an Archidekt link ("https://archidekt.com/decks/28713714/mind_powers") or a bare id; null otherwise. */
fun archidektId(text: String): String? {
    val t = text.trim()
    if (ID.matches(t)) return t
    return LINK.matchEntire(t)?.groupValues?.get(1)
}
