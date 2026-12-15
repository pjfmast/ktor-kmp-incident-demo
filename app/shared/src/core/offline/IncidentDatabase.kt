package incident.client.core.offline

import androidx.room3.ConstructedBy
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.RoomDatabase
import androidx.room3.RoomDatabaseConstructor
import androidx.room3.Upsert
import kotlinx.coroutines.flow.Flow

/**
 * The local copy of the data on this device (Room 3 on SQLite), so the app also works offline.
 * The server stays the source of truth: this database holds what was last loaded from it, plus
 * the changes made offline that still have to be sent ([PendingOperationEntity]).
 *
 * Opened per platform in the platform module: an app file on Android, a file in the user's home
 * folder on desktop, the browser's Origin Private File System on the web (see sqlite-worker.js).
 */
@Database(
    entities = [
        IncidentEntity::class,
        PendingOperationEntity::class,
        PendingPhotoEntity::class,
        SyncNoticeEntity::class,
        CachedUserEntity::class
    ],
    version = 1,
    exportSchema = false
)
@ConstructedBy(IncidentDatabaseConstructor::class)
abstract class IncidentDatabase : RoomDatabase() {
    abstract fun incidentDao(): IncidentDao
    abstract fun outboxDao(): OutboxDao
    abstract fun noticeDao(): SyncNoticeDao
    abstract fun userDao(): CachedUserDao
}

// The Room compiler generates the actual implementations
@Suppress("KotlinNoActualForExpect")
expect object IncidentDatabaseConstructor : RoomDatabaseConstructor<IncidentDatabase> {
    override fun initialize(): IncidentDatabase
}

const val LOCAL_DATABASE_NAME = "incidents.db"

/**
 * An incident as last known on this device: [json] is the IncidentResponse, with the local
 * (not yet synchronised) changes applied. Offline-created incidents have a negative [id] until
 * the server assigned one.
 */
@Entity(tableName = "incidents")
data class IncidentEntity(
    @PrimaryKey val id: Long,
    val json: String,
    // ISO timestamp, for sorting newest first
    val createdAt: String,
    // part of the user's own list ("my incidents")
    val mine: Boolean,
    // updatedAt as the server had it; the base for detecting conflicting offline changes
    val serverUpdatedAt: String?,
    // has changes that are not on the server yet
    val pending: Boolean = false,
    // deleted offline; hidden, removed once the server deleted it too
    val deleted: Boolean = false
)

/** A change made offline, waiting to be sent to the server, in order of [opId]. */
@Entity(tableName = "pending_operations")
data class PendingOperationEntity(
    @PrimaryKey(autoGenerate = true) val opId: Long = 0,
    val incidentId: Long,
    // an OperationType name
    val type: String,
    // the request (JSON) to send
    val payload: String,
    // the server's updatedAt this change was based on; null = no conflict check (e.g. created offline)
    val baseUpdatedAt: String?,
    val createdAtMillis: Long
)

/** The bytes of a photo added offline, sent with the PHOTO operation [opId]. */
@Entity(tableName = "pending_photos")
class PendingPhotoEntity(
    @PrimaryKey val opId: Long,
    val fileName: String,
    val bytes: ByteArray
)

/** A change that could not be applied when synchronising, shown to the user until dismissed. */
@Entity(tableName = "sync_notices")
data class SyncNoticeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    // a UiText as JSON, so it is shown in the current language
    val message: String,
    val createdAtMillis: Long
)

/** The logged-in user as last loaded ([id] is always 0: there is one). */
@Entity(tableName = "cached_user")
data class CachedUserEntity(
    @PrimaryKey val id: Int = 0,
    val username: String,
    val json: String
)

@Dao
interface IncidentDao {
    @Query("SELECT * FROM incidents WHERE deleted = 0 ORDER BY createdAt DESC, id DESC")
    suspend fun all(): List<IncidentEntity>

    @Query("SELECT * FROM incidents WHERE deleted = 0 AND mine = 1 ORDER BY createdAt DESC, id DESC")
    suspend fun mine(): List<IncidentEntity>

    @Query("SELECT * FROM incidents WHERE id = :id")
    suspend fun byId(id: Long): IncidentEntity?

    @Query("SELECT * FROM incidents WHERE pending = 1 OR deleted = 1 OR id < 0")
    suspend fun withLocalChanges(): List<IncidentEntity>

    @Upsert
    suspend fun upsert(entities: List<IncidentEntity>)

    @Query("DELETE FROM incidents WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM incidents")
    suspend fun deleteAll()

    @Query("SELECT MIN(id) FROM incidents")
    suspend fun lowestId(): Long?
}

@Dao
interface OutboxDao {
    @Insert
    suspend fun insert(operation: PendingOperationEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhoto(photo: PendingPhotoEntity)

    @Query("SELECT * FROM pending_operations ORDER BY opId")
    suspend fun all(): List<PendingOperationEntity>

    @Query("SELECT COUNT(*) FROM pending_operations")
    fun count(): Flow<Int>

    @Query("SELECT COUNT(*) FROM pending_operations WHERE incidentId = :incidentId")
    suspend fun countFor(incidentId: Long): Int

    @Query("SELECT * FROM pending_photos WHERE opId = :opId")
    suspend fun photo(opId: Long): PendingPhotoEntity?

    @Query("DELETE FROM pending_operations WHERE opId = :opId")
    suspend fun delete(opId: Long)

    @Query("DELETE FROM pending_photos WHERE opId = :opId")
    suspend fun deletePhoto(opId: Long)

    @Query("SELECT opId FROM pending_operations WHERE incidentId = :incidentId")
    suspend fun opIdsFor(incidentId: Long): List<Long>

    @Query("DELETE FROM pending_operations WHERE incidentId = :incidentId")
    suspend fun deleteFor(incidentId: Long)

    @Query("UPDATE pending_operations SET incidentId = :newId WHERE incidentId = :oldId")
    suspend fun remap(oldId: Long, newId: Long)

    @Query("UPDATE pending_operations SET baseUpdatedAt = :newBase WHERE incidentId = :incidentId AND baseUpdatedAt = :oldBase")
    suspend fun rebase(incidentId: Long, oldBase: String, newBase: String)

    @Query("DELETE FROM pending_operations")
    suspend fun deleteAll()

    @Query("DELETE FROM pending_photos")
    suspend fun deleteAllPhotos()
}

@Dao
interface SyncNoticeDao {
    @Insert
    suspend fun insert(notice: SyncNoticeEntity)

    @Query("SELECT * FROM sync_notices ORDER BY id")
    fun all(): Flow<List<SyncNoticeEntity>>

    @Query("DELETE FROM sync_notices")
    suspend fun deleteAll()
}

@Dao
interface CachedUserDao {
    @Query("SELECT * FROM cached_user WHERE id = 0")
    suspend fun get(): CachedUserEntity?

    @Upsert
    suspend fun put(user: CachedUserEntity)

    @Query("DELETE FROM cached_user")
    suspend fun delete()
}
