package com.worlon.htmlviewer

import android.content.Context
import android.net.Uri
import com.worlon.htmlviewer.data.Drafts
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.SettingsRepository
import com.worlon.htmlviewer.data.Shortcuts
import com.worlon.htmlviewer.data.Updates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/** Everything that the screens share. */
class Services(context: Context) {
    val files = FileRepository(context)
    val settings = SettingsRepository(context)
    val shortcuts = Shortcuts(settings)
    val drafts = Drafts(context)
    val updates = Updates(context)

    /** Holds the shared page that is on screen, so that the preview can load it like any other file. */
    val sharedPages = File(context.applicationContext.cacheDir, "shared")

    /** Where copies go: the default folder, or the app's own while that one can't be used. */
    suspend fun libraryFolder(): Uri =
        settings.selectedFolderUriFlow.first()?.let(Uri::parse)?.takeIf(files::canUse)
            ?: Uri.fromFile(files.appFolder)

    /** Puts a file on the list of recent files, if the app can still open it another day. */
    suspend fun noteOpened(uri: Uri) {
        val item = withContext(Dispatchers.IO) { if (files.keepAccess(uri)) files.details(uri) else null }
        if (item != null) shortcuts.opened(item)
    }

    suspend fun rename(uri: Uri, newName: String): Uri {
        val new = files.rename(uri, newName)
        shortcuts.renamed(uri, new, newName)
        if (new != uri) drafts.move(uri, new)
        return new
    }

    suspend fun delete(uri: Uri) {
        files.delete(uri)
        shortcuts.deleted(uri)
        drafts.delete(uri)
    }
}
