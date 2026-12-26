package com.worlon.htmlviewer.ui.library

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileMove
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Web
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.Amounts
import com.worlon.htmlviewer.ui.common.ActionRow
import com.worlon.htmlviewer.ui.common.BarButton
import com.worlon.htmlviewer.ui.common.Crumbs
import com.worlon.htmlviewer.ui.common.DeleteFlow
import com.worlon.htmlviewer.ui.common.GroupLine
import com.worlon.htmlviewer.ui.common.MoveSheet
import com.worlon.htmlviewer.ui.common.NameDialog
import com.worlon.htmlviewer.ui.common.NoticeHost
import com.worlon.htmlviewer.ui.common.ScreenTitle
import com.worlon.htmlviewer.ui.common.Sheet
import com.worlon.htmlviewer.ui.common.SheetHeader
import com.worlon.htmlviewer.ui.common.SheetTitle
import com.worlon.htmlviewer.ui.common.TopBar
import com.worlon.htmlviewer.ui.common.noteOf
import com.worlon.htmlviewer.ui.common.openWith
import com.worlon.htmlviewer.ui.common.share
import com.worlon.htmlviewer.ui.common.timeText
import com.worlon.htmlviewer.ui.theme.palette

/** What is asked about files. It holds the files themselves, so a question can't end up at another one. */
private sealed interface Ask {
    object Sort : Ask
    class Create(val title: String, val isFolder: Boolean, val suggestedName: String) : Ask
    class Menu(val item: FileItem) : Ask
    class FolderMenu(val item: FileItem) : Ask
    class Rename(val item: FileItem) : Ask
    class Delete(val items: List<FileItem>) : Ask
    class Move(val items: List<FileItem>, val isCopy: Boolean) : Ask
}

/** Where a tap in the list leads to. */
class LibraryActions(
    /** With a line, the file opens in the editor at that line. */
    val open: (FileItem, line: Int?) -> Unit,
    val edit: (Uri) -> Unit,
    val showDetails: (Uri) -> Unit
)

/** How the list stands beside an open file, on a wide screen. */
class ListPane(
    val activeUri: Uri?,
    /** There is a rail with the tabs and the New button. */
    val hasRail: Boolean,
    /** Hides the list, or null while there is nothing beside it to make room for. */
    val fold: (() -> Unit)?
)

