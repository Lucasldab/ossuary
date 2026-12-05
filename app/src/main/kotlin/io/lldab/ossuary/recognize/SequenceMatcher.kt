package io.lldab.ossuary.recognize

/**
 * Python's difflib.SequenceMatcher for strings, with no junk: the ratio hearth's name
 * matcher (cardslib/ocr.py) is tuned on. difflib's autojunk only starts at 200
 * characters, longer than any card name, so it is left out.
 */
class SequenceMatcher(a: String = "", b: String = "") {
    private var a = ""
    private var b = ""
    private var b2j: Map<Char, IntArray> = emptyMap()
    private var bCount: Map<Char, Int>? = null

    init {
        setSeq1(a)
        setSeq2(b)
    }

    fun setSeq1(a: String) {
        this.a = a
    }

    fun setSeq2(b: String) {
        this.b = b
        val at = HashMap<Char, MutableList<Int>>()
        b.forEachIndexed { j, ch -> at.getOrPut(ch) { mutableListOf() }.add(j) }
        b2j = at.mapValues { it.value.toIntArray() }
        bCount = null
    }

    fun ratio(): Double = scaled(matches())

    /** An upper bound on ratio(): shared characters regardless of order. */
    fun quickRatio(): Double {
        val full = bCount ?: HashMap<Char, Int>().also { m ->
            for (ch in b) m[ch] = (m[ch] ?: 0) + 1
            bCount = m
        }
        val avail = HashMap<Char, Int>()
        var m = 0
        for (ch in a) {
            val n = avail[ch] ?: full[ch] ?: 0
            avail[ch] = n - 1
            if (n > 0) m++
        }
        return scaled(m)
    }

    /** An upper bound on quickRatio(): lengths only. */
    fun realQuickRatio(): Double = scaled(minOf(a.length, b.length))

    private fun scaled(matches: Int): Double {
        val length = a.length + b.length
        return if (length > 0) 2.0 * matches / length else 1.0
    }

    /** Total size of difflib's matching blocks: longest match, then recurse either side. */
    private fun matches(): Int {
        var total = 0
        val queue = ArrayDeque<IntArray>()
        queue.addLast(intArrayOf(0, a.length, 0, b.length))
        while (queue.isNotEmpty()) {
            val (alo, ahi, blo, bhi) = queue.removeLast()
            val (i, j, k) = longestMatch(alo, ahi, blo, bhi)
            if (k > 0) {
                total += k
                if (alo < i && blo < j) queue.addLast(intArrayOf(alo, i, blo, j))
                if (i + k < ahi && j + k < bhi) queue.addLast(intArrayOf(i + k, ahi, j + k, bhi))
            }
        }
        return total
    }

    private fun longestMatch(alo: Int, ahi: Int, blo: Int, bhi: Int): Triple<Int, Int, Int> {
        var besti = alo
        var bestj = blo
        var bestsize = 0
        var j2len = HashMap<Int, Int>()
        for (i in alo until ahi) {
            val next = HashMap<Int, Int>()
            for (j in b2j[a[i]] ?: NONE) {
                if (j < blo) continue
                if (j >= bhi) break
                val k = (j2len[j - 1] ?: 0) + 1
                next[j] = k
                if (k > bestsize) {
                    besti = i - k + 1
                    bestj = j - k + 1
                    bestsize = k
                }
            }
            j2len = next
        }
        // difflib extends the match over equal neighbours (junk-free here, as in Python).
        while (besti > alo && bestj > blo && a[besti - 1] == b[bestj - 1]) {
            besti--; bestj--; bestsize++
        }
        while (besti + bestsize < ahi && bestj + bestsize < bhi && a[besti + bestsize] == b[bestj + bestsize]) {
            bestsize++
        }
        return Triple(besti, bestj, bestsize)
    }

    private companion object {
        val NONE = IntArray(0)
    }
}

/** difflib.get_close_matches: the n best possibilities scoring at least cutoff, best first. */
fun closeMatches(word: String, possibilities: List<String>, n: Int = 3, cutoff: Double = 0.6): List<String> {
    require(n > 0) { "n must be > 0" }
    require(cutoff in 0.0..1.0) { "cutoff must be in [0, 1]" }
    val s = SequenceMatcher()
    s.setSeq2(word)
    val hits = ArrayList<Pair<Double, String>>()
    for (x in possibilities) {
        s.setSeq1(x)
        if (s.realQuickRatio() >= cutoff && s.quickRatio() >= cutoff) {
            val r = s.ratio()
            if (r >= cutoff) hits += r to x
        }
    }
    return hits.sortedWith(compareByDescending<Pair<Double, String>> { it.first }.thenByDescending { it.second })
        .take(n).map { it.second }
}
