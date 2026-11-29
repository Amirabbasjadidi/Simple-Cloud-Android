package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.api.Folder
import java.text.Collator

/** A folder choice: null id = "My files"; [path] like the web's trash "folder" text ("A / B"). */
data class Destination(val id: Long?, val path: String)

/** Every folder as "A / B / C", sorted the way people read names in the UI language. */
fun folderPaths(folders: List<Folder>): List<Destination> {
    val byId = folders.associateBy { it.id }
    fun path(f: Folder): String = generateSequence(f) { it.parentId?.let(byId::get) }.toList().reversed().joinToString(" / ") { it.name }
    val collator = Collator.getInstance()
    return folders.map { Destination(it.id, path(it)) }.sortedWith(compareBy(collator) { it.path })
}
