package com.worlon.htmlviewer.ui.library

import android.net.Uri
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FolderOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.SearchHit
import com.worlon.htmlviewer.data.SearchOptions
import com.worlon.htmlviewer.ui.common.BarButton
import com.worlon.htmlviewer.ui.common.ChoiceChip
import com.worlon.htmlviewer.ui.common.FileTile
import com.worlon.htmlviewer.ui.common.FilledButton
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.common.PlainButton
import com.worlon.htmlviewer.ui.common.SectionTitle
import com.worlon.htmlviewer.ui.common.noteOf
import com.worlon.htmlviewer.ui.common.countText
import com.worlon.htmlviewer.ui.common.rememberFolderPicker
import com.worlon.htmlviewer.ui.common.timeText
import com.worlon.htmlviewer.ui.theme.palette

/** The files of the open folder, as rows or as cards. */
@Composable
fun FileList(
    viewModel: LibraryViewModel,
    activeUri: Uri?,
    open: (FileItem) -> Unit,
    menu: (FileItem) -> Unit,
    makeNew: () -> Unit
) {
    val listing by viewModel.listing.collectAsState()
    val isGridView by viewModel.isGridView.collectAsState()
    val counts by viewModel.counts.collectAsState()
    val selection by viewModel.selection.collectAsState()
    val path by viewModel.path.collectAsState()
    val context = LocalContext.current

    when (val result = listing) {
        Listing.Loading -> LoadingList()
        is Listing.Failed -> {
            val pickFolder = rememberFolderPicker(viewModel::useAsDefaultFolder)
            MessagePanel("This folder can't be shown", result.message, icon = Icons.Outlined.FolderOff) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PlainButton("Try again", viewModel::refresh)
                    if (path.isEmpty()) FilledButton("Choose a folder", pickFolder)
                }
            }
        }
        is Listing.Files -> {
            if (result.items.isEmpty()) {
                MessagePanel("Nothing in here yet", "Make a page, or move files here from another folder.") {
                    FilledButton("Make a file", makeNew, icon = Icons.Outlined.Add)
                }
                return
            }
            val picked = remember(selection) { selection.mapTo(HashSet()) { it.uri } }
            val tap = { item: FileItem -> if (picked.isEmpty()) open(item) else viewModel.select(item) }
            val bottom = PaddingValues(bottom = 96.dp)
            // Another folder starts at its own top.
            key(path.lastOrNull()?.uri) {
                if (isGridView) {
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(150.dp),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 16.dp, top = 6.dp, end = 16.dp, bottom = 96.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(result.items, key = { it.uri.toString() }) { item ->
                            FileCard(
                                item, noteOf(context, item, counts[item.uri]),
                                mark = markOf(item, picked), isActive = item.uri == activeUri,
                                onClick = { tap(item) }, onLongClick = { viewModel.select(item) }, onMenu = { menu(item) }
                            )
                        }
                    }
                } else {
                    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = bottom) {
                        items(result.items, key = { it.uri.toString() }) { item ->
                            FileRow(
                                item, noteOf(context, item, counts[item.uri]),
                                mark = markOf(item, picked), isActive = item.uri == activeUri,
                                onClick = { tap(item) }, onLongClick = { viewModel.select(item) }, onMenu = { menu(item) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Null while nothing is selected, and else whether this one is. */
private fun markOf(item: FileItem, picked: Set<Uri>): Boolean? = if (picked.isEmpty()) null else item.uri in picked

@Composable
private fun CheckTile(big: Boolean = false) {
    Box(
        modifier = Modifier.size(if (big) 64.dp else 36.dp).background(palette.primary, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Icon(Icons.Outlined.Check, contentDescription = null, tint = palette.onPrimary)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun RowFrame(
    isPicked: Boolean?,
    isActive: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    content: @Composable RowScope.() -> Unit
) {
    val shape = RoundedCornerShape(if (isActive) 16.dp else 0.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (isActive) 8.dp else 0.dp)
            .clip(shape)
            .background(if (isPicked == true) palette.soft else if (isActive) palette.raised else Color.Transparent)
            .combinedClickable(onLongClickLabel = "Select", onLongClick = onLongClick, onClick = onClick)
            .semantics { if (isPicked != null) selected = isPicked }
            .heightIn(min = 68.dp)
            .padding(start = if (isActive) 12.dp else 20.dp, end = if (isActive) 0.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

@Composable
private fun FileRow(
    item: FileItem,
    note: String,
    mark: Boolean?,
    isActive: Boolean,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)?,
    onMenu: () -> Unit
) {
    RowFrame(mark, isActive, onClick, onLongClick) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
            if (mark == true) CheckTile() else FileTile(item.name, item.isDirectory)
        }
        Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
            val color = if (mark == true) palette.onSoft else LocalContentColor.current
            Text(item.name, style = MaterialTheme.typography.bodyLarge, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = note,
                style = MaterialTheme.typography.bodySmall,
                color = if (mark == true) color.copy(alpha = 0.8f) else palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        when (mark) {
            null -> BarButton(Icons.Outlined.MoreVert, "Menu", onMenu)
            false -> Box(Modifier.padding(end = 16.dp).size(22.dp).border(2.dp, palette.muted, CircleShape))
            true -> Unit
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileCard(
    item: FileItem,
    note: String,
    mark: Boolean?,
    isActive: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenu: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(if (mark == true) palette.soft else if (isActive) palette.raised else palette.panel)
            .combinedClickable(onLongClickLabel = "Select", onLongClick = onLongClick, onClick = onClick)
            .semantics { if (mark != null) selected = mark }
            .heightIn(min = 158.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().align(Alignment.Center).padding(horizontal = 14.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.height(80.dp), contentAlignment = Alignment.Center) {
                if (mark == true) CheckTile(big = true) else FileTile(item.name, item.isDirectory, big = true)
            }
            Text(
                text = item.name,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp)
            )
            Text(note, style = MaterialTheme.typography.bodySmall, color = palette.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        when (mark) {
            null -> BarButton(Icons.Outlined.MoreVert, "Menu", onMenu, Modifier.align(Alignment.TopEnd))
            false -> Box(Modifier.align(Alignment.TopEnd).padding(14.dp).size(22.dp).border(2.dp, palette.muted, CircleShape))
            true -> Unit
        }
    }
}

// ---- Library ----

@Composable
fun ShortcutList(viewModel: LibraryViewModel, activeUri: Uri?, open: (FileItem) -> Unit, menu: (FileItem) -> Unit) {
    val starred = viewModel.starredFolders.collectAsState().value ?: return
    val recent = viewModel.recentFiles.collectAsState().value ?: return
    val counts by viewModel.counts.collectAsState()
    val context = LocalContext.current
    if (starred.isEmpty() && recent.isEmpty()) {
        MessagePanel(
            "Nothing here yet",
            "Files that you open show up here. To keep a folder here, tap the three dots beside it and star it.",
            icon = Icons.Outlined.StarBorder
        )
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (starred.isNotEmpty()) item(key = "starred") {
            SectionTitle("Starred folders", Modifier.padding(top = 0.dp))
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(starred, key = { it.uri.toString() }) { folder ->
                    StarredCard(folder, countText(counts[folder.uri]), { open(folder) }, { menu(folder) })
                }
            }
        }
        if (recent.isNotEmpty()) {
            item(key = "recent") { SectionTitle("Recent files") }
            items(recent, key = { "recent ${it.uri}" }) { file ->
                val place = viewModel.files.describe(file.uri).substringBeforeLast('/', "").substringAfterLast('/')
                val note = listOfNotNull(place.ifEmpty { null }, timeText(context, file.openedAt)).joinToString(", ")
                FileRow(
                    file, note, mark = null, isActive = file.uri == activeUri,
                    onClick = { open(file) }, onLongClick = { menu(file) }, onMenu = { menu(file) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun StarredCard(folder: FileItem, note: String, onClick: () -> Unit, onMenu: () -> Unit) {
    Column(
        modifier = Modifier
            .width(152.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(palette.panel)
            .combinedClickable(onLongClickLabel = "Menu", onLongClick = onMenu, onClick = onClick)
    ) {
        Row(modifier = Modifier.fillMaxWidth().padding(start = 14.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            FileTile(folder.name, isDirectory = true, modifier = Modifier.padding(top = 6.dp))
            Icon(Icons.Filled.Star, null, Modifier.weight(1f).size(18.dp), tint = palette.star)
            BarButton(Icons.Outlined.MoreVert, "Menu", onMenu)
        }
        Column(modifier = Modifier.padding(start = 14.dp, top = 8.dp, end = 14.dp, bottom = 14.dp)) {
            Text(folder.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(note, style = MaterialTheme.typography.bodySmall, color = palette.muted, maxLines = 1)
        }
    }
}

// ---- Search ----

@Composable
fun SearchPart(viewModel: LibraryViewModel, query: String, menu: (FileItem) -> Unit, open: (SearchHit) -> Unit) {
    val options by viewModel.searchOptions.collectAsState()
    val found by viewModel.found.collectAsState()
    val root by viewModel.root.collectAsState()
    val path by viewModel.path.collectAsState()
    val here = path.lastOrNull()?.name ?: root?.name.orEmpty()

    SearchField(query, viewModel::setSearchQuery)
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        ChoiceChip("Subfolders", options.subfolders, { viewModel.setSearchOptions(options.copy(subfolders = !options.subfolders)) })
        ChoiceChip("Inside files", options.inside, { viewModel.setSearchOptions(options.copy(inside = !options.inside)) })
        ChoiceChip("Web pages", options.onlyPages, { viewModel.setSearchOptions(options.copy(onlyPages = !options.onlyPages)) })
    }
    if (query.isBlank()) {
        MessagePanel("Search in $here", hintFor(options), icon = Icons.Outlined.Search)
        return
    }
    if (found.names.isEmpty() && found.lines.isEmpty()) {
        if (found.isRunning) LoadingList()
        else MessagePanel("Nothing found", "No ${if (options.inside) "name or text" else "name"} in $here matches \"${query.trim()}\".", icon = Icons.Outlined.Search)
        return
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
        if (found.names.isNotEmpty()) {
            item(key = "names") { SectionTitle("Names", Modifier.padding(top = 0.dp)) }
            items(found.names, key = { "name ${it.item.uri}" }) { hit ->
                HitRow(hit, here, query.trim(), { open(hit) }, { menu(hit.item) })
            }
        }
        if (found.lines.isNotEmpty()) {
            item(key = "lines") { SectionTitle("Inside files") }
            itemsIndexed(found.lines, key = { _, it -> "line ${it.line?.line} ${it.item.uri}" }) { _, hit ->
                HitRow(hit, here, query.trim(), { open(hit) }, { menu(hit.item) })
            }
        }
        if (found.isRunning || found.isFull) item(key = "end") {
            Text(
                text = if (found.isRunning) "Still searching…" else "These are the first ones. A longer word finds fewer.",
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(20.dp)
            )
        }
    }
}

private fun hintFor(options: SearchOptions): String {
    val what = if (options.inside) "names and texts" else "names"
    val whose = if (options.onlyPages) "web pages" else "files"
    val where = if (options.subfolders) "in this folder and all folders in it" else "in this folder"
    return "Looks at the $what of $whose $where."
}

@Composable
private fun SearchField(query: String, onChange: (String?) -> Unit) {
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(
        modifier = Modifier
            .padding(start = 16.dp, top = 10.dp, end = 16.dp)
            .fillMaxWidth()
            .background(palette.panel, CircleShape)
            .heightIn(min = 52.dp)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        BarButton(Icons.AutoMirrored.Outlined.ArrowBack, "Close search", { onChange(null) }, tint = palette.ink)
        BasicTextField(
            value = query,
            onValueChange = onChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = palette.ink),
            cursorBrush = SolidColor(palette.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
                .focusRequester(focus)
                .semantics { contentDescription = "Search files" },
            decorationBox = { field ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) Text("Search files", style = MaterialTheme.typography.bodyLarge, color = palette.muted)
                    field()
                }
            }
        )
        if (query.isNotEmpty()) BarButton(Icons.Outlined.Close, "Clear the search", { onChange("") })
    }
}

@Composable
private fun HitRow(hit: SearchHit, here: String, query: String, onClick: () -> Unit, onMenu: () -> Unit) {
    val place = (listOf(here) + hit.folders.map { it.name }).joinToString("/")
    RowFrame(isPicked = null, isActive = false, onClick = onClick, onLongClick = onMenu) {
        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) { FileTile(hit.item.name, hit.item.isDirectory) }
        Column(modifier = Modifier.weight(1f).padding(vertical = 10.dp)) {
            val at = if (hit.line == null) hit.item.name.indexOf(query, ignoreCase = true) else -1
            Text(marked(hit.item.name, at, query.length), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                text = hit.line?.let { "$place, line ${it.line}" } ?: place,
                style = MaterialTheme.typography.bodySmall,
                color = palette.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            hit.line?.let {
                Text(
                    text = marked(it.text, it.start, it.length),
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
        BarButton(Icons.Outlined.MoreVert, "Menu", onMenu)
    }
}

@Composable
private fun marked(text: String, start: Int, length: Int): AnnotatedString {
    val color = palette.match
    return remember(text, start, length, color) {
        buildAnnotatedString {
            append(text)
            if (start >= 0 && start < text.length) {
                addStyle(SpanStyle(background = color), start, (start + length).coerceAtMost(text.length))
            }
        }
    }
}

// ---- While it loads ----

@Composable
private fun LoadingList() {
    val transition = rememberInfiniteTransition(label = "loading")
    val alpha by transition.animateFloat(
        initialValue = 0.4f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "alpha"
    )
    val color = palette.raised.copy(alpha = alpha)
    Column(modifier = Modifier.fillMaxSize()) {
        repeat(5) {
            Row(
                modifier = Modifier.fillMaxWidth().height(68.dp).padding(horizontal = 22.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(36.dp, 44.dp).background(color, RoundedCornerShape(6.dp)))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(160.dp, 14.dp).background(color, CircleShape))
                    Box(Modifier.size(100.dp, 10.dp).background(color, CircleShape))
                }
            }
        }
    }
}
