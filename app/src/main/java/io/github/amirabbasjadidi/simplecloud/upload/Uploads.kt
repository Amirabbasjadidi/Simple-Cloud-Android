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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import io.github.amirabbasjadidi.simplecloud.backup.BackedUp
import io.github.amirabbasjadidi.simplecloud.backup.BackupSource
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
    /** Automatic backup: the MediaStore item's key (BackedUp.key) and the backup's own queue and constraints. */
    val mediaKey: String? = null,
    val backup: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    /** A "save" download instead (DownloadWorker): [source] is the server path, [uri] the target document. */
    val download: Boolean = false,
    val source: String? = null,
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

    /** Oldest unfinished first; "running" ones were interrupted (app killed) and continue. Backup has its own queue. */
    @Query("SELECT * FROM uploads WHERE state IN ('queued', 'network', 'running') AND backup = :backup AND download = 0 ORDER BY id LIMIT 1")
    suspend fun nextQueued(backup: Boolean): UploadEntity?
    @Query("SELECT COUNT(*) FROM uploads WHERE state IN ('queued', 'network', 'running') AND backup = :backup AND download = 0")
    suspend fun countQueued(backup: Boolean): Int
    @Query("SELECT * FROM uploads WHERE state IN ('queued', 'network', 'running') AND download = 1 ORDER BY id LIMIT 1")
    suspend fun nextDownload(): UploadEntity?

    /** Media already in the queue (any state, failed included: a failure waits for "try again", not a rescan). */
    @Query("SELECT mediaKey FROM uploads WHERE mediaKey IS NOT NULL") suspend fun queuedMediaKeys(): List<String>
    @Query("SELECT * FROM uploads ORDER BY id DESC") fun all(): Flow<List<UploadEntity>>
    @Query("DELETE FROM uploads WHERE id = :id") suspend fun delete(id: Long)
    @Query("DELETE FROM uploads WHERE state = 'done'") suspend fun clearDone()
}

@Database(entities = [UploadEntity::class, BackupSource::class, BackedUp::class], version = 3, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun uploads(): UploadDao
    abstract fun backup(): io.github.amirabbasjadidi.simplecloud.backup.BackupDao

    companion object {
        /** 2: automatic backup (sources, what is already backed up, backup rows in the upload queue). */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE uploads ADD COLUMN mediaKey TEXT")
                db.execSQL("ALTER TABLE uploads ADD COLUMN backup INTEGER NOT NULL DEFAULT 0")
                db.execSQL("CREATE TABLE IF NOT EXISTS backup_sources (path TEXT NOT NULL, folderId INTEGER, " +
                    "folderPath TEXT, PRIMARY KEY(path))")
                db.execSQL("CREATE TABLE IF NOT EXISTS backed_up (key TEXT NOT NULL, fileId INTEGER, at INTEGER NOT NULL, " +
                    "PRIMARY KEY(key))")
            }
        }

        /** 3: "save" downloads in the same queue and list. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE uploads ADD COLUMN download INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE uploads ADD COLUMN source TEXT")
            }
        }

        @Volatile private var instance: AppDatabase? = null
        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, "simplecloud.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
                .also { instance = it }
        }
    }
}
