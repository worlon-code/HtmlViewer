package com.worlon.htmlviewer.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.WrapText
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.FormatSize
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.worlon.htmlviewer.text.Amounts
import com.worlon.htmlviewer.ui.common.FilledButton
import com.worlon.htmlviewer.ui.common.Group
import com.worlon.htmlviewer.ui.common.GroupLine
import com.worlon.htmlviewer.ui.common.PickRow
import com.worlon.htmlviewer.ui.common.PlainButton
import com.worlon.htmlviewer.ui.common.ScreenTitle
import com.worlon.htmlviewer.ui.common.SectionTitle
import com.worlon.htmlviewer.ui.common.SettingRow
import com.worlon.htmlviewer.ui.common.Sheet
import com.worlon.htmlviewer.ui.common.SheetTitle
import com.worlon.htmlviewer.ui.common.TonalButton
import com.worlon.htmlviewer.ui.common.rememberFolderPicker
import com.worlon.htmlviewer.ui.theme.BlackPalette
import com.worlon.htmlviewer.ui.theme.DarkPalette
import com.worlon.htmlviewer.ui.theme.LightPalette
import com.worlon.htmlviewer.ui.theme.palette
import java.io.File
import java.util.Date
import kotlin.math.roundToInt

private val SCREENS = listOf("home" to "Files", "library" to "Library", "settings" to "Settings")

