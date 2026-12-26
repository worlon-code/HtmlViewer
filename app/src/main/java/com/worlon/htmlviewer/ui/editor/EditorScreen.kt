package com.worlon.htmlviewer.ui.editor

import android.net.Uri
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FindReplace
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Numbers
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.worlon.htmlviewer.R
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.CharsetChoices
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.Amounts
import com.worlon.htmlviewer.text.TextEdit
import com.worlon.htmlviewer.ui.common.ActionRow
import com.worlon.htmlviewer.ui.common.BarButton
import com.worlon.htmlviewer.ui.common.Beside
import com.worlon.htmlviewer.ui.common.ButtonColumn
import com.worlon.htmlviewer.ui.common.ButtonRow
import com.worlon.htmlviewer.ui.common.ChoiceChip
import com.worlon.htmlviewer.ui.common.FilledButton
import com.worlon.htmlviewer.ui.common.FootBar
import com.worlon.htmlviewer.ui.common.GroupLine
import com.worlon.htmlviewer.ui.common.InfoChip
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.common.NoticeHost
import com.worlon.htmlviewer.ui.common.PickRow
import com.worlon.htmlviewer.ui.common.PlainButton
import com.worlon.htmlviewer.ui.common.Question
import com.worlon.htmlviewer.ui.common.Segments
import com.worlon.htmlviewer.ui.common.Sheet
import com.worlon.htmlviewer.ui.common.SheetHeader
import com.worlon.htmlviewer.ui.common.SheetTitle
import com.worlon.htmlviewer.ui.common.TonalButton
import com.worlon.htmlviewer.ui.common.TopBar
import com.worlon.htmlviewer.ui.common.UnsavedDot
import com.worlon.htmlviewer.ui.common.openWith
import com.worlon.htmlviewer.ui.common.share
import com.worlon.htmlviewer.ui.theme.palette

private enum class Panel { MENU, GO_TO_LINE, CHARSET }

/**
 * [wantsOther] means that the person picked another file beside this one. The editor then asks about unsaved
 * changes, and calls [onOther] when that file may open, or [onStay] when the person wants to stay.
 */
