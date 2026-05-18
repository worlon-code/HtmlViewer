package com.worlon.htmlviewer.ui

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.SettingsRepository
import com.worlon.htmlviewer.ui.editor.EditorScreen
import com.worlon.htmlviewer.ui.editor.EditorViewModel
import com.worlon.htmlviewer.ui.library.LibraryScreen
import com.worlon.htmlviewer.ui.library.LibraryViewModel
import com.worlon.htmlviewer.ui.preview.PreviewScreen
import com.worlon.htmlviewer.ui.preview.PreviewViewModel
import com.worlon.htmlviewer.ui.setup.SetupScreen
import com.worlon.htmlviewer.ui.setup.SetupViewModel
import com.worlon.htmlviewer.ui.settings.SettingsScreen

@Composable
fun AppNavigation(
    fileRepository: FileRepository,
    settingsRepository: SettingsRepository,
    startDestination: String,
    directOpenUri: Uri? = null,
    directOpenToEdit: Boolean = false
) {
    val navController = rememberNavController()

    LaunchedEffect(directOpenUri) {
        if (directOpenUri != null) {
            val ext = fileRepository.getFileName(directOpenUri).substringAfterLast('.', "").lowercase()
            val isPreviewable = ext in listOf("html", "htm", "md", "csv")
            if (isPreviewable && !directOpenToEdit) {
                navController.navigate(Screen.Preview.createRoute(directOpenUri))
            } else {
                navController.navigate(Screen.Editor.createRoute(directOpenUri))
            }
        }
    }

    NavHost(navController = navController, startDestination = startDestination) {
        composable(Screen.Setup.route) {
            val setupViewModel = remember {
                SetupViewModel(settingsRepository)
            }
            SetupScreen(
                viewModel = setupViewModel,
                onSetupComplete = {
                    navController.navigate(Screen.Library.route) {
                        popUpTo(Screen.Setup.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Library.route) {
            val libraryViewModel = remember {
                LibraryViewModel(fileRepository, settingsRepository)
            }
            LibraryScreen(
                viewModel = libraryViewModel,
                settingsRepository = settingsRepository,
                onOpenFile = { fileItem ->
                    libraryViewModel.addRecentFile(fileItem)
                    val ext = fileItem.name.substringAfterLast('.', "").lowercase()
                    if (ext in listOf("html", "htm", "md", "csv")) {
                        navController.navigate(Screen.Preview.createRoute(fileItem.uri))
                    } else {
                        navController.navigate(Screen.Editor.createRoute(fileItem.uri))
                    }
                },
                settingsContent = {
                    SettingsScreen(
                        settingsRepository = settingsRepository,
                        onBack = { /* Handled by bottom nav */ }
                    )
                }
            )
        }

        composable(
            route = Screen.Preview.route,
            arguments = listOf(navArgument("uri") { type = NavType.StringType })
        ) { backStackEntry ->
            val uriStr = backStackEntry.arguments?.getString("uri") ?: return@composable
            val fileUri = Uri.parse(Uri.decode(uriStr))
            
            val previewViewModel = remember(fileUri) {
                PreviewViewModel(fileRepository, fileUri)
            }

            PreviewScreen(
                viewModel = previewViewModel,
                fileUri = fileUri,
                onBack = { navController.popBackStack() },
                onNavigateToEditor = {
                    navController.navigate(Screen.Editor.createRoute(fileUri)) {
                        popUpTo(Screen.Preview.route) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Screen.Editor.route,
            arguments = listOf(navArgument("uri") { type = NavType.StringType })
        ) { backStackEntry ->
            val uriStr = backStackEntry.arguments?.getString("uri") ?: return@composable
            val fileUri = Uri.parse(Uri.decode(uriStr))

            val editorViewModel = remember(fileUri) {
                EditorViewModel(fileRepository, fileUri)
            }

            EditorScreen(
                viewModel = editorViewModel,
                fileUri = fileUri,
                onBack = { navController.popBackStack() },
                onNavigateToPreview = {
                    navController.navigate(Screen.Preview.createRoute(fileUri)) {
                        popUpTo(Screen.Editor.route) { inclusive = true }
                    }
                }
            )
        }

        composable(Screen.Settings.route) {
            SettingsScreen(
                settingsRepository = settingsRepository,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
