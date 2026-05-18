package com.worlon.htmlviewer.data

import android.net.Uri

data class FileItem(
    val uri: Uri,
    val name: String,
    val isDirectory: Boolean,
    val mimeType: String?,
    val size: Long,
    val lastModified: Long,
    val childCount: Int = 0
)
