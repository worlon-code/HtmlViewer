package com.worlon.htmlviewer

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.data.FileRepository
import com.worlon.htmlviewer.data.SettingsRepository
import com.worlon.htmlviewer.ui.AppNavigation
import com.worlon.htmlviewer.ui.Screen
import com.worlon.htmlviewer.ui.theme.HTMLViewerTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    private lateinit var fileRepository: FileRepository
    private lateinit var settingsRepository: SettingsRepository

    private val manageStorageLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { _ ->
        checkStoragePermissionAndProceed()
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val readGranted = permissions[android.Manifest.permission.READ_EXTERNAL_STORAGE] ?: false
        if (readGranted) {
            autoSetRootFolderAndNavigate()
        } else {
            Toast.makeText(this, "Storage permission is mandatory to use the app.", Toast.LENGTH_LONG).show()
            finish()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        fileRepository = FileRepository(this)
        settingsRepository = SettingsRepository(this)

        if (hasStoragePermission()) {
            autoSetRootFolderAndNavigate()
        } else {
            checkStoragePermissionAndProceed()
        }

        lifecycleScope.launch {
            settingsRepository.selectedFolderUriFlow.collect { folder ->
                if (folder != null) {
                    val themeSetting = settingsRepository.themeFlow.first()

                    setContent {
                        val currentTheme by settingsRepository.themeFlow.collectAsState(initial = themeSetting)
                        
                        HTMLViewerTheme(themeSetting = currentTheme) {
                            Surface(
                                modifier = Modifier.fillMaxSize(),
                                color = MaterialTheme.colorScheme.background
                            ) {
                                var externalIntentUri by remember { mutableStateOf<Uri?>(null) }
                                var showOpenWithDialog by remember { mutableStateOf(false) }
                                var directOpenUri by remember { mutableStateOf<Uri?>(null) }
                                var directOpenToEdit by remember { mutableStateOf(false) }

                                // Parse initial intent
                                LaunchedEffect(intent) {
                                    handleIncomingIntent(intent) { uri, isInternal ->
                                        if (isInternal) {
                                            directOpenUri = uri
                                            directOpenToEdit = intent?.getBooleanExtra("to_edit", false) ?: false
                                        } else {
                                            externalIntentUri = uri
                                            showOpenWithDialog = true
                                        }
                                    }
                                }

                                // App Navigation Graph
                                AppNavigation(
                                    fileRepository = fileRepository,
                                    settingsRepository = settingsRepository,
                                    startDestination = Screen.Library.route,
                                    directOpenUri = directOpenUri,
                                    directOpenToEdit = directOpenToEdit
                                )

                                // Open With Dialog overlay
                                if (showOpenWithDialog && externalIntentUri != null) {
                                    val uri = externalIntentUri!!
                                    val fileName = fileRepository.getFileName(uri)
                                    val mimeType = fileRepository.getMimeType(uri) ?: "text/plain"
                                    val ext = fileName.substringAfterLast('.', "").lowercase()
                                    val isPreviewable = ext in listOf("html", "htm", "md", "csv")

                                    AlertDialog(
                                        onDismissRequest = { 
                                            showOpenWithDialog = false 
                                            externalIntentUri = null
                                        },
                                        title = { Text("Open External File", fontWeight = FontWeight.Bold) },
                                        text = {
                                            Column {
                                                Text(text = "Name: $fileName", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                                Text(text = "Type: $mimeType", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Spacer(modifier = Modifier.height(12.dp))
                                                Text("How would you like to handle this file?")
                                            }
                                        },
                                        confirmButton = {
                                            Column(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Button(
                                                    onClick = {
                                                        showOpenWithDialog = false
                                                        externalIntentUri = null
                                                        copyAndOpen(uri, fileName, mimeType, toEdit = !isPreviewable)
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text(if (isPreviewable) "View Rendered" else "Open in Editor")
                                                }

                                                if (isPreviewable) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            showOpenWithDialog = false
                                                            externalIntentUri = null
                                                            copyAndOpen(uri, fileName, mimeType, toEdit = true)
                                                        },
                                                        modifier = Modifier.fillMaxWidth()
                                                    ) {
                                                        Text("Edit Code Source")
                                                    }
                                                }

                                                OutlinedButton(
                                                    onClick = {
                                                        showOpenWithDialog = false
                                                        externalIntentUri = null
                                                        saveToLibraryOnly(uri, fileName, mimeType)
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("Save Copy to Library")
                                                }

                                                TextButton(
                                                    onClick = { 
                                                        showOpenWithDialog = false 
                                                        externalIntentUri = null
                                                    },
                                                    modifier = Modifier.fillMaxWidth()
                                                ) {
                                                    Text("Cancel")
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun handleIncomingIntent(intent: Intent?, onUriLoaded: (Uri, Boolean) -> Unit) {
        if (intent != null) {
            val isInternal = intent.action == "com.worlon.htmlviewer.ACTION_INTERNAL_VIEW"
            if (intent.action == Intent.ACTION_VIEW || intent.action == Intent.ACTION_EDIT || isInternal) {
                intent.data?.let { uri ->
                    onUriLoaded(uri, isInternal)
                }
            }
        }
    }

    private fun copyAndOpen(uri: Uri, name: String, mime: String, toEdit: Boolean) {
        lifecycleScope.launch {
            try {
                val content = fileRepository.readFileContent(uri)
                val appFolder = getExternalFilesDir(null) ?: filesDir
                val tempFile = Uri.fromFile(java.io.File(appFolder, "temp_$name"))
                fileRepository.writeFileContent(tempFile, content)

                val libraryFolderStr = settingsRepository.selectedFolderUriFlow.first()
                val targetFolder = if (libraryFolderStr != null) Uri.parse(libraryFolderStr) else Uri.fromFile(appFolder)
                
                val destUri = fileRepository.createFile(targetFolder, mime, name)
                if (destUri != null) {
                    fileRepository.writeFileContent(destUri, content)
                    Toast.makeText(this@MainActivity, "Opened from library!", Toast.LENGTH_SHORT).show()
                    
                    val relaunchIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                        action = "com.worlon.htmlviewer.ACTION_INTERNAL_VIEW"
                        data = destUri
                        putExtra("to_edit", toEdit)
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    }
                    startActivity(relaunchIntent)
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this@MainActivity, "Failed to load external file: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun saveToLibraryOnly(uri: Uri, name: String, mime: String) {
        lifecycleScope.launch {
            try {
                val content = fileRepository.readFileContent(uri)
                val libraryFolderStr = settingsRepository.selectedFolderUriFlow.first()
                if (libraryFolderStr != null) {
                    val destUri = fileRepository.createFile(Uri.parse(libraryFolderStr), mime, name)
                    if (destUri != null) {
                        fileRepository.writeFileContent(destUri, content)
                        Toast.makeText(this@MainActivity, "Saved copy to library!", Toast.LENGTH_SHORT).show()
                        
                        val restartIntent = Intent(this@MainActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                        }
                        startActivity(restartIntent)
                    }
                } else {
                    Toast.makeText(this@MainActivity, "Please select a library folder first in settings!", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                e.printStackTrace()
                Toast.makeText(this@MainActivity, "Failed to save file: ${e.message}", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun hasStoragePermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            val permissions = arrayOf(
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            permissions.all {
                androidx.core.content.ContextCompat.checkSelfPermission(this, it) == android.content.pm.PackageManager.PERMISSION_GRANTED
            }
        }
    }

    private fun checkStoragePermissionAndProceed() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (Environment.isExternalStorageManager()) {
                autoSetRootFolderAndNavigate()
            } else {
                Toast.makeText(this, "Full storage access is mandatory to use the app.", Toast.LENGTH_LONG).show()
                requestFullStoragePermission()
            }
        } else {
            val permissions = arrayOf(
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
            val notGranted = permissions.filter {
                androidx.core.content.ContextCompat.checkSelfPermission(this, it) != android.content.pm.PackageManager.PERMISSION_GRANTED
            }
            if (notGranted.isNotEmpty()) {
                storagePermissionLauncher.launch(notGranted.toTypedArray())
            } else {
                autoSetRootFolderAndNavigate()
            }
        }
    }

    private fun requestFullStoragePermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            try {
                val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.parse("package:$packageName")
                }
                manageStorageLauncher.launch(intent)
            } catch (e: Exception) {
                val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                manageStorageLauncher.launch(intent)
            }
        }
    }

    private fun autoSetRootFolderAndNavigate() {
        lifecycleScope.launch {
            val current = settingsRepository.selectedFolderUriFlow.first()
            if (current == null) {
                val rootFolder = Environment.getExternalStorageDirectory()
                settingsRepository.saveSelectedFolderUri(Uri.fromFile(rootFolder).toString())
            }
        }
    }
}
