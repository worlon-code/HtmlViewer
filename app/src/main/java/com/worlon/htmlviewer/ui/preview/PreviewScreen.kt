package com.worlon.htmlviewer.ui.preview

import android.app.Activity
import android.net.Uri
import android.view.ContextThemeWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ArrowDropDown
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SaveAs
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.worlon.htmlviewer.R
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.text.PageLook
import com.worlon.htmlviewer.ui.common.ActionRow
import com.worlon.htmlviewer.ui.common.BarButton
import com.worlon.htmlviewer.ui.common.Beside
import com.worlon.htmlviewer.ui.common.DeleteFlow
import com.worlon.htmlviewer.ui.common.FootBar
import com.worlon.htmlviewer.ui.common.GroupLine
import com.worlon.htmlviewer.ui.common.InfoChip
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.common.MoveSheet
import com.worlon.htmlviewer.ui.common.NameDialog
import com.worlon.htmlviewer.ui.common.NoticeHost
import com.worlon.htmlviewer.ui.common.OpenFolder
import com.worlon.htmlviewer.ui.common.Segments
import com.worlon.htmlviewer.ui.common.Sheet
import com.worlon.htmlviewer.ui.common.SheetHeader
import com.worlon.htmlviewer.ui.common.TonalButton
import com.worlon.htmlviewer.ui.common.TopBar
import com.worlon.htmlviewer.ui.common.openWith
import com.worlon.htmlviewer.ui.common.problemOf
import com.worlon.htmlviewer.ui.common.share
import com.worlon.htmlviewer.ui.theme.BlackPalette
import com.worlon.htmlviewer.ui.theme.palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Asked { MENU, SEPARATOR, RENAME, DELETE, SAVE_COPY }

