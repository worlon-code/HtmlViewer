package com.worlon.htmlviewer.ui.common

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.worlon.htmlviewer.MainActivity
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileRepository

// Giving files to other apps and getting folders from Android.

fun share(context: Context, files: FileRepository, items: List<FileItem>) = start(context, if (items.size == 1) "Share file" else "Share files") {
    val addresses = items.map { files.shareable(it.uri) }
    val types = items.map { files.mimeType(it.name, it.mimeType) }.distinct()
    val type = when {
        types.size == 1 -> types[0]
        types.map { it.substringBefore('/') }.distinct().size == 1 -> types[0].substringBefore('/') + "/*"
        else -> "*/*"
    }
    val intent = if (items.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, addresses[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(addresses))
    }
    // The permission goes with the clip, not with the extra.
    val clip = ClipData.newUri(context.contentResolver, items[0].name, addresses[0])
    addresses.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
    intent.clipData = clip
    intent.setType(type)
}

fun openWith(context: Context, files: FileRepository, uri: Uri, name: String) = start(context, "Open with") {
    Intent(Intent.ACTION_VIEW).setDataAndType(files.shareable(uri), files.mimeType(name))
}

private fun start(context: Context, title: String, intent: () -> Intent) {
    try {
        val chooser = Intent.createChooser(intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), title)
        chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        context.startActivity(chooser)
    } catch (e: RuntimeException) { // no app for it, or no permission to pass the file on
        Toast.makeText(context, "This can't be handed to another app.", Toast.LENGTH_LONG).show()
    }
}

/** Opens Android's folder picker, and keeps the access to the folder that was picked. */
@Composable
fun rememberFolderPicker(onPicked: (Uri) -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
                onPicked(uri)
            } catch (e: SecurityException) {
                Toast.makeText(context, "Android did not give access to that folder.", Toast.LENGTH_LONG).show()
            }
        }
    }
    return {
        try {
            launcher.launch(null)
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(context, "This phone has no folder picker.", Toast.LENGTH_LONG).show()
        }
    }
}
