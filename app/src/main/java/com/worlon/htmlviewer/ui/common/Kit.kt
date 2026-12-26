package com.worlon.htmlviewer.ui.common

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.worlon.htmlviewer.data.FileNames
import com.worlon.htmlviewer.data.FileTypes
import com.worlon.htmlviewer.data.Notices
import com.worlon.htmlviewer.ui.theme.palette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// The parts that every screen is made of.

// ---- Files ----

/** A small coloured page with the ending of the file on it, or a folder. */
@Composable
fun FileTile(name: String, isDirectory: Boolean, modifier: Modifier = Modifier, big: Boolean = false) {
    val colors = palette
    if (isDirectory) {
        val shape = RoundedCornerShape(if (big) 18.dp else 12.dp)
        Box(
            modifier = modifier
                .size(if (big) 72.dp else 40.dp, if (big) 64.dp else 40.dp)
                .background(colors.soft, shape),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Outlined.Folder, null, Modifier.size(if (big) 32.dp else 22.dp), tint = colors.onSoft)
        }
        return
    }
    val tile = colors.tile(kindOf(name))
    Box(
        modifier = modifier
            .size(if (big) 64.dp else 36.dp, if (big) 80.dp else 44.dp)
            .clearAndSetSemantics { },
        contentAlignment = Alignment.BottomCenter
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val r = (if (big) 10.dp else 6.dp).toPx()
            val foldX = size.width * 0.30f
            val foldY = size.height * 0.25f
            val page = Path().apply {
                moveTo(r, 0f)
                lineTo(size.width - foldX, 0f)
                lineTo(size.width, foldY)
                lineTo(size.width, size.height - r)
                quadraticBezierTo(size.width, size.height, size.width - r, size.height)
                lineTo(r, size.height)
                quadraticBezierTo(0f, size.height, 0f, size.height - r)
                lineTo(0f, r)
                quadraticBezierTo(0f, 0f, r, 0f)
                close()
            }
            drawPath(page, tile.paper)
            val fold = Path().apply {
                moveTo(size.width - foldX, 0f)
                lineTo(size.width - foldX, foldY)
                lineTo(size.width, foldY)
                close()
            }
            drawPath(fold, tile.ink.copy(alpha = 0.45f))
        }
        // The label is a part of the picture, so it does not grow with the text size of the phone.
        val label = FileNames.extension(name).uppercase().take(4).ifEmpty { "FILE" }
        val labelSize = with(LocalDensity.current) { (if (big) 17.dp else if (label.length > 3) 10.dp else 10.5.dp).toSp() }
        Text(
            text = label,
            color = tile.ink,
            fontSize = labelSize,
            lineHeight = labelSize,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.sp,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(bottom = if (big) 16.dp else 9.dp)
        )
    }
}

private fun kindOf(name: String): String = when (val ending = FileNames.extension(name)) {
    "css", "json" -> ending
    "js", "mjs", "ts" -> "js"
    "xml", "svg", "dbml" -> "json"
    else -> when {
        FileTypes.isPage(name) -> "html"
        FileTypes.isMarkdown(name) -> "md"
        FileTypes.isCsv(name) -> "csv"
        FileTypes.isSubtitle(name) -> "srt"
        FileTypes.isPicture(name) -> "jpg"
        else -> "txt"
    }
}

// ---- Bars ----

@Composable
fun BarButton(
    icon: ImageVector,
    description: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isOn: Boolean = false,
    tint: Color = palette.muted
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.semantics { if (isOn) stateDescription = "On" },
        colors = IconButtonDefaults.iconButtonColors(
            containerColor = if (isOn) palette.soft else Color.Transparent,
            contentColor = if (isOn) palette.onSoft else tint,
            disabledContentColor = tint.copy(alpha = 0.38f)
        )
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(24.dp))
    }
}

/** The bar on top of a screen that was opened from another one. */
@Composable
fun TopBar(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    backIcon: ImageVector = Icons.AutoMirrored.Outlined.ArrowBack,
    backDescription: String = "Back",
    titleEnd: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier.fillMaxWidth().height(60.dp).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) BarButton(backIcon, backDescription, onBack, tint = palette.ink)
        Column(modifier = Modifier.weight(1f).padding(horizontal = if (onBack != null) 8.dp else 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false).semantics { heading() }
                )
                titleEnd()
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = palette.muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        actions()
    }
}

/** The big title of a tab. */
@Composable
fun ScreenTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(start = 20.dp, top = 10.dp, end = 20.dp, bottom = 12.dp).semantics { heading() }
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = palette.primary,
        modifier = modifier.padding(start = 20.dp, top = 18.dp, end = 20.dp, bottom = 8.dp).semantics { heading() }
    )
}

