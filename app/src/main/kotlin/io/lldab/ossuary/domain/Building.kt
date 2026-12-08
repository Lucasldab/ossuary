package io.lldab.ossuary.domain

/** One wanted name of a Deck being built (spec "Building a Deck (v0.7)"); [side]: a sideboard line. */
data class BuildLine(
    val name: String, val side: Boolean, val wanted: Int, val built: Int,
    /** Owned copies in Locations that are no Deck's box, fullest first; kept-out copies are not counted here or in [inDecks]. */
    val elsewhere: List<Place>,
    /** Owned copies in other Decks' boxes: [Place.location] the box, [Place.name] the Deck's name. */
    val inDecks: List<Place>,
    val priceEur: Double?, val image: String?, val finish: Finish?,
) {
    val toMove: Int get() = wanted - built
    val missing: Int get() = maxOf(0, toMove - elsewhere.sumOf { it.count } - inDecks.sumOf { it.count })
}

data class Build(val box: String, val lines: List<BuildLine>, val out: List<Card>) {
    val mainWanted: Int get() = lines.filter { !it.side }.sumOf { it.wanted }
    val mainBuilt: Int get() = lines.filter { !it.side }.sumOf { it.built }
    val sideWanted: Int get() = lines.filter { it.side }.sumOf { it.wanted }
    val sideBuilt: Int get() = lines.filter { it.side }.sumOf { it.built }
    private val main: List<BuildLine> get() = lines.filter { !it.side }
    /** Main Cards owned but not in the box (other Locations and other Decks' boxes): header `N elsewhere`. */
    val elsewhere: Int get() = main.sumOf { it.toMove - it.missing }
    /** Main Cards not owned: header `N missing`. built + elsewhere + missing = mainWanted. */
    val missing: Int get() = main.sumOf { it.missing }
    /** Cards `build all ›` would move (every line, sideboard too): what each still needs, from Locations that are no box. */
    val movable: Int get() = lines.sumOf { minOf(it.toMove, it.elsewhere.sumOf { p -> p.count }) }
}

fun boxes(decks: List<Deck>): Set<String> = decks.mapNotNull { it.location }.toSet()

private fun live(cards: List<Card>) = cards.filter { it.goneAt == null && it.name != null }

/** Live Cards a Deck may use: a kept-out copy is never counted outside a box nor moved into one. */
private fun usable(cards: List<Card>) = live(cards).filter { !it.keepOut }

/** The order Decks take copies in. */
internal val cheapestFirst = compareBy<Card> { it.priceEur == null }.thenBy { it.priceEur ?: 0.0 }.thenBy { it.uuid }

/** Every owned copy of [name], kept-out ones too, in the order Decks take them. */
fun copies(name: String, cards: List<Card>): List<Card> =
    live(cards).filter { nameKey(it.name!!) == nameKey(name) }.sortedWith(cheapestFirst)

