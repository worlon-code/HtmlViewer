package com.worlon.htmlviewer.ui.library

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.PreviewHtml
import com.worlon.htmlviewer.ui.common.problemOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class SortType(val label: String) {
    NAME_ASC("Name (A to Z)"),
    NAME_DESC("Name (Z to A)"),
    DATE_NEWEST("Date (Newest first)"),
    DATE_OLDEST("Date (Oldest first)"),
    SIZE_LARGEST("Size (Largest)"),
    SIZE_SMALLEST("Size (Smallest)"),
    TYPE("Type")
}

enum class Tab { HOME, LIBRARY, SETTINGS }

/** A folder that was opened on top of the default folder. */
data class OpenFolder(val uri: Uri, val name: String)

sealed interface Listing {
    object Loading : Listing
    class Failed(val message: String) : Listing
    class Files(val all: List<FileItem>, val shown: List<FileItem>) : Listing
}

/** Folder, tab, search and view live in [saved], so they are still there after a visit to a file. */
class LibraryViewModel(
    private val services: Services,
    private val saved: SavedStateHandle
) : ViewModel() {

    val files = services.files

    /** Null until the default screen from the settings is known. */
    val tab: StateFlow<Tab?> = saved.getStateFlow<String?>("tab", null)
        .map { name -> name?.let(Tab::valueOf) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val searchQuery: StateFlow<String?> = saved.getStateFlow("search", null)
    val isGridView: StateFlow<Boolean> = saved.getStateFlow("grid", false)

    private val sortName: StateFlow<String> = saved.getStateFlow("sort", SortType.NAME_ASC.name)

    private val path: Flow<List<OpenFolder>> = saved.getStateFlow("path", emptyList<String>()).map(::readPath)

    /** The folder on screen, or null while that is the default folder. */
    val openFolder: StateFlow<OpenFolder?> = path.map { it.lastOrNull() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, readPath(saved["path"] ?: emptyList()).lastOrNull())

    private val root = MutableStateFlow<Uri?>(null)
    private val loaded = MutableStateFlow<Loaded>(Loaded(null, null, null))
    private val refreshes = MutableStateFlow(0)
    private var loading: Job? = null

    val message = MutableStateFlow<String?>(null)

    private class Loaded(val folder: Uri?, val files: List<FileItem>?, val problem: String?)

    val listing: StateFlow<Listing> = combine(loaded, searchQuery, sortName) { result, query, sort ->
        when {
            result.problem != null -> Listing.Failed(result.problem)
            result.files == null -> Listing.Loading
            else -> Listing.Files(
                result.files,
                sorted(result.files.filter { query.isNullOrBlank() || it.name.contains(query.trim(), ignoreCase = true) }, SortType.valueOf(sort))
            )
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, Listing.Loading)

    val recentFiles: StateFlow<List<FileItem>?> = thatStillExist(services.shortcuts.recent)
    val starredFolders: StateFlow<List<FileItem>?> = thatStillExist(services.shortcuts.starred)

    init {
        viewModelScope.launch {
            if (saved.get<String>("tab") == null) {
                saved["tab"] = when (services.settings.defaultScreenFlow.first()) {
                    "library" -> Tab.LIBRARY
                    "settings" -> Tab.SETTINGS
                    else -> Tab.HOME
                }.name
            }
        }
        viewModelScope.launch {
            services.settings.selectedFolderUriFlow.filterNotNull().collect { value ->
                val new = Uri.parse(value)
                if (new == root.value) return@collect
                // Folders that were opened under another default folder make no sense any more.
                if (root.value != null) setPath(emptyList())
                root.value = new
                load()
            }
        }
    }

    private fun thatStillExist(items: Flow<List<FileItem>>): StateFlow<List<FileItem>?> =
        combine(items, refreshes) { list, _ ->
            list.mapNotNull { old -> files.details(old.uri)?.copy(openedAt = old.openedAt) }
        }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun currentFolder(): Uri? = readPath(saved["path"] ?: emptyList()).lastOrNull()?.uri ?: root.value

    /** Looks again, because other apps change files too. */
    fun refresh() {
        refreshes.value++
        load()
    }

    private fun load() {
        val folder = currentFolder() ?: return
        loading?.cancel()
        if (loaded.value.folder != folder) loaded.value = Loaded(folder, null, null)
        loading = viewModelScope.launch {
            loaded.value = try {
                Loaded(folder, files.listFiles(folder), null)
            } catch (e: FileProblem) {
                Loaded(folder, null, e.message)
            }
        }
    }

    fun openFolder(item: FileItem) {
        saved["search"] = null
        saved["tab"] = Tab.HOME.name
        setPath(readPath(saved["path"] ?: emptyList()) + OpenFolder(item.uri, item.name))
        load()
    }

    fun back() {
        saved["search"] = null
        setPath(readPath(saved["path"] ?: emptyList()).dropLast(1))
        load()
    }

    private fun setPath(folders: List<OpenFolder>) {
        saved["path"] = ArrayList(folders.flatMap { listOf(it.uri.toString(), it.name) })
    }

    private fun readPath(values: List<String>) = values.chunked(2) { (uri, name) -> OpenFolder(Uri.parse(uri), name) }

    fun selectTab(tab: Tab) {
        saved["search"] = null
        saved["tab"] = tab.name
        if (tab != Tab.SETTINGS) refresh()
    }

    /** Null closes the search. */
    fun setSearchQuery(query: String?) {
        saved["search"] = query
    }

    fun setSortType(type: SortType) {
        saved["sort"] = type.name
    }

    fun toggleViewMode() {
        saved["grid"] = !isGridView.value
    }

    fun useAsDefaultFolder(folder: Uri) {
        viewModelScope.launch { services.settings.saveSelectedFolderUri(folder.toString()) }
    }

    fun toggleStar(folder: FileItem) {
        viewModelScope.launch { services.shortcuts.toggleStar(folder) }
    }

    // These return what went wrong, or null.

    suspend fun create(name: String, isFolder: Boolean): String? = problemOf {
        val folder = currentFolder() ?: throw FileProblem("There is no default folder yet.")
        when {
            isFolder -> files.createDirectory(folder, name)
            FileTypes.isPage(name) -> files.createFile(folder, name, PreviewHtml.newPage(name).toByteArray())
            else -> files.createFile(folder, name)
        }
        refresh()
    }

    suspend fun rename(item: FileItem, newName: String): String? = problemOf {
        services.rename(item.uri, newName)
        refresh()
    }

    fun delete(item: FileItem) {
        viewModelScope.launch {
            message.value = problemOf { services.delete(item.uri) }
            refresh()
        }
    }

    private fun sorted(items: List<FileItem>, sort: SortType): List<FileItem> {
        val byName = compareBy<FileItem, String>(String.CASE_INSENSITIVE_ORDER) { it.name }.thenBy { it.name }
        val order = when (sort) {
            SortType.NAME_ASC -> byName
            SortType.NAME_DESC -> byName.reversed()
            SortType.DATE_NEWEST -> compareByDescending<FileItem> { it.lastModified }.then(byName)
            SortType.DATE_OLDEST -> compareBy<FileItem> { it.lastModified }.then(byName)
            SortType.SIZE_LARGEST -> compareByDescending<FileItem> { it.size }.then(byName)
            SortType.SIZE_SMALLEST -> compareBy<FileItem> { it.size }.then(byName)
            SortType.TYPE -> compareBy<FileItem> { FileNames.extension(it.name).lowercase() }.then(byName)
        }
        // A folder has no size or type of its own.
        val folderOrder = when (sort) {
            SortType.SIZE_LARGEST, SortType.SIZE_SMALLEST, SortType.TYPE -> byName
            else -> order
        }
        val (folders, others) = items.partition { it.isDirectory }
        return folders.sortedWith(folderOrder) + others.sortedWith(order)
    }
}