@Composable
fun PreviewScreen(
    services: Services,
    viewModel: PreviewViewModel,
    onBack: () -> Unit,
    onNavigateToEditor: (Uri) -> Unit,
    onShowDetails: (Uri) -> Unit,
    beside: Beside? = null
) {
    val context = LocalContext.current
    val files = services.files
    val state by viewModel.state.collectAsState()
    val console by viewModel.console.collectAsState()
    val colors = palette
    val isDark = colors.isDark
    val look = when {
        colors === BlackPalette -> PageLook.BLACK
        isDark -> PageLook.DARK
        else -> PageLook.LIGHT
    }

    var pageView by remember { mutableStateOf<PageView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var isReading by remember { mutableStateOf(false) }
    var hasStopped by remember { mutableStateOf(false) }
    var viewNumber by remember { mutableIntStateOf(0) }

    var asked by remember { mutableStateOf<Asked?>(null) }
    var wish by remember { mutableStateOf<FileWish?>(null) }
    var download by remember { mutableStateOf<PageDownload?>(null) }
    var showsConsole by rememberSaveable { mutableStateOf(false) }

    val name = state.name
    val item = FileItem(viewModel.uri, name, false, null, 0L, 0L)
    // Only web pages run scripts, so only they have something for the console and a computer view.
    val isWebPage = state.page is Page.Local

    LaunchedEffect(look) { viewModel.setLook(look) }
    LaunchedEffect(state.isGone) { if (state.isGone) onBack() }
    // The one that is composed last goes first.
    BackHandler(enabled = state.canGoBack) { viewModel.back() }
    BackHandler(enabled = canGoBack) { pageView?.goBack() }
    SystemBars(hidden = isReading && beside == null)

    val refresh = {
        hasStopped = false
        // On a page that a link led to, that page is the one to load again.
        val view = pageView
        if (view != null && canGoBack) view.reload() else viewModel.load()
    }
    val choose = { choice: Int -> if (choice == 1) onNavigateToEditor(viewModel.uri) }
    val errors = console.count { it.level == ConsoleLine.Level.ERROR }
    val hidesBars = isReading && beside == null

    Scaffold(
        containerColor = colors.background,
        contentColor = colors.ink,
        snackbarHost = { NoticeHost(services.notices) },
        topBar = {
            AnimatedVisibility(visible = !hidesBars, enter = expandVertically(), exit = shrinkVertically()) {
                if (beside == null) {
                    TopBar(title = name, subtitle = state.place.ifEmpty { null }, onBack = onBack) {
                        BarButton(Icons.Outlined.Share, "Share", { share(context, files, listOf(item)) }, tint = colors.ink)
                        BarButton(Icons.Outlined.MoreVert, "Menu", { asked = Asked.MENU }, tint = colors.ink)
                    }
                } else {
                    TopBar(
                        title = name,
                        subtitle = state.place.ifEmpty { null },
                        onBack = beside.showList,
                        backIcon = Icons.Outlined.Menu,
                        backDescription = "Show the list"
                    ) {
                        Segments(listOf("Preview", "Code"), 0, choose)
                        Spacer(Modifier.width(8.dp))
                        if (isWebPage) {
                            ConsoleButton(errors, showsConsole) { showsConsole = !showsConsole }
                            if (!beside.isNarrow) DesktopButton(state.isDesktop, viewModel::toggleDesktop)
                        }
                        state.separator?.let { SeparatorChip(it) { asked = Asked.SEPARATOR } }
                        if (!beside.isNarrow) BarButton(Icons.Outlined.Refresh, "Refresh", refresh)
                        BarButton(Icons.Outlined.Share, "Share", { share(context, files, listOf(item)) })
                        BarButton(Icons.Outlined.MoreVert, "Menu", { asked = Asked.MENU })
                    }
                }
            }
        },
        bottomBar = {
            Column {
                if (showsConsole && isWebPage) ConsolePanel(console, viewModel::clearConsole)
                if (beside == null) {
                    AnimatedVisibility(visible = !hidesBars, enter = expandVertically(), exit = shrinkVertically()) {
                        FootBar {
                            Segments(listOf("Preview", "Code"), 0, choose)
                            Spacer(Modifier.weight(1f))
                            state.separator?.let { SeparatorChip(it) { asked = Asked.SEPARATOR } }
                            if (isWebPage) {
                                ConsoleButton(errors, showsConsole) { showsConsole = !showsConsole }
                                DesktopButton(state.isDesktop, viewModel::toggleDesktop)
                            }
                            BarButton(Icons.Outlined.Refresh, "Refresh", refresh)
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (state.isDesktop && isWebPage) DesktopNote()
            Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                val page = state.page
                val problem = if (hasStopped) "The page used too much memory and stopped." else state.problem
                when {
                    problem != null -> MessagePanel(
                        "Couldn't open this file", problem, icon = Icons.Outlined.ErrorOutline
                    ) { TonalButton("Try again", { refresh() }) }
                    page == null -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    else -> key(isDark, viewNumber) {
                        AndroidView(
                            factory = { base ->
                                // The page asks this theme whether it should be light or dark.
                                PageView(ContextThemeWrapper(base, if (isDark) R.style.Views_Dark else R.style.Views_Light)).apply {
                                    onReading = { isReading = it }
                                    onCanGoBack = { canGoBack = it }
                                    onStopped = {
                                        hasStopped = true
                                        isReading = false
                                        viewNumber++
                                    }
                                    onConsole = viewModel::note
                                    onNewPage = viewModel::clearConsole
                                    onFollow = viewModel::follow
                                    onFileWish = { new ->
                                        // A page can only wait for one answer at a time.
                                        if (wish == null) wish = new else new.answer(null)
                                    }
                                    // A page that offers file after file only gets one question.
                                    onDownload = { if (download == null) download = it }
                                    pageView = this
                                }
                            },
                            update = {
                                it.isDesktop = state.isDesktop
                                it.show(page)
                            },
                            onRelease = {
                                if (pageView === it) {
                                    pageView = null
                                    canGoBack = false
                                    isReading = false
                                }
                                it.destroy()
                            },
                            modifier = Modifier.fillMaxSize().clipToBounds()
                        )
                    }
                }
            }
        }
    }

    // Music and scripts stop while the app is not on screen.
    pageView?.let { view ->
        LifecycleResumeEffect(view) {
            view.onResume()
            onPauseOrDispose { view.onPause() }
        }
    }

    wish?.let { current ->
        FileWishFlow(services, current, files.folderOf(viewModel.uri), state.place) { wish = null }
    }
    download?.let { current -> DownloadQuestion(services, current, name) { download = null } }

    val dismiss = { asked = null }
    when (asked) {
        null -> Unit
        Asked.SEPARATOR -> SeparatorSheet(state.separator ?: ',', viewModel::setSeparator, dismiss)
        Asked.MENU -> Sheet(dismiss) {
            fun then(action: () -> Unit) {
                asked = null
                action()
            }
            SheetHeader(name, false, state.place.ifEmpty { null })
            GroupLine()
            ActionRow(Icons.Outlined.Code, "Edit code", { then { onNavigateToEditor(viewModel.uri) } })
            ActionRow(Icons.Outlined.SaveAs, "Save copy", { asked = Asked.SAVE_COPY })
            ActionRow(Icons.Outlined.Share, "Share", { then { share(context, files, listOf(item)) } })
            ActionRow(Icons.AutoMirrored.Outlined.OpenInNew, "Open with", { then { openWith(context, files, viewModel.uri, name) } })
            ActionRow(Icons.Outlined.Print, "Print or save as PDF", { then { pageView?.print(name) } }, enabled = pageView != null)
            // The bar of a narrow pane has no room for these two.
            if (beside?.isNarrow == true) {
                ActionRow(Icons.Outlined.Refresh, "Refresh", { then { refresh() } })
                if (isWebPage) ActionRow(
                    Icons.Outlined.Computer,
                    if (state.isDesktop) "Show as on a phone" else "Show as on a computer",
                    { then { viewModel.toggleDesktop() } }
                )
            }
            if (state.canManage) ActionRow(Icons.Outlined.DriveFileRenameOutline, "Rename", { asked = Asked.RENAME })
            ActionRow(Icons.Outlined.Info, "Details", { then { onShowDetails(viewModel.uri) } })
            if (state.canManage) ActionRow(Icons.Outlined.Delete, "Delete", { asked = Asked.DELETE }, danger = true)
        }
        Asked.RENAME -> NameDialog(
            title = "Rename file",
            initialName = name,
            button = "Rename",
            onDismiss = dismiss,
            onSubmit = { newName ->
                problemOf { viewModel.rename(newName) }.also {
                    if (it == null && !FileTypes.hasPreview(newName)) onNavigateToEditor(viewModel.uri)
                }
            }
        )
        Asked.DELETE -> DeleteFlow(services, listOf(item)) { deleted ->
            asked = null
            if (deleted) onBack()
        }
        Asked.SAVE_COPY -> {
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
                    isCopy = true,
                    root = it,
                    onDismiss = dismiss,
                    onMoved = dismiss
                )
            }
        }
    }
}

@Composable
private fun ConsoleButton(errors: Int, isOn: Boolean, onClick: () -> Unit) {
    Box {
        BarButton(
            Icons.Outlined.Terminal,
            if (errors == 0) "Console" else "Console, $errors errors",
            onClick,
            isOn = isOn
        )
        if (errors > 0) Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 4.dp, end = 2.dp)
                .heightIn(min = 18.dp)
                .background(palette.error, CircleShape)
                .padding(horizontal = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (errors > 99) "99+" else "$errors",
                color = palette.background,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun DesktopButton(isOn: Boolean, onClick: () -> Unit) {
    BarButton(Icons.Outlined.Computer, "Show as on a computer", onClick, isOn = isOn)
}

@Composable
private fun SeparatorChip(separator: Char, onClick: () -> Unit) {
    InfoChip("${separatorName(separator)} ▾", onClick)
}

@Composable
private fun DesktopNote() {
    Row(
        modifier = Modifier.fillMaxWidth().background(palette.soft).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Outlined.Computer, null, Modifier.size(20.dp), tint = palette.onSoft)
        Text(
            "Shown as on a computer, ${PageScripts.DESKTOP_WIDTH} wide",
            style = MaterialTheme.typography.bodyMedium,
            color = palette.onSoft
        )
    }
}

@Composable
private fun SystemBars(hidden: Boolean) {
    val view = LocalView.current
    val window = (LocalContext.current as? Activity)?.window ?: return
    DisposableEffect(hidden) {
        val bars = WindowCompat.getInsetsController(window, view)
        if (hidden) {
            bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            bars.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose { if (hidden) bars.show(WindowInsetsCompat.Type.systemBars()) }
    }
}
