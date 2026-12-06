package io.lldab.ossuary.ui.collection

/**
 * The Collection's selected rows, by [Group.key]. A long-press drag runs from [anchor] to the finger over the
 * shown order; [before] is what was selected when it started, so dragging back gives those rows back unchanged.
 */
data class Selection(
    val keys: Set<String> = emptySet(),
    val anchor: Int? = null,
    val before: Set<String> = emptySet(),
) {
    val active: Boolean get() = keys.isNotEmpty()

    fun toggle(key: String): Selection = copy(keys = if (key in keys) keys - key else keys + key)

    fun dragStart(order: List<String>, index: Int): Selection {
        val i = index.coerceIn(order.indices)
        return Selection(keys + order[i], i, keys)
    }

    fun dragTo(order: List<String>, index: Int): Selection {
        val from = anchor ?: return this
        if (order.isEmpty()) return this
        val i = index.coerceIn(order.indices)
        return copy(keys = before + order.subList(minOf(from, i), maxOf(from, i) + 1))
    }

    fun dragEnd(): Selection = copy(anchor = null, before = emptySet())

    /** Only the keys still shown: a row that changed group (or left) is not moved unseen. */
    fun retain(shown: Collection<String>): Selection = copy(keys = keys.intersect(shown.toSet()))

    fun clear(): Selection = Selection()
}