@Composable
fun EditorScreen(
    services: Services,
    viewModel: EditorViewModel,
    onBack: () -> Unit,
    onNavigateToPreview: (Uri) -> Unit,
    onShowDetails: (Uri) -> Unit,
    beside: Beside? = null,
    wantsOther: Any? = null,
    onOther: () -> Unit = {},
    onStay: () -> Unit = {}
) {
    val context = LocalContext.current
    val state by viewModel.state.collectAsState()
    val look by viewModel.look.collectAsState()
    val highlights by viewModel.highlights.collectAsState()
    val query by viewModel.query.collectAsState()
    val replacement by viewModel.replacement.collectAsState()
    val options by viewModel.findOptions.collectAsState()

    var editor by remember { mutableStateOf<CodeEditor?>(null) }
    var panel by remember { mutableStateOf<Panel?>(null) }
    val other by rememberUpdatedState(onOther)
    val isReady = !state.isLoading && state.problem == null
    val hasPreview = FileTypes.hasPreview(state.name)
    val colors = palette

    val change = { edit: TextEdit? -> if (edit != null) editor?.apply(edit) }
    val show = { range: IntRange? -> if (range != null) editor?.select(range.first, range.last) }
    val goToMatch = { forward: Boolean, stay: Boolean ->
        viewModel.find(forward, stay)?.let { show(viewModel.select(it.first, it.last)) }
        Unit
    }
    val closeFind = {
        viewModel.query.value = null
        editor?.focusText()
        Unit
    }
    val openFind = {
        if (viewModel.query.value == null) viewModel.query.value = ""
        Unit
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { viewModel.onStop() }

    LaunchedEffect(state.leave) {
        val leave = state.leave ?: return@LaunchedEffect
        viewModel.left()
        when (leave) {
            Leave.BACK -> onBack()
            Leave.PREVIEW -> onNavigateToPreview(viewModel.uri)
            Leave.OTHER -> other()
        }
    }

    LaunchedEffect(wantsOther) { if (wantsOther != null) viewModel.requestLeave(Leave.OTHER) }

    BackHandler(enabled = state.isUnsaved) { viewModel.requestLeave(Leave.BACK) }
    BackHandler(enabled = query != null) { closeFind() }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        // With the keyboard up on a phone held sideways, every line of text counts.
        val isLow = maxHeight < 320.dp

        Scaffold(
            containerColor = colors.background,
            contentColor = colors.ink,
            snackbarHost = { NoticeHost(services.notices) },
            topBar = {
                Column {
                    if (!isLow || query == null) {
                        TopBar(
                            title = state.name,
                            subtitle = if (state.isUnsaved) "Not saved yet" else state.place.ifEmpty { null },
                            onBack = if (beside == null) ({ viewModel.requestLeave(Leave.BACK) }) else beside.showList,
                            backIcon = if (beside == null) Icons.AutoMirrored.Outlined.ArrowBack else Icons.Outlined.Menu,
                            backDescription = if (beside == null) "Back" else "Show the list",
                            titleEnd = { if (state.isUnsaved) UnsavedDot() }
                        ) {
                            if (beside != null && hasPreview) {
                                Segments(listOf("Preview", "Code"), 1, { viewModel.requestLeave(Leave.PREVIEW) })
                                Spacer(Modifier.width(8.dp))
                            }
                            if (query == null) BarButton(Icons.Outlined.Search, "Find", openFind, enabled = isReady, tint = colors.ink)
                            BarButton(
                                Icons.AutoMirrored.Outlined.Undo, "Undo", { change(viewModel.undo()) },
                                enabled = isReady && state.canUndo, tint = colors.ink
                            )
                            BarButton(
                                Icons.AutoMirrored.Outlined.Redo, "Redo", { change(viewModel.redo()) },
                                enabled = isReady && state.canRedo, tint = colors.ink
                            )
                            if (beside != null && FileTypes.isJson(state.name)) PlainButton("Format", { change(viewModel.format()) }, enabled = isReady)
                            FilledButton("Save", { viewModel.save() }, enabled = isReady && state.isUnsaved)
                            if (beside != null) BarButton(Icons.Outlined.MoreVert, "Menu", { panel = Panel.MENU }, enabled = isReady)
                        }
                    }
                    query?.let { word ->
                        FindBar(
                            query = word,
                            replacement = replacement,
                            matches = highlights.all,
                            cursor = state.cursor,
                            matchCapitals = options.matchCapitals,
                            wholeWords = options.wholeWords,
                            onQuery = {
                                viewModel.query.value = it
                                goToMatch(true, true)
                            },
                            onReplacement = { viewModel.replacement.value = it },
                            onNext = { goToMatch(true, false) },
                            onPrevious = { goToMatch(false, false) },
                            onReplace = {
                                change(viewModel.replaceOne())
                                goToMatch(true, false)
                            },
                            onReplaceAll = { change(viewModel.replaceAll()) },
                            onMatchCapitals = { viewModel.findOptions.value = options.copy(matchCapitals = !options.matchCapitals) },
                            onWholeWords = { viewModel.findOptions.value = options.copy(wholeWords = !options.wholeWords) },
                            onDone = closeFind
                        )
                    }
                    if (state.isLarge && !isLow) LargeNote()
                }
            },
            bottomBar = {
                if (!isLow && isReady) Column {
                    StatusBar(state, { panel = Panel.GO_TO_LINE }, { panel = Panel.CHARSET })
                    if (state.isLarge) PartBar(state, { viewModel.turn(false) }, { viewModel.turn(true) })
                    if (beside == null && query == null) FootBar {
                        if (hasPreview) Segments(listOf("Preview", "Code"), 1, { viewModel.requestLeave(Leave.PREVIEW) })
                        Spacer(Modifier.weight(1f))
                        if (FileTypes.isJson(state.name)) PlainButton("Format", { change(viewModel.format()) })
                        BarButton(Icons.Outlined.MoreVert, "Menu", { panel = Panel.MENU })
                    }
                }
            }
        ) { padding ->
            Box(modifier = Modifier.fillMaxSize().padding(padding).background(colors.sheet)) {
                val problem = state.problem
                val settings = look
                when {
                    problem != null -> MessagePanel("Couldn't open this file", problem, icon = Icons.Outlined.ErrorOutline) {
                        TonalButton("Try again", { viewModel.load() })
                    }
                    state.isLoading || settings == null ->
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    else -> {
                        val isDark = colors.isDark
                        val editorColors = EditorColors(
                            dark = isDark,
                            text = colors.ink.toArgb(),
                            lineNumbers = colors.muted.toArgb(),
                            gutter = colors.panel.toArgb()
                        )
                        key(isDark, state.epoch) {
                            AndroidView(
                                factory = { base ->
                                    val style = if (isDark) R.style.Views_Dark else R.style.Views_Light
                                    CodeEditor(
                                        ContextThemeWrapper(base, style),
                                        viewModel.currentText(), viewModel.currentVersion(), viewModel.currentSelection(),
                                        state.firstLine
                                    ).apply {
                                        onEdit = viewModel::onEdit
                                        onCursor = viewModel::onCursor
                                        onShortcut = { code, shift ->
                                            when (code) {
                                                KeyEvent.KEYCODE_S -> if (viewModel.state.value.isUnsaved) viewModel.save()
                                                KeyEvent.KEYCODE_F -> openFind()
                                                KeyEvent.KEYCODE_G -> panel = Panel.GO_TO_LINE
                                                KeyEvent.KEYCODE_Z -> change(if (shift) viewModel.redo() else viewModel.undo())
                                                KeyEvent.KEYCODE_Y -> change(viewModel.redo())
                                            }
                                            code in SHORTCUTS
                                        }
                                        editor = this
                                    }
                                },
                                update = {
                                    it.setStyle(editorColors, settings.first, settings.second)
                                    // Colors that were made for another part would land in the wrong places.
                                    if (highlights.epoch == state.epoch) it.setHighlights(highlights)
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

    val dismiss = { panel = null }
    when (panel) {
        null -> Unit
        Panel.GO_TO_LINE -> GoToLine(state.totalLines, dismiss) {
            panel = null
            show(viewModel.goToLine(it))
        }
        Panel.CHARSET -> CharsetSheet(state, viewModel, dismiss)
        Panel.MENU -> Sheet(dismiss) {
            fun then(action: () -> Unit) {
                panel = null
                action()
            }
            val item = FileItem(viewModel.uri, state.name, false, null, 0L, 0L)
            val savedOnly = if (state.isUnsaved) "The saved file, without your changes" else null
            SheetHeader(state.name, false, state.place.ifEmpty { null })
            GroupLine()
            ActionRow(Icons.Outlined.FindReplace, "Find and replace", { then(openFind) })
            ActionRow(Icons.Outlined.Numbers, "Go to line", { panel = Panel.GO_TO_LINE })
            ActionRow(Icons.Outlined.Translate, "Character set", { panel = Panel.CHARSET })
            ActionRow(Icons.Outlined.SaveAs, "Save copy", { then { viewModel.saveCopy(null) } })
            ActionRow(Icons.Outlined.Share, "Share", { then { share(context, services.files, listOf(item)) } }, savedOnly)
            ActionRow(
                Icons.AutoMirrored.Outlined.OpenInNew, "Open with",
                { then { openWith(context, services.files, viewModel.uri, state.name) } }, savedOnly
            )
            ActionRow(Icons.Outlined.Info, "Details", { then { onShowDetails(viewModel.uri) } })
        }
    }

    state.question?.let { LeaveQuestion(it, state.name, viewModel, onStay) }
}

private val SHORTCUTS = setOf(
    KeyEvent.KEYCODE_S, KeyEvent.KEYCODE_F, KeyEvent.KEYCODE_G, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y
)

@Composable
private fun FindBar(
    query: String,
    replacement: String,
    matches: List<Int>,
    cursor: Int,
    matchCapitals: Boolean,
    wholeWords: Boolean,
    onQuery: (String) -> Unit,
    onReplacement: (String) -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onMatchCapitals: () -> Unit,
    onWholeWords: () -> Unit,
    onDone: () -> Unit
) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val place = matches.binarySearch(cursor)
    val keys = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrect = false, imeAction = ImeAction.Search)
    val mono = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace)

    Column(
        modifier = Modifier.fillMaxWidth().background(palette.panel).padding(start = 12.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = query,
                onValueChange = onQuery,
                label = { Text("Find") },
                suffix = {
                    if (query.isNotEmpty()) Text(
                        text = when {
                            matches.isEmpty() -> "none"
                            place >= 0 -> "${place + 1} of ${matches.size}"
                            else -> "${matches.size}"
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                },
                singleLine = true,
                textStyle = mono,
                keyboardOptions = keys,
                keyboardActions = KeyboardActions(onSearch = { onNext() }),
                modifier = Modifier.weight(1f).focusRequester(focus)
            )
            BarButton(Icons.Outlined.KeyboardArrowUp, "Previous match", onPrevious, enabled = query.isNotEmpty())
            BarButton(Icons.Outlined.KeyboardArrowDown, "Next match", onNext, enabled = query.isNotEmpty())
            BarButton(Icons.Outlined.Close, "Close find", onDone)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = replacement,
                onValueChange = onReplacement,
                label = { Text("Replace with") },
                singleLine = true,
                textStyle = mono,
                keyboardOptions = keys.copy(imeAction = ImeAction.Done),
                modifier = Modifier.weight(1f)
            )
            PlainButton("Replace", onReplace, enabled = matches.isNotEmpty())
            PlainButton("All", onReplaceAll, enabled = matches.isNotEmpty())
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("Match capitals", matchCapitals, onMatchCapitals)
            ChoiceChip("Whole words", wholeWords, onWholeWords)
        }
    }
}

@Composable
private fun StatusBar(state: EditorState, onLine: () -> Unit, onCharset: () -> Unit) {
    val kind = FileNames.extension(state.name).uppercase()
    Row(
        modifier = Modifier.fillMaxWidth().background(palette.panel).padding(horizontal = 10.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        InfoChip("Ln ${state.line}, Col ${state.column}", onLine)
        InfoChip(state.format.label, onCharset)
        Text(
            text = listOf(kind, Amounts.size(state.size)).filter { it.isNotEmpty() }.joinToString(", "),
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            maxLines = 1,
            modifier = Modifier.weight(1f).padding(end = 6.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.End
        )
    }
}

@Composable
private fun LargeNote() {
    Row(
        modifier = Modifier.fillMaxWidth().background(palette.soft).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Info, null, Modifier.size(20.dp), tint = palette.onSoft)
        Text(
            "Large file. Code colours are off to keep it quick.",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSoft
        )
    }
}

/** Goes through a large file, part by part. */
@Composable
private fun PartBar(state: EditorState, onBefore: () -> Unit, onAfter: () -> Unit) {
    FootBar {
        BarButton(Icons.Outlined.ChevronLeft, "Previous part", onBefore, enabled = state.hasPartBefore)
        Text(
            text = "${Amounts.number(state.totalLines)} lines",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            modifier = Modifier.weight(1f)
        )
        BarButton(Icons.Outlined.ChevronRight, "Next part", onAfter, enabled = state.hasPartAfter)
    }
}

@Composable
private fun GoToLine(lines: Int, onDismiss: () -> Unit, onGo: (Int) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val number = text.toIntOrNull()?.takeIf { it in 1..lines }

    Question("Go to line", onDismiss) {
        OutlinedTextField(
            value = text,
            onValueChange = { new -> text = new.filter { it.isDigit() }.take(9) },
            label = { Text("Line, 1 to ${Amounts.number(lines)}") },
            singleLine = true,
            isError = text.isNotEmpty() && number == null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { number?.let(onGo) }),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 24.dp).focusRequester(focus)
        )
        ButtonRow {
            PlainButton("Cancel", onDismiss)
            FilledButton("Go", { number?.let(onGo) }, enabled = number != null)
        }
    }
}

@Composable
private fun CharsetSheet(state: EditorState, viewModel: EditorViewModel, onDismiss: () -> Unit) {
    var savesIn by remember { mutableStateOf(false) }
    var showsAll by remember { mutableStateOf(false) }
    val current = CharsetChoices.labelOf(state.format.charset)

    Sheet(onDismiss) {
        SheetTitle("Character set", "The app read this file as $current.")
        Segments(
            listOf("Read again as", "Save in"), if (savesIn) 1 else 0, { savesIn = it == 1 },
            Modifier.padding(start = 24.dp, bottom = 8.dp)
        )
        val choices = if (showsAll) CharsetChoices.all else CharsetChoices.all.take(CharsetChoices.COMMON)
        for (choice in choices) {
            PickRow(choice.label, choice.label == current, {
                onDismiss()
                if (savesIn) viewModel.saveIn(choice.charset) else viewModel.readAgain(choice.charset)
            }, choice.hint)
        }
        if (!showsAll) ActionRow(Icons.Outlined.ExpandMore, "More character sets", { showsAll = true })
    }
}

@Composable
private fun LeaveQuestion(question: EditorQuestion, name: String, viewModel: EditorViewModel, onStay: () -> Unit) {
    val then = question.then
    val stay = {
        viewModel.ask(null)
        if (then == Leave.OTHER) onStay()
    }
    when (question) {
        is EditorQuestion.Unsaved -> Question("Save your changes?", stay, "$name has changes that aren't saved yet.") {
            ButtonColumn {
                FilledButton("Save", { viewModel.save(then) }, Modifier.fillMaxWidth())
                TonalButton("Leave without saving", { viewModel.discard(question.then) }, Modifier.fillMaxWidth())
                PlainButton("Keep editing", stay, Modifier.fillMaxWidth())
            }
        }
        is EditorQuestion.ChangedByOther -> Question(
            "The file has changed", stay,
            "Another app changed \"$name\" since you opened it. Overwriting replaces those changes with yours."
        ) {
            ButtonColumn {
                FilledButton("Save a copy", { viewModel.saveCopy(then) }, Modifier.fillMaxWidth())
                TonalButton("Overwrite", { viewModel.save(then, overwrite = true) }, Modifier.fillMaxWidth())
                PlainButton("Cancel", stay, Modifier.fillMaxWidth())
            }
        }
        is EditorQuestion.DoesNotFit -> Question(
            "Save as UTF-8?", stay,
            "The ${CharsetChoices.labelOf(question.format.charset)} character set has no place for some of the " +
                "characters in this text. UTF-8 holds them all."
        ) {
            ButtonRow {
                PlainButton("Cancel", stay)
                FilledButton("Save as UTF-8", { viewModel.save(then, asUtf8 = true) })
            }
        }
        is EditorQuestion.NotSaved -> Question(
            "\"$name\" was not saved", stay, question.reason + " Your changes are still here."
        ) {
            ButtonRow {
                PlainButton("Cancel", stay)
                FilledButton("Save a copy", { viewModel.saveCopy(then) })
            }
        }
    }
}
