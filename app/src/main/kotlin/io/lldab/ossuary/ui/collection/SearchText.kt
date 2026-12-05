package io.lldab.ossuary.ui.collection

import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Search
import io.lldab.ossuary.domain.colourLetters

/** The line under the search box for tokens it ignored; null when it understood everything. */
fun unknownText(search: Search): String? =
    search.unknown.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "not a search term: ")

/** Owned Cards in [location] (null: all) that have a Printing but no Colour identity from hearth yet. */
fun waitingForColours(cards: List<Card>, location: String?): Int = cards.count {
    it.goneAt == null && (location == null || it.location == location) && it.scryfallId != null && it.colorIdentity == null
}

/** The search "Fits this commander" opens: `id<=` the Card's Colour identity; null for a Card that cannot be one. */
fun fitsQuery(card: Card): String? =
    if (!card.commander) null else card.colorIdentity?.let { "id<=" + colourLetters(it.joinToString("")).lowercase() }
