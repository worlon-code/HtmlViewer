package com.worlon.htmlviewer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.Release
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

sealed interface UpdateState {
    object Idle : UpdateState
    object Checking : UpdateState
    object UpToDate : UpdateState
    class Available(val release: Release) : UpdateState
    class Downloading(val progress: Float) : UpdateState
    class Ready(val release: Release, val apk: File) : UpdateState
    class Failed(val message: String) : UpdateState
}

class SettingsViewModel(services: Services) : ViewModel() {

    val settings = services.settings
    val files = services.files
    private val updates = services.updates

    val currentVersion: String = updates.currentVersion

    private val _updateState = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val updateState: StateFlow<UpdateState> = _updateState.asStateFlow()

    fun save(change: suspend () -> Unit) {
        viewModelScope.launch { change() }
    }

    fun checkForUpdates() = run("Couldn't check for updates. Is the phone online?") {
        _updateState.value = UpdateState.Checking
        val release = updates.check()
        settings.saveLastCheckedTime(System.currentTimeMillis())
        _updateState.value = if (release == null) UpdateState.UpToDate else UpdateState.Available(release)
    }

    fun download(release: Release) = run("Couldn't download the update. Please try again.") {
        _updateState.value = UpdateState.Downloading(0f)
        val apk = updates.download(release) { _updateState.value = UpdateState.Downloading(it) }
        _updateState.value = UpdateState.Ready(release, apk)
    }

    private fun run(failure: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // no network, or an answer from GitHub that is not a release
                _updateState.value = UpdateState.Failed(failure)
            }
        }
    }
}
