package com.worlon.htmlviewer.ui

import android.net.Uri

sealed class Screen(val route: String) {
    object Setup : Screen("setup")
    object Library : Screen("library")
    object Preview : Screen("preview?uri={uri}") {
        fun createRoute(uri: Uri) = "preview?uri=${Uri.encode(uri.toString())}"
    }
    object Editor : Screen("editor?uri={uri}&line={line}") {
        /** With a [line], the editor opens there. */
        fun createRoute(uri: Uri, line: Int? = null) =
            "editor?uri=${Uri.encode(uri.toString())}" + if (line != null) "&line=$line" else ""
    }
    object Details : Screen("details?uri={uri}") {
        fun createRoute(uri: Uri) = "details?uri=${Uri.encode(uri.toString())}"
    }
}
