package io.lldab.ossuary.recognize

/** How close a read is to a Card name: ratio 0 and no name when nothing is close enough. */
data class Match(val ratio: Double, val name: String?) {
    companion object {
        val NONE = Match(0.0, null)
    }
}

private val NOT_TITLE_CHARS = Regex("[^A-Za-z0-9',/ \\-]")
private val TWO_LETTERS = Regex("[A-Za-z]{2}")
private val MANA = Regex("[0-9WUBRGXC]{1,4}")
private val SPACES = Regex("\\s+")
private val WORD = Regex("[a-z]+")

/** Card name from a title line, OCR noise and the mana cost dropped (ocr.clean_title). */
fun cleanTitle(text: String): String? {
    val cleaned = NOT_TITLE_CHARS.replace(text.replace('’', '\'').replace('‘', '\''), " ")
    val words = cleaned.split(SPACES).filter { it.isNotEmpty() }.toMutableList()
    while (words.isNotEmpty() && !TWO_LETTERS.containsMatchIn(words[0]) && words[0] != "//") words.removeAt(0)
    while (words.isNotEmpty() && MANA.matches(words.last())) words.removeAt(words.lastIndex)
    val name = words.joinToString(" ").trim(' ', ',', '-', '/')
    return name.takeIf { n -> n.count { it in 'A'..'Z' || it in 'a'..'z' } >= 3 }
}

/**
 * Every Card name, for matching one title line read by the camera: cardslib/ocr.py's
 * Catalog, ported. Both faces of a double-faced card are indexed and answer with the
 * full name. A short or type-line read only counts when it matches exactly ("Aner" is
 * half of "Imodane" under glare, not "Anger"); every 4+ letter word must match both
 * ways; 80% of the name's letters must be read; 1-2 letter specks at either end may be
 * trimmed, but a trimmed read is scored against the whole read.
 */
class NameCatalog(names: Iterable<String>) {
    private val byKey = HashMap<String, String>()
    private val keys: List<String>

    init {
        for (n in names) byKey[n.lowercase()] = n
        for (n in names) {
            if (" // " in n) for (face in n.split(" // ")) byKey.putIfAbsent(face.lowercase(), n)
        }
        keys = byKey.keys.toList()
    }

    val size: Int get() = byKey.size

    fun match(text: String): Match {
        val name = cleanTitle(text) ?: return Match.NONE
        val full = name.lowercase()
        var best = matchKey(full)
        val trimmed = trim(full)
        if (trimmed != full) {
            val cand = matchKey(trimmed).name
            // scored against the whole read: trimming "Festival of Em" to an exact
            // "Festival" must not beat a reading of "Festival of Embers"
            val ratio = if (cand != null) SequenceMatcher(full, cand.lowercase()).ratio() else 0.0
            if (ratio >= ACCEPT && ratio > best.ratio) best = Match(ratio, cand)
        }
        return best
    }

    private fun matchKey(key: String): Match {
        byKey[key]?.let { return Match(1.0, it) }
        val letters = key.count { it in 'a'..'z' }
        if (letters < 8 || TYPE_WORDS.any { key.startsWith(it) }) return Match.NONE
        for (cand in closeMatches(key, keys, 3, ACCEPT)) {
            // both ways: no long word of the name missing and none of the read left
            // over; and no more words than were read ("harvester" is not "The Harvester")
            if (words(cand).size <= words(key).size && covered(cand, key) &&
                everyWordRead(cand, key) && everyWordRead(key, cand)
            ) {
                return Match(SequenceMatcher(key, cand).ratio(), byKey.getValue(cand))
            }
        }
        return Match.NONE
    }

    companion object {
        const val ACCEPT = 0.8
        const val WORD_ACCEPT = 0.75
        const val COVER = 0.8

        // Words that start a type line: such a read counts only as an exact match.
        val TYPE_WORDS = listOf(
            "legendary", "creature", "enchantment", "instant", "sorcery", "artifact",
            "land", "planeswalker", "battle", "tribal", "kindred", "basic", "snow",
        )

        /** The read without 1-2 letter tokens at either end (frame specks: "in)", "RT", "Zi"). */
        private fun trim(key: String): String {
            val words = key.split(SPACES).filter { it.isNotEmpty() }.toMutableList()
            while (words.size > 1 && words.first().count { it in 'a'..'z' } <= 2) words.removeAt(0)
            while (words.size > 1 && words.last().count { it in 'a'..'z' } <= 2) words.removeAt(words.lastIndex)
            return words.joinToString(" ")
        }

        private fun words(text: String): List<String> = WORD.findAll(text).map { it.value }.toList()

        private fun closest(word: String, got: List<String>): Double =
            got.maxOfOrNull { SequenceMatcher(word, it).ratio() } ?: 0.0

        /** Share of the name's letters in words the read has. */
        private fun covered(name: String, read: String): Boolean {
            val got = words(read)
            val all = words(name)
            val hit = all.filter { closest(it, got) >= WORD_ACCEPT }.sumOf { it.length }
            return hit >= COVER * all.sumOf { it.length }
        }

        /** Each 4+ letter word of the name is close to some word of the read. */
        private fun everyWordRead(name: String, read: String): Boolean {
            val got = words(read)
            return words(name).filter { it.length >= 4 }.all { closest(it, got) >= WORD_ACCEPT }
        }
    }
}
