package com.worlon.htmlviewer.ui

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.createGraph
import androidx.navigation.navArgument
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.ui.common.Beside
import com.worlon.htmlviewer.ui.details.DetailsScreen
import com.worlon.htmlviewer.ui.editor.EditorScreen
import com.worlon.htmlviewer.ui.editor.EditorViewModel
import com.worlon.htmlviewer.ui.library.LibraryActions
import com.worlon.htmlviewer.ui.library.LibraryScreen
import com.worlon.htmlviewer.ui.library.LibraryViewModel
import com.worlon.htmlviewer.ui.library.ListPane
import com.worlon.htmlviewer.ui.library.NothingOpen
import com.worlon.htmlviewer.ui.library.Tab
import com.worlon.htmlviewer.ui.library.iconOf
import com.worlon.htmlviewer.ui.preview.PreviewScreen
import com.worlon.htmlviewer.ui.preview.PreviewViewModel
import com.worlon.htmlviewer.ui.settings.SettingsScreen
import com.worlon.htmlviewer.ui.settings.SettingsViewModel
import com.worlon.htmlviewer.ui.setup.SetupScreen
import com.worlon.htmlviewer.ui.theme.palette

/** From this width on, the list stays beside the open file. */
private const val TWO_PANES_DP = 670
private const val TWO_PANES_HEIGHT_DP = 480
/** From this width on, the tabs stand in a rail at the side. */
private const val RAIL_DP = 1000

/**
 * The screens get their file from the "uri" argument, which navigation has already decoded.
 * [extra] shows on top of them, and gets a way to open a screen.
 */
