package com.worlon.htmlviewer.ui.library

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.DpOffset
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.SettingsRepository
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    settingsRepository: SettingsRepository,
    onOpenFile: (FileItem) -> Unit,
    settingsContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    val currentFolderUri by viewModel.currentFolderUri.collectAsState()
    val folderHistory by viewModel.folderHistory.collectAsState()
    val files by viewModel.filteredFiles.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val sortType by viewModel.sortType.collectAsState()
    val isGridView by viewModel.isGridView.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val recentFiles by viewModel.recentFiles.collectAsState()
    val starredFolders by viewModel.starredFolders.collectAsState()

    var showSearch by remember { mutableStateOf(false) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createTypeIsFolder by remember { mutableStateOf(false) }
    var selectedFileForMenu by remember { mutableStateOf<FileItem?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showDetailsSheet by remember { mutableStateOf(false) }
    
    val defaultScreenSetting by settingsRepository.defaultScreenFlow.collectAsState(initial = "home")
    var selectedTab by remember { mutableIntStateOf(0) }

    LaunchedEffect(defaultScreenSetting) {
        selectedTab = when (defaultScreenSetting) {
            "library" -> 1
            "settings" -> 2
            else -> 0
        }
    }

    // Dialog Input State
    var textInputState by remember { mutableStateOf("") }

    // Intercept back button if history is not empty
    BackHandler(enabled = folderHistory.isNotEmpty()) {
        viewModel.navigateBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (showSearch) {
                        TextField(
                            value = searchQuery,
                            onValueChange = { viewModel.setSearchQuery(it) },
                            placeholder = { Text("Search files...") },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                unfocusedContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                                disabledContainerColor = androidx.compose.ui.graphics.Color.Transparent,
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        val isRoot = folderHistory.isEmpty()
                        val titleText = if (isRoot) "HTML Editor" else {
                            currentFolderUri?.lastPathSegment?.let { Uri.decode(it) } ?: "Library"
                        }
                        Text(
                            text = titleText,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 20.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    if (folderHistory.isNotEmpty()) {
                        IconButton(onClick = { viewModel.navigateBack() }) {
                            Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                        }
                    } else {
                        IconButton(onClick = { /* Open Drawer Placeholder */ }) {
                            Icon(Icons.Filled.Menu, contentDescription = "Menu")
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        showSearch = !showSearch
                        if (!showSearch) {
                            viewModel.setSearchQuery("")
                        }
                    }) {
                        Icon(
                            imageVector = if (showSearch) Icons.Filled.Close else Icons.Filled.Search,
                            contentDescription = "Search"
                        )
                    }
                    if (folderHistory.isEmpty()) {
                        IconButton(onClick = { showCreateDialog = true }) {
                            Icon(Icons.Filled.Add, contentDescription = "Add")
                        }
                    } else {
                        var showSortMenu by remember { mutableStateOf(false) }
                        IconButton(onClick = { showSortMenu = true }) {
                            Icon(Icons.Filled.Sort, contentDescription = "Sort")
                        }
                        DropdownMenu(
                        expanded = showSortMenu,
                        onDismissRequest = { showSortMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Name (A to Z)") },
                            onClick = { viewModel.setSortType(SortType.NAME_ASC); showSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Name (Z to A)") },
                            onClick = { viewModel.setSortType(SortType.NAME_DESC); showSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Date (Newest first)") },
                            onClick = { viewModel.setSortType(SortType.DATE_NEWEST); showSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Date (Oldest first)") },
                            onClick = { viewModel.setSortType(SortType.DATE_OLDEST); showSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Size (Largest)") },
                            onClick = { viewModel.setSortType(SortType.SIZE_LARGEST); showSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Size (Smallest)") },
                            onClick = { viewModel.setSortType(SortType.SIZE_SMALLEST); showSortMenu = false }
                        )
                        DropdownMenuItem(
                            text = { Text("Type") },
                            onClick = { viewModel.setSortType(SortType.TYPE); showSortMenu = false }
                        )
                    }
                }
                if (folderHistory.isNotEmpty()) {
                    IconButton(onClick = { viewModel.toggleViewMode() }) {
                        Icon(
                            imageVector = if (isGridView) Icons.Filled.ViewList else Icons.Filled.GridView,
                            contentDescription = "Toggle View Mode"
                        )
                    }
                }
            }
        )
    },
        floatingActionButton = {
            var showFabMenu by remember { mutableStateOf(false) }
            Box(contentAlignment = Alignment.BottomEnd) {
                FloatingActionButton(
                    onClick = { showFabMenu = !showFabMenu },
                    containerColor = androidx.compose.ui.graphics.Color(0xFF00696B),
                    contentColor = androidx.compose.ui.graphics.Color.White,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(
                        imageVector = if (showFabMenu) Icons.Filled.Close else Icons.Filled.Add,
                        contentDescription = "Add New"
                    )
                }

                DropdownMenu(
                    expanded = showFabMenu,
                    onDismissRequest = { showFabMenu = false },
                    offset = DpOffset(0.dp, (-60).dp)
                ) {
                    DropdownMenuItem(
                        text = { Text("New HTML File") },
                        leadingIcon = { Icon(Icons.Filled.Code, contentDescription = null) },
                        onClick = {
                            createTypeIsFolder = false
                            textInputState = "index.html"
                            showCreateDialog = true
                            showFabMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New Custom File") },
                        leadingIcon = { Icon(Icons.Outlined.Description, contentDescription = null) },
                        onClick = {
                            createTypeIsFolder = false
                            textInputState = "untitled.txt"
                            showCreateDialog = true
                            showFabMenu = false
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("New Folder") },
                        leadingIcon = { Icon(Icons.Outlined.Folder, contentDescription = null) },
                        onClick = {
                            createTypeIsFolder = true
                            textInputState = "New Folder"
                            showCreateDialog = true
                            showFabMenu = false
                        }
                    )
                }
            }
        },
        bottomBar = {
            if (folderHistory.isEmpty()) {
                NavigationBar(
                    containerColor = androidx.compose.ui.graphics.Color(0xFFEBECEC),
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        icon = { Icon(Icons.Outlined.Folder, contentDescription = "Home") },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = androidx.compose.ui.graphics.Color(0xFFD8EDEA),
                            selectedIconColor = androidx.compose.ui.graphics.Color(0xFF00696B)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        icon = { Icon(Icons.Outlined.StarBorder, contentDescription = "Library") },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = androidx.compose.ui.graphics.Color(0xFFD8EDEA),
                            selectedIconColor = androidx.compose.ui.graphics.Color(0xFF00696B)
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                        colors = NavigationBarItemDefaults.colors(
                            indicatorColor = androidx.compose.ui.graphics.Color(0xFFD8EDEA),
                            selectedIconColor = androidx.compose.ui.graphics.Color(0xFF00696B)
                        )
                    )
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            if (selectedTab == 2) {
                settingsContent()
            } else if (isLoading) {
                SkeletonLoadingList()
            } else if (selectedTab == 1) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFF6F7F7)),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    if (starredFolders.isNotEmpty()) {
                        item {
                            Text(
                                text = "Starred Folders",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                            )
                        }
                        items(starredFolders) { folder ->
                            FolderCard(
                                item = folder,
                                onClick = { 
                                    viewModel.navigateToFolder(folder.uri)
                                    selectedTab = 0
                                },
                                onMenuClick = { selectedFileForMenu = folder }
                            )
                        }
                    }
                    
                    if (recentFiles.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, top = 24.dp, end = 16.dp, bottom = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Recent edits",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                )
                                Icon(Icons.Filled.FilterList, contentDescription = "Filter")
                            }
                        }
                        items(recentFiles) { file ->
                            RecentListCard(
                                item = file,
                                onClick = { onOpenFile(file) },
                                onMenuClick = { selectedFileForMenu = file }
                            )
                        }
                    }
                }
            } else if (files.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Outlined.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(72.dp),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        "No files found",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "This folder is empty or contains unsupported file types.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            } else {
                val screenWidth = LocalConfiguration.current.screenWidthDp.dp
                val columns = if (screenWidth > 600.dp) 3 else 2
                val isRoot = folderHistory.isEmpty()
                val displayFiles = if (isRoot) files.filter { it.isDirectory } else files
                
                LazyColumn(
                    modifier = Modifier.fillMaxSize().background(androidx.compose.ui.graphics.Color(0xFFF6F7F7)),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    if (isRoot) {
                        item {
                            Text(
                                text = "Library",
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                modifier = Modifier.padding(start = 16.dp, top = 24.dp, bottom = 8.dp)
                            )
                        }
                        
                        val rootFolders = files.filter { it.isDirectory }
                        items(rootFolders) { folder ->
                            FolderCard(
                                item = folder,
                                onClick = { viewModel.navigateToFolder(folder.uri) },
                                onMenuClick = { selectedFileForMenu = folder }
                            )
                        }
                    } else {
                        // Standard view for subfolders
                        if (displayFiles.isEmpty()) {
                            item {
                                Text(
                                    text = "No items here",
                                    modifier = Modifier.padding(16.dp),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else if (isGridView) {
                            val chunked = displayFiles.chunked(columns)
                            items(chunked) { rowItems ->
                                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                                    for (item in rowItems) {
                                        Box(modifier = Modifier.weight(1f).padding(4.dp)) {
                                            GridFileCard(
                                                item = item,
                                                onClick = {
                                                    if (item.isDirectory) viewModel.navigateToFolder(item.uri)
                                                    else onOpenFile(item)
                                                },
                                                onLongClick = { selectedFileForMenu = item }
                                            )
                                        }
                                    }
                                    for (i in 0 until (columns - rowItems.size)) {
                                        Spacer(modifier = Modifier.weight(1f).padding(4.dp))
                                    }
                                }
                            }
                        } else {
                            items(displayFiles) { item ->
                                ListFileRow(
                                    item = item,
                                    onClick = {
                                        if (item.isDirectory) viewModel.navigateToFolder(item.uri)
                                        else onOpenFile(item)
                                    },
                                    onLongClick = { selectedFileForMenu = item }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // New File/Folder Dialog
    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text(if (createTypeIsFolder) "New Folder" else "New File") },
            text = {
                OutlinedTextField(
                    value = textInputState,
                    onValueChange = { textInputState = it },
                    label = { Text("Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (textInputState.isNotBlank()) {
                            if (createTypeIsFolder) {
                                viewModel.createDirectory(textInputState)
                            } else {
                                val ext = textInputState.substringAfterLast('.', "")
                                val mime = when (ext.lowercase()) {
                                    "html", "htm" -> "text/html"
                                    "css" -> "text/css"
                                    "js" -> "text/javascript"
                                    "json" -> "application/json"
                                    "md" -> "text/markdown"
                                    "csv" -> "text/csv"
                                    "xml" -> "text/xml"
                                    else -> "text/plain"
                                }
                                viewModel.createFile(textInputState, mime)
                            }
                            showCreateDialog = false
                        }
                    }
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Context Menu Bottom Sheet/Dialog for Selected File
    selectedFileForMenu?.let { item ->
        val detailsName = item.name
        AlertDialog(
            onDismissRequest = { selectedFileForMenu = null },
            title = { Text(detailsName, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (item.isDirectory) {
                        val isStarred = starredFolders.any { it.uri == item.uri }
                        TextButton(
                            onClick = {
                                viewModel.toggleStarredFolder(item)
                                selectedFileForMenu = null
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Icon(if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder, contentDescription = null)
                                Spacer(modifier = Modifier.width(16.dp))
                                Text(if (isStarred) "Unstar" else "Star", fontSize = 16.sp)
                            }
                        }
                    }
                    TextButton(
                        onClick = {
                            textInputState = item.name
                            showRenameDialog = true
                            selectedFileForMenu = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Edit, contentDescription = null)
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Rename", fontSize = 16.sp)
                        }
                    }

                    TextButton(
                        onClick = {
                            showDetailsSheet = true
                            selectedFileForMenu = null
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null)
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Details", fontSize = 16.sp)
                        }
                    }

                    TextButton(
                        onClick = {
                            showDeleteDialog = true
                            selectedFileForMenu = null
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Delete, contentDescription = null)
                            Spacer(modifier = Modifier.width(16.dp))
                            Text("Delete", fontSize = 16.sp)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    // Rename Dialog
    if (showRenameDialog && selectedFileForMenu != null) {
        val activeItem = selectedFileForMenu!!
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text("Rename") },
            text = {
                OutlinedTextField(
                    value = textInputState,
                    onValueChange = { textInputState = it },
                    label = { Text("New name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (textInputState.isNotBlank()) {
                            viewModel.renameFile(activeItem, textInputState)
                            showRenameDialog = false
                            selectedFileForMenu = null
                        }
                    }
                ) {
                    Text("Rename")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteDialog && selectedFileForMenu != null) {
        val activeItem = selectedFileForMenu!!
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Confirm Delete") },
            text = { Text("Are you sure you want to permanently delete \"${activeItem.name}\"? This operation cannot be undone.") },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteFile(activeItem)
                        showDeleteDialog = false
                        selectedFileForMenu = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Details Modal Sheet
    if (showDetailsSheet && selectedFileForMenu != null) {
        val activeItem = selectedFileForMenu!!
        val dateStr = SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(activeItem.lastModified))
        val sizeStr = if (activeItem.isDirectory) "" else Formatter.formatShortFileSize(context, activeItem.size)
        
        AlertDialog(
            onDismissRequest = { showDetailsSheet = false },
            title = { Text("Details") },
            text = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    DetailRow(label = "Name", value = activeItem.name)
                    DetailRow(label = "Type", value = if (activeItem.isDirectory) "Directory" else (activeItem.mimeType ?: "Unknown"))
                    if (!activeItem.isDirectory) {
                        DetailRow(label = "Size", value = sizeStr)
                    }
                    DetailRow(label = "Last Modified", value = dateStr)
                    DetailRow(label = "Location", value = activeItem.uri.toString())
                }
            },
            confirmButton = {
                Button(onClick = { showDetailsSheet = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun DetailRow(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(text = label, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = MaterialTheme.colorScheme.secondary)
        Text(text = value, fontSize = 14.sp, modifier = Modifier.fillMaxWidth())
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListFileRow(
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
                val date = SimpleDateFormat("MMM dd, yyyy", Locale.getDefault()).format(Date(item.lastModified))
                "$size • $date"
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
fun GridFileCard(
    item: FileItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .height(130.dp),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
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
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }
}

private fun getFileIcon(item: FileItem): androidx.compose.ui.graphics.vector.ImageVector {
    if (item.isDirectory) return Icons.Filled.Folder
    
    val ext = item.name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "html", "htm" -> Icons.Filled.Code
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
fun FolderCard(item: FileItem, onClick: () -> Unit, onMenuClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color(0xFFF2F4F5))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(androidx.compose.ui.graphics.Color(0xFFD8EDEA)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = androidx.compose.ui.graphics.Color(0xFF4B607A))
                }
                IconButton(onClick = onMenuClick) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(item.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
            Text("Folder", fontSize = 13.sp, color = androidx.compose.ui.graphics.Color.Gray)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecentListCard(item: FileItem, onClick: () -> Unit, onMenuClick: () -> Unit) {
    Card(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color.White)
    ) {
        Row(
            modifier = Modifier.padding(12.dp).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(androidx.compose.ui.graphics.Color(0xFF41557A)),
                contentAlignment = Alignment.Center
            ) {
                Text("HTML", color = androidx.compose.ui.graphics.Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.name, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                val context = LocalContext.current
                val size = Formatter.formatShortFileSize(context, item.size)
                Text("2 mins ago • $size", fontSize = 13.sp, color = androidx.compose.ui.graphics.Color.Gray)
            }
            IconButton(onClick = onMenuClick) {
                Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
            }
        }
    }
}

@Composable
fun PulseSkeleton(modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition()
    val alpha by transition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )
    Box(modifier = modifier.background(androidx.compose.ui.graphics.Color.LightGray.copy(alpha = alpha)))
}

@Composable
fun SkeletonLoadingList() {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
        repeat(3) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = androidx.compose.ui.graphics.Color(0xFFF2F4F5))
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