/** The settings, with their title. [twoColumns] puts the editor's settings beside the others. */
@Composable
fun SettingsScreen(viewModel: SettingsViewModel, twoColumns: Boolean) {
    Column(
        modifier = Modifier.fillMaxSize().background(palette.background).verticalScroll(rememberScrollState())
    ) {
        ScreenTitle("Settings")
        if (twoColumns) {
            Row(Modifier.widthIn(max = 1080.dp)) {
                Column(Modifier.weight(1f)) {
                    Look(viewModel)
                    Files(viewModel)
                    UpdateGroup(viewModel)
                }
                Column(Modifier.weight(1f)) { Editor(viewModel) }
            }
        } else {
            Look(viewModel)
            Files(viewModel)
            Editor(viewModel)
            UpdateGroup(viewModel)
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Look(viewModel: SettingsViewModel) {
    val theme by viewModel.settings.themeFlow.collectAsState(initial = "system")
    SectionTitle("Look")
    Group {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp).selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val phone = Brush.horizontalGradient(
                0.5f to LightPalette.background, 0.5f to DarkPalette.background
            )
            val choices = listOf(
                Triple("system", "Phone", phone),
                Triple("light", "Light", solid(LightPalette.background)),
                Triple("dark", "Dark", solid(DarkPalette.sheet)),
                Triple("amoled", "Black", solid(BlackPalette.background))
            )
            for ((value, label, brush) in choices) {
                val isOn = value == theme
                val shape = RoundedCornerShape(14.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .selectable(isOn, role = Role.RadioButton) { viewModel.save { viewModel.settings.saveTheme(value) } },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(58.dp)
                            .clip(shape)
                            .background(brush)
                            .border(BorderStroke(if (isOn) 3.dp else 1.dp, if (isOn) palette.primary else palette.line), shape)
                    )
                    Text(
                        label,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = if (isOn) FontWeight.Medium else null,
                        color = if (isOn) palette.ink else palette.muted,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }
    }
}

private fun solid(color: Color): Brush = Brush.verticalGradient(listOf(color, color))

@Composable
private fun Files(viewModel: SettingsViewModel) {
    val settings = viewModel.settings
    val folder by settings.selectedFolderUriFlow.collectAsState(initial = null)
    val start by settings.defaultScreenFlow.collectAsState(initial = "home")
    val pickFolder = rememberFolderPicker { uri -> viewModel.save { settings.saveSelectedFolderUri(uri.toString()) } }
    var picksStart by remember { mutableStateOf(false) }

    SectionTitle("Files")
    Group {
        SettingRow(
            "Default folder",
            folder?.let { viewModel.files.describe(Uri.parse(it)) } ?: "None selected",
            icon = Icons.Outlined.FolderOpen,
            onClick = pickFolder
        ) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = palette.muted) }
        GroupLine()
        SettingRow(
            "Start on",
            (SCREENS.find { it.first == start } ?: SCREENS.first()).second,
            icon = Icons.Outlined.Home,
            onClick = { picksStart = true }
        ) { Icon(Icons.AutoMirrored.Outlined.KeyboardArrowRight, null, tint = palette.muted) }
    }

    if (picksStart) Sheet({ picksStart = false }) {
        SheetTitle("Start on")
        for ((value, label) in SCREENS) {
            PickRow(label, value == start, {
                viewModel.save { settings.saveDefaultScreen(value) }
                picksStart = false
            })
        }
    }
}

@Composable
private fun Editor(viewModel: SettingsViewModel) {
    val settings = viewModel.settings
    val wordWrap by settings.wordWrapFlow.collectAsState(initial = true)
    val savedSize by settings.fontSizeFlow.collectAsState(initial = 14)
    var size by remember(savedSize) { mutableIntStateOf(savedSize) }

    SectionTitle("Editor")
    Group {
        SettingRow(
            "Word wrap",
            "Long lines go on below",
            modifier = Modifier.toggleable(value = wordWrap, role = Role.Switch) { viewModel.save { settings.saveWordWrap(it) } },
            icon = Icons.AutoMirrored.Outlined.WrapText
        ) { Switch(checked = wordWrap, onCheckedChange = null) }
        GroupLine()
        SettingRow("Text size", "$size sp", icon = Icons.Outlined.FormatSize)
        Slider(
            value = size.toFloat(),
            onValueChange = { size = it.roundToInt() },
            onValueChangeFinished = { viewModel.save { settings.saveFontSize(size) } },
            valueRange = 10f..24f,
            steps = 13, // the whole sizes between the two ends
            modifier = Modifier.padding(horizontal = 18.dp)
        )
        Text(
            "<h1>Sample text</h1>",
            fontFamily = FontFamily.Monospace,
            fontSize = size.sp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 10.dp, bottom = 10.dp)
                .background(palette.sheet, RoundedCornerShape(12.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun UpdateGroup(viewModel: SettingsViewModel) {
    val context = LocalContext.current
    val state by viewModel.updateState.collectAsState()
    val lastChecked by viewModel.settings.lastCheckedTimeFlow.collectAsState(initial = 0L)
    val version = viewModel.currentVersion
    val checked = if (lastChecked == 0L) "Never checked" else "Checked ${whenText(context, lastChecked)}"

    val (title, note) = when (val update = state) {
        UpdateState.Idle -> "Version $version" to checked
        UpdateState.Checking -> "Version $version" to "Checking for updates..."
        UpdateState.UpToDate -> "Version $version" to "Up to date. $checked"
        is UpdateState.Available -> "Version ${update.release.version} is out" to "You have $version. $checked"
        is UpdateState.Downloading -> "Version $version" to checked
        is UpdateState.Ready -> "Version ${update.release.version} is downloaded" to "You have $version. $checked"
        is UpdateState.Failed -> "Version $version" to "${update.message} $checked"
    }

    SectionTitle("Updates")
    Group {
        SettingRow(title, note, icon = Icons.Outlined.SystemUpdate) {
            when (val update = state) {
                UpdateState.Idle, UpdateState.UpToDate -> TonalButton("Check", viewModel::checkForUpdates)
                UpdateState.Checking -> TonalButton("Check", { }, enabled = false)
                is UpdateState.Available -> FilledButton("Download", { viewModel.download(update.release) })
                is UpdateState.Downloading -> PlainButton("Stop", viewModel::stopDownload)
                is UpdateState.Ready -> FilledButton("Install", {
                    install(context, viewModel.files.shareable(Uri.fromFile(update.apk)), update.apk)
                })
                is UpdateState.Failed -> TonalButton("Try again", viewModel::checkForUpdates)
            }
        }
        (state as? UpdateState.Downloading)?.let { download ->
            Column(Modifier.padding(start = 18.dp, end = 18.dp, bottom = 18.dp)) {
                LinearProgressIndicator(progress = { download.progress }, modifier = Modifier.fillMaxWidth())
                Text(
                    "Downloading, ${(download.progress * 100).toInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    textAlign = TextAlign.Start,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
        }
    }
}

/** "today, 9:12", or a date and time for another day. */
private fun whenText(context: Context, time: Long): String {
    val day = if (DateUtils.isToday(time)) "today" else DateFormat.getMediumDateFormat(context).format(Date(time))
    return "$day, ${DateFormat.getTimeFormat(context).format(Date(time))}"
}

/** Android's own installer asks the person and checks that the update comes from the same maker. */
private fun install(context: Context, apk: Uri, file: File) {
    val problem = when {
        !file.exists() -> "The download is gone. Please check for updates again."
        !context.packageManager.canRequestPackageInstalls() -> {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            )
            "Allow this app to install updates, then come back and tap Install again."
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