/** The bar below a page or a text. */
@Composable
fun FootBar(content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().background(palette.panel).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

/** Two or more choices of which one is on. */
@Composable
fun Segments(choices: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val colors = palette
    Row(
        modifier = modifier.height(44.dp).background(colors.raised, CircleShape).padding(4.dp).selectableGroup()
    ) {
        choices.forEachIndexed { index, text ->
            val isOn = index == selected
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(if (!isOn) Color.Transparent else if (colors.isDark) colors.soft else colors.sheet)
                    .selectable(selected = isOn, role = Role.Tab) { if (!isOn) onSelect(index) }
                    .padding(horizontal = 18.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    color = if (!isOn) colors.muted else if (colors.isDark) colors.onSoft else colors.primary
                )
            }
        }
    }
}

// ---- Small things to press ----

/** A choice that is on or off. */
@Composable
fun ChoiceChip(text: String, isOn: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val colors = palette
    Surface(
        selected = isOn,
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = if (isOn) colors.soft else Color.Transparent,
        contentColor = if (isOn) colors.onSoft else colors.muted,
        border = if (isOn) null else BorderStroke(1.dp, colors.line)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 34.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isOn) Icon(Icons.Outlined.Check, null, Modifier.size(18.dp))
            Text(text, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            if (icon != null) Icon(icon, null, Modifier.size(18.dp))
        }
    }
}

/** A small button that shows something and lets it be changed. */
@Composable
fun InfoChip(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(9.dp),
        color = palette.raised,
        contentColor = palette.muted
    ) {
        Box(Modifier.heightIn(min = 30.dp).padding(horizontal = 11.dp), contentAlignment = Alignment.Center) {
            Text(text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

@Composable
fun FilledButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false,
    icon: ImageVector? = null
) {
    // Grey while it has nothing to do, so that it doesn't look ready.
    val color = if (!enabled) palette.raised else if (danger) palette.error else palette.primary
    val contentColor = if (!enabled) palette.muted else if (danger && palette.isDark) palette.errorSoft else palette.onPrimary
    PillButton(text, onClick, modifier, enabled, icon, color, contentColor, fades = false)
}

@Composable
fun TonalButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null) =
    PillButton(text, onClick, modifier, enabled, icon, palette.soft, palette.onSoft)

@Composable
fun PlainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, danger: Boolean = false) =
    PillButton(text, onClick, modifier, enabled, null, Color.Transparent, if (danger) palette.error else palette.primary)

@Composable
private fun PillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    icon: ImageVector?,
    color: Color,
    contentColor: Color,
    fades: Boolean = true
) {
    val fade = if (enabled || !fades) 1f else 0.4f
    Surface(
        onClick = onClick,
        modifier = modifier.semantics { role = Role.Button },
        enabled = enabled,
        shape = CircleShape,
        color = color.copy(alpha = color.alpha * fade),
        contentColor = contentColor.copy(alpha = if (color == Color.Transparent) fade else 1f)
    ) {
        Row(
            modifier = Modifier.heightIn(min = 44.dp).padding(horizontal = 20.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(20.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
        }
    }
}

// ---- Groups of rows ----

/** Rows that belong together, on a rounded panel. */
@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(palette.panel),
        content = content
    )
}

@Composable
fun GroupLine() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(palette.line))
}

@Composable
fun SettingRow(
    title: String,
    value: String?,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
    end: @Composable () -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 66.dp)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Icon(icon, null, tint = palette.muted)
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = palette.muted)
        }
        end()
    }
}

// ---- Sheets ----

/** Comes up from the bottom, over a darkened screen. A pull down, a tap beside it or Back closes it. */
@Composable
fun Sheet(onDismiss: () -> Unit, scrolls: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val away = remember { Animatable(1f) }
        var pulled by remember { mutableFloatStateOf(0f) }
        var height by remember { mutableIntStateOf(0) }
        val scope = rememberCoroutineScope()
        val dismiss by rememberUpdatedState(onDismiss)
        LaunchedEffect(Unit) { away.animateTo(0f) }

        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
            Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { dismiss() } })
            Column(
                modifier = Modifier
                    .padding(top = 40.dp)
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .onSizeChanged { height = it.height }
                    .offset { IntOffset(0, (pulled + away.value * height).roundToInt()) }
                    .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                    .background(palette.sheet)
                    // Else a tap on an empty part would reach what is behind the sheet.
                    .pointerInput(Unit) { detectTapGestures { } }
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { pulled = (pulled + it).coerceAtLeast(0f) },
                            onDragStopped = { speed ->
                                if (pulled > height / 3 || speed > 1500f) dismiss()
                                else scope.launch { Animatable(pulled).animateTo(0f) { pulled = value } }
                            }
                        )
                        .padding(top = 12.dp, bottom = 14.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(Modifier.size(34.dp, 4.dp).background(palette.line, CircleShape))
                }
                Column(
                    modifier = Modifier
                        .then(if (scrolls) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                        .padding(bottom = 16.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun SheetTitle(text: String, note: String? = null) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleLarge,
        modifier = Modifier.padding(start = 24.dp, top = 2.dp, end = 24.dp, bottom = 8.dp).semantics { heading() }
    )
    if (note != null) {
        Text(
            text = note,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
            color = palette.muted,
            modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 10.dp)
        )
    }
}

