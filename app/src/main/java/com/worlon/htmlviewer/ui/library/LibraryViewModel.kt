package com.worlon.htmlviewer.ui.library

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.SettingsRepository
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class SortType {
    NAME_ASC, NAME_DESC, DATE_NEWEST, DATE_OLDEST, SIZE_LARGEST, SIZE_SMALLEST, TYPE
}

class LibraryViewModel(
    private val fileRepository: FileRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _currentFolderUri = MutableStateFlow<Uri?>(null)
    val currentFolderUri: StateFlow<Uri?> = _currentFolderUri.asStateFlow()

    private val _folderHistory = MutableStateFlow<List<Uri>>(emptyList())
    val folderHistory: StateFlow<List<Uri>> = _folderHistory.asStateFlow()

    private val _recentFiles = MutableStateFlow<List<FileItem>>(emptyList())
    val recentFiles: StateFlow<List<FileItem>> = _recentFiles.asStateFlow()

    private val _starredFolders = MutableStateFlow<List<FileItem>>(emptyList())
    val starredFolders: StateFlow<List<FileItem>> = _starredFolders.asStateFlow()

    private val _files = MutableStateFlow<List<FileItem>>(emptyList())
    val files: StateFlow<List<FileItem>> = _files.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _sortType = MutableStateFlow(SortType.NAME_ASC)
    val sortType: StateFlow<SortType> = _sortType.asStateFlow()

    private val _isGridView = MutableStateFlow(false)
    val isGridView: StateFlow<Boolean> = _isGridView.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    val filteredFiles: StateFlow<List<FileItem>> = combine(
        _files, _searchQuery, _sortType
    ) { files, query, sort ->
        val result = if (query.isBlank()) {
            files
        } else {
            files.filter { it.name.contains(query, ignoreCase = true) }
        }

        val folders = result.filter { it.isDirectory }
        val normalFiles = result.filter { !it.isDirectory }

        val sortedFolders = when (sort) {
            SortType.NAME_DESC -> folders.sortedByDescending { it.name }
            else -> folders.sortedBy { it.name }
        }

        val sortedFiles = when (sort) {
            SortType.NAME_ASC -> normalFiles.sortedBy { it.name }
            SortType.NAME_DESC -> normalFiles.sortedByDescending { it.name }
            SortType.DATE_NEWEST -> normalFiles.sortedByDescending { it.lastModified }
            SortType.DATE_OLDEST -> normalFiles.sortedBy { it.lastModified }
            SortType.SIZE_LARGEST -> normalFiles.sortedByDescending { it.size }
            SortType.SIZE_SMALLEST -> normalFiles.sortedBy { it.size }
            SortType.TYPE -> normalFiles.sortedBy { it.mimeType ?: "" }
        }

        sortedFolders + sortedFiles
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    init {
        viewModelScope.launch {
            settingsRepository.selectedFolderUriFlow.collect { uriStr ->
                if (uriStr != null && _currentFolderUri.value == null) {
                    val uri = Uri.parse(uriStr)
                    _currentFolderUri.value = uri
                    loadFiles(uri)
                }
            }
        }
        
        viewModelScope.launch {
            settingsRepository.recentFilesFlow.collect { jsonStr ->
                try {
                    val array = org.json.JSONArray(jsonStr)
                    val list = mutableListOf<FileItem>()
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        list.add(
                            FileItem(
                                uri = Uri.parse(obj.getString("uri")),
                                name = obj.getString("name"),
                                isDirectory = obj.getBoolean("isDirectory"),
                                size = obj.optLong("size", 0L),
                                lastModified = obj.optLong("lastModified", 0L),
                                mimeType = obj.optString("mimeType", null)
                            )
                        )
                    }
                    _recentFiles.value = list
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
        
        viewModelScope.launch {
            settingsRepository.starredFoldersFlow.collect { jsonStr ->
                try {
                    val array = org.json.JSONArray(jsonStr)
                    val list = mutableListOf<FileItem>()
                    for (i in 0 until array.length()) {
                        val obj = array.getJSONObject(i)
                        list.add(
                            FileItem(
                                uri = Uri.parse(obj.getString("uri")),
                                name = obj.getString("name"),
                                isDirectory = obj.getBoolean("isDirectory"),
                                size = obj.optLong("size", 0L),
                                lastModified = obj.optLong("lastModified", 0L),
                                mimeType = obj.optString("mimeType", null)
                            )
                        )
                    }
                    _starredFolders.value = list
                } catch (e: Exception) { e.printStackTrace() }
            }
        }
    }

    fun loadFiles(uri: Uri) {
        viewModelScope.launch {
            _isLoading.value = true
            val list = fileRepository.listFiles(uri)
            _files.value = list
            _isLoading.value = false
        }
    }

    fun navigateToFolder(uri: Uri) {
        val current = _currentFolderUri.value
        if (current != null) {
            _folderHistory.value = _folderHistory.value + current
        }
        _currentFolderUri.value = uri
        loadFiles(uri)
    }

    fun navigateBack(): Boolean {
        val history = _folderHistory.value
        if (history.isNotEmpty()) {
            val previous = history.last()
            _folderHistory.value = history.dropLast(1)
            _currentFolderUri.value = previous
            loadFiles(previous)
            return true
        }
        return false
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setSortType(type: SortType) {
        _sortType.value = type
    }

    fun toggleViewMode() {
        _isGridView.value = !_isGridView.value
    }

    fun createFile(name: String, mimeType: String) {
        val currentUri = _currentFolderUri.value ?: return
        viewModelScope.launch {
            val newUri = fileRepository.createFile(currentUri, mimeType, name)
            if (newUri != null) {
                if (mimeType == "text/html") {
                    val template = "<!DOCTYPE html>\n<html>\n<head>\n<title>$name</title>\n</head>\n<body>\n<h1>Hello, World!</h1>\n</body>\n</html>"
                    fileRepository.writeFileContent(newUri, template)
                }
                loadFiles(currentUri)
            }
        }
    }

    fun createDirectory(name: String) {
        val currentUri = _currentFolderUri.value ?: return
        viewModelScope.launch {
            val newUri = fileRepository.createDirectory(currentUri, name)
            if (newUri != null) {
                loadFiles(currentUri)
            }
        }
    }

    fun renameFile(item: FileItem, newName: String) {
        val currentUri = _currentFolderUri.value ?: return
        viewModelScope.launch {
            val newUri = fileRepository.rename(item.uri, newName)
            if (newUri != null) {
                loadFiles(currentUri)
            }
        }
    }

    fun deleteFile(item: FileItem) {
        val currentUri = _currentFolderUri.value ?: return
        viewModelScope.launch {
            if (fileRepository.delete(item.uri)) {
                loadFiles(currentUri)
            }
        }
    }

    fun addRecentFile(item: FileItem) {
        val currentList = _recentFiles.value.toMutableList()
        currentList.removeAll { it.uri == item.uri }
        currentList.add(0, item)
        if (currentList.size > 15) {
            currentList.removeAt(currentList.size - 1)
        }
        
        val array = org.json.JSONArray()
        for (f in currentList) {
            val obj = org.json.JSONObject()
            obj.put("uri", f.uri.toString())
            obj.put("name", f.name)
            obj.put("isDirectory", f.isDirectory)
            obj.put("size", f.size)
            obj.put("lastModified", f.lastModified)
            obj.put("mimeType", f.mimeType)
            array.put(obj)
        }
        viewModelScope.launch {
            settingsRepository.saveRecentFiles(array.toString())
        }
    }

    fun toggleStarredFolder(item: FileItem) {
        if (!item.isDirectory) return
        val currentList = _starredFolders.value.toMutableList()
        val existing = currentList.find { it.uri == item.uri }
        if (existing != null) {
            currentList.remove(existing)
        } else {
            currentList.add(item)
        }
        
        val array = org.json.JSONArray()
        for (folder in currentList) {
            val obj = org.json.JSONObject()
            obj.put("uri", folder.uri.toString())
            obj.put("name", folder.name)
            obj.put("isDirectory", folder.isDirectory)
            obj.put("size", folder.size)
            obj.put("lastModified", folder.lastModified)
            obj.put("mimeType", folder.mimeType)
            array.put(obj)
        }
        viewModelScope.launch {
            settingsRepository.saveStarredFolders(array.toString())
        }
    }
}
