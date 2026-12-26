package com.worlon.htmlviewer.ui.library

import android.text.format.DateFormat
import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.ui.common.DeleteDialog
import com.worlon.htmlviewer.ui.common.DetailsDialog
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.common.NameDialog
import com.worlon.htmlviewer.ui.common.rememberFolderPicker
import java.util.Date

/** What is asked about a file. It holds the file itself, so a question can't end up at another one. */
private sealed interface Question {
    class Create(val isFolder: Boolean, val suggestedName: String) : Question
    class Menu(val item: FileItem) : Question
    class Rename(val item: FileItem) : Question
    class Details(val item: FileItem) : Question
    class Delete(val item: FileItem) : Question
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    onOpenFile: (FileItem) -> Unit,
    settingsContent: @Composable () -> Unit
) {
    val selectedTab by viewModel.tab.collectAsState()
    val openFolder by viewModel.openFolder.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val isGridView by viewModel.isGridView.collectAsState()
    val message by viewModel.message.collectAsState()

    var question by remember { mutableStateOf<Question?>(null) }
    val ask = { it: Question -> question = it }

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    val open = { item: FileItem -> if (item.isDirectory) viewModel.openFolder(item) else onOpenFile(item) }

    // The one that is composed last goes first.
    BackHandler(enabled = openFolder != null) { viewModel.back() }
    BackHandler(enabled = searchQuery != null) { viewModel.setSearchQuery(null) }

    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(message) {
        message?.let {
            snackbar.showSnackbar(it, duration = SnackbarDuration.Long)
            viewModel.message.value = null
        }
    }

    // Folders open from the Library tab too, and then show as a part of Home.
    val tab = if (openFolder != null) Tab.HOME else selectedTab ?: return

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searchQuery != null) {
                        SearchField(searchQuery.orEmpty(), viewModel::setSearchQuery)
                    } else {
                        Text(
                            text = openFolder?.name ?: when (tab) {
                                Tab.HOME -> "HTML Editor"
                                Tab.LIBRARY -> "Library"
                                Tab.SETTINGS -> "Settings"
                            },
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    if (openFolder != null) {
                        IconButton(onClick = viewModel::back) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                    }
                },
                actions = {
                    if (tab == Tab.HOME) {
                        IconButton(onClick = { viewModel.setSearchQuery(if (searchQuery == null) "" else null) }) {
                            Icon(
                                imageVector = if (searchQuery != null) Icons.Filled.Close else Icons.Filled.Search,
                                contentDescription = if (searchQuery != null) "Close search" else "Search"
                            )
                        }
                        SortButton(viewModel::setSortType)
                        IconButton(onClick = viewModel::toggleViewMode) {
                            Icon(
                                imageVector = if (isGridView) Icons.Filled.ViewList else Icons.Filled.GridView,
                                contentDescription = "Toggle View Mode"
                            )
                        }
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
        floatingActionButton = { if (tab == Tab.HOME) AddButton(ask) },
        bottomBar = { if (openFolder == null) TabBar(tab, viewModel::selectTab) }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            when (tab) {
                Tab.SETTINGS -> settingsContent()
                Tab.LIBRARY -> ShortcutList(viewModel, open, ask)
                Tab.HOME -> FileList(viewModel, isGridView, open, ask)
            }
        }
    }

    val dismiss = { question = null }
    when (val q = question) {
        null -> Unit
        is Question.Create -> NameDialog(
            title = if (q.isFolder) "New Folder" else "New File",
            initialName = q.suggestedName,
            button = "Create",
            onDismiss = dismiss,
            onSubmit = { viewModel.create(it, q.isFolder) }
        )
        is Question.Menu -> FileMenu(q.item, viewModel, dismiss, ask)
        is Question.Rename -> NameDialog(
            title = if (q.item.isDirectory) "Rename folder" else "Rename file",
            initialName = q.item.name,
            button = "Rename",
            onDismiss = dismiss,
            onSubmit = { viewModel.rename(q.item, it) }
        )
        is Question.Details -> DetailsDialog(q.item, viewModel.files.describe(q.item.uri), dismiss)
        is Question.Delete -> DeleteDialog(q.item, viewModel.files, dismiss) {
            viewModel.delete(q.item)
            dismiss()
        }
    }
}

@Composable
private fun SearchField(query: String, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    TextField(
        value = query,
        onValueChange = onChange,
        placeholder = { Text("Search files...") },
        singleLine = true,
        colors = TextFieldDefaults.colors(
            focusedContainerColor = Color.Transparent,
            unfocusedContainerColor = Color.Transparent,
            disabledContainerColor = Color.Transparent,
        ),
        modifier = Modifier.fillMaxWidth().focusRequester(focus)
    )
}

@Composable
private fun SortButton(onSort: (SortType) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { isOpen = true }) {
            Icon(Icons.Filled.Sort, contentDescription = "Sort")
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for (type in SortType.values()) {
                DropdownMenuItem(text = { Text(type.label) }, onClick = { onSort(type); isOpen = false })
            }
        }
    }
}

