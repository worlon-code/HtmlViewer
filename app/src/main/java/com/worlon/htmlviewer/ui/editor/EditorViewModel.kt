package com.worlon.htmlviewer.ui.editor

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class EditorViewModel(
    private val fileRepository: FileRepository,
    private val fileUri: Uri
) : ViewModel() {

    private val _text = MutableStateFlow("")
    val text: StateFlow<String> = _text.asStateFlow()

    private val _fileName = MutableStateFlow("")
    val fileName: StateFlow<String> = _fileName.asStateFlow()

    private val _fileItem = MutableStateFlow<FileItem?>(null)
    val fileItem: StateFlow<FileItem?> = _fileItem.asStateFlow()

    private val _isUnsaved = MutableStateFlow(false)
    val isUnsaved: StateFlow<Boolean> = _isUnsaved.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val undoStack = java.util.Stack<String>()
    private val redoStack = java.util.Stack<String>()
    private var lastSavedText = ""

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    init {
        _fileName.value = fileRepository.getFileName(fileUri)
        _fileItem.value = fileRepository.getFileDetails(fileUri)
        loadFileContent()
    }

    private fun loadFileContent() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val content = fileRepository.readFileContent(fileUri)
                _text.value = content
                lastSavedText = content
                _isUnsaved.value = false
                undoStack.clear()
                redoStack.clear()
            } catch (e: Exception) {
                e.printStackTrace()
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun onTextChange(newText: String) {
        val currentText = _text.value
        if (currentText != newText) {
            if (undoStack.isEmpty() || undoStack.peek() != currentText) {
                if (undoStack.size >= 50) {
                    undoStack.removeAt(0)
                }
                undoStack.push(currentText)
            }
            redoStack.clear()

            _text.value = newText
            _isUnsaved.value = newText != lastSavedText
        }
    }

    fun undo() {
        if (undoStack.isNotEmpty()) {
            val previousText = undoStack.pop()
            redoStack.push(_text.value)
            _text.value = previousText
            _isUnsaved.value = previousText != lastSavedText
        }
    }

    fun redo() {
        if (redoStack.isNotEmpty()) {
            val nextText = redoStack.pop()
            undoStack.push(_text.value)
            _text.value = nextText
            _isUnsaved.value = nextText != lastSavedText
        }
    }

    fun canUndo(): Boolean = undoStack.isNotEmpty()

    fun canRedo(): Boolean = redoStack.isNotEmpty()

    fun saveContent(onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val content = _text.value
            val success = fileRepository.writeFileContent(fileUri, content)
            if (success) {
                lastSavedText = content
                _isUnsaved.value = false
                _fileItem.value = fileRepository.getFileDetails(fileUri)
            }
            onResult(success)
        }
    }

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }
}
