package com.worlon.htmlviewer.ui.common

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileRepository
import kotlinx.coroutines.launch
import java.util.Date

/** Runs [action] and returns null, or what to tell the person when it failed. */
suspend fun problemOf(action: suspend () -> Unit): String? = try {
    action()
    null
} catch (e: FileProblem) {
    e.message
}

/** Asks for a name. [onSubmit] returns what is wrong with it, or null when it worked. */
@Composable
fun NameDialog(
    title: String,
    initialName: String,
    button: String,
    onDismiss: () -> Unit,
    onSubmit: suspend (String) -> String?
) {
    // Marks the part before the ending, so that typing replaces only that.
    val nameEnd = initialName.lastIndexOf('.').takeIf { it > 0 } ?: initialName.length
    var value by rememberSaveable(stateSaver = TextFieldValue.Saver) {
        mutableStateOf(TextFieldValue(initialName, TextRange(0, nameEnd)))
    }
    var problem by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = {
                    if (it.text != value.text) problem = null
                    value = it
                },
                label = { Text("Name") },
                singleLine = true,
                isError = problem != null,
                supportingText = problem?.let { { Text(it) } },
                modifier = Modifier.fillMaxWidth().focusRequester(focus)
            )
        },
        confirmButton = {
            Button(
                enabled = !working,
                onClick = {
                    val name = value.text.trim()
                    problem = FileNames.problemWith(name)
                    if (problem == null) {
                        working = true
                        scope.launch {
                            problem = onSubmit(name)
                            working = false
                            if (problem == null) onDismiss()
                        }
                    }
                }
            ) {
                Text(button)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun DeleteDialog(item: FileItem, files: FileRepository, onDismiss: () -> Unit, onDelete: () -> Unit) {
    var inside by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(item) {
        if (!item.isDirectory) return@LaunchedEffect
        inside = try {
            when (val count = files.countFiles(item.uri)) {
                0 -> "The folder is empty."
                1 -> "The folder has 1 file in it, which will be deleted too."
                1_000 -> "The folder has 1000 files or more in it, which will be deleted too."
                else -> "The folder has $count files in it, which will be deleted too."
            }
        } catch (e: FileProblem) {
            "Everything in the folder will be deleted too."
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Confirm Delete") },
        text = {
            Text(
                "Are you sure you want to permanently delete \"${item.name}\"? This can't be undone." +
                    (inside?.let { "\n\n$it" } ?: "")
            )
        },
        confirmButton = {
            Button(
                onClick = onDelete,
                enabled = !item.isDirectory || inside != null,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
            ) {
                Text("Delete")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun DetailsDialog(item: FileItem, location: String, onDismiss: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Details") },
        text = {
            Column(modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                DetailRow("Name", item.name)
                DetailRow("Type", if (item.isDirectory) "Folder" else item.mimeType ?: "Unknown")
                if (!item.isDirectory) DetailRow("Size", Formatter.formatShortFileSize(context, item.size))
                DetailRow("Last Modified", if (item.lastModified > 0) formatDateTime(item.lastModified) else "Unknown")
                DetailRow("Location", location)
            }
        },
        confirmButton = { Button(onClick = onDismiss) { Text("Close") } }
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(text = label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
        Text(text = value, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
    }
}

/** Fills the screen when there is nothing else to show, and says why. */
@Composable
fun MessagePanel(icon: ImageVector, title: String, text: String, action: @Composable () -> Unit = {}) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(72.dp), tint = MaterialTheme.colorScheme.secondary)
        Spacer(modifier = Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(16.dp))
        action()
    }
}

@Composable
fun formatDateTime(time: Long): String {
    val context = LocalContext.current
    val date = Date(time)
    return DateFormat.getMediumDateFormat(context).format(date) + " " + DateFormat.getTimeFormat(context).format(date)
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
