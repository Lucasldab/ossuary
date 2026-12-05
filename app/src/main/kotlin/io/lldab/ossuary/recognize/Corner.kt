package io.lldab.ossuary.recognize

/** A Suggested printing as read from the set line: set code (lowercase), collector number, language. */
data class Corner(val set: String, val number: String, val lang: String)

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
    private val NUMBER = Regex("\\b0*(\\d{1,4}[a-z]?)(?:/\\d{1,4})?\\b")

    fun parse(text: String): Corner? {
        val m = SET_LANG.find(text) ?: return null
        val n = NUMBER.find(text.substring(0, m.range.first))
            ?: NUMBER.find(text.substring(m.range.last + 1))
            ?: return null
        return Corner(m.groupValues[1].lowercase(), n.groupValues[1], LANGS.getValue(m.groupValues[2].uppercase()))
    }
}