@Composable
fun LibraryScreen(
    services: Services,
    viewModel: LibraryViewModel,
    actions: LibraryActions,
    pane: ListPane? = null,
    settingsContent: @Composable () -> Unit = {}
) {
    val context = LocalContext.current
    val selectedTab by viewModel.tab.collectAsState()
    val path by viewModel.path.collectAsState()
    val root by viewModel.root.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val selection by viewModel.selection.collectAsState()

    var question by remember { mutableStateOf<Ask?>(null) }
    val ask = { it: Ask -> question = it }

    LifecycleResumeEffect(viewModel) {
        viewModel.refresh()
        onPauseOrDispose { }
    }

    // While a file is open beside the list, Back closes the file first.
    val hasBack = pane == null || pane.fold == null
    // The one that is composed last goes first.
    BackHandler(enabled = hasBack && path.isNotEmpty()) { viewModel.back() }
    BackHandler(enabled = hasBack && searchQuery != null) { viewModel.setSearchQuery(null) }
    BackHandler(enabled = selection.isNotEmpty()) { viewModel.clearSelection() }

    // Folders open from the Library tab too, and then show as a part of Files.
    val tab = if (path.isNotEmpty()) Tab.HOME else selectedTab ?: return
    val isSelecting = selection.isNotEmpty()
    val isSearching = searchQuery != null
    val hasTabs = path.isEmpty() && !isSearching && !isSelecting && pane?.hasRail != true

    Scaffold(
        containerColor = palette.background,
        contentColor = palette.ink,
        snackbarHost = { NoticeHost(services.notices) },
        floatingActionButton = {
            if (tab == Tab.HOME && !isSearching && !isSelecting && pane?.hasRail != true) NewButton { viewModel.asksNew.value = true }
        },
        bottomBar = {
            when {
                isSelecting -> SelectionActions(
                    canChange = selection.all { viewModel.files.canManage(it.uri) },
                    canShare = selection.none { it.isDirectory },
                    onMove = { ask(Ask.Move(selection, isCopy = false)) },
                    onCopy = { ask(Ask.Move(selection, isCopy = true)) },
                    onShare = { share(context, viewModel.files, selection) },
                    onDelete = { ask(Ask.Delete(selection)) }
                )
                hasTabs -> TabBar(tab, viewModel::selectTab)
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tab) {
                Tab.SETTINGS -> settingsContent()
                Tab.LIBRARY -> {
                    PaneTitle("Library", pane)
                    ShortcutList(
                        viewModel = viewModel,
                        activeUri = pane?.activeUri,
                        open = { if (it.isDirectory) viewModel.openFolder(it) else actions.open(it, null) },
                        menu = { ask(Ask.Menu(it)) }
                    )
                }
                Tab.HOME -> if (searchQuery != null) {
                    SearchPart(viewModel, searchQuery.orEmpty(), { ask(Ask.Menu(it)) }) { hit ->
                        if (hit.item.isDirectory) viewModel.openFolder(hit.item, hit.folders.dropLastWhile { it.uri == hit.item.uri })
                        else actions.open(hit.item, hit.line?.line)
                    }
                } else {
                    when {
                        isSelecting -> SelectionBar(selection.size, viewModel::clearSelection, viewModel::selectAll)
                        path.isNotEmpty() -> TopBar(
                            title = path.last().name,
                            subtitle = viewModel.files.describe(path.last().uri).substringBeforeLast('/', "").ifEmpty { root?.name },
                            onBack = viewModel::back
                        ) {
                            BarButton(Icons.Outlined.Search, "Search", { viewModel.setSearchQuery("") })
                            BarButton(Icons.Outlined.MoreVert, "Folder options", {
                                val folder = path.last()
                                ask(Ask.FolderMenu(FileItem(folder.uri, folder.name, true, null, 0L, 0L)))
                            })
                            FoldButton(pane)
                        }
                        pane != null -> TopBar(title = root?.name ?: "Files", subtitle = root?.let { placeAbove(viewModel, it.uri) }) {
                            BarButton(Icons.Outlined.Search, "Search", { viewModel.setSearchQuery("") })
                            FoldButton(pane)
                        }
                        else -> {
                            ScreenTitle("Files")
                            SearchPill { viewModel.setSearchQuery("") }
                        }
                    }
                    if (path.isEmpty() && pane == null) root?.let {
                        Crumbs(
                            names = viewModel.files.describe(it.uri).split('/'),
                            onPick = null,
                            modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp)
                        )
                    }
                    ListTools(viewModel) { ask(Ask.Sort) }
                    FileList(
                        viewModel = viewModel,
                        activeUri = pane?.activeUri,
                        open = { if (it.isDirectory) viewModel.openFolder(it) else actions.open(it, null) },
                        menu = { ask(Ask.Menu(it)) },
                        makeNew = { viewModel.asksNew.value = true }
                    )
                }
            }
        }
    }

    if (viewModel.asksNew.collectAsState().value) NewSheet(
        folderName = path.lastOrNull()?.name ?: root?.name ?: "Files",
        onDismiss = { viewModel.asksNew.value = false },
        ask = {
            viewModel.asksNew.value = false
            question = it
        }
    )

    val dismiss = { question = null }
    when (val q = question) {
        null -> Unit
        Ask.Sort -> SortSheet(viewModel, dismiss)
        is Ask.Create -> NameDialog(q.title, q.suggestedName, "Create", dismiss) { viewModel.create(it, q.isFolder) }
        is Ask.Menu -> FileMenu(q.item, viewModel, actions, dismiss, ask)
        is Ask.FolderMenu -> OpenFolderMenu(q.item, viewModel, actions, dismiss)
        is Ask.Rename -> NameDialog(
            title = if (q.item.isDirectory) "Rename folder" else "Rename file",
            initialName = q.item.name,
            button = "Rename",
            onDismiss = dismiss,
            onSubmit = { viewModel.rename(q.item, it) }
        )
        is Ask.Delete -> DeleteFlow(services, q.items) { deleted ->
            if (deleted) viewModel.clearSelection()
            dismiss()
        }
        is Ask.Move -> root?.let { folder ->
            MoveSheet(
                services = services,
                items = q.items,
                isCopy = q.isCopy,
                root = folder,
                start = if (tab == Tab.HOME) path else emptyList(),
                onDismiss = dismiss,
                onMoved = {
                    viewModel.clearSelection()
                    dismiss()
                }
            )
        }
    }
}

private fun placeAbove(viewModel: LibraryViewModel, uri: Uri): String? =
    viewModel.files.describe(uri).substringBeforeLast('/', "").ifEmpty { null }

@Composable
private fun PaneTitle(text: String, pane: ListPane?) {
    if (pane == null) ScreenTitle(text) else TopBar(text) { FoldButton(pane) }
}

@Composable
private fun FoldButton(pane: ListPane?) {
    pane?.fold?.let { BarButton(Icons.AutoMirrored.Outlined.MenuOpen, "Hide the list", it) }
}

