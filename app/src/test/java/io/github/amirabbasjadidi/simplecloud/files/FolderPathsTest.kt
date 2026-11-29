package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.api.Folder
import org.junit.Assert.assertEquals
import org.junit.Test

class FolderPathsTest {
    private val folders = listOf(
        Folder(1, "Photos", null, ""), Folder(2, "2026", 1, ""), Folder(3, "Trip", 2, ""), Folder(4, "Docs", null, ""),
    )

    @Test fun pathsAreSorted() {
        assertEquals(listOf("Docs", "Photos", "Photos / 2026", "Photos / 2026 / Trip"), folderPaths(folders).map { it.path })
    }

    @Test fun movingAFolderLeavesOutItselfAndItsSubfolders() {
        assertEquals(listOf(4L, 1L), folderPaths(folders, notInside = setOf(2)).map { it.id })
        assertEquals(emptyList<Long>(), folderPaths(folders, notInside = setOf(1, 4)).map { it.id })
    }
}
