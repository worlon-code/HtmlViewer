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
import com.worlon.htmlviewer.data.Search
import com.worlon.htmlviewer.data.SearchHit
import com.worlon.htmlviewer.data.SearchOptions
import com.worlon.htmlviewer.text.PreviewHtml
import com.worlon.htmlviewer.ui.common.OpenFolder
import com.worlon.htmlviewer.ui.common.problemOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class SortType(val label: String) {
    NAME_ASC("Name, A to Z"),
    NAME_DESC("Name, Z to A"),
    DATE_NEWEST("Date, newest first"),
    DATE_OLDEST("Date, oldest first"),
    SIZE_LARGEST("Size, largest first"),
    SIZE_SMALLEST("Size, smallest first"),
    TYPE("Type");

    companion object {
        fun of(name: String?) = values().find { it.name == name } ?: NAME_ASC
    }
}

enum class Tab(val label: String) { HOME("Files"), LIBRARY("Library"), SETTINGS("Settings") }

sealed interface Listing {
    object Loading : Listing
    class Failed(val message: String) : Listing
    class Files(val items: List<FileItem>) : Listing
}

/** What a search has found so far. */
class Found(val names: List<SearchHit>, val lines: List<SearchHit>, val isRunning: Boolean) {
    val isFull get() = names.size + lines.size >= Search.MAX_HITS
}

/**
 * Folder, tab and search live in [saved], so they are still there after a visit to a file. There is one of these for
 * the activity, because on a wide screen the list stays beside the file.
 */
