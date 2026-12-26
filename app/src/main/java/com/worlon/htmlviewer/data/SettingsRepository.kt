package com.worlon.htmlviewer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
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
        private val KEY_SORT = stringPreferencesKey("sort")
        private val KEY_GRID = booleanPreferencesKey("grid")
        private val KEY_BIN = stringPreferencesKey("bin")
        private val KEY_CHARSETS = stringPreferencesKey("charsets")

        /** For how many files the app remembers a character set that the person picked. */
        private const val MAX_CHARSETS = 100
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

    /** The name of a sort order, or null while the person has not picked one. */
    val sortFlow: Flow<String?> = context.dataStore.data.map { it[KEY_SORT] }

    val gridFlow: Flow<Boolean> = context.dataStore.data.map { it[KEY_GRID] ?: false }

    suspend fun saveSort(sort: String) {
        context.dataStore.edit { it[KEY_SORT] = sort }
    }

    suspend fun saveGrid(grid: Boolean) {
        context.dataStore.edit { it[KEY_GRID] = grid }
    }

    /** What the bin still has to delete, one address per line. */
    val binFlow: Flow<List<String>> = context.dataStore.data.map { lines(it[KEY_BIN]) }

    suspend fun updateBin(change: (List<String>) -> List<String>) {
        context.dataStore.edit { it[KEY_BIN] = change(lines(it[KEY_BIN])).joinToString("\n") }
    }

    /** The character set that the person picked for a file, by its name. */
    suspend fun charsetOf(uri: String): String? =
        lines(context.dataStore.data.first()[KEY_CHARSETS]).firstOrNull { it.substringAfter(' ') == uri }?.substringBefore(' ')

    suspend fun saveCharset(uri: String, charset: String?) {
        context.dataStore.edit { preferences ->
            val others = lines(preferences[KEY_CHARSETS]).filterNot { it.substringAfter(' ') == uri }
            preferences[KEY_CHARSETS] = (listOfNotNull(charset?.let { "$it $uri" }) + others).take(MAX_CHARSETS).joinToString("\n")
        }
    }

    private fun lines(text: String?): List<String> = text.orEmpty().split('\n').filter { it.isNotEmpty() }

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
