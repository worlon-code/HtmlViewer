package com.worlon.htmlviewer.ui.setup

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.worlon.htmlviewer.Services
import com.worlon.htmlviewer.data.hasFullAccess
import com.worlon.htmlviewer.data.storagePermissions
import com.worlon.htmlviewer.ui.common.FileTile
import com.worlon.htmlviewer.ui.common.rememberFolderPicker
import com.worlon.htmlviewer.ui.theme.palette
import kotlinx.coroutines.launch
@Composable
fun SetupScreen(
    services: Services,
    onSetupComplete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    fun use(folder: Uri) {
        scope.launch {
            services.settings.saveSelectedFolderUri(folder.toString())
            onSetupComplete()
        }
    }

    fun useStorageIfAllowed(): Boolean {
        val allowed = hasFullAccess(context)
        if (allowed) use(Uri.fromFile(Environment.getExternalStorageDirectory()))
        return allowed
    }

    // Also notices access that was given in Android's settings without a way back here.
    LifecycleResumeEffect(Unit) {
        useStorageIfAllowed()
        onPauseOrDispose { }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (!useStorageIfAllowed()) {
            Toast.makeText(context, "Storage access was not given. You can choose a folder instead.", Toast.LENGTH_LONG).show()
        }
    }

    val pickFolder = rememberFolderPicker(::use)

    fun askForStorage() {
        when {
            useStorageIfAllowed() -> Unit
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> try {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${context.packageName}"))
                )
            } catch (e: ActivityNotFoundException) {
                context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
            }
            else -> permissionLauncher.launch(storagePermissions)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = palette.background, contentColor = palette.ink) {
        // At the bottom when there is room, and scrolling when there isn't.
        BoxWithConstraints {
            val fullHeight = maxHeight
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier.widthIn(max = 480.dp).heightIn(min = fullHeight).padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.Bottom
                ) {
                    Row(
                        modifier = Modifier.padding(start = 24.dp, top = 24.dp, bottom = 28.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (name in listOf("a.html", "a.css", "a.md", "a.csv")) FileTile(name, false, big = true)
                    }
                    Text(
                        "Where are\nyour files?",
                        style = MaterialTheme.typography.headlineMedium.copy(fontSize = 34.sp, lineHeight = 39.sp),
                        modifier = Modifier.padding(horizontal = 24.dp).semantics { heading() }
                    )
                    Text(
                        "Pick what the app may open. You can change it later in Settings.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = palette.muted,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 26.dp)
                    )
                    Choice(
                        Icons.Outlined.PhoneAndroid, "All files on this phone",
                        "Pages load their styles and pictures, and every folder is open to you.",
                        isMain = true, onClick = ::askForStorage
                    )
                    Choice(
                        Icons.Outlined.FolderOpen, "One folder",
                        "The app sees only the folder you choose.", onClick = pickFolder
                    )
                    Choice(
                        Icons.Outlined.Inventory2, "The app's own folder",
                        "No permission needed. Good for trying it out.",
                        onClick = { use(Uri.fromFile(services.files.appFolder)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun Choice(icon: ImageVector, title: String, note: String, isMain: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 12.dp),
        shape = RoundedCornerShape(22.dp),
        color = if (isMain) palette.primary else palette.panel,
        contentColor = if (isMain) palette.onPrimary else palette.ink
    ) {
        Row(modifier = Modifier.padding(18.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(note, style = MaterialTheme.typography.bodyMedium, color = if (isMain) palette.onPrimary else palette.muted)
            }
        }
    }
}