@Composable
private fun SearchPill(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .padding(horizontal = 16.dp)
            .fillMaxWidth()
            .clip(CircleShape)
            .background(palette.panel)
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Search, null, tint = palette.muted)
        Text("Search files", style = MaterialTheme.typography.bodyLarge, color = palette.muted)
    }
}

/** The sorting, how many there are, and the way they are shown. */
@Composable
private fun ListTools(viewModel: LibraryViewModel, onSort: () -> Unit) {
    val sort by viewModel.sort.collectAsState()
    val isGridView by viewModel.isGridView.collectAsState()
    val listing by viewModel.listing.collectAsState()
    val count = (listing as? Listing.Files)?.items?.size ?: 0
    Row(
        modifier = Modifier.fillMaxWidth().height(48.dp).padding(start = 10.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(10.dp))
                .clickable(role = Role.Button, onClickLabel = "Change the sorting", onClick = onSort)
                .padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Outlined.SwapVert, contentDescription = "Sort", modifier = Modifier.size(20.dp))
            Text(sort.label, style = MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        if (count > 0) Text(Amounts.of(count, "item"), style = MaterialTheme.typography.bodySmall, color = palette.muted)
        BarButton(
            icon = if (isGridView) Icons.AutoMirrored.Outlined.ViewList else Icons.Outlined.GridView,
            description = if (isGridView) "Show as a list" else "Show as a grid",
            onClick = viewModel::toggleViewMode
        )
    }
}

@Composable
private fun NewButton(onClick: () -> Unit) {
    ExtendedFloatingActionButton(
        onClick = onClick,
        // Material keeps the words from screen readers, so the sign carries the name.
        icon = { Icon(Icons.Outlined.Add, contentDescription = "New") },
        text = { Text("New", style = MaterialTheme.typography.labelLarge) },
        containerColor = palette.primary,
        contentColor = palette.onPrimary,
        shape = RoundedCornerShape(18.dp)
    )
}

fun iconOf(tab: Tab): ImageVector = when (tab) {
    Tab.HOME -> Icons.Filled.Folder
    Tab.LIBRARY -> Icons.Filled.Star
    Tab.SETTINGS -> Icons.Filled.Settings
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    NavigationBar(containerColor = palette.panel, tonalElevation = 0.dp) {
        for (tab in Tab.values()) {
            NavigationBarItem(
                selected = tab == selected,
                onClick = { if (tab != selected) onSelect(tab) },
                icon = { Icon(iconOf(tab), contentDescription = null) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = palette.soft,
                    selectedIconColor = palette.onSoft,
                    selectedTextColor = palette.ink,
                    unselectedIconColor = palette.muted,
                    unselectedTextColor = palette.muted
                )
            )
        }
    }
}

// ---- Selecting ----

@Composable
private fun SelectionBar(count: Int, onClear: () -> Unit, onAll: () -> Unit) {
    TopBar(
        title = "$count selected",
        modifier = Modifier.background(palette.panel),
        onBack = onClear,
        backIcon = Icons.Outlined.Close,
        backDescription = "Clear the selection"
    ) {
        BarButton(Icons.Outlined.SelectAll, "Select all", onAll)
    }
}

@Composable
private fun SelectionActions(
    canChange: Boolean,
    canShare: Boolean,
    onMove: () -> Unit,
    onCopy: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    Row(modifier = Modifier.fillMaxWidth().background(palette.panel).padding(vertical = 6.dp)) {
        SelectionAction(Icons.Outlined.DriveFileMove, "Move", canChange, Modifier.weight(1f), onClick = onMove)
        SelectionAction(Icons.Outlined.ContentCopy, "Copy", true, Modifier.weight(1f), onClick = onCopy)
        SelectionAction(Icons.Outlined.Share, "Share", canShare, Modifier.weight(1f), onClick = onShare)
        SelectionAction(Icons.Outlined.Delete, "Delete", canChange, Modifier.weight(1f), danger = true, onClick = onDelete)
    }
}

