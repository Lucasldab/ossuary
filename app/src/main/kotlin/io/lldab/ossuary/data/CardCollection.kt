package io.lldab.ossuary.data

import androidx.room.withTransaction
import io.lldab.ossuary.domain.Card
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.CommandResult
import io.lldab.ossuary.domain.Condition
import io.lldab.ossuary.domain.Finish
import io.lldab.ossuary.domain.Location
import io.lldab.ossuary.domain.NewCard
import io.lldab.ossuary.domain.OssuaryJson
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.Rates
import io.lldab.ossuary.domain.Snapshot
import io.lldab.ossuary.domain.Status
import io.lldab.ossuary.domain.cardUuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID

/** NO_ADDRESS: Settings has no usable address for hearth, so nothing is sent. */
enum class HearthStatus { UNKNOWN, OK, UNREACHABLE, UNAUTHORIZED, NO_ADDRESS }

data class Refusal(val id: String, val card: String?, val summary: String, val reason: String, val at: String)

data class CollectionState(
    /** Every Card, Gone ones included (for history). */
    val cards: List<Card> = emptyList(),
    val locations: List<Location> = emptyList(),
    val rates: Rates? = null,
    /** Where new Cards go: the one chosen on Scan, else hearth's scan Location. */
    val defaultLocation: String? = null,
    /** Commands not yet accepted by hearth. */
    val waiting: Int = 0,
    val refusals: List<Refusal> = emptyList(),
    val hearth: HearthStatus = HearthStatus.UNKNOWN,
) {
    val owned: List<Card> get() = cards.filter { it.goneAt == null }
    fun card(uuid: String): Card? = cards.find { it.uuid == uuid }
    fun locationName(uuid: String?): String? = locations.find { it.uuid == uuid }?.name
}

/** For a scanned Card name: the Suggested printing when hearth's agrees with the name, else the default Printing. Both null offline. */
data class Lookup(val suggested: Printing?, val default: Printing?)

/** A Card about to be added. Confirmed only with a Printing someone chose (D7). */
data class CardDraft(
    val name: String,
    val printing: Printing?,
    val status: Status,
    val finish: Finish,
    val condition: Condition,
    val lang: String,
    val location: String,
    val suggestedSet: String? = null,
    val suggestedNumber: String? = null,
) {
    init {
        require(status != Status.CONFIRMED || printing != null) { "a Confirmed Card needs a Printing" }
        require(status != Status.UNIDENTIFIED) { "the phone always knows the Card name" }
    }

    fun toNewCard(uuid: String) = NewCard(
        uuid = uuid, name = printing?.name ?: name, status = status, finish = finish, condition = condition,
        lang = lang, location = location, scryfallId = printing?.scryfallId,
        set = printing?.set ?: suggestedSet, number = printing?.number ?: suggestedNumber.takeIf { suggestedSet != null },
    )
}

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")

/** Local time to the second, the format hearth uses. */
fun localNow(): String = LocalDateTime.now().format(STAMP)

/**
 * The Collection module (spec "Modules"): every change becomes a command with its own
 * id in the outbox, shown at once through [overlay], and sent to hearth by [sync], which
 * hearth applies at most once (D6). [onChange] is called after every new command; the
 * app schedules a sync with it.
 */
