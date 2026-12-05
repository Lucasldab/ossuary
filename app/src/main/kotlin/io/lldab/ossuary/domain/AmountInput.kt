package io.lldab.ossuary.domain

private const val UNIT = """€|r\$|kr|sek|eur|brl"""
private const val NUMBER = """\d{1,6}(?:[.,]\d{1,2})?"""
private val AMOUNT = Regex("""(?:($UNIT)\s*)?($NUMBER)\s*($UNIT)?""", RegexOption.IGNORE_CASE)
private val LOT = Regex("""(.*?)[\s,;:]*((?:(?:$UNIT)\s*)?$NUMBER\s*(?:$UNIT)?)""", RegexOption.IGNORE_CASE)

/**
 * An amount as typed in a Paid, sold-for or Lot field: "25", "25 kr", "€6.50", "6,50 €", "R$ 40", "40 brl".
 * A bare number is kr (the phone is in Sweden). Null for anything else, a sign, or two units.
 */
fun parseAmount(text: String): Typed? {
    val m = AMOUNT.matchEntire(text.trim()) ?: return null
    val (before, number, after) = m.destructured
    if (before.isNotEmpty() && after.isNotEmpty()) return null
    val currency = when ((before + after).lowercase()) {
        "", "kr", "sek" -> Currency.SEK
        "€", "eur" -> Currency.EUR
        "r$", "brl" -> Currency.BRL
        else -> return null
    }
    return Typed(number.replace(',', '.').toDouble(), currency)
}

/** The Lot line: "1 Play Booster, 65 kr" → ("1 Play Booster", 65 kr); "65 kr" → ("Lot", 65 kr). Null without an amount at the end. */
fun parseLot(text: String): Pair<String, Typed>? {
    val m = LOT.matchEntire(text.trim()) ?: return null
    val amount = parseAmount(m.groupValues[2]) ?: return null
    return m.groupValues[1].trim().ifEmpty { "Lot" } to amount
}
