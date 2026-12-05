package io.lldab.ossuary.recognize

/** One line of text in a camera frame; top and bottom in the upright image's pixels. */
data class TextLine(val text: String, val top: Float, val bottom: Float)

/** Seam: where a frame's text lines come from (ML Kit on the phone, recorded lines in tests). */
fun interface TextSource<F> {
    suspend fun lines(frame: F): List<TextLine>
}

sealed interface Recognition {
    /** A Card name, plus the Suggested printing when the set line was legible. */
    data class Card(val name: String, val set: String?, val number: String?, val lang: String?) : Recognition

    /** A token or emblem: not in the name list, nothing to add. */
    data object Token : Recognition
}

/**
 * Camera frames in, at most one Recognition per card out: a Card name counts once it
 * came from AGREE consecutive frames, and the same card is not recognised again until
 * it has been out of view for FORGET_AFTER frames, so a card left under the camera
 * after adding is not added twice. Not thread-safe: feed it from one thread.
 */
class Recognizer<F>(private val source: TextSource<F>, private val catalog: NameCatalog) {
    /** The Card name read in the latest frame, or null; for the overlay on the preview. */
    @Volatile
    var inView: String? = null
        private set

    private data class Read(val key: String?, val corner: Corner?)

    private val recent = ArrayDeque<Read>()
    private var emitted: String? = null
    private var absent = 0

    suspend fun feed(frame: F): Recognition? = step(read(source.lines(frame)))

    private fun step(read: Read): Recognition? {
        inView = read.key?.takeIf { it != TOKEN }
        if (read.key != null && read.key == emitted) {
            absent = 0
        } else if (++absent >= FORGET_AFTER) {
            emitted = null
        }
        recent.addLast(read)
        while (recent.size > AGREE) recent.removeFirst()
        val key = read.key ?: return null
        if (key == emitted || recent.size < AGREE || recent.any { it.key != key }) return null
        emitted = key
        absent = 0
        if (key == TOKEN) return Recognition.Token
        // a frame that read the set line beats one that read only the number
        val corner = recent.lastOrNull { it.corner?.set != null }?.corner ?: recent.lastOrNull { it.corner != null }?.corner
        return Recognition.Card(key, corner?.set, corner?.number, corner?.lang)
    }

    private fun read(lines: List<TextLine>): Read {
        if (lines.isEmpty()) return Read(null, null)
        // The title is near the top: the best match among the topmost lines, the
        // topmost winning a tie.
        val candidates = lines.filter { l -> l.text.count { it.isLetter() } >= 3 }
            .sortedBy { it.top }
            .take(TITLE_LINES)
        // An exact name ends the search: nothing scores higher, and the topmost wins a tie.
        // Fuzzy matching the rules text below it is what made a frame take seconds.
        val matches = ArrayList<Match>()
        for (l in candidates) {
            val m = catalog.match(l.text)
            if (m.name != null) matches += m
            if (m.ratio >= 1.0) break
        }
        val title = matches.maxByOrNull { it.ratio }
        // A catalog title always wins; a token or emblem is only seen when no title matched.
        if (title?.name == null && lines.any { isTokenLine(it.text) }) return Read(TOKEN, null)
        val top = lines.minOf { it.top }
        val bottom = lines.maxOf { it.bottom }
        val cut = top + CORNER_FROM * (bottom - top)
        val corner = Corners.parse(lines.filter { it.top >= cut }.sortedBy { it.top }.joinToString("\n") { it.text })
        return Read(title?.name, corner)
    }

    /** A token's type line ("Token Creature — Zombie", "Token Artifact — Treasure") or an emblem line. */
    private fun isTokenLine(text: String): Boolean {
        val t = text.trim().lowercase()
        return TOKEN_TYPE.containsMatchIn(t) || t == "emblem" || t.startsWith("emblem ")
    }

    companion object {
        const val AGREE = 3
        const val FORGET_AFTER = 5
        private const val TITLE_LINES = 5
        private val TOKEN_TYPE = Regex("^token (creature|artifact|enchantment|land)\\b")
        private const val CORNER_FROM = 0.75f
        private const val TOKEN = "\u0000token"
    }
}
