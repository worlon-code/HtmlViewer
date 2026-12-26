package com.worlon.htmlviewer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class SettingsRepository(context: Context) {

    private val context = context.applicationContext

    companion object {
        private val KEY_SELECTED_FOLDER_URI = stringPreferencesKey("selected_folder_uri")
        private val KEY_THEME = stringPreferencesKey("theme")
        private val KEY_WORD_WRAP = booleanPreferencesKey("word_wrap")
        private val KEY_FONT_SIZE = intPreferencesKey("font_size")
        private val KEY_LAST_CHECKED_TIME = longPreferencesKey("last_checked_time")
        private val KEY_RECENT_FILES = stringPreferencesKey("recent_files")
        private val KEY_STARRED_FOLDERS = stringPreferencesKey("starred_folders")
        private val KEY_DEFAULT_SCREEN = stringPreferencesKey("default_screen")
    }

    val selectedFolderUriFlow: Flow<String?> = context.dataStore.data.map { preferences ->
        preferences[KEY_SELECTED_FOLDER_URI]
    }

    val defaultScreenFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_DEFAULT_SCREEN] ?: "home"
    }

    val themeFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_THEME] ?: "system"
    }

    val wordWrapFlow: Flow<Boolean> = context.dataStore.data.map { preferences ->
        preferences[KEY_WORD_WRAP] ?: true
    }

    val fontSizeFlow: Flow<Int> = context.dataStore.data.map { preferences ->
        preferences[KEY_FONT_SIZE] ?: 14
    }

    val lastCheckedTimeFlow: Flow<Long> = context.dataStore.data.map { preferences ->
        preferences[KEY_LAST_CHECKED_TIME] ?: 0L
    }

    val recentFilesFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_RECENT_FILES] ?: "[]"
    }

    val starredFoldersFlow: Flow<String> = context.dataStore.data.map { preferences ->
        preferences[KEY_STARRED_FOLDERS] ?: "[]"
    }

    suspend fun saveSelectedFolderUri(uri: String?) {
        context.dataStore.edit { preferences ->
            if (uri != null) {
                preferences[KEY_SELECTED_FOLDER_URI] = uri
            } else {
                preferences.remove(KEY_SELECTED_FOLDER_URI)
            }
        }
    }

    suspend fun saveTheme(theme: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_THEME] = theme
        }
    }

    suspend fun saveWordWrap(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[KEY_WORD_WRAP] = enabled
        }
    }

    suspend fun saveFontSize(size: Int) {
        context.dataStore.edit { preferences ->
            preferences[KEY_FONT_SIZE] = size
        }
    }

    suspend fun saveLastCheckedTime(time: Long) {
        context.dataStore.edit { preferences ->
            preferences[KEY_LAST_CHECKED_TIME] = time
        }
    }

    suspend fun updateRecentFiles(change: (String) -> String) {
        context.dataStore.edit { it[KEY_RECENT_FILES] = change(it[KEY_RECENT_FILES] ?: "[]") }
    }

    suspend fun updateStarredFolders(change: (String) -> String) {
        context.dataStore.edit { it[KEY_STARRED_FOLDERS] = change(it[KEY_STARRED_FOLDERS] ?: "[]") }
    }

    suspend fun saveDefaultScreen(screen: String) {
        context.dataStore.edit { preferences ->
            preferences[KEY_DEFAULT_SCREEN] = screen
        }
    }
}