fun build(deck: Deck, decks: List<Deck>, cards: List<Card>, locationName: (String) -> String?): Build? {
    val box = deck.location ?: return null
    val boxOwners = decks.filter { it.uuid != deck.uuid && it.location != null && it.location != box }.associate { it.location!! to it.name }
    val allBoxes = boxes(decks) + box
    val byKey = live(cards).groupBy { nameKey(it.name!!) }
    val counted = { key: String -> deck.basicLands || key !in BASIC_LANDS }
    // wanted per (key, side), first-seen order, main lines before sideboard lines
    data class W(val name: String, val side: Boolean, var qty: Int, var price: Double?, var image: String?)
    val wants = LinkedHashMap<Pair<String, Boolean>, W>()
    for (side in listOf(false, true)) for (l in deck.cards) {
        if (!l.known || (l.board == Board.SIDEBOARD) != side) continue
        val key = nameKey(l.name)
        if (!counted(key)) continue
        val w = wants.getOrPut(key to side) { W(l.name, side, 0, null, null) }
        w.qty += l.quantity
        if (w.price == null) w.price = l.priceEur
        if (w.image == null) w.image = l.imageId
    }
    val usedInBox = HashMap<String, Int>()
    val claimed = HashMap<Pair<String, String>, Int>()
    val lines = wants.map { (k, w) ->
        val mine = byKey[k.first].orEmpty()
        // a kept-out copy already in the box is built all the same: it is physically there
        val inBox = mine.count { it.location == box }
        val built = minOf(w.qty, inBox - (usedInBox[k.first] ?: 0)).coerceAtLeast(0)
        usedInBox[k.first] = (usedInBox[k.first] ?: 0) + built
        var left = w.qty - built
        // Each copy outside the box is claimed by one line only: main lines first, later lines see what is left.
        fun claim(loc: String, cs: List<Card>, label: String): Place? {
            val n = minOf(left, cs.size - (claimed[k.first to loc] ?: 0))
            if (n <= 0) return null
            claimed[k.first to loc] = (claimed[k.first to loc] ?: 0) + n
            left -= n
            return Place(loc, label, n)
        }
        val usable = mine.filter { !it.keepOut }
        val elsewhere = usable.filter { it.location !in allBoxes }.groupBy { it.location }.entries
            .sortedWith(compareByDescending<Map.Entry<String, List<Card>>> { it.value.size }.thenBy { locationName(it.key) ?: "another Location" })
            .mapNotNull { (loc, cs) -> claim(loc, cs, locationName(loc) ?: "another Location") }
        val inDecks = usable.filter { it.location in boxOwners }.groupBy { it.location }.entries
            .sortedBy { boxOwners.getValue(it.key) }
            .mapNotNull { (loc, cs) -> claim(loc, cs, boxOwners.getValue(loc)) }
        val shown = mine.filter { !it.keepOut || it.location == box }.sortedWith(compareBy<Card> { it.location != box }.then(cheapestFirst))
        BuildLine(w.name, w.side, w.qty, built, elsewhere, inDecks, w.price,
            shown.firstNotNullOfOrNull { it.scryfallId } ?: w.image, lineFinish(shown.map { it.finish }))
    }
    // Decks sharing this box each want their own Cards: only what none of them wants is out.
    val wantedPerKey = HashMap<String, Int>()
    for (d in decks.filter { it.uuid != deck.uuid && it.location == box } + deck) for (l in d.cards) {
        if (!l.known) continue
        val key = nameKey(l.name)
        if (!d.basicLands && key in BASIC_LANDS) continue
        wantedPerKey[key] = (wantedPerKey[key] ?: 0) + l.quantity
    }
    val out = live(cards).filter { it.location == box && counted(nameKey(it.name!!)) }.groupBy { nameKey(it.name!!) }
        .flatMap { (key, cs) -> cs.sortedWith(cheapestFirst).drop(wantedPerKey[key] ?: 0) }
        .sortedWith(compareByDescending<Card> { it.priceEur ?: -1.0 }.thenBy { it.name })
    return Build(box, lines, out)
}

/** The cheapest copy of [name] outside every Deck's box, never a kept-out one. */
fun pickIn(name: String, cards: List<Card>, boxes: Set<String>): Card? =
    usable(cards).filter { nameKey(it.name!!) == nameKey(name) && it.location !in boxes }.minWithOrNull(cheapestFirst)

/** Every Card `build all ›` moves: per line what it still needs, cheapest first, never from a box nor kept out. */
fun pickAll(build: Build, cards: List<Card>, boxes: Set<String>): List<Card> {
    val taken = HashSet<String>()
    return build.lines.flatMap { line ->
        usable(cards).filter { nameKey(it.name!!) == nameKey(line.name) && it.location !in boxes && it.uuid !in taken }
            .sortedWith(cheapestFirst).take(line.toMove).onEach { taken += it.uuid }
    }
}

/** The cheapest copy of [name] in another Deck's [box], for `take from …?`; never a kept-out one. */
fun pickFrom(name: String, cards: List<Card>, box: String): Card? =
    usable(cards).filter { nameKey(it.name!!) == nameKey(name) && it.location == box }.minWithOrNull(cheapestFirst)

/**
 * Where `take out ›` sends [card]: where it came from while that Location exists and is no box; else the Scan
 * Location when it is no box; else the first Location by name that is no box; else null.
 */
fun returnTo(card: Card, locations: List<Location>, boxes: Set<String>, scanLocation: String?): String? =
    card.cameFrom?.takeIf { c -> c !in boxes && locations.any { it.uuid == c } }
        ?: scanLocation?.takeIf { it !in boxes }
        ?: locations.filter { it.uuid !in boxes }.minWithOrNull(compareBy<Location> { it.name }.thenBy { it.uuid })?.uuid
