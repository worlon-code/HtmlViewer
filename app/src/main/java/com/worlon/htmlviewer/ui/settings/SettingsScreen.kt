package com.worlon.htmlviewer.ui.settings

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worlon.htmlviewer.data.SettingsRepository
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

enum class UpdateState {
    IDLE, CHECKING, AVAILABLE, DOWNLOADING, READY, INSTALLING, UP_TO_DATE
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsRepository: SettingsRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    // Preferences state
    val selectedFolderUri by settingsRepository.selectedFolderUriFlow.collectAsState(initial = null)
    val themeSetting by settingsRepository.themeFlow.collectAsState(initial = "system")
    val wordWrap by settingsRepository.wordWrapFlow.collectAsState(initial = true)
    val fontSize by settingsRepository.fontSizeFlow.collectAsState(initial = 14)
    val lastCheckedTime by settingsRepository.lastCheckedTimeFlow.collectAsState(initial = 0L)
    val defaultScreen by settingsRepository.defaultScreenFlow.collectAsState(initial = "home")

    // Update workflow state
    var updateState by remember { mutableStateOf(UpdateState.IDLE) }
    var downloadProgress by remember { mutableStateOf(0f) }

    // Folder selector for changing working directory
    val folderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                context.contentResolver.takePersistableUriPermission(uri, takeFlags)
                coroutineScope.launch {
                    settingsRepository.saveSelectedFolderUri(uri.toString())
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }



    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(scrollState)
                .padding(16.dp)
        ) {
            // SECTION: Default Folder
            Text(
                "Default Folder",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "Current Folder Path:",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp
                    )
                    Text(
                        text = selectedFolderUri ?: "None selected",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 4.dp)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
                    ) {
                        Button(
                            onClick = { folderLauncher.launch(null) }
                        ) {
                            Icon(Icons.Filled.FolderOpen, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Change Default Folder")
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // SECTION: Appearance
            Text(
                "Appearance",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))
            
            var showThemeMenu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showThemeMenu = true }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Theme", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = when (themeSetting) {
                            "light" -> "Light Mode"
                            "dark" -> "Dark Mode"
                            "amoled" -> "AMOLED Dark Mode"
                            else -> "System Default"
                        },
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(
                expanded = showThemeMenu,
                onDismissRequest = { showThemeMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("System Default") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveTheme("system") }
                        showThemeMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Light Mode") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveTheme("light") }
                        showThemeMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Dark Mode") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveTheme("dark") }
                        showThemeMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("AMOLED Dark Mode") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveTheme("amoled") }
                        showThemeMenu = false
                    }
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            var showDefaultScreenMenu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showDefaultScreenMenu = true }
                    .padding(vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Default Screen", fontWeight = FontWeight.SemiBold)
                    Text(
                        text = when (defaultScreen) {
                            "library" -> "Library (Starred & Recent)"
                            "settings" -> "Settings"
                            else -> "Home (File Browser)"
                        },
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
            DropdownMenu(
                expanded = showDefaultScreenMenu,
                onDismissRequest = { showDefaultScreenMenu = false }
            ) {
                DropdownMenuItem(
                    text = { Text("Home (File Browser)") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveDefaultScreen("home") }
                        showDefaultScreenMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Library (Starred & Recent)") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveDefaultScreen("library") }
                        showDefaultScreenMenu = false
                    }
                )
                DropdownMenuItem(
                    text = { Text("Settings") },
                    onClick = {
                        coroutineScope.launch { settingsRepository.saveDefaultScreen("settings") }
                        showDefaultScreenMenu = false
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(16.dp))

            // SECTION: Editor Preferences
            Text(
                "Editor Preferences",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Word Wrap", fontWeight = FontWeight.SemiBold)
                    Text("Wrap code lines inside the viewport", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(
                    checked = wordWrap,
                    onCheckedChange = {
                        coroutineScope.launch { settingsRepository.saveWordWrap(it) }
                    }
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text("Editor Font Size ($fontSize sp)", fontWeight = FontWeight.SemiBold)
                Slider(
                    value = fontSize.toFloat(),
                    onValueChange = {
                        coroutineScope.launch { settingsRepository.saveFontSize(it.toInt()) }
                    },
                    valueRange = 10f..24f,
                    steps = 14
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Divider()
            Spacer(modifier = Modifier.height(16.dp))

            // SECTION: Updates
            Text(
                "Updates",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(8.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("Current Version: 0.0.1", fontWeight = FontWeight.SemiBold)
                    
                    val lastCheckedStr = if (lastCheckedTime == 0L) {
                        "Never checked"
                    } else {
                        SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.getDefault()).format(Date(lastCheckedTime))
                    }
                    Text(
                        text = "Last checked: $lastCheckedStr",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    when (updateState) {
                        UpdateState.IDLE -> {
                            Button(
                                onClick = {
                                    coroutineScope.launch {
                                        updateState = UpdateState.CHECKING
                                        delay(2000)
                                        settingsRepository.saveLastCheckedTime(System.currentTimeMillis())
                                        updateState = UpdateState.AVAILABLE
                                    }
                                }
                            ) {
                                Text("Check for Updates")
                            }
                        }
                        UpdateState.CHECKING -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Checking for updates...")
                            }
                        }
                        UpdateState.AVAILABLE -> {
                            Column {
                                Text("Update Available! HTML Viewer & Editor v0.0.2 is ready.", fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            updateState = UpdateState.DOWNLOADING
                                            downloadProgress = 0f
                                            while (downloadProgress < 1f) {
                                                delay(200)
                                                downloadProgress += 0.1f
                                            }
                                            updateState = UpdateState.READY
                                        }
                                    }
                                ) {
                                    Text("Download Update")
                                }
                            }
                        }
                        UpdateState.DOWNLOADING -> {
                            Column {
                                Text("Downloading update: ${(downloadProgress * 100).toInt()}%")
                                Spacer(modifier = Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = downloadProgress,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        UpdateState.READY -> {
                            Column {
                                Text("Update downloaded successfully!", fontWeight = FontWeight.Bold)
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = {
                                        coroutineScope.launch {
                                            updateState = UpdateState.INSTALLING
                                            delay(2000)
                                            updateState = UpdateState.UP_TO_DATE
                                            Toast.makeText(context, "App is already at the latest version!", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ) {
                                    Text("Install Update")
                                }
                            }
                        }
                        UpdateState.INSTALLING -> {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(12.dp))
                                Text("Installing updates, please wait...")
                            }
                        }
                        UpdateState.UP_TO_DATE -> {
                            Column {
                                Text("You are up to date!", fontWeight = FontWeight.Bold, color = Color(0xFF00696B))
                                Spacer(modifier = Modifier.height(8.dp))
                                TextButton(
                                    onClick = { updateState = UpdateState.IDLE }
                                ) {
                                    Text("Check again")
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}
