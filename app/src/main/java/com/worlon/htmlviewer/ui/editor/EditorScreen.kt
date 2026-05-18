package com.worlon.htmlviewer.ui.editor

import android.net.Uri
import android.text.format.Formatter
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(
    viewModel: EditorViewModel,
    fileUri: Uri,
    onBack: () -> Unit,
    onNavigateToPreview: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val textState by viewModel.text.collectAsState()
    val fileName by viewModel.fileName.collectAsState()
    val fileItem by viewModel.fileItem.collectAsState()
    val isUnsaved by viewModel.isUnsaved.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()

    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    var lastViewModelText by remember { mutableStateOf("") }

    // Sync state from ViewModel
    LaunchedEffect(textState) {
        if (textState != lastViewModelText) {
            textFieldValue = TextFieldValue(textState)
            lastViewModelText = textState
        }
    }

    var showSearchBar by remember { mutableStateOf(false) }

    // Compute lines
    val linesCount = textFieldValue.text.count { it == '\n' } + 1
    val lineNumbersText = (1..linesCount).joinToString("\n")

    // Compute cursor line/column
    val cursorOffset = textFieldValue.selection.start
    val textBeforeCursor = textFieldValue.text.take(cursorOffset)
    val cursorLine = textBeforeCursor.count { it == '\n' } + 1
    val cursorColumn = cursorOffset - textBeforeCursor.lastIndexOf('\n')

    val extension = fileName.substringAfterLast('.', "").lowercase()
    val isPreviewAvailable = extension in listOf("html", "htm", "md", "csv")
    val isHugeFile = textFieldValue.text.length > 20000

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = fileName + if (isUnsaved) " *" else "",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                    },
                    actions = {
                        IconButton(
                            onClick = { viewModel.saveContent() },
                            enabled = isUnsaved
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = "Save")
                        }

                        IconButton(
                            onClick = {
                                viewModel.undo()
                                // Force sync immediately
                                lastViewModelText = ""
                            },
                            enabled = viewModel.canUndo()
                        ) {
                            Icon(Icons.Filled.Undo, contentDescription = "Undo")
                        }

                        IconButton(
                            onClick = {
                                viewModel.redo()
                                // Force sync immediately
                                lastViewModelText = ""
                            },
                            enabled = viewModel.canRedo()
                        ) {
                            Icon(Icons.Filled.Redo, contentDescription = "Redo")
                        }

                        IconButton(onClick = { showSearchBar = !showSearchBar }) {
                            Icon(Icons.Filled.Search, contentDescription = "Find")
                        }
                    }
                )

                AnimatedVisibility(visible = showSearchBar) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text("Find text...") },
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp),
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                                    }
                                }
                            }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        TextButton(onClick = { showSearchBar = false }) {
                            Text("Done")
                        }
                    }
                }
            }
        },
        bottomBar = {
            Column {
                // Bottom Status Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val sizeStr = fileItem?.let { Formatter.formatShortFileSize(context, it.size) } ?: "0 B"
                    Text(
                        text = "Ln $cursorLine, Col $cursorColumn",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${extension.uppercase()} | UTF-8" + if (isHugeFile) " (Syntax Disabled)" else "",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = sizeStr,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Preview/Code Tab Bar if preview is available
                if (isPreviewAvailable && onNavigateToPreview != null) {
                    TabRow(selectedTabIndex = 1) {
                        Tab(
                            selected = false,
                            onClick = onNavigateToPreview,
                            text = { Text("Preview") }
                        )
                        Tab(
                            selected = true,
                            onClick = { /* Stay here */ },
                            text = { Text("Code") }
                        )
                    }
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            } else {
                val verticalScrollState = rememberScrollState()
                val horizontalScrollState = rememberScrollState()

                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(verticalScrollState)
                ) {
                    // Line numbers column
                    Text(
                        text = lineNumbersText,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                            .padding(vertical = 12.dp, horizontal = 8.dp)
                            .width(IntrinsicSize.Min)
                    )

                    Divider(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(1.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant
                    )

                    // Text Editor Field
                    BasicTextField(
                        value = textFieldValue,
                        onValueChange = {
                            textFieldValue = it
                            if (it.text != lastViewModelText) {
                                viewModel.onTextChange(it.text)
                                lastViewModelText = it.text
                            }
                        },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        ),
                        visualTransformation = remember(extension, searchQuery) {
                            SyntaxHighlightTransformation(extension, searchQuery)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(horizontalScrollState)
                            .padding(vertical = 12.dp, horizontal = 12.dp),
                        keyboardOptions = KeyboardOptions.Default
                    )
                }
            }
        }
    }
}

