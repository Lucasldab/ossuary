package io.lldab.ossuary.domain

/** The chips' switch: how the `id` term compares a Card's Colour identity with the chosen colours. */
enum class IdMode(val op: String, val label: String) {
    FITS("<=", "fits"),
    EXACTLY("=", "exactly"),
    INCLUDES(">=", "includes");

    fun next(): IdMode = entries[(ordinal + 1) % entries.size]
}

/** The chips' view of the box's first `id` term: WUBRG letters in that order, or "C" alone for colourless. */
data class IdChoice(val letters: String, val mode: IdMode)

private val ID = Regex("""^id(<=|>=|:|=)([wubrgc]+)$""", RegexOption.IGNORE_CASE)

private fun tokens(query: String) = query.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

/** The first `id` term in the box, as the chips show it; null when there is none. */
fun readId(query: String): IdChoice? = tokens(query).firstNotNullOfOrNull { t ->
    ID.matchEntire(t)?.destructured?.let { (op, value) ->
        IdChoice(colourLetters(value), when (op) { "=" -> IdMode.EXACTLY; ">=" -> IdMode.INCLUDES; else -> IdMode.FITS })
    }
}

/** The box with its first `id` term replaced by [choice] (appended if there was none), or removed when null. */
fun writeId(query: String, choice: IdChoice?): String {
    val ts = tokens(query).toMutableList()
    val i = ts.indexOfFirst { ID.matches(it) }
    val term = choice?.let { "id${it.mode.op}${it.letters.lowercase()}" }
    when {
        i >= 0 && term != null -> ts[i] = term
        i >= 0 -> ts.removeAt(i)
        term != null -> ts += term
    }
    return ts.joinToString(" ")
}

/**
 * A chip tap. A colour letter is added or removed, and the C chip stands alone: it clears the
 * colours, and a colour clears it. The term keeps its own mode; [mode] is the switch's mode for a
 * new term. Null when nothing is left.
 */
fun toggleId(current: IdChoice?, letter: Char, mode: IdMode): IdChoice? {
    val m = current?.mode ?: mode
    if (letter == 'C') return if (current?.letters == "C") null else IdChoice("C", m)
    val have = current?.letters?.takeIf { it != "C" } ?: ""
    val next = if (letter in have) have.replace(letter.toString(), "") else "WUBRG".filter { it in have + letter }
    return next.takeIf { it.isNotEmpty() }?.let { IdChoice(it, m) }
}
