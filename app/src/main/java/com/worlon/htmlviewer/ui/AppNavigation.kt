package com.worlon.htmlviewer.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.ui.editor.EditorScreen
import com.worlon.htmlviewer.ui.editor.EditorViewModel
import com.worlon.htmlviewer.ui.library.LibraryScreen
import com.worlon.htmlviewer.ui.library.LibraryViewModel
import com.worlon.htmlviewer.ui.preview.PreviewScreen
import com.worlon.htmlviewer.ui.preview.PreviewViewModel
import com.worlon.htmlviewer.ui.settings.SettingsScreen
import com.worlon.htmlviewer.ui.settings.SettingsViewModel
import com.worlon.htmlviewer.ui.setup.SetupScreen

/** The screens get their file from the "uri" argument, which navigation has already decoded. */
@Composable
fun AppNavigation(services: Services, navController: NavHostController, startDestination: String) {

    /** Leaves [from] only while it is on screen, so a second quick tap does nothing. */
    fun leave(from: Screen) {
        if (navController.currentDestination?.route == from.route) navController.popBackStack()
    }

    fun switch(from: Screen, to: String) {
        if (navController.currentDestination?.route != from.route) return
        navController.navigate(to) { popUpTo(from.route) { inclusive = true } }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Screen.Setup.route) {
            SetupScreen(
                services = services,
                onSetupComplete = { switch(Screen.Setup, Screen.Library.route) }
            )
        }

        composable(Screen.Library.route) {
            LibraryScreen(
                viewModel = viewModel(factory = viewModelFactory {
                    initializer { LibraryViewModel(services, createSavedStateHandle()) }
                }),
                onOpenFile = { item ->
                    if (navController.currentDestination?.route == Screen.Library.route) {
                        navController.navigate(
                            if (FileTypes.hasPreview(item.name)) Screen.Preview.createRoute(item.uri)
                            else Screen.Editor.createRoute(item.uri)
                        )
                    }
                },
                settingsContent = {
                    SettingsScreen(viewModel(factory = viewModelFactory {
                        initializer { SettingsViewModel(services) }
                    }))
                }
            )
        }

        val uriArgument = listOf(navArgument("uri") { type = NavType.StringType; defaultValue = "" })

        composable(route = Screen.Preview.route, arguments = uriArgument) {
            PreviewScreen(
                viewModel = viewModel(factory = viewModelFactory {
                    initializer { PreviewViewModel(services, createSavedStateHandle()) }
                }),
                files = services.files,
                onBack = { leave(Screen.Preview) },
                onNavigateToEditor = { uri: Uri -> switch(Screen.Preview, Screen.Editor.createRoute(uri)) }
            )
        }

        composable(route = Screen.Editor.route, arguments = uriArgument) {
            EditorScreen(
                viewModel = viewModel(factory = viewModelFactory {
                    initializer { EditorViewModel(services, createSavedStateHandle()) }
                }),
                onBack = { leave(Screen.Editor) },
                onNavigateToPreview = { uri: Uri -> switch(Screen.Editor, Screen.Preview.createRoute(uri)) }
            )
        }
    }
}
