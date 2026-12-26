package com.worlon.htmlviewer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.rememberNavController
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileProblem
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.hasFullAccess
import com.worlon.htmlviewer.ui.AppNavigation
import com.worlon.htmlviewer.ui.Screen
import com.worlon.htmlviewer.ui.theme.HTMLViewerTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {

    private val services by lazy { Services.of(this) }

    /** A file from another app, while the person has not chosen what to do with it. */
    private var sharedUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Android starts the activity anew with the same intent after a theme change, for one.
        sharedUri = if (savedInstanceState == null) fileIn(intent) else savedInstanceState.getString(SHARED_URI)?.let(Uri::parse)

        setContent {
            val theme by services.settings.themeFlow.collectAsState(initial = null)
            val start by produceState<String?>(null) { value = findStart() }

            HTMLViewerTheme(themeSetting = theme ?: "system") {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    val destination = start
                    if (theme != null && destination != null) {
                        val navController = rememberNavController()
                        AppNavigation(services, navController, destination)
                        sharedUri?.let { uri ->
                            OpenFileDialog(uri) { route -> navController.navigate(route) }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        fileIn(intent)?.let { sharedUri = it }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(SHARED_URI, sharedUri?.toString())
    }

    private fun fileIn(intent: Intent?): Uri? =
        intent?.takeIf { it.action == Intent.ACTION_VIEW || it.action == Intent.ACTION_EDIT }?.data

    /** The Setup screen shows until there is a folder that the app can open. */
    private suspend fun findStart(): String {
        val settings = services.settings
        val folder = settings.selectedFolderUriFlow.first()?.let(Uri::parse)
        if (folder != null && services.files.canUse(folder)) return Screen.Library.route
        if (folder == null && hasFullAccess(this)) {
            settings.saveSelectedFolderUri(Uri.fromFile(Environment.getExternalStorageDirectory()).toString())
            return Screen.Library.route
        }
        return Screen.Setup.route
    }

    @Composable
    private fun OpenFileDialog(uri: Uri, open: (String) -> Unit) {
        val item by produceState<FileItem?>(null, uri) {
            value = withContext(Dispatchers.IO) {
                services.files.details(uri)
                    ?: FileItem(uri, FileNames.clean(uri.lastPathSegment), false, contentResolver.getType(uri), 0L, 0L)
            }
        }
        val file = item ?: return
        val hasPreview = FileTypes.hasPreview(file.name) || file.mimeType == "text/html"

        AlertDialog(
            onDismissRequest = { sharedUri = null },
            title = { Text("Open External File", fontWeight = FontWeight.Bold) },
            text = {
                Column {
                    Text(text = "Name: ${file.name}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(
                        text = "Type: ${file.mimeType ?: "Unknown"}",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("How would you like to handle this file?")
                }
            },
            confirmButton = {
                Column(
                    modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            sharedUri = null
                            open(if (hasPreview) Screen.Preview.createRoute(uri) else Screen.Editor.createRoute(uri))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (hasPreview) "View Rendered" else "Open in Editor")
                    }
                    if (hasPreview) {
                        OutlinedButton(
                            onClick = {
                                sharedUri = null
                                open(Screen.Editor.createRoute(uri))
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Edit Code Source")
                        }
                    }
                    OutlinedButton(
                        onClick = {
                            sharedUri = null
                            saveCopy(uri, file.name)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Copy to Library")
                    }
                    TextButton(onClick = { sharedUri = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Cancel")
                    }
                }
            }
        )
    }

    private fun saveCopy(uri: Uri, name: String) {
        lifecycleScope.launch {
            val message = try {
                val copy = services.files.copyInto(services.libraryFolder(), uri, name)
                "Saved as ${services.files.describe(copy)}"
            } catch (e: FileProblem) {
                "The copy was not saved. ${e.message}"
            }
            Toast.makeText(this@MainActivity, message, Toast.LENGTH_LONG).show()
        }
    }

    private companion object {
        const val SHARED_URI = "shared_uri"
    }
}
