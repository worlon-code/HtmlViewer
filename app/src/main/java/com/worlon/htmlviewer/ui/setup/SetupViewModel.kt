package com.worlon.htmlviewer.ui.setup

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.data.SettingsRepository
import kotlinx.coroutines.launch

class SetupViewModel(private val settingsRepository: SettingsRepository) : ViewModel() {

    fun onFolderSelected(uri: Uri) {
        viewModelScope.launch {
            settingsRepository.saveSelectedFolderUri(uri.toString())
        }
    }

    fun onUseAppFolder(defaultPathUri: Uri) {
        viewModelScope.launch {
            settingsRepository.saveSelectedFolderUri(defaultPathUri.toString())
        }
    }
}
