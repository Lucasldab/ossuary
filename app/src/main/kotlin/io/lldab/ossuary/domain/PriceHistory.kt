package io.lldab.ossuary.domain

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** One day's Price in EUR, as hearth reports it (`["2026-12-05", 2.81]`). */
@Serializable
data class PriceDay(val date: String, val eur: Double)

enum class HistoryRange(val days: Int, val label: String) {
    D30(30, "30d"), D90(90, "90d"), Y1(365, "1y");

    fun next(): HistoryRange = values()[(ordinal + 1) % values().size]
}

private const val BLOCKS = "▁▂▃▄▅▆▇█"

/**
 * The history line of one Card: "30d ▁▂▃▃▄▅▆█ +2900%".
 *
 * - Never throws: a day whose date does not parse is skipped, and so is a day after [today].
 * - Keeps the days with `date > today - range.days` (30d = the last 30 calendar days, today included).
 *   Fewer than two left: null.
 * - Label: `range.label` when the first kept day is the first day of the range (`today - range.days + 1`),
 *   else `since <d MMM>` (English month, as [Money.day]).
 * - Blocks: with 8 or fewer days one block per day; with more, the days are split into 8 equal-as-possible
 *   consecutive buckets and each bucket's last Price is used. Level = round((v - min) / (max - min) * 7);
 *   all equal: every block is the middle one.
 * - Change = (last - first) / first * 100 rounded to a whole percent: `+N%`, `−N%` (U+2212), `+0%`.
 */
fun historyLine(days: List<PriceDay>, range: HistoryRange, today: LocalDate): String? {
    val firstOfRange = today.minusDays(range.days.toLong() - 1)
    val dated = days.mapNotNull { d -> runCatching { LocalDate.parse(d.date.take(10)) }.getOrNull()?.let { it to d } }
    val keptDated = dated.filter { it.first >= firstOfRange && it.first <= today }.sortedBy { it.first }
    val kept = keptDated.map { it.second }
    if (kept.size < 2) return null
    val label = if (keptDated.first().first == firstOfRange) range.label else "since ${Money.day(kept.first().date)}"
    val values = if (kept.size <= BLOCKS.length) kept.map { it.eur } else {
        val n = kept.size
        (1..BLOCKS.length).map { i -> kept[(n * i) / BLOCKS.length - 1].eur }
    }
    val lo = values.min()
    val hi = values.max()
    val blocks = values.joinToString("") { v ->
        val level = if (hi == lo) 3 else Math.round((v - lo) / (hi - lo) * 7).toInt()
        BLOCKS[level].toString()
    }
    val first = kept.first().eur
    val pct = if (first == 0.0) 0L else Math.round((kept.last().eur - first) / first * 100)
    val change = if (pct < 0) "−${-pct}%" else "+$pct%"
    return "$label $blocks $change"
}
