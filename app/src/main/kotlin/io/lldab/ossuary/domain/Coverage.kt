package io.lldab.ossuary.domain

/** Basic land names, lower case: taken as covered unless the Deck counts them. */
val BASIC_LANDS: Set<String> = setOf(
    "plains", "island", "swamp", "mountain", "forest", "wastes",
    "snow-covered plains", "snow-covered island", "snow-covered swamp", "snow-covered mountain",
    "snow-covered forest", "snow-covered wastes",
)

/** How coverage matches Card names: the front face, any case ("Delver of Secrets // …" → "delver of secrets"). */
fun nameKey(name: String): String = name.substringBefore(" // ").trim().lowercase()

/** Owned Cards of one Card name in one Location. */
data class Place(val location: String, val name: String, val count: Int)

/** A Card name the Collection has too few of; [priceEur] is hearth's cheapest EN non-foil Price. */
data class MissingRow(val name: String, val wanted: Int, val owned: Int, val priceEur: Double?, val image: String? = null) {
    val short: Int get() = wanted - owned
    val costEur: Double? get() = priceEur?.let { Math.round(it * short * 100) / 100.0 }
}

/**
 * A Card name the Collection has; [elsewhere]: the Deck names a Location and fewer of the Cards it counts are there.
 * [finish]: the line's mark, see [lineFinish].
 */
data class OwnedRow(
    val name: String, val wanted: Int, val owned: Int, val places: List<Place>, val elsewhere: Boolean, val image: String? = null,
    val finish: Finish? = null,
)

/** A Card name this Deck counts only with Cards other Decks want too: [wantedAll] by every Deck, [others] their names. */
data class SharedRow(
    val name: String, val wanted: Int, val owned: Int, val wantedAll: Int, val others: List<String>, val places: List<Place>,
    val image: String? = null, val finish: Finish? = null,
)

/** The mark of a line its owned Cards cover: foil if one of them is foil, else etched if one is etched, else none. */
fun lineFinish(finishes: List<Finish>): Finish? = when {
    Finish.FOIL in finishes -> Finish.FOIL
    Finish.ETCHED in finishes -> Finish.ETCHED
    else -> null
}

data class Coverage(
    /** Cards of the Deck the Collection covers (Shared ones included, uncounted basic lands too) … */
    val have: Int,
    /** … out of every Card the Deck lists, "not a Card name" lines left out. */
    val want: Int,
    val missing: List<MissingRow>,
    val owned: List<OwnedRow>,
    val shared: List<SharedRow>,
    val notCardNames: List<String>,
    val basicsNotCounted: Int,
) {
    /** Missing at the cheapest Prices; a name without a Price counts as zero. */
    val missingEur: Double get() = Math.round(missing.sumOf { it.costEur ?: 0.0 } * 100) / 100.0
    val missingUnpriced: Int get() = missing.count { it.priceEur == null }
}

private class Want(val name: String, var quantity: Int = 0, var price: Double? = null, var image: String? = null)

/** What [deck] wants per name key, every board together, known names only; basic lands only when [basics]. */
private fun wants(deck: Deck, basics: Boolean): Map<String, Want> {
    val out = LinkedHashMap<String, Want>()
    for (l in deck.cards) {
        if (!l.known) continue
        val key = nameKey(l.name)
        if (!basics && key in BASIC_LANDS) continue
        val w = out.getOrPut(key) { Want(l.name) }
        w.quantity += l.quantity
        if (w.price == null) w.price = l.priceEur
        if (w.image == null) w.image = l.imageId
    }
    return out
}

/**
 * Deck coverage (spec "Deck coverage (v0.4)"): owned Cards (not Gone, with a name) matched by
 * [nameKey]. Every Deck counts every owned Card; a name other Decks want too, owned fewer times
 * than all of them want together, is Shared here. [locationName] names a Location uuid.
 */
fun coverage(deck: Deck, decks: List<Deck>, cards: List<Card>, locationName: (String) -> String?): Coverage {
    // a kept-out copy is not owned for Decks, unless it already sits in this Deck's box
    val owned = cards.filter { it.goneAt == null && it.name != null && (!it.keepOut || (deck.location != null && it.location == deck.location)) }
        .sortedWith(compareBy<Card> { deck.location == null || it.location != deck.location }.then(cheapestFirst)).groupBy { nameKey(it.name!!) }
    val others = decks.filter { it.uuid != deck.uuid }.map { it.name to wants(it, it.basicLands) }
    val basics = if (deck.basicLands) 0 else wants(deck, basics = true).filterKeys { it in BASIC_LANDS }.values.sumOf { it.quantity }
    var have = basics
    var want = basics
    val missing = mutableListOf<MissingRow>()
    val ownedRows = mutableListOf<OwnedRow>()
    val shared = mutableListOf<SharedRow>()
    for ((key, w) in wants(deck, deck.basicLands)) {
        val mine = owned[key].orEmpty()
        val o = mine.size
        val image = mine.firstNotNullOfOrNull { it.scryfallId } ?: w.image
        val also = others.mapNotNull { (name, ws) -> ws[key]?.let { name to it.quantity } }
        val all = w.quantity + also.sumOf { it.second }
        want += w.quantity
        have += minOf(w.quantity, o)
        if (o < w.quantity) missing += MissingRow(w.name, w.quantity, o, w.price, image)
        if (o == 0) continue
        val placesOf = places(mine, deck.location, locationName)
        val finish = lineFinish(mine.map { it.finish })
        if (also.isNotEmpty() && o < all) {
            shared += SharedRow(w.name, w.quantity, o, all, also.map { it.first }, placesOf, image, finish)
        } else {
            val here = deck.location?.let { loc -> mine.count { it.location == loc } }
            ownedRows += OwnedRow(w.name, w.quantity, o, placesOf, elsewhere = here != null && here < minOf(w.quantity, o), image, finish)
        }
    }
    return Coverage(
        have, want,
        missing.sortedWith(compareBy<MissingRow> { it.costEur == null }.thenByDescending { it.costEur ?: 0.0 }.thenBy { it.name.lowercase() }),
        ownedRows.sortedWith(compareBy<OwnedRow> { it.elsewhere }.thenBy { it.name.lowercase() }),
        shared.sortedBy { it.name.lowercase() },
        deck.cards.filter { !it.known }.map { it.name }.distinct(),
        basics,
    )
}

/** Where [cards] are: the Deck's own Location first, then the fullest, then by name. */
private fun places(cards: List<Card>, first: String?, locationName: (String) -> String?): List<Place> =
    cards.groupingBy { it.location }.eachCount()
        .map { (loc, count) -> Place(loc, locationName(loc) ?: "another Location", count) }
        .sortedWith(compareBy<Place> { it.location != first }.thenByDescending { it.count }.thenBy { it.name.lowercase() })
