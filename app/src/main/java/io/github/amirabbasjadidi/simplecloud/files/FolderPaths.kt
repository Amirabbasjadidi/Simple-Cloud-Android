package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.api.Folder
import java.text.Collator

/** A folder choice: null id = "My files"; [path] like the web's trash "folder" text ("A / B"). */
data class Destination(val id: Long?, val path: String)

/**
 * Every folder as "A / B / C", sorted the way people read names in the UI language. [notInside]
 * leaves out that folder and everything under it (a folder can't move into itself, like the web's move dialog).
 */
fun folderPaths(folders: List<Folder>, notInside: Long? = null): List<Destination> {
    val byId = folders.associateBy { it.id }
    fun chain(f: Folder) = generateSequence(f) { it.parentId?.let(byId::get) }
    val collator = Collator.getInstance()
    return folders.filter { f -> notInside == null || chain(f).none { it.id == notInside } }
        .map { f -> Destination(f.id, chain(f).toList().reversed().joinToString(" / ") { it.name }) }
        .sortedWith(compareBy(collator) { it.path })
}
