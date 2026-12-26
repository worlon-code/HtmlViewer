package com.worlon.htmlviewer.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worlon.htmlviewer.ui.common.formatDateTime
import com.worlon.htmlviewer.ui.common.rememberFolderPicker
import java.io.File
import kotlin.math.roundToInt

private val THEMES = listOf(
    "system" to "System Default",
    "light" to "Light Mode",
    "dark" to "Dark Mode",
    "amoled" to "AMOLED Dark Mode"
)

private val SCREENS = listOf(
    "home" to "Home (File Browser)",
    "library" to "Library (Starred & Recent)",
    "settings" to "Settings"
)

/** The settings, shown inside the Settings tab, which has its own title bar. */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel) {
    val settings = viewModel.settings
    val folder by settings.selectedFolderUriFlow.collectAsState(initial = null)
    val theme by settings.themeFlow.collectAsState(initial = "system")
    val wordWrap by settings.wordWrapFlow.collectAsState(initial = true)
    val fontSize by settings.fontSizeFlow.collectAsState(initial = 14)
    val defaultScreen by settings.defaultScreenFlow.collectAsState(initial = "home")

    val pickFolder = rememberFolderPicker { uri -> viewModel.save { settings.saveSelectedFolderUri(uri.toString()) } }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        SectionTitle("Default Folder")
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("Current Folder:", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                Text(
                    text = folder?.let { viewModel.files.describe(Uri.parse(it)) } ?: "None selected",
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                Spacer(modifier = Modifier.height(8.dp))
                Button(onClick = pickFolder, modifier = Modifier.align(Alignment.End)) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Change Default Folder")
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
        SectionTitle("Appearance")
        ChoiceRow("Theme", THEMES, theme) { viewModel.save { settings.saveTheme(it) } }
        Spacer(modifier = Modifier.height(8.dp))
        ChoiceRow("Default Screen", SCREENS, defaultScreen) { viewModel.save { settings.saveDefaultScreen(it) } }
        SectionEnd()

        SectionTitle("Editor Preferences")
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(value = wordWrap, role = Role.Switch) { viewModel.save { settings.saveWordWrap(it) } }
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Word Wrap", fontWeight = FontWeight.SemiBold)
                Text(
                    "Wrap code lines inside the viewport",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = wordWrap, onCheckedChange = null)
        }
        Spacer(modifier = Modifier.height(12.dp))
        FontSizeSlider(fontSize) { viewModel.save { settings.saveFontSize(it) } }
        SectionEnd()

        SectionTitle("Updates")
        UpdateCard(viewModel)
        Spacer(modifier = Modifier.height(32.dp))
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun SectionEnd() {
    Spacer(modifier = Modifier.height(16.dp))
    HorizontalDivider()
    Spacer(modifier = Modifier.height(16.dp))
}

@Composable
private fun ChoiceRow(title: String, choices: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    var isOpen by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { isOpen = true }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(
                    text = (choices.find { it.first == selected } ?: choices.first()).second,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        }
        DropdownMenu(expanded = isOpen, onDismissRequest = { isOpen = false }) {
            for ((value, label) in choices) {
                DropdownMenuItem(text = { Text(label) }, onClick = { onSelect(value); isOpen = false })
            }
        }
    }
}

@Composable
private fun FontSizeSlider(saved: Int, onSave: (Int) -> Unit) {
    var size by remember(saved) { mutableIntStateOf(saved) }
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Text("Editor Font Size ($size sp)", fontWeight = FontWeight.SemiBold)
        Slider(
            value = size.toFloat(),
            onValueChange = { size = it.roundToInt() },
            onValueChangeFinished = { onSave(size) },
            valueRange = 10f..24f,
            steps = 13 // the whole sizes between the two ends
        )
    }
}

@Composable
private fun UpdateCard(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val state by viewModel.updateState.collectAsState()
    val lastChecked by viewModel.settings.lastCheckedTimeFlow.collectAsState(initial = 0L)

    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
            Text("Current Version: ${viewModel.currentVersion}", fontWeight = FontWeight.SemiBold)
            Text(
                text = if (lastChecked == 0L) "Never checked" else "Last checked: ${formatDateTime(lastChecked)}",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(16.dp))

            when (val update = state) {
                UpdateState.Idle -> Button(onClick = viewModel::checkForUpdates) { Text("Check for Updates") }
                UpdateState.Checking -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    Spacer(modifier = Modifier.width(12.dp))
                    Text("Checking for updates...")
                }
                UpdateState.UpToDate -> {
                    Text("You are up to date!", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                    TextButton(onClick = viewModel::checkForUpdates) { Text("Check again") }
                }
                is UpdateState.Available -> {
                    Text("Update available: version ${update.release.version}", fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { viewModel.download(update.release) }) { Text("Download Update") }
                }
                is UpdateState.Downloading -> {
                    Text("Downloading update: ${(update.progress * 100).toInt()}%")
                    Spacer(modifier = Modifier.height(8.dp))
                    LinearProgressIndicator(progress = { update.progress }, modifier = Modifier.fillMaxWidth())
                }
                is UpdateState.Ready -> {
                    Text("Version ${update.release.version} is downloaded.", fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = { install(context, viewModel.files.shareable(Uri.fromFile(update.apk)), update.apk) }) {
                        Text("Install Update")
                    }
                }
                is UpdateState.Failed -> {
                    Text(update.message, color = MaterialTheme.colorScheme.error)
                    TextButton(onClick = viewModel::checkForUpdates) { Text("Try Again") }
                }
            }
        }
    }
}

/** Android's own installer asks the person and checks that the update comes from the same maker. */
private fun install(context: Context, apk: Uri, file: File) {
    val problem = when {
        !file.exists() -> "The download is gone. Please check for updates again."
        !context.packageManager.canRequestPackageInstalls() -> {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            )
            "Allow this app to install updates, then come back and tap Install Update again."
        }
        else -> try {
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(apk, "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            )
            null
        } catch (e: ActivityNotFoundException) {
            "This phone has no installer for updates."
        }
    }
    if (problem != null) Toast.makeText(context, problem, Toast.LENGTH_LONG).show()
}