class CardCollection(
    private val db: OssuaryDb,
    private val hearth: Hearth,
    private val catalogFile: File,
    private val onChange: () -> Unit = {},
    private val clock: () -> String = ::localNow,
    private val newId: () -> String = { UUID.randomUUID().toString() },
) {
    private val dao = db.dao()
    private val syncing = Mutex()
    private val status = MutableStateFlow(HearthStatus.UNKNOWN)

    val state: Flow<CollectionState> = combine(
        dao.snapshot(), dao.outbox(), dao.refusals(), dao.watch(DEFAULT_LOCATION), status,
    ) { snapJson, outbox, refusals, chosen, hearthStatus ->
        val snapshot = snapJson?.let { OssuaryJson.decodeFromString(Snapshot.serializer(), it) } ?: Snapshot()
        val view = overlay(snapshot, outbox.map { it.pending() })
        CollectionState(
            cards = view.cards,
            locations = view.locations,
            rates = snapshot.rates,
            defaultLocation = chosen?.takeIf { c -> view.locations.any { it.uuid == c } }
                ?: snapshot.scanLocation ?: view.locations.firstOrNull()?.uuid,
            waiting = outbox.count { !it.sent },
            refusals = refusals.map { Refusal(it.id, it.card, it.summary, it.reason, it.at) },
            hearth = hearthStatus,
        )
    }

    val catalogVersion: Flow<String?> = dao.watch(CATALOG_VERSION)

    /** Adds [quantity] Cards; returns their new uuids. */
    suspend fun add(draft: CardDraft, quantity: Int): List<String> {
        require(quantity >= 1) { "quantity must be at least 1" }
        val uuids = List(quantity) { newId() }
        val label = draft.printing?.let { "${draft.name} (${it.set.uppercase()} #${it.number})" } ?: draft.name
        enqueue(uuids.map { Command.Add(newId(), draft.toNewCard(it)) }, draft.printing, "Add ${quantity}× $label")
        return uuids
    }

    suspend fun confirm(card: String, printing: Printing) =
        enqueue(listOf(Command.Confirm(newId(), card, printing.scryfallId)), printing,
            "Confirm ${nameOf(card)} as ${printing.set.uppercase()} #${printing.number}")

    /**
     * The new Finish's Price needs the Printing: asked of hearth after the change is in the
     * outbox (a caller that goes away meanwhile loses only the price), or none until the next snapshot.
     */
    suspend fun setFinish(card: String, finish: Finish) {
        val command = Command.SetFinish(newId(), card, finish)
        enqueue(listOf(command), null, "${nameOf(card)}: ${finish.label}")
        val c = current().card(card) ?: return
        if (c.set == null || c.number == null) return
        val hint = withTimeoutOrNull(HINT_WAIT_MS) { quietly { hearth.printing(c.set, c.number) } } ?: return
        dao.setHint(command.id, OssuaryJson.encodeToString(Printing.serializer(), hint))
    }

    suspend fun setCondition(card: String, condition: Condition) =
        enqueue(listOf(Command.SetCondition(newId(), card, condition)), null, "${nameOf(card)}: $condition")

    suspend fun move(card: String, location: String) =
        enqueue(listOf(Command.Move(newId(), card, location)), null,
            "Move ${nameOf(card)} to ${current().locationName(location) ?: "another Location"}")

    suspend fun markGone(card: String) = enqueue(listOf(Command.Gone(newId(), card)), null, "${nameOf(card)}: Gone")

    suspend fun discard(card: String) = enqueue(listOf(Command.Discard(newId(), card)), null, "Discard ${nameOf(card)}")

    /**
     * A new Location; returns its uuid. A Location with the same name (case and surrounding
     * spaces aside) is that Location: hearth refuses a second one, and every Card added to it.
     */
    suspend fun addLocation(name: String): String {
        val clean = name.trim()
        current().locations.find { it.name.trim().equals(clean, ignoreCase = true) }?.let { return it.uuid }
        val uuid = newId()
        enqueue(listOf(Command.AddLocation(newId(), Location(uuid, clean))), null, "New Location $clean")
        return uuid
    }

    suspend fun setDefaultLocation(uuid: String) = dao.put(KvRow(DEFAULT_LOCATION, uuid))

    suspend fun dismissRefusal(id: String) = dao.dismiss(id)

    suspend fun lookup(name: String, set: String?, number: String?, lang: String?): Lookup = try {
        val read = if (set != null && number != null) hearth.printing(set, number)?.takeIf { it.hasFace(name) } else null
        val all = if (read == null) hearth.printings(name, lang ?: "en") else emptyList()
        // set unread or misread: the number counts when exactly one Printing of the name has it
        val suggested = read ?: number?.let { n -> all.filter { it.number.equals(n, ignoreCase = true) }.singleOrNull() }
        Lookup(suggested, suggested ?: all.firstOrNull())
    } catch (e: IOException) {
        Lookup(null, null)
    }

    /** Every Printing of a Card name (throws HearthException when hearth is unreachable). */
    suspend fun printings(name: String, lang: String): List<Printing> = hearth.printings(name, lang)

    /** The name list from the last sync, empty before the first one. */
    suspend fun names(): List<String> = withContext(Dispatchers.IO) {
        if (catalogFile.exists()) catalogFile.readLines().filter { it.isNotBlank() } else emptyList()
    }

    /** Send the outbox, then store hearth's snapshot and name list. Never throws. */
    suspend fun sync(): HearthStatus = syncing.withLock {
        val result = try {
            flush()
            pull()
            try {
                refreshCatalog()
            } catch (e: IOException) {
                // the name list is a convenience: keep the old one, hearth did answer
            }
            HearthStatus.OK
        } catch (e: HearthException) {
            when {
                e.noAddress -> HearthStatus.NO_ADDRESS
                e.unauthorized -> HearthStatus.UNAUTHORIZED
                else -> HearthStatus.UNREACHABLE
            }
        } catch (e: IOException) {
            HearthStatus.UNREACHABLE
        }
        status.value = result
        result
    }

    private suspend fun flush() {
        while (true) {
            val head = dao.unsent(BATCH)
            if (head.isEmpty()) return
            val answers = sendOrSplit(head)
            val accepted = mutableListOf<String>()
            val refused = mutableListOf<RefusalRow>()
            var stop = false
            for (row in head) {
                val a = answers[row.id]
                when (a?.status) {
                    "applied", "duplicate" -> accepted += row.id
                    "refused" -> if (a.reason?.startsWith("internal error") == true) stop = true   // hearth recorded nothing: resendable
                    else refused += RefusalRow(row.id, row.command().cardUuid, row.summary, a.reason ?: "refused", clock())
                    else -> stop = true      // "retry" or no answer: keep it and everything after it
                }
                if (stop) break
            }
            db.withTransaction {
                refused.forEach { dao.refuse(it) }
                if (refused.isNotEmpty()) dao.delete(refused.map { it.id })
                if (accepted.isNotEmpty()) dao.markSent(accepted)
            }
            if (stop) return
        }
    }

    /** Ruling 6: a batch hearth calls malformed (400/413) is sent one command at a time. */
    private suspend fun sendOrSplit(rows: List<OutboxRow>): Map<String, CommandResult> = try {
        hearth.send(rows.map { it.command() }).mapNotNull { r -> r.id?.let { it to r } }.toMap()
    } catch (e: HearthException) {
        if (e.code != 400 && e.code != 413) throw e
        if (rows.size == 1) {
            mapOf(rows[0].id to CommandResult(rows[0].id, "refused", e.message ?: "HTTP ${e.code}"))
        } else {
            rows.flatMap { sendOrSplit(listOf(it)).entries }.associate { it.key to it.value }
        }
    }

    private suspend fun pull() {
        val snapshot = hearth.collection()
        db.withTransaction {
            dao.putSnapshot(SnapshotRow(json = OssuaryJson.encodeToString(Snapshot.serializer(), snapshot)))
            dao.deleteSent()
        }
    }

    private suspend fun refreshCatalog() {
        val have = dao.get(CATALOG_VERSION)?.takeIf { catalogFile.exists() }
        val answer = hearth.catalog(have)
        val names = answer.names ?: return
        withContext(Dispatchers.IO) {
            val tmp = File(catalogFile.path + ".tmp")
            tmp.writeText(names.joinToString("\n"))
            if (!tmp.renameTo(catalogFile)) throw IOException("could not store the name list")
        }
        dao.put(KvRow(CATALOG_VERSION, answer.version))
    }

    private suspend fun enqueue(commands: List<Command>, hint: Printing?, summary: String) {
        val at = clock()
        dao.enqueue(commands.map { OutboxRow.of(it, hint, summary, at) })
        onChange()
    }

    private suspend fun current(): CollectionState = state.first()

    private suspend fun nameOf(card: String): String = current().card(card)?.name ?: "Unidentified Card"

    private suspend fun <T> quietly(block: suspend () -> T?): T? = try {
        block()
    } catch (e: IOException) {
        null
    }

    companion object {
        const val BATCH = 50
        const val HINT_WAIT_MS = 2_000L
        const val DEFAULT_LOCATION = "default_location"
        const val CATALOG_VERSION = "catalog_version"
    }
}
