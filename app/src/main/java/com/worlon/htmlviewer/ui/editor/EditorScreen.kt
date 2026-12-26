package com.worlon.htmlviewer.ui.editor

import android.text.format.Formatter
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.worlon.htmlviewer.R
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.TextEdit
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.theme.isAppDark

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onNavigateToPreview: (android.net.Uri) -> Unit
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val look by viewModel.look.collectAsState()
    val highlights by viewModel.highlights.collectAsState()
    val query by viewModel.query.collectAsState()

    var editor by remember { mutableStateOf<CodeEditor?>(null) }
    val isReady = !state.isLoading && state.problem == null
    val hasPreview = FileTypes.hasPreview(state.name)

    val change = { edit: TextEdit? -> if (edit != null) editor?.apply(edit) }
    val goToMatch = { forward: Boolean, stay: Boolean ->
        viewModel.find(forward, stay)?.let { editor?.select(it.first, it.last) }
        Unit
    }
    val closeFind = {
        viewModel.query.value = null
        editor?.focusText()
        Unit
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onStop() }

    LaunchedEffect(state.leave) {
        val leave = state.leave ?: return@LaunchedEffect
        viewModel.left()
        when (leave) {
            Leave.BACK -> onBack()
            Leave.PREVIEW -> onNavigateToPreview(viewModel.uri)
        }
    }

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        viewModel.messageShown()
    }

    BackHandler(enabled = state.isUnsaved) { viewModel.requestLeave(Leave.BACK) }
    BackHandler(enabled = query != null) { closeFind() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // With the keyboard up on a phone held sideways, every line of text counts.
        val isLow = maxHeight < 320.dp

        Scaffold(
            topBar = {
                Column {
                    if (!isLow || query == null) TopAppBar(
                        title = {
                            Text(
                                text = state.name + if (state.isUnsaved) " *" else "",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        navigationIcon = {
                            IconButton(onClick = { viewModel.requestLeave(Leave.BACK) }) {
                                Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                            }
                        },
                        actions = {
                            IconButton(onClick = { viewModel.save() }, enabled = isReady && state.isUnsaved) {
                                Icon(Icons.Filled.Save, contentDescription = "Save")
                            }
                            IconButton(onClick = { change(viewModel.undo()) }, enabled = isReady && state.canUndo) {
                                Icon(Icons.Filled.Undo, contentDescription = "Undo")
                            }
                            IconButton(onClick = { change(viewModel.redo()) }, enabled = isReady && state.canRedo) {
                                Icon(Icons.Filled.Redo, contentDescription = "Redo")
                            }
                            IconButton(
                                onClick = { if (query == null) viewModel.query.value = "" else closeFind() },
                                enabled = isReady
                            ) {
                                Icon(Icons.Filled.Search, contentDescription = "Find")
                            }
                        }
                    )
                    query?.let { word ->
                        FindBar(
                            query = word,
                            matches = highlights.matches,
                            cursor = state.cursor,
                            onQuery = {
                                viewModel.query.value = it
                                goToMatch(true, true)
                            },
                            onNext = { goToMatch(true, false) },
                            onPrevious = { goToMatch(false, false) },
                            onDone = closeFind
                        )
                    }
                }
            },
            bottomBar = {
                if (!isLow) Column {
                    if (isReady) StatusBar(state)
                    if (hasPreview) {
                        TabRow(selectedTabIndex = 1) {
                            Tab(
                                selected = false,
                                onClick = { viewModel.requestLeave(Leave.PREVIEW) },
                                text = { Text("Preview") }
                            )
                            Tab(selected = true, onClick = { }, text = { Text("Code") })
                        }
                    }
                }
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding)) {
                val problem = state.problem
                val settings = look
                when {
                    problem != null -> MessagePanel(Icons.Filled.ErrorOutline, "Couldn't open this file", problem) {
                        OutlinedButton(onClick = { viewModel.load() }) { Text("Try again") }
                    }
                    state.isLoading || settings == null ->
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    else -> {
                        val isDark = isAppDark
                        val colors = EditorColors(
                            dark = isDark,
                            text = MaterialTheme.colorScheme.onSurface.toArgb(),
                            lineNumbers = MaterialTheme.colorScheme.onSurfaceVariant.toArgb(),
                            gutter = MaterialTheme.colorScheme.surfaceVariant.toArgb()
                        )
                        key(isDark) {
                            AndroidView(
                                factory = { base ->
                                    val style = if (isDark) R.style.Views_Dark else R.style.Views_Light
                                    CodeEditor(
                                        ContextThemeWrapper(base, style),
                                        viewModel.currentText(), viewModel.currentVersion(), viewModel.currentSelection()
                                    ).apply {
                                        onEdit = viewModel::onEdit
                                        onCursor = viewModel::onCursor
                                        onShortcut = { code, shift ->
                                            when (code) {
                                                KeyEvent.KEYCODE_S -> if (viewModel.state.value.isUnsaved) viewModel.save()
                                                KeyEvent.KEYCODE_F -> if (viewModel.query.value == null) viewModel.query.value = ""
                                                KeyEvent.KEYCODE_Z -> change(if (shift) viewModel.redo() else viewModel.undo())
                                                KeyEvent.KEYCODE_Y -> change(viewModel.redo())
                                            }
                                            code in SHORTCUTS
                                        }
                                        editor = this
                                    }
                                },
                                update = {
                                    it.setStyle(colors, settings.first, settings.second)
                                    it.setHighlights(highlights)
                                },
                                onRelease = { if (editor === it) editor = null },
                                modifier = Modifier.fillMaxSize().clipToBounds()
                            )
                        }
                    }
                }
            }
        }
    }

    state.question?.let { Question(it, viewModel) }
}

