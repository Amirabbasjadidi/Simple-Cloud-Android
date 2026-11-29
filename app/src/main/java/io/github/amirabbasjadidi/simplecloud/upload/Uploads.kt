package io.github.amirabbasjadidi.simplecloud.upload

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

/**
 * One file to upload, kept until it is done so it survives the app being closed and the phone
 * restarting. [uploadId] / [chunkSize] / [received] are the server's resumable upload (docs/api.md §4).
 */
@Entity(tableName = "uploads")
data class UploadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val uri: String,
    val name: String,
    val size: Long,
    val folderId: Long?,
    val folderName: String?,
    val state: String = QUEUED,
    val uploadId: String? = null,
    val chunkSize: Long = 0,
    val received: Long = 0,
    val error: String? = null,
    val fileId: Long? = null,
    /** True when the file lives in the app's own storage (shared from another app) and is deleted when done. */
    val ownCopy: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val progress get() = UploadProgress(uploadId, chunkSize, received)

    companion object {
        const val QUEUED = "queued"       // waiting for its turn
        const val WAITING_NETWORK = "network" // a connection dropped: continues when the network is back
        const val RUNNING = "running"
        const val DONE = "done"
        const val FAILED = "failed"       // the server refused it or the file is gone; see error
    }
}

@Dao
interface UploadDao {
    @Insert suspend fun insert(upload: UploadEntity): Long
    @Update suspend fun update(upload: UploadEntity)
    @Update fun updateNow(upload: UploadEntity) // from the upload thread
    @Query("SELECT * FROM uploads WHERE id = :id") suspend fun get(id: Long): UploadEntity?
    @Query("SELECT * FROM uploads WHERE id = :id") fun getNow(id: Long): UploadEntity?

    /** Oldest unfinished first; "running" ones were interrupted (app killed) and continue. */
    @Query("SELECT * FROM uploads WHERE state IN ('queued', 'network', 'running') ORDER BY id LIMIT 1")
    suspend fun nextQueued(): UploadEntity?
    @Query("SELECT COUNT(*) FROM uploads WHERE state IN ('queued', 'network', 'running')") suspend fun countQueued(): Int
    @Query("SELECT * FROM uploads ORDER BY id DESC") fun all(): Flow<List<UploadEntity>>
    @Query("DELETE FROM uploads WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM uploads WHERE state = 'done'") suspend fun clearDone()
}

@Database(entities = [UploadEntity::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun uploads(): UploadDao

    companion object {
        @Volatile private var instance: AppDatabase? = null
        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "simplecloud.db").build()
                .also { instance = it }
        }
    }
}
