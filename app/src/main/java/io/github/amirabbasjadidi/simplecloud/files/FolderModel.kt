package io.github.amirabbasjadidi.simplecloud.files

import io.github.amirabbasjadidi.simplecloud.upload.DownloadWorker
import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.github.amirabbasjadidi.simplecloud.AppSettings
import io.github.amirabbasjadidi.simplecloud.R
import io.github.amirabbasjadidi.simplecloud.api.ApiClient
import io.github.amirabbasjadidi.simplecloud.api.ApiException
import io.github.amirabbasjadidi.simplecloud.api.FileItem
import io.github.amirabbasjadidi.simplecloud.api.Listing
import io.github.amirabbasjadidi.simplecloud.api.ServerText
import io.github.amirabbasjadidi.simplecloud.auth.Account
import io.github.amirabbasjadidi.simplecloud.upload.UploadWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.File
import java.io.IOException

/** The six sort orders of the website's listing, as `sort:order` like its `sc.sort` setting. */
enum class Sort(val value: String, val label: Int) {
    NEWEST("date:desc", R.string.sort_newest), OLDEST("date:asc", R.string.sort_oldest),
    NAME_AZ("name:asc", R.string.sort_name_az), NAME_ZA("name:desc", R.string.sort_name_za),
    LARGEST("size:desc", R.string.sort_largest), SMALLEST("size:asc", R.string.sort_smallest),
}

/** What the screen shows: the listing (kept while refreshing), whether a request is running, and its error. */
data class FolderState(val listing: Listing? = null, val loading: Boolean = true, val error: String? = null)

/** A download in progress (open or save): its name and progress 0..1, null while unknown (a ZIP has no size). */
data class Transfer(val name: String, val progress: Float? = 0f)