private val SHORTCUTS = setOf(KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y)

@Composable
private fun FindBar(
    query: String,
    matches: List<Int>,
    cursor: Int,
    onQuery: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onDone: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val place = matches.binarySearch(cursor)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQuery,
            placeholder = { Text("Find text...", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            suffix = {
                if (query.isNotEmpty()) Text(
                    text = when {
                        matches.isEmpty() -> "none"
                        place >= 0 -> "${place + 1} of ${matches.size}"
                        else -> "${matches.size}"
                    },
                    fontSize = 12.sp
                )
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.None, autoCorrect = false, imeAction = ImeAction.Search
            ),
            keyboardActions = KeyboardActions(onSearch = { onNext() }),
            modifier = Modifier.weight(1f).focusRequester(focus)
        )
        IconButton(onClick = onPrevious, enabled = query.isNotEmpty()) {
            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Previous match")
        }
        IconButton(onClick = onNext, enabled = query.isNotEmpty()) {
            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Next match")
        }
        TextButton(onClick = onDone) { Text("Done") }
    }
}

@Composable
private fun StatusBar(state: EditorState) {
    val kind = FileNames.extension(state.name).uppercase()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        val color = MaterialTheme.colorScheme.onSurfaceVariant
        Text("Ln ${state.line}, Col ${state.column}", fontSize = 12.sp, color = color)
        Text(listOf(kind, state.format.label).filter { it.isNotEmpty() }.joinToString(" | "), fontSize = 12.sp, color = color)
        Text(Formatter.formatShortFileSize(LocalContext.current, state.size), fontSize = 12.sp, color = color)
    }
}

@Composable
private fun Question(question: EditorQuestion, viewModel: EditorViewModel) {
    val name = viewModel.state.value.name
    val then = question.then
    when (question) {
        is EditorQuestion.Unsaved -> Choice(
            title = "Save changes?",
            text = "\"$name\" has unsaved changes.",
            main = "Save" to { viewModel.save(then) },
            other = "Discard" to { viewModel.discard(question.then) },
            cancel = "Keep editing",
            onCancel = { viewModel.ask(null) }
        )
        is EditorQuestion.ChangedByOther -> Choice(
            title = "The file has changed",
            text = "Another app changed \"$name\" since you opened it. Overwriting replaces those changes with yours.",
            main = "Save a copy" to { viewModel.saveCopy(then) },
            other = "Overwrite" to { viewModel.save(then, overwrite = true) },
            cancel = "Cancel",
            onCancel = { viewModel.ask(null) }
        )
        is EditorQuestion.DoesNotFit -> Choice(
            title = "Save as UTF-8?",
            text = "This file uses the ${question.format.charset.name()} character set, which has no place for some of the characters you typed. UTF-8 holds them all.",
            main = "Save as UTF-8" to { viewModel.save(then, asUtf8 = true) },
            other = null,
            cancel = "Cancel",
            onCancel = { viewModel.ask(null) }
        )
        is EditorQuestion.NotSaved -> Choice(
            title = "\"$name\" was not saved",
            text = question.reason + " Your changes are still here.",
            main = "Save a copy" to { viewModel.saveCopy(then) },
            other = null,
            cancel = "Cancel",
            onCancel = { viewModel.ask(null) }
        )
    }
}

@Composable
private fun Choice(
    title: String,
    text: String,
    main: Pair<String, () -> Unit>,
    other: Pair<String, () -> Unit>?,
    cancel: String,
    onCancel: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { Button(onClick = main.second) { Text(main.first) } },
        dismissButton = {
            Row {
                TextButton(onClick = onCancel) { Text(cancel) }
                if (other != null) TextButton(onClick = other.second) {
                    Text(other.first, color = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}