/** What a sheet is about, with its file. */
@Composable
fun SheetHeader(name: String, isDirectory: Boolean, note: String?, end: @Composable () -> Unit = {}) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 24.dp, end = 20.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FileTile(name, isDirectory)
        Column(modifier = Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = palette.muted)
        }
        end()
    }
}

@Composable
fun ActionRow(
    icon: ImageVector,
    text: String,
    onClick: () -> Unit,
    note: String? = null,
    danger: Boolean = false,
    enabled: Boolean = true
) {
    val color = if (danger) palette.error else LocalContentColor.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 54.dp)
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = if (danger) color else palette.muted)
        Column(modifier = Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = if (enabled) color else palette.muted)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = palette.muted)
        }
    }
}

/** One of several, with a tick at the one that is on. */
@Composable
fun PickRow(text: String, isOn: Boolean, onClick: () -> Unit, note: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (isOn) palette.soft else Color.Transparent)
            .selectable(selected = isOn, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 24.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val color = if (isOn) palette.onSoft else LocalContentColor.current
        Column(modifier = Modifier.weight(1f)) {
            Text(text, style = MaterialTheme.typography.bodyLarge, color = color)
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = if (isOn) color.copy(alpha = 0.8f) else palette.muted)
            }
        }
        if (isOn) Icon(Icons.Outlined.Check, null, tint = color)
    }
}

@Composable
fun ButtonRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 20.dp, top = 12.dp, end = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
        verticalAlignment = Alignment.CenterVertically,
        content = content
    )
}

// ---- Dialogs ----

/** Asks something in the middle of the screen. */
@Composable
fun Question(
    title: String,
    onDismiss: () -> Unit,
    text: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.widthIn(max = 480.dp).fillMaxWidth(),
            shape = RoundedCornerShape(28.dp),
            color = palette.sheet,
            contentColor = palette.ink
        ) {
            Column(modifier = Modifier.verticalScroll(rememberScrollState()).padding(top = 22.dp, bottom = 18.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 8.dp).semantics { heading() }
                )
                if (text != null) {
                    Text(
                        text = text,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
                        color = palette.muted,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 6.dp)
                    )
                }
                content()
            }
        }
    }
}

// ---- Notices ----

/** Shows what the app has to say, with its Undo when there is one. */
@Composable
fun NoticeHost(notices: Notices, modifier: Modifier = Modifier) {
    val notice = notices.current.collectAsState().value ?: return
    Surface(
        modifier = modifier
            .padding(horizontal = 12.dp, vertical = 10.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
        shape = RoundedCornerShape(14.dp),
        color = palette.notice,
        contentColor = palette.onNotice,
        shadowElevation = 4.dp
    ) {
        Row(
            modifier = Modifier.heightIn(min = 52.dp).padding(start = 18.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = notice.text,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
                modifier = Modifier.weight(1f).padding(vertical = 12.dp)
            )
            if (notice.action != null) {
                Text(
                    text = notice.action,
                    style = MaterialTheme.typography.labelLarge,
                    color = palette.noticeAction,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) { notices.act(notice) }
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                )
            } else {
                Spacer(Modifier.width(12.dp))
            }
        }
    }
}

// ---- Nothing to show ----

/** Fills the screen when there is nothing else to show, and says why. */
@Composable
fun MessagePanel(
    title: String,
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector = Icons.Outlined.Folder,
    action: @Composable () -> Unit = {}
) {
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            Modifier.size(88.dp).background(palette.panel, RoundedCornerShape(28.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, null, Modifier.size(40.dp), tint = palette.primary)
        }
        Spacer(Modifier.height(18.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Normal),
            color = palette.muted,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 420.dp)
        )
        Spacer(Modifier.height(20.dp))
        action()
    }
}

/** The dot that stands for changes that are not saved. */
@Composable
fun UnsavedDot(modifier: Modifier = Modifier) {
    Box(modifier.padding(start = 8.dp).size(9.dp).background(palette.currentMatch, CircleShape))
}