@Composable
private fun AddButton(ask: (Question) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    fun create(isFolder: Boolean, name: String) {
        isOpen = false
        ask(Question.Create(isFolder, name))
    }
    Box(contentAlignment = Alignment.BottomEnd) {
        FloatingActionButton(
            onClick = { isOpen = !isOpen },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(if (isOpen) Icons.Filled.Close else Icons.Filled.Add, contentDescription = "Add New")
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }, offset = DpOffset(0.dp, (-60).dp)) {
            DropdownMenuItem(
                text = { Text("New HTML File") },
                leadingIcon = { Icon(Icons.Filled.Code, contentDescription = null) },
                onClick = { create(false, "index.html") }
            )
            DropdownMenuItem(
                text = { Text("New Custom File") },
                leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                onClick = { create(false, "untitled.txt") }
            )
            DropdownMenuItem(
                text = { Text("New Folder") },
                leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                onClick = { create(true, "New Folder") }
            )
        }
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceVariant, tonalElevation = 0.dp) {
        for (tab in Tab.values()) {
            NavigationBarItem(
                selected = tab == selected,
                onClick = { if (tab != selected) onSelect(tab) },
                icon = {
                    when (tab) {
                        Tab.HOME -> Icon(Icons.Outlined.Folder, contentDescription = "Home")
                        Tab.LIBRARY -> Icon(Icons.Outlined.StarBorder, contentDescription = "Library")
                        Tab.SETTINGS -> Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            )
        }
    }
}

/** The files of one folder. Folders come first, as cards on Home and as rows further in. */
@Composable
private fun FileList(
    viewModel: LibraryViewModel,
    isGridView: Boolean,
    open: (FileItem) -> Unit,
    ask: (Question) -> Unit
) {
    val listing by viewModel.listing.collectAsState()
    val openFolder by viewModel.openFolder.collectAsState()
    val isRoot = openFolder == null

    when (val result = listing) {
        Listing.Loading -> SkeletonLoadingList()
        is Listing.Failed -> {
            val pickFolder = rememberFolderPicker(viewModel::useAsDefaultFolder)
            MessagePanel(Icons.Outlined.FolderOff, "This folder can't be shown", result.message) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = viewModel::refresh) { Text("Try Again") }
                    if (isRoot) Button(onClick = pickFolder) { Text("Choose a Folder") }
                }
            }
        }
        is Listing.Files -> when {
            result.all.isEmpty() -> MessagePanel(Icons.Outlined.FolderOpen, "No files here yet", "Tap + to make the first one.")
            result.shown.isEmpty() -> MessagePanel(Icons.Filled.Search, "No files found", "No name in this folder matches your search.")
            else -> {
                val (folders, files) = result.shown.partition { it.isDirectory }
                val asCards = isRoot && !isGridView
                val fullWidth: (FileItem) -> Boolean = { !isGridView && !(asCards && it.isDirectory) }
                // Another folder starts at its own top.
                key(openFolder?.uri) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (isGridView) 150.dp else 320.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = if (isGridView) 12.dp else 0.dp,
                            end = if (isGridView) 12.dp else 0.dp,
                            bottom = 88.dp
                        )
                    ) {
                        if (isRoot && folders.isNotEmpty()) header("Folders")
                        items(
                            items = folders,
                            key = { it.uri.toString() },
                            span = { GridItemSpan(if (fullWidth(it)) maxLineSpan else 1) }
                        ) { item ->
                            val menu = { ask(Question.Menu(item)) }
                            when {
                                isGridView -> GridFileCard(item, { open(item) }, menu)
                                asCards -> FolderCard(item, { open(item) }, menu)
                                else -> ListFileRow(item, { open(item) }, menu)
                            }
                        }
                        if (isRoot && files.isNotEmpty()) header("Files")
                        items(
                            items = files,
                            key = { it.uri.toString() },
                            span = { GridItemSpan(if (fullWidth(it)) maxLineSpan else 1) }
                        ) { item ->
                            val menu = { ask(Question.Menu(item)) }
                            if (isGridView) GridFileCard(item, { open(item) }, menu) else ListFileRow(item, { open(item) }, menu)
                        }
                    }
                }
            }
        }
    }
}

private fun androidx.compose.foundation.lazy.grid.LazyGridScope.header(text: String) =
    item(key = "header $text", span = { GridItemSpan(maxLineSpan) }) { SectionTitle(text) }

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
    )
}

