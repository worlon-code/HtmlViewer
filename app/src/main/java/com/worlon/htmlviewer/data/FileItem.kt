package com.worlon.htmlviewer.data

import android.net.Uri

data class FileItem(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String?,
    val size: Long,
    val lastModified: Long,
    /** When the app last opened it. Only set in the list of recent files. */
    val openedAt: Long = 0L
)
