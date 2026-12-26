package com.worlon.htmlviewer.ui.preview

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.webkit.MimeTypeMap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.Smartphone
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.text.Amounts
import com.worlon.htmlviewer.ui.common.ActionRow
import com.worlon.htmlviewer.ui.common.BarButton
import com.worlon.htmlviewer.ui.common.ButtonRow
import com.worlon.htmlviewer.ui.common.ChoiceChip
import com.worlon.htmlviewer.ui.common.FilledButton
import com.worlon.htmlviewer.ui.common.FileTile
import com.worlon.htmlviewer.ui.common.GroupLine
import com.worlon.htmlviewer.ui.common.PickRow
import com.worlon.htmlviewer.ui.common.PlainButton
import com.worlon.htmlviewer.ui.common.Question
import com.worlon.htmlviewer.ui.common.Sheet
import com.worlon.htmlviewer.ui.common.SheetTitle
import com.worlon.htmlviewer.ui.theme.palette
import kotlinx.coroutines.launch
import java.io.ByteArrayInputStream
import java.io.File

// ---- Console ----

/** What the page's scripts say, and what it could not load. */
@Composable
fun ConsolePanel(lines: List<ConsoleLine>, onClear: () -> Unit) {
    var errorsOnly by remember { mutableStateOf(false) }
    val errors = lines.filter { it.level == ConsoleLine.Level.ERROR }
    val shown = if (errorsOnly) errors else lines
    val clipboard = LocalClipboardManager.current
    val colors = palette

    Column(Modifier.fillMaxWidth().background(colors.sheet)) {
        GroupLine()
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Console", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            ChoiceChip("All ${lines.size}", !errorsOnly, { errorsOnly = false })
            ChoiceChip("Errors ${errors.size}", errorsOnly, { errorsOnly = true })
            BarButton(Icons.Outlined.ContentCopy, "Copy the console", {
                clipboard.setText(AnnotatedString(shown.joinToString("\n") { "${it.text}  ${it.source}".trim() }))
            }, enabled = shown.isNotEmpty())
            BarButton(Icons.Outlined.DeleteSweep, "Clear the console", onClear, enabled = lines.isNotEmpty())
        }
        LazyColumn(Modifier.fillMaxWidth().height(200.dp)) {
            if (shown.isEmpty()) item {
                Text(
                    text = if (errorsOnly) "No errors." else "The page has not said anything.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            }
            items(shown) { line ->
                val isError = line.level == ConsoleLine.Level.ERROR
                val color = when (line.level) {
                    ConsoleLine.Level.ERROR -> colors.error
                    ConsoleLine.Level.WARNING -> colors.tile("html").ink
                    ConsoleLine.Level.MESSAGE -> colors.ink
                }
                GroupLine()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(if (isError) colors.errorSoft else colors.sheet)
                        .padding(horizontal = 16.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (line.level == ConsoleLine.Level.MESSAGE) {
                        androidx.compose.foundation.layout.Spacer(Modifier.width(17.dp))
                    } else {
                        Icon(
                            if (isError) Icons.Outlined.ErrorOutline else Icons.Outlined.WarningAmber,
                            contentDescription = if (isError) "Error" else "Warning",
                            modifier = Modifier.size(17.dp),
                            tint = color
                        )
                    }
                    Text(line.text, color = color, fontFamily = FontFamily.Monospace, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    Text(line.source, color = colors.muted, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                }
            }
        }
    }
}

// ---- Separator of a table ----

private val SEPARATOR_NAMES = mapOf(',' to "Comma", ';' to "Semicolon", '\t' to "Tab", '|' to "Bar")

fun separatorName(separator: Char): String = SEPARATOR_NAMES[separator] ?: "Comma"

@Composable
fun SeparatorSheet(selected: Char, onPick: (Char) -> Unit, onDismiss: () -> Unit) {
    Sheet(onDismiss) {
        SheetTitle("Cells are divided by")
        for ((separator, name) in SEPARATOR_NAMES) {
            PickRow(name, separator == selected, {
                onPick(separator)
                onDismiss()
            })
        }
    }
}

// ---- A page asks for a file ----

/**
 * Lets the person choose what a page's file field gets. [folder] is where the page is, when the app may look there.
 * The page's wish is answered exactly once, with null when nothing was chosen.
 */
@Composable
fun FileWishFlow(services: Services, wish: FileWish, folder: Uri?, folderName: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val files = services.files
    var step by remember(wish) { mutableStateOf(Step.ASK) }
    var photo by remember(wish) { mutableStateOf<Uri?>(null) }
    var isAnswered by remember(wish) { mutableStateOf(false) }

    fun answer(chosen: List<Uri>?) {
        if (isAnswered) return
        isAnswered = true
        wish.answer(chosen?.takeIf { it.isNotEmpty() })
        onDone()
    }

    // Leaving the screen also counts as choosing nothing.
    DisposableEffect(wish) {
        onDispose {
            if (!isAnswered) {
                isAnswered = true
                wish.answer(null)
            }
        }
    }

    val one = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { answer(listOfNotNull(it)) }
    val several = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { answer(it) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        answer(if (taken) listOfNotNull(photo) else null)
    }

    fun launch(action: () -> Unit) {
        step = Step.AWAY
        try {
            action()
        } catch (e: ActivityNotFoundException) {
            services.tell("No app on this phone can do that.")
            answer(null)
        }
    }

    val takesPictures = wish.types.isEmpty() || wish.types.any { it.startsWith("image/") }

    when (step) {
        Step.ASK -> Sheet({ answer(null) }) {
            SheetTitle("The page asks for a file", "Only the file you choose is given to the page.")
            if (folder != null) ActionRow(Icons.Outlined.Folder, "From this folder", { step = Step.FOLDER }, folderName)
            ActionRow(Icons.Outlined.Smartphone, "From the phone", {
                launch {
                    val types = pickerTypes(wish.types)
                    if (wish.several) several.launch(types) else one.launch(types)
                }
            }, "Android's file picker")
            if (takesPictures) ActionRow(Icons.Outlined.PhotoCamera, "Take a photo", {
                launch {
                    val pictures = File(context.cacheDir, "photos").apply { mkdirs() }
                    val address = files.shareable(Uri.fromFile(File(pictures, "photo-${System.currentTimeMillis()}.jpg")))
                    photo = address
                    camera.launch(address)
                }
            })
        }
        Step.FOLDER -> {
            var found by remember { mutableStateOf<List<FileItem>?>(null) }
            var chosen by remember { mutableStateOf(emptySet<Uri>()) }
            LaunchedEffect(folder) {
                found = try {
                    files.listFiles(folder!!)
                        .filter { !it.isDirectory && fits(wish.types, it.name, files.mimeType(it.name, it.mimeType)) }
                        .sortedBy { it.name.lowercase() }
                } catch (e: FileProblem) {
                    emptyList()
                }
            }
            Sheet({ answer(null) }, scrolls = false) {
                SheetTitle("From $folderName")
                LazyColumn(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                    items(found.orEmpty(), key = { it.uri.toString() }) { item ->
                        PickRow(item.name, item.uri in chosen, {
                            if (!wish.several) answer(listOf(item.uri))
                            else chosen = if (item.uri in chosen) chosen - item.uri else chosen + item.uri
                        }, Amounts.size(item.size))
                    }
                    if (found?.isEmpty() == true) item {
                        Text(
                            "No file here fits what the page asks for.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth().padding(24.dp)
                        )
                    }
                }
                ButtonRow {
                    PlainButton("Cancel", { answer(null) })
                    if (wish.several) FilledButton("Choose", { answer(chosen.toList()) }, enabled = chosen.isNotEmpty())
                }
            }
        }
        Step.AWAY -> Unit
    }
}

private enum class Step { ASK, FOLDER, AWAY }

/** Whether a file is of a kind that a file field accepts, such as ".csv", "image/&#42;" or "text/plain". */
private fun fits(types: List<String>, name: String, mimeType: String): Boolean =
    types.isEmpty() || types.any {
        when {
            it.startsWith(".") -> FileNames.extension(name) == it.drop(1).lowercase()
            it.endsWith("/*") -> mimeType.startsWith(it.dropLast(1))
            else -> mimeType == it
        }
    }

private fun pickerTypes(types: List<String>): Array<String> {
    val known = types.map {
        if (it.startsWith(".")) MimeTypeMap.getSingleton().getMimeTypeFromExtension(it.drop(1).lowercase()) else it
    }
    // One ending that Android doesn't know would hide the very files that the page wants.
    return if (known.isEmpty() || known.any { it == null }) arrayOf("*/*") else known.filterNotNull().toTypedArray()
}

// ---- A page offers a file ----

@Composable
fun DownloadQuestion(services: Services, download: PageDownload, pageName: String, onDone: () -> Unit) {
    val context = LocalContext.current
    val done by rememberUpdatedState(onDone)

    fun save() {
        // Not tied to the screen: a large file goes on being saved when the preview closes.
        services.scope.launch { keep(services, download) }
        done()
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) save() else {
            services.tell("Without that permission the file can't be saved.")
            done()
        }
    }

    Question("Save this download?", onDone) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FileTile(download.name, isDirectory = false)
            Column {
                Text(download.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                val size = download.size?.let { Amounts.size(it) + ", " }.orEmpty()
                Text("${size}from $pageName", style = MaterialTheme.typography.bodySmall, color = palette.muted)
            }
        }
        Text(
            "It goes to the Downloads folder.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.muted,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
        ButtonRow {
            PlainButton("Cancel", onDone)
            FilledButton("Save", {
                // Before Android 10, writing to Downloads needs a permission.
                val needsAsking = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                    PackageManager.PERMISSION_GRANTED
                if (needsAsking) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else save()
            })
        }
    }
}

private suspend fun keep(services: Services, download: PageDownload) {
    val files = services.files
    val type = files.mimeType(download.name, download.mimeType)
    try {
        val saved = when (val source = download.source) {
            is PageDownload.Source.Web -> {
                services.downloads.fetch(source.url, download.name, download.mimeType, source.userAgent, source.cookies)
                services.tell("Downloading ${download.name}")
                return
            }
            is PageDownload.Source.Beside -> services.downloads.save(download.name, type) { files.open(source.uri) }
            is PageDownload.Source.Made -> services.downloads.save(download.name, type) { ByteArrayInputStream(source.bytes) }
        }
        services.tell("Saved $saved to Downloads")
    } catch (e: FileProblem) {
        services.tell(e.message.orEmpty())
    } catch (e: RuntimeException) { // Android's downloads refuse some addresses
        services.tell("Couldn't download ${download.name}.")
    }
}