class LibraryViewModel(
    private val services: Services,
    private val saved: SavedStateHandle
) : ViewModel() {

    val files = services.files

    /** Null until the default screen from the settings is known. */
    val tab: StateFlow<Tab?> = saved.getStateFlow<String?>("tab", null)
        .map { name -> name?.let(Tab::valueOf) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, saved.get<String>("tab")?.let(Tab::valueOf))

    val searchQuery: StateFlow<String?> = saved.getStateFlow("search", null)
    private val searchFlags: StateFlow<Int> = saved.getStateFlow("searchOptions", SUBFOLDERS)
    val searchOptions: StateFlow<SearchOptions> = searchFlags.map(::readOptions)
        .stateIn(viewModelScope, SharingStarted.Eagerly, readOptions(searchFlags.value))

    val sort: StateFlow<SortType> = services.settings.sortFlow.map(SortType::of)
        .stateIn(viewModelScope, SharingStarted.Eagerly, SortType.NAME_ASC)
    val isGridView: StateFlow<Boolean> = services.settings.gridFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /** The folders that were opened on top of the default folder. */
    val path: StateFlow<List<OpenFolder>> = saved.getStateFlow("path", emptyList<String>()).map(::readPath)
        .stateIn(viewModelScope, SharingStarted.Eagerly, readPath(saved["path"] ?: emptyList()))

    private val rootUri = MutableStateFlow<Uri?>(null)

    /** The default folder. */
    val root: StateFlow<OpenFolder?> = rootUri.map { uri ->
        uri?.let { OpenFolder(it, files.describe(it).substringAfterLast('/')) }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val loaded = MutableStateFlow(Loaded(null, null, null))
    private val refreshes = MutableStateFlow(0)
    private var loading: Job? = null

    private class Loaded(val folder: Uri?, val files: List<FileItem>?, val problem: String?)

    val listing: StateFlow<Listing> = combine(loaded, sort) { result, sort ->
        when {
            result.problem != null -> Listing.Failed(result.problem)
            result.files == null -> Listing.Loading
            else -> Listing.Files(sorted(result.files, sort))
        }
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, Listing.Loading)

    private val counted = MutableStateFlow<Map<Uri, Int>>(emptyMap())

    /** How many things the folders on screen hold, as far as that is known. */
    val counts: StateFlow<Map<Uri, Int>> = counted

    /** Whether the sheet for a new file is open. The button for it can be outside the list. */
    val asksNew = MutableStateFlow(false)

    private val foundNow = MutableStateFlow(Found(emptyList(), emptyList(), false))
    val found: StateFlow<Found> = foundNow

    private val picked = MutableStateFlow<List<FileItem>>(emptyList())

    /** The files that are selected. While there are any, a tap selects instead of opening. */
    val selection: StateFlow<List<FileItem>> = picked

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
                if (new == rootUri.value) return@collect
                // Folders that were opened under another default folder make no sense any more.
                if (rootUri.value != null) setPath(emptyList())
                rootUri.value = new
                load()
            }
        }
        viewModelScope.launch { services.changes.drop(1).collect { refresh() } }
        viewModelScope.launch {
            combine(searchQuery, searchFlags, loaded) { query, flags, list -> Triple(query, readOptions(flags), list) }
                .collectLatest { (query, options, list) -> search(query?.trim().orEmpty(), options, list) }
        }
    }

    private suspend fun search(query: String, options: SearchOptions, list: Loaded) {
        val folder = list.folder
        if (query.isEmpty() || folder == null) {
            foundNow.value = Found(emptyList(), emptyList(), false)
            return
        }
        foundNow.update { Found(it.names, it.lines, true) }
        delay(TYPING_MS)
        val names = mutableListOf<SearchHit>()
        val lines = mutableListOf<SearchHit>()
        var shownAt = 0L
        val start = FileItem(folder, "", true, null, 0L, 0L)
        Search.run(files, start, query, options).collect { hit ->
            (if (hit.line == null) names else lines) += hit
            val now = System.currentTimeMillis()
            if (now - shownAt > SHOW_EVERY_MS) {
                shownAt = now
                foundNow.value = Found(names.toList(), lines.toList(), true)
            }
        }
        foundNow.value = Found(names, lines, false)
    }

    private fun thatStillExist(items: Flow<List<FileItem>>): StateFlow<List<FileItem>?> =
        combine(items, refreshes) { list, _ ->
            list.mapNotNull { old -> files.details(old.uri)?.copy(openedAt = old.openedAt) }.also { shown ->
                count(shown.filter { it.isDirectory })
            }
        }.flowOn(Dispatchers.IO).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private fun folders(): List<OpenFolder> = readPath(saved["path"] ?: emptyList())

    fun currentFolder(): Uri? = folders().lastOrNull()?.uri ?: rootUri.value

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
            val list = try {
                files.listFiles(folder)
            } catch (e: FileProblem) {
                loaded.value = Loaded(folder, null, e.message)
                return@launch
            }
            loaded.value = Loaded(folder, list, null)
            // What is gone can't stay selected.
            picked.update { old -> old.mapNotNull { item -> list.find { it.uri == item.uri } } }
            count(list.filter { it.isDirectory })
        }
    }

    private suspend fun count(folders: List<FileItem>) {
        for (folder in folders.take(MAX_COUNTED)) {
            val count = files.countItems(folder.uri) ?: continue
            counted.update { if (it[folder.uri] == count) it else it + (folder.uri to count) }
        }
    }

    /** Opens a folder from the list, or one that was found further in. */
    fun openFolder(item: FileItem, above: List<FileItem> = emptyList()) {
        clearSelection()
        saved["search"] = null
        saved["tab"] = Tab.HOME.name
        setPath(folders() + above.map { OpenFolder(it.uri, it.name) } + OpenFolder(item.uri, item.name))
        load()
    }

    fun back() {
        clearSelection()
        saved["search"] = null
        setPath(folders().dropLast(1))
        load()
    }

    private fun setPath(folders: List<OpenFolder>) {
        saved["path"] = ArrayList(folders.flatMap { listOf(it.uri.toString(), it.name) })
    }

    private fun readPath(values: List<String>) = values.chunked(2) { (uri, name) -> OpenFolder(Uri.parse(uri), name) }

    fun selectTab(tab: Tab) {
        clearSelection()
        saved["search"] = null
        // The tabs start at the default folder.
        if (folders().isNotEmpty()) setPath(emptyList())
        saved["tab"] = tab.name
        if (tab != Tab.SETTINGS) refresh()
    }

    /** Null closes the search. */
    fun setSearchQuery(query: String?) {
        if (query != null) clearSelection()
        saved["search"] = query
    }

    fun setSearchOptions(options: SearchOptions) {
        saved["searchOptions"] = (if (options.subfolders) SUBFOLDERS else 0) or
            (if (options.inside) INSIDE else 0) or (if (options.onlyPages) ONLY_PAGES else 0)
    }

    private fun readOptions(flags: Int) =
        SearchOptions(flags and SUBFOLDERS != 0, flags and INSIDE != 0, flags and ONLY_PAGES != 0)

    fun setSortType(type: SortType) {
        viewModelScope.launch { services.settings.saveSort(type.name) }
    }

    fun toggleViewMode() {
        viewModelScope.launch { services.settings.saveGrid(!isGridView.value) }
    }

    fun select(item: FileItem) = picked.update { old ->
        if (old.any { it.uri == item.uri }) old.filterNot { it.uri == item.uri } else old + item
    }

    fun selectAll() {
        val all = (listing.value as? Listing.Files)?.items ?: return
        picked.value = if (picked.value.size == all.size) emptyList() else all
    }

    fun clearSelection() {
        picked.value = emptyList()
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
        services.noteChange()
    }

    suspend fun rename(item: FileItem, newName: String): String? = problemOf { services.rename(item.uri, newName) }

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

    private companion object {
        const val SUBFOLDERS = 1
        const val INSIDE = 2
        const val ONLY_PAGES = 4
        const val TYPING_MS = 250L
        const val SHOW_EVERY_MS = 150L
        const val MAX_COUNTED = 300
    }
}
