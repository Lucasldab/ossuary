package io.lldab.ossuary.domain

import kotlinx.serialization.Serializable
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException

/** One line of a Pick list: [quantity] Cards of a Printing in one Finish, condition and language. */
data class PickEntry(val quantity: Int, val set: String, val number: String, val finish: Finish, val condition: Condition, val lang: String) {
    private fun samePrinting(c: Card) = c.set.equals(set, ignoreCase = true) && c.number.equals(number, ignoreCase = true) &&
        c.finish == finish && c.lang.equals(lang, ignoreCase = true)

    fun matches(c: Card): Boolean = samePrinting(c) && c.condition == condition
    fun matchesButCondition(c: Card): Boolean = samePrinting(c) && c.condition != condition

    /** "2× Overlord · DSK #407 · foil · NM". */
    fun text(quantity: Int, name: String?): String = (if (quantity > 1) "$quantity× " else "") + listOfNotNull(
        name, "${set.uppercase()} #$number", finish.takeIf { it != Finish.NONFOIL }?.label, condition.name, lang.uppercase().takeIf { lang != "en" },
    ).joinToString(" · ")
}

/** Copies a Pick list asked for that could not join the Give side; [offer]: free copies that differ only in condition. */
@Serializable
data class LeftOut(val text: String, val why: String, val offer: List<String> = emptyList())

/** What a Pick list comes to in this Collection: Cards for the Give side, their SEK total, and what was left out. */
data class Picked(val give: List<String>, val sek: Long, val left: List<LeftOut>)

/**
 * The Cards a visitor picked on the public page, from its QR code or link: `#L1/<SEK total>/<entry>/…`, each entry
 * `quantity.SET.NUMBER.finish.condition.LANG`. Anyone can make one, so it only ever names Cards: Prices come from
 * the Collection, and anything but the exact format is no list (null), never a part of one.
 */
data class PickList(val saidSek: Long, val entries: List<PickEntry>) {
    /** [taken]: Cards on a Trade's Give side already. */
    fun pick(cards: List<Card>, locations: List<Location>, decks: List<Deck>, taken: Set<String>, rates: Rates?): Picked {
        val inDecks = deckLocations(locations, decks)
        fun why(c: Card) = whyNotFree(c, inDecks, taken)
        val give = LinkedHashSet<String>()
        val short = mutableListOf<Pair<PickEntry, Int>>()
        for (e in entries) {
            val free = cards.filter { e.matches(it) && why(it) == null && it.uuid !in give }.take(e.quantity)
            give += free.map { it.uuid }
            if (free.size < e.quantity) short += e to e.quantity - free.size
        }
        // after every entry has its Cards: a copy is offered once, and never one the list already takes
        val offered = mutableSetOf<String>()
        val left = short.map { (e, missing) ->
            val offer = cards.filter { e.matchesButCondition(it) && why(it) == null && it.uuid !in give && it.uuid !in offered }
                .take(missing).map { it.uuid }
            offered += offer
            val alike = cards.filter { e.matches(it) }
            val reasons = alike.filter { it.uuid !in give }.mapNotNull(::why)
            // "gone" says least: a copy still here explains more
            val why = reasons.firstOrNull { it != "gone" } ?: reasons.firstOrNull()
                ?: if (alike.isEmpty()) "not in the Collection" else "no more copies"
            val name = alike.firstOrNull()?.name ?: offer.firstOrNull()?.let { id -> cards.first { it.uuid == id }.name }
            LeftOut(e.text(missing, name), why, offer)
        }
        val byId = cards.associateBy { it.uuid }
        return Picked(give.toList(), give.sumOf { byId.getValue(it).pageSek(rates) }, left)
    }

    companion object {
        private const val MAX_TEXT = 20_000
        private const val MAX_ENTRIES = 500
        private val FINISHES = mapOf("N" to Finish.NONFOIL, "F" to Finish.FOIL, "E" to Finish.ETCHED)
        private val LIST = Regex("""#L1/([0-9]{1,7})/([A-Z0-9%./*-]+)""", RegexOption.IGNORE_CASE)
        private val ENTRY = Regex(
            """([1-9][0-9]?)\.([A-Z0-9]{2,6})\.((?:[A-Z0-9*-]|%[0-9A-F]{2}){1,40})\.([NFE])\.(NM|LP|MP|HP|DMG)\.([A-Z]{2,3})""",
            RegexOption.IGNORE_CASE,
        )

        /** The first list in [text] (a QR code, or a message with the link in it), or null. */
        fun parse(text: String): PickList? {
            if (text.length > MAX_TEXT) return null
            val m = LIST.find(text) ?: return null
            // what follows must be the end of the link, not a character the format does not know
            val next = text.getOrNull(m.range.last + 1)
            if (next != null && !next.isWhitespace() && next !in ")],;!?\"'>") return null
            val parts = m.groupValues[2].removeSuffix(".").split("/")   // a sentence's full stop
            if (parts.size > MAX_ENTRIES) return null
            return PickList(m.groupValues[1].toLong(), parts.map { entry(it) ?: return null })
        }

        private fun entry(s: String): PickEntry? {
            val m = ENTRY.matchEntire(s) ?: return null
            val (qty, set, number, finish, condition, lang) = m.destructured
            return PickEntry(qty.toInt(), set.lowercase(), decode(number) ?: return null, FINISHES.getValue(finish.uppercase()),
                Condition.valueOf(condition.uppercase()), lang.lowercase())
        }

        /** Percent-encoded UTF-8; null when it is not, or holds a control character. */
        private fun decode(s: String): String? {
            val bytes = ByteBuffer.allocate(s.length)
            var i = 0
            while (i < s.length) {
                if (s[i] == '%') {
                    bytes.put(s.substring(i + 1, i + 3).toInt(16).toByte())
                    i += 3
                } else bytes.put(s[i++].code.toByte())
            }
            bytes.flip()
            val text = try {
                Charsets.UTF_8.newDecoder().decode(bytes).toString()
            } catch (e: CharacterCodingException) {
                return null
            }
            return text.takeIf { t -> t.none { it.isISOControl() } }
        }
    }
}

/** Locations whose Cards the public page leaves out: Decks' boxes, and any other "Deck: …". */
fun deckLocations(locations: List<Location>, decks: List<Deck>): Set<String> =
    boxes(decks) + locations.filter { it.name.startsWith("Deck:", ignoreCase = true) }.map { it.uuid }

/** Why a Pick list cannot have [c], or null when it can; [taken]: Cards on a Give side. */
fun whyNotFree(c: Card, inDecks: Set<String>, taken: Set<String>): String? = when {
    c.goneAt != null -> "gone"
    c.uuid in taken -> "in another Trade"
    c.location in inDecks -> "in a Deck"
    c.status != Status.CONFIRMED -> "not Confirmed"
    else -> null
}

/** A Card's Price in whole SEK as the public page rounds it (publish.py): halves to even, never below 1 kr; 0 without a Price or rates. */
fun Card.pageSek(rates: Rates?): Long {
    val eur = priceEur ?: return 0
    return if (rates == null) 0 else maxOf(1L, Math.rint(eur * rates.sek).toLong())
}
