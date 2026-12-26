package com.worlon.htmlviewer.ui.preview

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.ContextThemeWrapper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.worlon.htmlviewer.MainActivity
import com.worlon.htmlviewer.R
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.ui.common.DeleteDialog
import com.worlon.htmlviewer.ui.common.DetailsDialog
import com.worlon.htmlviewer.ui.common.MessagePanel
import com.worlon.htmlviewer.ui.common.NameDialog
import com.worlon.htmlviewer.ui.common.problemOf
import com.worlon.htmlviewer.ui.theme.isAppDark
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreviewScreen(
    viewModel: PreviewViewModel,
    files: FileRepository,
    onBack: () -> Unit,
    onNavigateToEditor: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state by viewModel.state.collectAsState()
    val isDark = isAppDark

    var pageView by remember { mutableStateOf<PageView?>(null) }
    var canGoBack by remember { mutableStateOf(false) }
    var isReading by remember { mutableStateOf(false) }
    var hasStopped by remember { mutableStateOf(false) }
    var viewNumber by remember { mutableIntStateOf(0) }

    var isMenuOpen by remember { mutableStateOf(false) }
    var isRenaming by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }

    LaunchedEffect(isDark) { viewModel.setDark(isDark) }
    BackHandler(enabled = canGoBack) { pageView?.goBack() }
    SystemBars(hidden = isReading)

    val refresh = {
        hasStopped = false
        // On a page that a link led to, that page is the one to load again.
        val view = pageView
        if (view != null && canGoBack) view.reload() else viewModel.load()
    }

    Scaffold(
        topBar = {
            AnimatedVisibility(
                visible = !isReading,
                enter = slideInVertically(initialOffsetY = { -it }),
                exit = slideOutVertically(targetOffsetY = { -it })
            ) {
                TopAppBar(
                    title = {
                        Text(state.name, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) { Icon(Icons.Filled.ArrowBack, contentDescription = "Back") }
                    },
                    actions = {
                        IconButton(onClick = refresh) { Icon(Icons.Filled.Refresh, contentDescription = "Refresh") }
                        IconButton(onClick = { share(context, files, viewModel.uri, state.name) }) {
                            Icon(Icons.Filled.Share, contentDescription = "Share")
                        }
                        Box {
                            IconButton(onClick = { isMenuOpen = true }) {
                                Icon(Icons.Filled.MoreVert, contentDescription = "Menu")
                            }
                            DropdownMenu(expanded = isMenuOpen, onDismissRequest = { isMenuOpen = false }) {
                                @Composable
                                fun Entry(text: String, icon: ImageVector, action: () -> Unit) = DropdownMenuItem(
                                    text = { Text(text) },
                                    leadingIcon = { Icon(icon, contentDescription = null) },
                                    onClick = {
                                        isMenuOpen = false
                                        action()
                                    }
                                )
                                Entry("Edit Code", Icons.Filled.Code) { onNavigateToEditor(viewModel.uri) }
                                Entry("Open with...", Icons.Filled.OpenInNew) {
                                    openWith(context, files, viewModel.uri, state.name)
                                }
                                Entry("Details", Icons.Filled.Info) { viewModel.loadDetails() }
                                if (state.canManage) {
                                    Entry("Rename", Icons.Filled.Edit) { isRenaming = true }
                                    Entry("Delete", Icons.Filled.Delete) { isDeleting = true }
                                }
                            }
                        }
                    }
                )
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !isReading,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                TabRow(selectedTabIndex = 0) {
                    Tab(selected = true, onClick = { }, text = { Text("Preview") })
                    Tab(selected = false, onClick = { onNavigateToEditor(viewModel.uri) }, text = { Text("Code") })
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            val page = state.page
            val problem = if (hasStopped) "The page used too much memory and stopped." else state.problem
            when {
                problem != null -> MessagePanel(Icons.Filled.ErrorOutline, "Couldn't open this file", problem) {
                    OutlinedButton(onClick = refresh) { Text("Try again") }
                }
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
                                pageView = this
                            }
                        },
                        update = { it.show(page) },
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

    // Music and scripts stop while the app is not on screen.
    pageView?.let { view ->
        LifecycleResumeEffect(view) {
            view.onResume()
            onPauseOrDispose { view.onPause() }
        }
    }

    if (isRenaming) NameDialog(
        title = "Rename file",
        initialName = state.name,
        button = "Rename",
        onDismiss = { isRenaming = false },
        onSubmit = { newName ->
            problemOf { viewModel.rename(newName) }.also {
                if (it == null && !FileTypes.hasPreview(newName)) onNavigateToEditor(viewModel.uri)
            }
        }
    )

    if (isDeleting) DeleteDialog(
        item = FileItem(viewModel.uri, state.name, false, null, 0L, 0L),
        files = files,
        onDismiss = { isDeleting = false },
        onDelete = {
            isDeleting = false
            scope.launch {
                val problem = problemOf { viewModel.delete() }
                if (problem == null) onBack() else tell(context, problem)
            }
        }
    )

    state.details?.let { DetailsDialog(it, state.location) { viewModel.closeDetails() } }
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

private fun tell(context: Context, message: String) = Toast.makeText(context, message, Toast.LENGTH_LONG).show()

private fun share(context: Context, files: FileRepository, uri: Uri, name: String) = start(context, "Share File") {
    val address = files.shareable(uri)
    Intent(Intent.ACTION_SEND).apply {
        type = files.mimeType(name)
        putExtra(Intent.EXTRA_STREAM, address)
        // The permission goes with the clip, not with the extra.
        clipData = ClipData.newUri(context.contentResolver, name, address)
    }
}

private fun openWith(context: Context, files: FileRepository, uri: Uri, name: String) = start(context, "Open with") {
    Intent(Intent.ACTION_VIEW).setDataAndType(files.shareable(uri), files.mimeType(name))
}

private fun start(context: Context, title: String, intent: () -> Intent) {
    try {
        val chooser = Intent.createChooser(intent().addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), title)
        chooser.putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(context, MainActivity::class.java)))
        context.startActivity(chooser)
    } catch (e: RuntimeException) { // no app for it, or no permission to pass the file on
        tell(context, "This file can't be handed to another app.")
    }
}