/** One folder (null = the root "My files"), or a search across all folders while [query] is set. */
class FolderModel(app: Application, private val folderId: Long?) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("settings", 0)

    var state by mutableStateOf(FolderState())
        private set
    var query by mutableStateOf("")
        private set
    var sort by mutableStateOf(Sort.entries.find { it.value == prefs.getString("sort", null) } ?: Sort.NEWEST)
        private set
    private val transfers = Transfers(app, viewModelScope) { event = Event.Message(it) }
    val transfer get() = transfers.transfer

    /** Selected rows by their list key ("f12" file, "d3" folder), like the web's `state.selected`. */
    var selected by mutableStateOf(emptySet<String>())
        private set

    fun toggle(key: String) {
        selected = if (key in selected) selected - key else selected + key
    }

    fun clearSelection() {
        selected = emptySet()
    }

    /** One-off results for a snackbar or for opening a file; the screen clears it once shown. */
    var event by mutableStateOf<Event?>(null)

    sealed interface Event {
        data class Open(val file: FileItem, val local: File) : Event
        data class Message(val text: String) : Event
        /** Hand [url] (a fresh stream link) to another app's player. */
        data class Play(val file: FileItem, val url: String) : Event
        /** Files went to the trash: the snackbar says [text] and offers "Undo". */
        data class Trashed(val files: List<FileItem>, val text: String) : Event
    }

    private var loadJob: Job? = null
    private var thumbJob: Job? = null

    init {
        load()
        viewModelScope.launch {
            UploadWorker.finished.collect { folder -> if (folder == folderId || query.isNotBlank()) load() }
        }
        viewModelScope.launch { changed.collect { load() } }
    }

    /**
     * Rename, move, new folder…: runs [block] on the server, then every open folder reloads (a move
     * changes two of them) and a snackbar says [done] (0 = nothing). Returns the error to show in the dialog, or null.
     */
    suspend fun change(done: Int, block: (ApiClient) -> Unit): String? = try {
        withContext(Dispatchers.IO) { Account.call(getApplication(), block) }
        if (done != 0) event = Event.Message(getApplication<Application>().getString(done))
        changed.tryEmit(Unit)
        null
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        changed.tryEmit(Unit) // a move of several items may have moved some
        errorText(e, R.string.network_error)
    }

    /** A file goes to the trash without asking (the web's way): the snackbar's "Undo" restores it. */
    fun trash(file: FileItem) {
        viewModelScope.launch {
            change(0) { it.deleteFile(file.id) }?.let { event = Event.Message(it); return@launch }
            event = Event.Trashed(listOf(file), getApplication<Application>().getString(R.string.trashed, file.name))
        }
    }

    /** The selection bar's delete (the screen asked first if there are folders). Undo only without folders, like the web. */
    fun deleteItems(files: List<FileItem>, folders: List<Long>) {
        viewModelScope.launch {
            var n = 0
            change(0) { n = it.deleteItems(files.map { f -> f.id }, folders) }?.let { event = Event.Message(it); return@launch }
            val text = getApplication<Application>().resources.getQuantityString(R.plurals.files_trashed, n, n)
            event = if (folders.isEmpty()) Event.Trashed(files, text) else Event.Message(text)
        }
    }

    fun restore(files: List<FileItem>) {
        viewModelScope.launch {
            change(R.string.restored) { api -> files.forEach { api.restore(it.id) } }?.let { event = Event.Message(it) }
        }
    }

    companion object {
        /** Something changed on the server: every folder on the back stack reloads. */
        val changed = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    }

    fun load(debounceMs: Long = 0) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            if (debounceMs > 0) delay(debounceMs)
            state = state.copy(loading = true, error = null)
            val (by, order) = sort.value.split(':')
            state = try {
                val listing = withContext(Dispatchers.IO) {
                    Account.call(getApplication()) { it.files(folderId, query.ifBlank { null }, by, order) }
                }
                // Keep only selected rows that are still there (a reload after an upload mustn't drop the selection).
                selected = selected.intersect(listing.folders.map { "d${it.id}" }.toSet() + listing.files.map { "f${it.id}" })
                makeThumbs(listing)
                FolderState(listing, loading = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                state.copy(loading = false, error = errorText(e))
            }
        }
    }

    /**
     * Draws the missing image/PDF/video thumbnails of this listing one at a time (static/thumbs.js); a new
     * listing replaces the queue. Each one shows as soon as it is stored.
     */
    private fun makeThumbs(listing: Listing) {
        thumbJob?.cancel()
        val todo = listing.files.filter(Thumbs::needed)
        if (todo.isEmpty()) return
        thumbJob = viewModelScope.launch {
            for (file in todo) {
                val thumb = try {
                    Thumbs.make(getApplication(), file)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null // the server refused it: leave it as it is
                } ?: continue
                val current = state.listing ?: return@launch
                state = state.copy(listing = current.copy(files = current.files.map { if (it.id == file.id) it.copy(thumb = thumb) else it }))
            }
        }
    }

    fun search(text: String) {
        query = text
        load(debounceMs = 300) // the web waits 250 ms after typing
    }

    fun sortBy(value: Sort) {
        sort = value
        prefs.edit { putString("sort", value.value) }
        load()
    }

    /** Download to the cache, then the screen opens it with another app. */
    fun open(file: FileItem) = runTransfer(file.name) { progress ->
        val local = Downloads.toCache(getApplication(), file, progress)
        event = Event.Open(file, local)
    }

    /** "Play in another app": asks the server for a play link, then the screen hands it on. */
    fun play(file: FileItem) = viewModelScope.launch { event = playEvent(getApplication(), file) }

    /** Download into a file the user picked, in the background (Transfers). */
    fun save(file: FileItem, uri: Uri) = queueSave(file.downloadUrl, file.name, file.size, uri)

    /** Several files and folders as one ZIP the server builds (`/files/zip`), into a file the user picked. */
    fun saveZip(files: List<Long>, folders: List<Long>, name: String, uri: Uri) = queueSave(ApiClient.zipPath(files, folders), name, 0, uri)

    private fun queueSave(path: String, name: String, size: Long, uri: Uri) = viewModelScope.launch {
        DownloadWorker.add(getApplication(), path, name, size, uri)
        event = Event.Message(getApplication<Application>().getString(R.string.download_queued))
    }

    fun cancelTransfer() = transfers.cancel()

    private fun runTransfer(name: String, work: suspend ((Float) -> Unit) -> Unit) = transfers.run(name, work = work)

    private suspend fun errorText(e: Exception, fallback: Int = R.string.load_failed) = errorText(getApplication(), e, fallback)
}

/** What to tell the user about a failed request: the server's message in the UI language, or a network error. */
suspend fun errorText(app: Application, e: Exception, fallback: Int): String = when (e) {
    is ApiException -> withContext(Dispatchers.IO) {
        val server = Account.session.value?.server
        if (server == null) e.message.orEmpty()
        else ServerText.translate(server.toHttpUrl(), e.message.orEmpty(), AppSettings.language(app))
    }
    is IOException -> app.getString(R.string.network_error)
    else -> app.getString(fallback)
}