@Composable
fun AppNavigation(
    services: Services,
    navController: NavHostController,
    startDestination: String,
    extra: @Composable (open: (String) -> Unit) -> Unit
) {
    // One of each for the activity, so that they stay as they are when the layout changes.
    val library: LibraryViewModel = viewModel(factory = viewModelFactory {
        initializer { LibraryViewModel(services, createSavedStateHandle()) }
    })
    val settings: SettingsViewModel = viewModel(factory = viewModelFactory {
        initializer { SettingsViewModel(services) }
    })

    val screen = LocalConfiguration.current
    val isWide by rememberUpdatedState(screen.screenWidthDp >= TWO_PANES_DP && screen.screenHeightDp >= TWO_PANES_HEIGHT_DP)
    val hasRail by rememberUpdatedState(screen.screenWidthDp >= RAIL_DP)

    var isFolded by rememberSaveable { mutableStateOf(false) }
    /** A file that was picked while the editor is open, which asks about its changes first. */
    var wanted by remember { mutableStateOf<String?>(null) }
    var active by remember { mutableStateOf<Uri?>(null) }

    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val isFileOpen = route == Screen.Preview.route || route == Screen.Editor.route

    LaunchedEffect(entry) {
        active = if (isFileOpen) entry?.arguments?.getString("uri")?.let(Uri::parse) else null
    }
    LaunchedEffect(Unit) {
        services.whereabouts.collect { (old, new) -> active = active?.let { services.newPlace(it, old, new) } }
    }

    /** Leaves [from] only while it is on screen, so a second quick tap does nothing. */
    fun leave(from: Screen) {
        if (navController.currentDestination?.route == from.route) navController.popBackStack()
    }

    fun switch(from: Screen, to: String) {
        if (navController.currentDestination?.route != from.route) return
        navController.navigate(to) { popUpTo(from.route) { inclusive = true } }
    }

    fun replaceOpenFile(target: String) {
        navController.navigate(target) { popUpTo(Screen.Library.route) }
    }

    /** Opens a file from the list. */
    fun open(target: String) {
        if (!isWide) {
            if (navController.currentDestination?.route == Screen.Library.route) navController.navigate(target)
            return
        }
        // An editor under another screen comes back first, so that it can ask about its changes.
        if (navController.currentDestination?.route != Screen.Editor.route &&
            navController.previousBackStackEntry?.destination?.route == Screen.Editor.route
        ) navController.popBackStack()
        if (navController.currentDestination?.route == Screen.Editor.route) wanted = target else replaceOpenFile(target)
    }

    val actions = LibraryActions(
        open = { item, line ->
            val isShown = isWide && item.uri == active && line == null
            if (!isShown) open(
                if (line == null && FileTypes.hasPreview(item.name)) Screen.Preview.createRoute(item.uri)
                else Screen.Editor.createRoute(item.uri, line)
            )
        },
        edit = { open(Screen.Editor.createRoute(it)) },
        showDetails = { navController.navigate(Screen.Details.createRoute(it)) }
    )

    fun beside(): Beside? =
        if (isWide) Beside(if (isFolded) ({ isFolded = false }) else null, isNarrow = !hasRail) else null

    val graph = remember(navController) {
        val uriArgument = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })
        val editorArguments = uriArgument + navArgument("line") { type = NavType.StringType; nullable = true }

        navController.createGraph(startDestination = startDestination) {
            composable(Screen.Setup.route) {
                SetupScreen(
                    services = services,
                    onSetupComplete = { switch(Screen.Setup, Screen.Library.route) }
                )
            }

            composable(Screen.Library.route) {
                if (isWide) NothingOpen()
                else LibraryScreen(services, library, actions) { SettingsScreen(settings, twoColumns = false) }
            }

            composable(route = Screen.Preview.route, arguments = uriArgument) {
                PreviewScreen(
                    services = services,
                    viewModel = viewModel(factory = viewModelFactory {
                        initializer { PreviewViewModel(services, createSavedStateHandle()) }
                    }),
                    onBack = { leave(Screen.Preview) },
                    onNavigateToEditor = { uri -> switch(Screen.Preview, Screen.Editor.createRoute(uri)) },
                    onShowDetails = { navController.navigate(Screen.Details.createRoute(it)) },
                    beside = beside()
                )
            }

            composable(route = Screen.Editor.route, arguments = editorArguments) {
                EditorScreen(
                    services = services,
                    viewModel = viewModel(factory = viewModelFactory {
                        initializer { EditorViewModel(services, createSavedStateHandle()) }
                    }),
                    onBack = { leave(Screen.Editor) },
                    onNavigateToPreview = { uri -> switch(Screen.Editor, Screen.Preview.createRoute(uri)) },
                    onShowDetails = { navController.navigate(Screen.Details.createRoute(it)) },
                    beside = beside(),
                    wantsOther = wanted,
                    onOther = {
                        val target = wanted
                        wanted = null
                        if (target != null) replaceOpenFile(target)
                    },
                    onStay = { wanted = null }
                )
            }

            composable(route = Screen.Details.route, arguments = uriArgument) { details ->
                DetailsScreen(
                    services = services,
                    start = Uri.parse(details.arguments?.getString("uri").orEmpty()),
                    onBack = { leave(Screen.Details) }
                )
            }
        }
    }

    val tab by library.tab.collectAsState()
    val path by library.path.collectAsState()
    // Folders open from the Library tab too, and then show as a part of Files.
    val shownTab = if (path.isNotEmpty()) Tab.HOME else tab
    val hasPanes = isWide && route != null && route != Screen.Setup.route
    val showsSettings = hasPanes && shownTab == Tab.SETTINGS
    val showsList = hasPanes && !showsSettings && !(isFolded && isFileOpen)

    Row(Modifier.fillMaxSize()) {
        if (hasPanes && hasRail) Rail(
            selected = shownTab,
            onNew = {
                isFolded = false
                if (shownTab != Tab.HOME) library.selectTab(Tab.HOME)
                library.asksNew.value = true
            },
            onSelect = {
                isFolded = false
                if (it != shownTab) library.selectTab(it)
            }
        )
        if (showsList) {
            Box(Modifier.width(if (hasRail) 360.dp else 330.dp).fillMaxHeight()) {
                LibraryScreen(
                    services = services,
                    viewModel = library,
                    actions = actions,
                    pane = ListPane(active, hasRail, if (isFileOpen) ({ isFolded = true }) else null)
                )
            }
            Box(Modifier.width(1.dp).fillMaxHeight().background(palette.line))
        }
        if (showsSettings) {
            Box(Modifier.weight(1f).fillMaxHeight()) { SettingsScreen(settings, twoColumns = hasRail) }
        }
        // The open screen stays, out of sight, while the settings are in its place.
        Box((if (showsSettings) Modifier.width(0.dp) else Modifier.weight(1f)).fillMaxHeight().clipToBounds()) {
            NavHost(navController = navController, graph = graph)
        }
    }

    extra { target ->
        if (isWide) {
            if (shownTab == Tab.SETTINGS) library.selectTab(Tab.HOME)
            open(target)
        } else {
            navController.navigate(target)
        }
    }
}

@Composable
private fun Rail(selected: Tab?, onNew: () -> Unit, onSelect: (Tab) -> Unit) {
    NavigationRail(
        containerColor = palette.panel,
        header = {
            FloatingActionButton(
                onClick = onNew,
                containerColor = palette.primary,
                contentColor = palette.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)
            ) { Icon(Icons.Outlined.Add, contentDescription = "New") }
        }
    ) {
        for (tab in Tab.values()) {
            NavigationRailItem(
                selected = tab == selected,
                onClick = { onSelect(tab) },
                icon = { Icon(iconOf(tab), contentDescription = null) },
                label = { Text(tab.label, style = MaterialTheme.typography.labelSmall) },
                colors = NavigationRailItemDefaults.colors(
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
