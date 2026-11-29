package io.github.amirabbasjadidi.simplecloud.backup

import org.junit.Assert.assertEquals
import org.junit.Test

class BackupTest {
    private val camera = BackupSource("DCIM/Camera/", folderId = 7, folderPath = "Camera")
    private val shots = BackupSource("Pictures/Screenshots/", folderId = null, folderPath = null)

    private fun item(id: Long, folder: String, size: Long = 100, modified: Long = 1_700_000_000) =
        MediaItem(id, "content://media/external/images/media/$id", "IMG_$id.jpg", size, modified, folder)

    @Test fun keyIsIdSizeAndDate() {
        assertEquals("5:100:1700000000", item(5, "DCIM/Camera/").key)
    }

    @Test fun onlyChosenFoldersAndOnlyNewItems() {
        val items = listOf(
            item(1, "DCIM/Camera/"),
            item(2, "DCIM/Camera/"),
            item(3, "Pictures/Screenshots/"),
            item(4, "Pictures/Instagram/"),        // folder not chosen
            item(5, "DCIM/Camera/Burst/"),         // subfolder: a folder of its own
        )
        val result = toBackUp(items, listOf(camera, shots), done = setOf(items[0].key), queued = setOf(items[2].key))
        assertEquals(listOf(2L to camera), result.map { it.first.id to it.second })
    }

    @Test fun editedPhotoIsBackedUpAgain() {
        val before = item(1, "DCIM/Camera/", size = 100, modified = 1)
        val after = item(1, "DCIM/Camera/", size = 120, modified = 2) // same MediaStore id, new content
        assertEquals(1, toBackUp(listOf(after), listOf(camera), done = setOf(before.key), queued = emptySet()).size)
    }

    @Test fun nothingChosenNothingQueued() {
        assertEquals(0, toBackUp(listOf(item(1, "DCIM/Camera/")), emptyList(), emptySet(), emptySet()).size)
    }
}
