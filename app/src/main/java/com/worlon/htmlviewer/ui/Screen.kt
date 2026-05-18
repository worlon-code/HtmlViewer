package com.worlon.htmlviewer.ui

import android.net.Uri

sealed class Screen(val route: String) {
    object Setup : Screen("setup")
    object Library : Screen("library")
    object Preview : Screen("preview?uri={uri}") {
        fun createRoute(uri: Uri) = "preview?uri=${Uri.encode(uri.toString())}"
    }
    object Editor : Screen("editor?uri={uri}") {
        fun createRoute(uri: Uri) = "editor?uri=${Uri.encode(uri.toString())}"
    }
    object Settings : Screen("settings")
}
