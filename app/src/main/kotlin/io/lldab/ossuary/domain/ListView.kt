package io.lldab.ossuary.domain

/** How a list shows Card art: not at all, a small picture in each row, or a grid of pictures. */
enum class ListView(val label: String) {
    OFF("off"), ROWS("rows"), GRID("grid");

    /** What the chip and its menu say; [label] is what is stored. */
    val shown: String get() = if (this == OFF) "list" else label

    companion object {
        /** Unknown or missing: [OFF]. */
        fun parse(s: String?): ListView = values().firstOrNull { it.label == s } ?: OFF
    }
}

/** The lists with their own view setting; [key] is the DataStore key. */
enum class ListKind(val key: String) {
    COLLECTION("view_collection"), DECKS("view_decks"), TRADES("view_trades"),
}
