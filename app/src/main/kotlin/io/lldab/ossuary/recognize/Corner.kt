package io.lldab.ossuary.recognize

/**
 * A Suggested printing as read from the set line: set code (lowercase), collector number,
 * language. Set and language are null when only the number came through.
 */
data class Corner(val set: String?, val number: String, val lang: String?)

/** cardslib/ocr.py's parse_corner, ported: "250/281 R\nMH3 • EN" → mh3 #250, en. */
object Corners {
    // Printed language codes → Scryfall's. Order matters: it is the regex alternation order.
    private val LANGS = linkedMapOf(
        "EN" to "en", "DE" to "de", "FR" to "fr", "IT" to "it", "ES" to "es", "SP" to "es",
        "PT" to "pt", "JP" to "ja", "JA" to "ja", "KR" to "ko", "KO" to "ko", "RU" to "ru",
        "CS" to "zhs", "CT" to "zht", "PH" to "ph",
    )

    // Between set and language: the printed bullet, read as punctuation, "e" or nothing.
    private val SET_LANG = Regex(
        "\\b([A-Z0-9]{3,5})\\b(?:[^\\w\\n]|\\b[eE]\\b){0,6}\\b((?i:" + LANGS.keys.joinToString("|") + "))\\b",
    )
    // A number with a slash counts only over a 3-4 digit set total: "4/4" or "10/10" is a
    // creature's power/toughness, never a collector number.
    private val NUMBER = Regex("(?<![\\w/])0*(\\d{1,4}[a-z]?)(?:/\\d{3,4}\\b|(?![\\w/]))")

    // The number alone, when the set line is unreadable: only the printed forms that
    // nothing else on a card has: zero-padded ("0060") or over a 3-digit set total.
    private val LONE_NUMBER = Regex("\\b0+(\\d{1,3}[a-z]?)\\b|\\b(\\d{1,3}[a-z]?)/\\d{3}\\b")

    /** Scryfall's language codes, the only ones a Card can have. */
    val LANG_CODES: Set<String> = LANGS.values.toSet()

    fun parse(text: String): Corner? {
        val m = SET_LANG.find(text) ?: return LONE_NUMBER.find(text)?.let { n ->
            Corner(null, n.groupValues[1].ifEmpty { n.groupValues[2] }, null)
        }
        // Before the set line any number is the collector number; after it, only its printed
        // forms count: the copyright line ("© 2025 Wizards") sits right of the set line.
        val number = NUMBER.find(text.substring(0, m.range.first))?.groupValues?.get(1)
            ?: LONE_NUMBER.find(text.substring(m.range.last + 1))?.let { it.groupValues[1].ifEmpty { it.groupValues[2] } }
            ?: return null
        return Corner(m.groupValues[1].lowercase(), number, LANGS.getValue(m.groupValues[2].uppercase()))
    }
}