class SyntaxHighlightTransformation(
    private val extension: String,
    private val searchQuery: String
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = highlightSyntax(text.text, extension, searchQuery)
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

fun highlightSyntax(text: String, ext: String, searchQuery: String): AnnotatedString {
    return buildAnnotatedString {
        append(text)

        // 1. Regular Code Highlighting
        // PERFORMANCE FIX: Disable Regex highlighting for huge files to prevent UI freeze
        if (text.length <= 20000) {
            when (ext.lowercase()) {
                "html", "htm", "xml" -> {
                    val tagRegex = "<[^>]+>".toRegex()
                    tagRegex.findAll(text).forEach { match ->
                        val range = match.range
                        addStyle(
                            SpanStyle(color = Color(0xFF00696B), fontWeight = FontWeight.Bold),
                            range.first, range.last + 1
                        )
                        
                        val attrRegex = "\\s+([a-zA-Z0-9_-]+)(?=\\s*=)".toRegex()
                        attrRegex.findAll(match.value).forEach { attrMatch ->
                            val start = range.first + attrMatch.range.first
                            val end = range.first + attrMatch.range.last + 1
                            addStyle(
                                SpanStyle(color = Color(0xFF4B607A)),
                                start, end
                            )
                        }
                        
                        val quoteRegex = "\"([^\"]*)\"".toRegex()
                        quoteRegex.findAll(match.value).forEach { quoteMatch ->
                            val start = range.first + quoteMatch.range.first
                            val end = range.first + quoteMatch.range.last + 1
                            addStyle(
                                SpanStyle(color = Color(0xFF9C4B7B)),
                                start, end
                            )
                        }
                    }
                }
                "js", "mjs", "json" -> {
                    val keywords = setOf(
                        "const", "let", "var", "function", "return", "if", "else", "for", 
                        "while", "do", "switch", "case", "break", "continue", "class", 
                        "export", "import", "from", "true", "false", "null", "undefined"
                    )
                    
                    val wordRegex = "\\b[a-zA-Z_][a-zA-Z0-9_]*\\b".toRegex()
                    wordRegex.findAll(text).forEach { match ->
                        if (keywords.contains(match.value)) {
                            addStyle(
                                SpanStyle(color = Color(0xFF00696B), fontWeight = FontWeight.Bold),
                                match.range.first, match.range.last + 1
                            )
                        }
                    }
                    
                    val stringRegex = "\"[^\"]*\"|'[^']*'".toRegex()
                    stringRegex.findAll(text).forEach { match ->
                        addStyle(
                            SpanStyle(color = Color(0xFF9C4B7B)),
                            match.range.first, match.range.last + 1
                        )
                    }
                }
                "css" -> {
                    val selectorRegex = "[\\.#][a-zA-Z0-9_-]+".toRegex()
                    selectorRegex.findAll(text).forEach { match ->
                        addStyle(
                            SpanStyle(color = Color(0xFF00696B), fontWeight = FontWeight.Bold),
                            match.range.first, match.range.last + 1
                        )
                    }
                    
                    val propertyRegex = "([a-zA-Z-]+)\\s*:".toRegex()
                    propertyRegex.findAll(text).forEach { match ->
                        val range = match.groups[1]?.range
                        if (range != null) {
                            addStyle(
                                SpanStyle(color = Color(0xFF4B607A)),
                                range.first, range.last + 1
                            )
                        }
                    }
                }
            }
        }

        // 2. Find/Search query Highlighting
        if (searchQuery.isNotEmpty()) {
            var index = text.indexOf(searchQuery, ignoreCase = true)
            while (index >= 0) {
                addStyle(
                    SpanStyle(background = Color(0xFFFFF176), color = Color.Black),
                    index, index + searchQuery.length
                )
                index = text.indexOf(searchQuery, index + 1, ignoreCase = true)
            }
        }
    }
}
