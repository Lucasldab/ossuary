package io.lldab.ossuary.data

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import io.lldab.ossuary.domain.Command
import io.lldab.ossuary.domain.OssuaryJson
import io.lldab.ossuary.domain.Printing
import io.lldab.ossuary.domain.TradeDraft
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

/** hearth's latest /api/collection answer, as it came (one row). */
@Entity(tableName = "snapshot")
data class SnapshotRow(@PrimaryKey val id: Int = 0, val json: String)

/**
 * One command in the outbox, in the order it was made. `sent` = hearth applied it but no
 * snapshot since shows it; the row goes when the next snapshot is stored (ruling 5).
 */
@Entity(tableName = "outbox", indices = [Index(value = ["id"], unique = true)])
data class OutboxRow(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val id: String,
    val json: String,
    val hint: String?,
    val hints: String? = null,
    val summary: String,
    val at: String,
    val sent: Boolean = false,
) {
    fun command(): Command = OssuaryJson.decodeFromString(Command.serializer(), json)

    fun pending(): Pending = Pending(
        command(),
        hint?.let { OssuaryJson.decodeFromString(Printing.serializer(), it) },
        at,
        hints?.let { OssuaryJson.decodeFromString(HINTS, it) } ?: emptyMap(),
    )

    companion object {
        fun of(command: Command, hint: Printing?, summary: String, at: String, hints: Map<String, Printing> = emptyMap()) = OutboxRow(
            id = command.id,
            json = OssuaryJson.encodeToString(Command.serializer(), command),
            hint = hint?.let { OssuaryJson.encodeToString(Printing.serializer(), it) },
            hints = hints.takeIf { it.isNotEmpty() }?.let { OssuaryJson.encodeToString(HINTS, it) },
            summary = summary,
            at = at,
        )
    }
}

/** Each new Card's Printing, by Card uuid, for a command adding several different Cards (a Trade's Get side). */
private val HINTS = MapSerializer(String.serializer(), Printing.serializer())

/** A command hearth refused, listed in Review with hearth's reason until dismissed. */
@Entity(tableName = "refusals")
data class RefusalRow(@PrimaryKey val id: String, val card: String?, val summary: String, val reason: String, val at: String)

@Entity(tableName = "kv")
data class KvRow(@PrimaryKey val key: String, val value: String)

/** A Trade being put together (TradeDraft): only on this phone; Complete turns it into one command. */
@Entity(tableName = "trade_drafts")
data class TradeDraftRow(@PrimaryKey val uuid: String, val json: String) {
    fun draft(): TradeDraft = OssuaryJson.decodeFromString(TradeDraft.serializer(), json)

    companion object {
        fun of(d: TradeDraft) = TradeDraftRow(d.uuid, OssuaryJson.encodeToString(TradeDraft.serializer(), d))
    }
}

@Dao
interface StoreDao {
    @Query("SELECT json FROM snapshot WHERE id = 0")
    fun snapshot(): Flow<String?>

    @Upsert
    suspend fun putSnapshot(row: SnapshotRow)

    @Query("SELECT * FROM outbox ORDER BY seq")
    fun outbox(): Flow<List<OutboxRow>>

    @Query("SELECT * FROM outbox WHERE sent = 0 ORDER BY seq LIMIT :n")
    suspend fun unsent(n: Int): List<OutboxRow>

    @Insert
    suspend fun enqueue(rows: List<OutboxRow>)

    /** The ids of every command still in the outbox. */
    @Query("SELECT id FROM outbox")
    suspend fun outboxIds(): List<String>

    /** The Printing a command's Price is shown from, when it arrives after the command. */
    @Query("UPDATE outbox SET hint = :hint WHERE id = :id")
    suspend fun setHint(id: String, hint: String)

    @Query("UPDATE outbox SET sent = 1 WHERE id IN (:ids)")
    suspend fun markSent(ids: List<String>)

    @Query("DELETE FROM outbox WHERE id IN (:ids)")
    suspend fun delete(ids: List<String>)

    @Query("DELETE FROM outbox WHERE sent = 1")
    suspend fun deleteSent()

    @Query("SELECT * FROM refusals ORDER BY at, id")
    fun refusals(): Flow<List<RefusalRow>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun refuse(row: RefusalRow)

    @Query("DELETE FROM refusals WHERE id = :id")
    suspend fun dismiss(id: String)

    @Query("SELECT value FROM kv WHERE `key` = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM kv WHERE `key` = :key")
    fun watch(key: String): Flow<String?>

    @Upsert
    suspend fun put(row: KvRow)

    @Query("SELECT * FROM trade_drafts")
    fun tradeDrafts(): Flow<List<TradeDraftRow>>

    @Query("SELECT * FROM trade_drafts")
    suspend fun allTradeDrafts(): List<TradeDraftRow>

    @Query("SELECT * FROM trade_drafts WHERE uuid = :uuid")
    suspend fun tradeDraft(uuid: String): TradeDraftRow?

    @Upsert
    suspend fun putTradeDraft(row: TradeDraftRow)

    @Query("DELETE FROM trade_drafts WHERE uuid IN (:uuids)")
    suspend fun deleteTradeDrafts(uuids: List<String>)
}

@Database(
    entities = [SnapshotRow::class, OutboxRow::class, RefusalRow::class, KvRow::class, TradeDraftRow::class],
    version = 2,
    exportSchema = true,
    autoMigrations = [AutoMigration(from = 1, to = 2)],   // v0.2: trade_drafts, outbox.hints
)
abstract class OssuaryDb : RoomDatabase() {
    abstract fun dao(): StoreDao

    companion object {
        fun open(context: Context): OssuaryDb =
            Room.databaseBuilder(context.applicationContext, OssuaryDb::class.java, "ossuary.db").build()
    }
}