@Composable
private fun SelectionAction(
    icon: ImageVector,
    text: String,
    enabled: Boolean,
    modifier: Modifier,
    danger: Boolean = false,
    onClick: () -> Unit
) {
    val color = (if (danger) palette.error else palette.ink).copy(alpha = if (enabled) 1f else 0.38f)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 60.dp)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically)
    ) {
        Icon(icon, contentDescription = null, tint = color)
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// ---- Sheets ----

@Composable
private fun NewSheet(folderName: String, onDismiss: () -> Unit, ask: (Ask) -> Unit) {
    Sheet(onDismiss) {
        SheetTitle("New in $folderName")
        ActionRow(Icons.Outlined.Web, "Web page", { ask(Ask.Create("New web page", false, "index.html")) }, "Starts with a small HTML page")
        ActionRow(
            Icons.AutoMirrored.Outlined.InsertDriveFile, "Other file",
            { ask(Ask.Create("New file", false, "untitled.txt")) }, "Any name and ending"
        )
        ActionRow(Icons.Outlined.Folder, "Folder", { ask(Ask.Create("New folder", true, "New folder")) })
    }
}

@Composable
private fun SortSheet(viewModel: LibraryViewModel, onDismiss: () -> Unit) {
    val selected by viewModel.sort.collectAsState()
    Sheet(onDismiss) {
        SheetTitle("Sort by")
        for (type in SortType.values()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.RadioButton) {
                        viewModel.setSortType(type)
                        onDismiss()
                    }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                RadioButton(selected = type == selected, onClick = null)
                Text(type.label, style = MaterialTheme.typography.bodyLarge)
            }
        }
        Text(
            text = "Stays this way the next time you open the app.",
            style = MaterialTheme.typography.bodySmall,
            color = palette.muted,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun FileMenu(
    item: FileItem,
    viewModel: LibraryViewModel,
    actions: LibraryActions,
    onDismiss: () -> Unit,
    ask: (Ask) -> Unit
) {
    val context = LocalContext.current
    val counts by viewModel.counts.collectAsState()
    val canManage = viewModel.files.canManage(item.uri)
    val note = if (item.isDirectory) noteOf(context, item, counts[item.uri]) else {
        val changed = timeText(context, item.lastModified)?.let { ", changed $it" }.orEmpty()
        Amounts.size(item.size) + changed
    }

    fun then(action: () -> Unit) {
        onDismiss()
        action()
    }

    Sheet(onDismiss) {
        SheetHeader(item.name, item.isDirectory, note)
        GroupLine()
        if (item.isDirectory) {
            StarRow(item, viewModel, onDismiss)
        } else {
            if (FileTypes.hasPreview(item.name)) {
                ActionRow(Icons.Outlined.Visibility, "Preview", { then { actions.open(item, null) } })
            }
            ActionRow(Icons.Outlined.Code, "Edit code", { then { actions.edit(item.uri) } })
            ActionRow(Icons.Outlined.Share, "Share", { then { share(context, viewModel.files, listOf(item)) } })
            ActionRow(Icons.AutoMirrored.Outlined.OpenInNew, "Open with", { then { openWith(context, viewModel.files, item.uri, item.name) } })
        }
        if (canManage) ActionRow(Icons.Outlined.DriveFileMove, "Move", { ask(Ask.Move(listOf(item), isCopy = false)) })
        ActionRow(Icons.Outlined.ContentCopy, "Copy", { ask(Ask.Move(listOf(item), isCopy = true)) })
        if (canManage) ActionRow(Icons.Outlined.DriveFileRenameOutline, "Rename", { ask(Ask.Rename(item)) })
        ActionRow(Icons.Outlined.Info, "Details", { then { actions.showDetails(item.uri) } })
        if (canManage) ActionRow(Icons.Outlined.Delete, "Delete", { ask(Ask.Delete(listOf(item))) }, danger = true)
    }
}

/** For the folder that is open. Renaming or deleting it is done from the folder above. */
@Composable
private fun OpenFolderMenu(item: FileItem, viewModel: LibraryViewModel, actions: LibraryActions, onDismiss: () -> Unit) {
    Sheet(onDismiss) {
        SheetHeader(item.name, true, viewModel.files.describe(item.uri))
        GroupLine()
        StarRow(item, viewModel, onDismiss)
        ActionRow(Icons.Outlined.SelectAll, "Select all", {
            viewModel.selectAll()
            onDismiss()
        })
        ActionRow(Icons.Outlined.Info, "Details", {
            onDismiss()
            actions.showDetails(item.uri)
        })
    }
}

@Composable
private fun StarRow(item: FileItem, viewModel: LibraryViewModel, onDone: () -> Unit) {
    val starred by viewModel.starredFolders.collectAsState()
    val isStarred = starred.orEmpty().any { it.uri == item.uri }
    ActionRow(if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder, if (isStarred) "Remove the star" else "Star", {
        viewModel.toggleStar(item)
        onDone()
    })
}

/** Beside the list, while no file is open. */
@Composable
fun NothingOpen() {
    Box(Modifier.fillMaxSize().background(palette.sheet), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.width(320.dp)) {
            Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, Modifier.size(56.dp), tint = palette.primary)
            Text(
                "Pick a file from the list",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 14.dp, bottom = 4.dp).semantics { heading() }
            )
            Text("It opens here, and the list stays beside it.", style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }
    }
}
