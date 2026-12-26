package com.worlon.htmlviewer.ui.common

import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.text.Amounts
import com.worlon.htmlviewer.ui.theme.palette
import kotlinx.coroutines.launch

/** A folder and what to call it. */
data class OpenFolder(val uri: Uri, val name: String)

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

    Question(title, onDismiss) {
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
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).focusRequester(focus)
        )
        ButtonRow {
            PlainButton("Cancel", onDismiss)
            FilledButton(button, enabled = !working, onClick = {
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
            })
        }
    }
}

/**
 * Deletes [items]. Files go at once, with an Undo for a few seconds. A folder with files in it asks first, and so
 * does a place where nothing can be hidden for an Undo. [onEnd] tells whether they were deleted.
 */
@Composable
fun DeleteFlow(services: Services, items: List<FileItem>, onEnd: (deleted: Boolean) -> Unit) {
    var question by remember { mutableStateOf<String?>(null) }
    var forGood by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun delete() {
        question = null
        scope.launch {
            val problem = problemOf { if (forGood) services.deleteForGood(items) else services.delete(items) }
            when {
                problem == null -> onEnd(true)
                forGood || items.any { !services.files.exists(it.uri) } -> {
                    services.tell(problem)
                    onEnd(false)
                }
                else -> {
                    forGood = true
                    question = "Undo doesn't work in this folder. Are you sure you want to permanently delete ${nameOf(items)}?"
                }
            }
        }
    }

    LaunchedEffect(items) {
        val folders = items.filter { it.isDirectory }
        val inside = try {
            folders.sumOf { services.files.countFiles(it.uri) }
        } catch (e: FileProblem) {
            null
        }
        val what = if (folders.size == 1) "The folder ${folders[0].name}" else "The ${folders.size} folders"
        val hold = if (folders.size == 1) "has" else "have"
        when {
            inside == 0 -> delete()
            inside == null -> question = "Everything in ${if (folders.size == 1) "the folder" else "the folders"} will be deleted too."
            inside >= 1_000 -> question = "$what $hold 1,000 files or more in ${if (folders.size == 1) "it" else "them"}, which will be deleted too."
            else -> question = "$what $hold ${Amounts.of(inside, "file")} in ${if (folders.size == 1) "it" else "them"}, " +
                "which will be deleted too."
        }
    }

    question?.let { text ->
        Question(title = "Delete ${nameOf(items)}?", onDismiss = { onEnd(false) }, text = text) {
            ButtonRow {
                PlainButton("Cancel", { onEnd(false) })
                FilledButton("Delete", ::delete, danger = true)
            }
        }
    }
}

/** The way from the first folder to the open one. With [onPick], a tap on a part goes back to it. */
@Composable
fun Crumbs(names: List<String>, onPick: ((Int) -> Unit)?, modifier: Modifier = Modifier) {
    val scroll = rememberScrollState()
    LaunchedEffect(names, scroll.maxValue) { scroll.scrollTo(scroll.maxValue) }
    Row(modifier = modifier.horizontalScroll(scroll), verticalAlignment = Alignment.CenterVertically) {
        names.forEachIndexed { index, name ->
            val isLast = index == names.lastIndex
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isLast) palette.ink else if (onPick == null) palette.muted else palette.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .then(if (isLast || onPick == null) Modifier else Modifier.clickable { onPick(index) })
                    .padding(horizontal = 4.dp, vertical = 8.dp)
            )
            if (!isLast) Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, Modifier.size(18.dp), tint = palette.muted)
        }
    }
}

/** Where to move or copy [items] to. Starts in the folder that they are in when [start] leads there. */
@Composable
fun MoveSheet(
    services: Services,
    items: List<FileItem>,
    isCopy: Boolean,
    root: OpenFolder,
    start: List<OpenFolder> = emptyList(),
    onDismiss: () -> Unit,
    onMoved: () -> Unit
) {
    var path by remember { mutableStateOf(listOf(root) + start) }
    var folders by remember { mutableStateOf<List<FileItem>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var makes by remember { mutableStateOf(false) }
    var changes by remember { mutableIntStateOf(0) }
    val here = path.last()
    val word = if (isCopy) "Copy" else "Move"
    // Nothing would happen there.
    val isSameFolder = !isCopy && items.all { services.files.folderOf(it.uri) == here.uri }

    LaunchedEffect(here, changes) {
        problem = problemOf {
            folders = services.files.listFiles(here.uri)
                .filter { folder -> folder.isDirectory && items.none { it.uri == folder.uri } }
                .sortedBy { it.name.lowercase() }
        }
        if (problem != null) folders = emptyList()
    }

    Sheet(onDismiss, scrolls = false) {
        SheetTitle("$word ${nameOf(items)} to")
        Crumbs(path.map { it.name }, { path = path.take(it + 1) }, Modifier.padding(horizontal = 20.dp))
        LazyColumn(modifier = Modifier.weight(1f, fill = false).fillMaxWidth()) {
            items(folders.orEmpty(), key = { it.uri.toString() }) { folder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { path = path + OpenFolder(folder.uri, folder.name) }
                        .heightIn(min = 60.dp)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FileTile(folder.name, isDirectory = true)
                    Text(folder.name, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = palette.muted)
                }
            }
            if (folders?.isEmpty() == true) item {
                Text(
                    text = problem ?: "No folders in here.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = palette.muted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(24.dp)
                )
            }
        }
        ActionRow(Icons.Outlined.CreateNewFolder, "New folder", { makes = true })
        ButtonRow {
            PlainButton("Cancel", onDismiss)
            Box(Modifier.weight(1f, fill = false)) {
                FilledButton("$word to ${here.name}", enabled = folders != null && problem == null && !isSameFolder, onClick = {
                    services.moveAll(items, here.uri, here.name, isCopy)
                    onMoved()
                })
            }
        }
    }

    if (makes) NameDialog("New folder", "New folder", "Create", { makes = false }) { name ->
        problemOf {
            val new = services.files.createDirectory(here.uri, name)
            services.noteChange()
            changes++
            path = path + OpenFolder(new, name)
        }
    }
}

/** Buttons one under the other, for when their words are long. */
@Composable
fun ButtonColumn(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, top = 12.dp, end = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) { content() }
}