@Composable
private fun ShortcutList(viewModel: LibraryViewModel, open: (FileItem) -> Unit, ask: (Question) -> Unit) {
    val starred = viewModel.starredFolders.collectAsState().value ?: return
    val recent = viewModel.recentFiles.collectAsState().value ?: return
    if (starred.isEmpty() && recent.isEmpty()) {
        MessagePanel(
            Icons.Outlined.StarBorder,
            "Nothing here yet",
            "Files that you open show up here. To keep a folder here, tap the three dots beside it on Home and star it."
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (starred.isNotEmpty()) {
            item { SectionTitle("Starred Folders") }
            items(starred, key = { "starred ${it.uri}" }) { folder ->
                FolderCard(folder, { open(folder) }, { ask(Question.Menu(folder)) })
            }
        }
        if (recent.isNotEmpty()) {
            item { SectionTitle("Recent files") }
            items(recent, key = { "recent ${it.uri}" }) { file ->
                RecentListCard(file, { open(file) }, { ask(Question.Menu(file)) })
            }
        }
    }
}

@Composable
private fun FileMenu(item: FileItem, viewModel: LibraryViewModel, onDismiss: () -> Unit, ask: (Question) -> Unit) {
    val starred by viewModel.starredFolders.collectAsState()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(item.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                if (item.isDirectory) {
                    val isStarred = starred.orEmpty().any { it.uri == item.uri }
                    MenuRow(if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder, if (isStarred) "Unstar" else "Star") {
                        viewModel.toggleStar(item)
                        onDismiss()
                    }
                }
                val canManage = viewModel.files.canManage(item.uri)
                if (canManage) MenuRow(Icons.Filled.Edit, "Rename") { ask(Question.Rename(item)) }
                MenuRow(Icons.Filled.Info, "Details") { ask(Question.Details(item)) }
                if (canManage) {
                    MenuRow(Icons.Filled.Delete, "Delete", MaterialTheme.colorScheme.error) { ask(Question.Delete(item)) }
                }
            }
        },
        confirmButton = {}
    )
}

@Composable
private fun MenuRow(icon: ImageVector, label: String, color: Color = MaterialTheme.colorScheme.primary, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.textButtonColors(contentColor = color)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null)
            Spacer(modifier = Modifier.width(16.dp))
            Text(label, fontSize = 16.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ListFileRow(
    item: FileItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val icon = getFileIcon(item)
        val tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
        
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(40.dp)
        )
        
        Spacer(modifier = Modifier.width(16.dp))
        
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val context = LocalContext.current
            val details = if (item.isDirectory) {
                "Folder"
            } else {
                val size = Formatter.formatShortFileSize(context, item.size)
                val date = DateFormat.getMediumDateFormat(context).format(Date(item.lastModified))
                if (item.lastModified > 0) "$size • $date" else size
            }
            Text(
                text = details,
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(onClick = onLongClick) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun GridFileCard(
    item: FileItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(4.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .heightIn(min = 130.dp),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = onLongClick, modifier = Modifier.align(Alignment.TopEnd)) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(start = 12.dp, top = 20.dp, end = 12.dp, bottom = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            val icon = getFileIcon(item)
            val tint = if (item.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
            
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(48.dp)
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Text(
                text = item.name,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            }
        }
    }
}

@Composable
private fun timeAgo(time: Long): String? {
    val now = System.currentTimeMillis()
    return when {
        time <= 0L -> null
        now - time < DateUtils.MINUTE_IN_MILLIS -> "Just now"
        else -> DateUtils.getRelativeTimeSpanString(time, now, DateUtils.MINUTE_IN_MILLIS).toString()
    }
}

private fun getFileIcon(item: FileItem): ImageVector {
    if (item.isDirectory) return Icons.Filled.Folder
    
    val ext = item.name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "html", "htm", "xhtml" -> Icons.Filled.Code
        "css" -> Icons.Filled.Code
        "js", "mjs" -> Icons.Filled.Code
        "json" -> Icons.Filled.Code
        "xml" -> Icons.Filled.Code
        "csv" -> Icons.Filled.GridOn
        "md" -> Icons.Filled.Description
        "srt", "vtt" -> Icons.Filled.Subtitles
        else -> Icons.Outlined.Description
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun FolderCard(item: FileItem, onClick: () -> Unit, onMenuClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                }
                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(item.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("Folder", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecentListCard(item: FileItem, onClick: () -> Unit, onMenuClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.secondary),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = FileNames.extension(item.name).uppercase().take(4).ifEmpty { "FILE" },
                    color = MaterialTheme.colorScheme.onSecondary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val context = LocalContext.current
                val size = Formatter.formatShortFileSize(context, item.size)
                Text(listOfNotNull(timeAgo(item.openedAt), size).joinToString(" • "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(onClick = onMenuClick) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
            }
        }
    }
}

@Composable
private fun PulseSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "loading")
    val alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "alpha"
    )
    Box(modifier = modifier.background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = alpha / 2)))
}

@Composable
private fun SkeletonLoadingList() {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        repeat(3) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    PulseSkeleton(modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)))
                    Spacer(modifier = Modifier.height(16.dp))
                    PulseSkeleton(modifier = Modifier.height(15.dp).fillMaxWidth(0.5f))
                    Spacer(modifier = Modifier.height(8.dp))
                    PulseSkeleton(modifier = Modifier.height(13.dp).fillMaxWidth(0.3f))
                }
            }
        }
    }
}
