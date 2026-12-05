package io.lldab.ossuary.data

import io.lldab.ossuary.domain.CatalogAnswer
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CommandResult
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.PriceDay
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Snapshot
import java.io.IOException

/**
 * hearth failed: [code] is its HTTP status, or null when it could not be reached or
 * answered something unreadable. The message is hearth's own `{"error": …}` text.
 * [noAddress]: Settings has no usable address, so nothing was sent.
 */
class HearthException(val code: Int?, message: String, val noAddress: Boolean = false) : IOException(message) {
    /** The token was refused: fixable in Settings; nothing leaves the outbox meanwhile. */
    val unauthorized: Boolean get() = code == 401 || code == 403
}

/** The phone's only network peer (spec D3). Adapters: HttpHearth, and FakeHearth in tests. */
interface Hearth {
    suspend fun collection(): Snapshot
    suspend fun send(commands: List<Command>): List<CommandResult>
    suspend fun catalog(have: String?): CatalogAnswer
    suspend fun printings(name: String, lang: String): List<Printing>

    /** One Printing, or null when hearth has none at that set and number. */
    suspend fun printing(set: String, number: String): Printing?

    /** The last [days] days of one Card's EUR Price, oldest first. */
    suspend fun prices(scryfallId: String, finish: Finish, days: Int): List<PriceDay>
}
