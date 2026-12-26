package com.worlon.htmlviewer.ui.details

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.Amounts
import com.worlon.htmlviewer.text.Parts
import com.worlon.htmlviewer.ui.common.ActionRow
import com.worlon.htmlviewer.ui.common.BarButton
import com.worlon.htmlviewer.ui.common.DeleteFlow
import com.worlon.htmlviewer.ui.common.FileTile
import com.worlon.htmlviewer.ui.common.Group
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.common.MoveSheet
import com.worlon.htmlviewer.ui.common.NameDialog
import com.worlon.htmlviewer.ui.common.NoticeHost
import com.worlon.htmlviewer.ui.common.OpenFolder
import com.worlon.htmlviewer.ui.common.SectionTitle
import com.worlon.htmlviewer.ui.common.TopBar
import com.worlon.htmlviewer.ui.common.countText
import com.worlon.htmlviewer.ui.common.dateTimeText
import com.worlon.htmlviewer.ui.common.problemOf
import com.worlon.htmlviewer.ui.common.share
import com.worlon.htmlviewer.ui.theme.palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Asked { RENAME, MOVE, COPY, DELETE }

private class Shown(
    val item: FileItem,
    val place: String,
    val count: Int?,
    val charset: String?,
    val lines: Int?
)

private class Result(val shown: Shown?)

@Composable
fun DetailsScreen(services: Services, start: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val files = services.files
    var address by rememberSaveable { mutableStateOf(start.toString()) }
    val uri = Uri.parse(address)
    val changes by services.changes.collectAsState()
    var asked by remember { mutableStateOf<Asked?>(null) }

    LaunchedEffect(Unit) {
        services.whereabouts.collect { (old, new) ->
            val now = services.newPlace(Uri.parse(address), old, new)
            if (now == null) onBack() else address = now.toString()
        }
    }

    val result by produceState<Result?>(null, address, changes) { value = Result(read(services, uri)) }
    val shown = result?.shown

    Scaffold(
        containerColor = palette.background,
        contentColor = palette.ink,
        snackbarHost = { NoticeHost(services.notices) },
        topBar = {
            TopBar("Details", onBack = onBack) {
                if (shown != null && !shown.item.isDirectory) {
                    BarButton(Icons.Outlined.Share, "Share", { share(context, files, listOf(shown.item)) }, tint = palette.ink)
                }
            }
        }
    ) { padding ->
        if (result != null && shown == null) {
            MessagePanel(
                "Nothing to show", "This file no longer exists.",
                Modifier.padding(padding), Icons.Outlined.ErrorOutline
            )
        }
        if (shown == null) return@Scaffold
        val item = shown.item
        val canManage = files.canManage(item.uri)

        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.widthIn(max = 640.dp).padding(bottom = 16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FileTile(item.name, item.isDirectory, big = true)
                    Column {
                        Text(item.name, style = MaterialTheme.typography.titleLarge)
                        Text(
                            FileTypes.label(item.name, item.isDirectory),
                            style = MaterialTheme.typography.bodyMedium,
                            color = palette.muted
                        )
                    }
                }
                Group {
                    Column(Modifier.padding(vertical = 8.dp)) {
                        if (item.isDirectory) Fact("Holds", countText(shown.count))
                        else {
                            val exact = Formatter.formatFileSize(context, item.size)
                            Fact("Size", if (item.size < 1024) exact else "${Amounts.size(item.size)} (${"%,d".format(item.size)} bytes)")
                        }
                        if (item.lastModified > 0) Fact("Changed", dateTimeText(context, item.lastModified))
                        Fact("Where", shown.place)
                        shown.charset?.let { Fact("Character set", it) }
                        shown.lines?.let { Fact("Lines", Amounts.number(it)) }
                    }
                }
                SectionTitle("What you can do")
                Group {
                    if (canManage) {
                        ActionRow(Icons.Outlined.DriveFileRenameOutline, "Rename", { asked = Asked.RENAME })
                        ActionRow(Icons.Outlined.DriveFileMove, "Move", { asked = Asked.MOVE })
                    }
                    ActionRow(Icons.Outlined.ContentCopy, "Copy", { asked = Asked.COPY })
                    if (canManage) ActionRow(Icons.Outlined.Delete, "Delete", { asked = Asked.DELETE }, danger = true)
                }
            }
        }

        val dismiss = { asked = null }
        when (asked) {
            null -> Unit
            Asked.RENAME -> NameDialog(
                title = if (item.isDirectory) "Rename folder" else "Rename file",
                initialName = item.name,
                button = "Rename",
                onDismiss = dismiss,
                onSubmit = { name -> problemOf { address = services.rename(item.uri, name).toString() } }
            )
            Asked.DELETE -> DeleteFlow(services, listOf(item)) { deleted ->
                asked = null
                if (deleted) onBack()
            }
            Asked.MOVE, Asked.COPY -> {
                var library by remember { mutableStateOf<OpenFolder?>(null) }
                LaunchedEffect(Unit) {
                    val folder = services.libraryFolder()
                    val title = withContext(Dispatchers.IO) { files.describe(folder).trimEnd('/').substringAfterLast('/') }
                    library = OpenFolder(folder, title)
                }
                library?.let {
                    MoveSheet(
                        services = services,
                        items = listOf(item),
                        isCopy = asked == Asked.COPY,
                        root = it,
                        onDismiss = dismiss,
                        onMoved = dismiss
                    )
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = palette.muted)
        Text(value, style = MaterialTheme.typography.bodyLarge)
    }
}

/** Null when the file is gone. */
private suspend fun read(services: Services, uri: Uri): Shown? {
    val files = services.files
    val item = withContext(Dispatchers.IO) { files.details(uri) }
        // Another app may name its file anything.
        ?.let { it.copy(uri = uri, name = FileNames.clean(it.name)) }
        ?: return null
    val place = withContext(Dispatchers.IO) {
        val folder = files.folderOf(uri)
        if (folder != null) files.describe(folder) else files.describe(uri)
    }
    if (item.isDirectory) return Shown(item, place, files.countItems(uri), null, null)

    var charset: String? = null
    var lines: Int? = null
    if (!FileTypes.isPicture(item.name) && item.size <= FileRepository.MAX_SHOWN_BYTES) {
        try {
            val loaded = services.readText(uri)
            charset = loaded.format.label
            lines = if (loaded.text.isEmpty()) 0 else Parts.breaks(loaded.text) + if (loaded.text.endsWith('\n')) 0 else 1
        } catch (e: FileProblem) {
            // Not a text, so there is nothing to say about its characters.
        }
    }
    return Shown(item, place, null, charset, lines)
}
