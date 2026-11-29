package io.github.amirabbasjadidi.simplecloud.backup

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/** A phone folder that is backed up ([path] = MediaStore RELATIVE_PATH, e.g. "DCIM/Camera/") and where it goes. */
@Entity(tableName = "backup_sources")
data class BackupSource(
    @PrimaryKey val path: String,
    val folderId: Long?,      // destination on the server; null = "My files"
    val folderPath: String?,  // its path for display ("Photos / Camera")
)

/**
 * A photo or video already backed up. The key is MediaStore id + size + date modified (the server has
 * no duplicate detection): the same item is never uploaded twice, an edited one is backed up again.
 */
@Entity(tableName = "backed_up")
data class BackedUp(@PrimaryKey val key: String, val fileId: Long?, val at: Long = System.currentTimeMillis())

@Dao
interface BackupDao {
    @Query("SELECT * FROM backup_sources") fun sources(): Flow<List<BackupSource>>
    @Query("SELECT * FROM backup_sources") suspend fun sourcesNow(): List<BackupSource>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun saveSource(source: BackupSource)
    @Query("DELETE FROM backup_sources WHERE path = :path") suspend fun deleteSource(path: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun markDone(item: BackedUp)
    @Query("SELECT key FROM backed_up") suspend fun doneKeys(): List<String>
    @Query("SELECT COUNT(*) FROM backed_up") fun doneCount(): Flow<Int>
}

/** A photo or video on the phone, as MediaStore describes it. */
data class MediaItem(val id: Long, val uri: String, val name: String, val size: Long, val modified: Long, val folder: String) {
    val key get() = "$id:$size:$modified"
}

/**
 * What a scan has to queue: items in a chosen folder (that exact folder, not its subfolders, which
 * are listed as folders of their own) that are neither backed up nor already in the queue.
 */
fun toBackUp(items: List<MediaItem>, sources: List<BackupSource>, done: Set<String>, queued: Set<String>): List<Pair<MediaItem, BackupSource>> {
    val byPath = sources.associateBy { it.path }
    return items.mapNotNull { item ->
        val source = byPath[item.folder] ?: return@mapNotNull null
        if (item.key in done || item.key in queued) null else item to source
    }
}
