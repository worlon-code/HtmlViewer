package com.worlon.htmlviewer.ui.theme

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** The two colours of the small page that stands for a file. */
class TileColors(val paper: Color, val ink: Color)

/** Every colour of one look. The names say where it is used. */
class Palette(
    val isDark: Boolean,
    val background: Color,
    /** Sheets, dialogs and the editor. */
    val sheet: Color,
    /** Bars, groups and cards. */
    val panel: Color,
    /** Chips and buttons that stand on a panel. */
    val raised: Color,
    val ink: Color,
    val muted: Color,
    val line: Color,
    val primary: Color,
    val onPrimary: Color,
    val soft: Color,
    val onSoft: Color,
    val error: Color,
    val errorSoft: Color,
    val star: Color,
    val notice: Color,
    val onNotice: Color,
    val noticeAction: Color,
    val match: Color,
    val currentMatch: Color,
    val tiles: Map<String, TileColors>
) {
    fun tile(kind: String): TileColors = tiles[kind] ?: tiles.getValue("txt")
}

private fun tiles(vararg colors: Triple<String, Long, Long>) =
    colors.associate { (kind, paper, ink) -> kind to TileColors(Color(paper), Color(ink)) }

private val LightTiles = tiles(
    Triple("html", 0xFFFFDCCB, 0xFFA63A0B),
    Triple("css", 0xFFD5E4FF, 0xFF1A57AE),
    Triple("js", 0xFFFFEBA3, 0xFF6B5000),
    Triple("md", 0xFFE9DDFF, 0xFF6237AE),
    Triple("csv", 0xFFCDF1D6, 0xFF17632F),
    Triple("srt", 0xFFFFD9E5, 0xFF9A2A57),
    Triple("txt", 0xFFDDE5E4, 0xFF445454),
    Triple("json", 0xFFC9EEF5, 0xFF005B6B),
    Triple("jpg", 0xFFEADFCF, 0xFF6D4E1D)
)

private val DarkTiles = tiles(
    Triple("html", 0xFF6A2A0E, 0xFFFFC4A8),
    Triple("css", 0xFF173F7A, 0xFFBCD4FF),
    Triple("js", 0xFF574200, 0xFFFFE07A),
    Triple("md", 0xFF48298A, 0xFFDCCBFF),
    Triple("csv", 0xFF114D24, 0xFFB0E8BE),
    Triple("srt", 0xFF742043, 0xFFFFC2D6),
    Triple("txt", 0xFF354343, 0xFFC6D4D3),
    Triple("json", 0xFF004854, 0xFFA8E5F0),
    Triple("jpg", 0xFF53390F, 0xFFF0D9B4)
)

val LightPalette = Palette(
    isDark = false,
    background = Color(0xFFF5FAF9),
    sheet = Color(0xFFFFFFFF),
    panel = Color(0xFFE9F1F0),
    raised = Color(0xFFDCE8E7),
    ink = Color(0xFF131C1C),
    muted = Color(0xFF4A5C5C),
    line = Color(0xFFC9D6D5),
    primary = Color(0xFF00696B),
    onPrimary = Color(0xFFFFFFFF),
    soft = Color(0xFFB9ECEB),
    onSoft = Color(0xFF002021),
    error = Color(0xFFB3261E),
    errorSoft = Color(0xFFFBDEDB),
    star = Color(0xFFB07A00),
    notice = Color(0xFF263232),
    onNotice = Color(0xFFE8F2F1),
    noticeAction = Color(0xFF80D4D6),
    match = Color(0xFFFFE27A),
    currentMatch = Color(0xFFFF9F43),
    tiles = LightTiles
)

private fun darkPalette(background: Long, sheet: Long, panel: Long, raised: Long, line: Long) = Palette(
    isDark = true,
    background = Color(background),
    sheet = Color(sheet),
    panel = Color(panel),
    raised = Color(raised),
    ink = Color(0xFFDFE8E7),
    muted = Color(0xFFA3B5B4),
    line = Color(line),
    primary = Color(0xFF80D4D6),
    onPrimary = Color(0xFF003738),
    soft = Color(0xFF0B4F51),
    onSoft = Color(0xFFBFF0F0),
    error = Color(0xFFFFB4AB),
    errorSoft = Color(0xFF5B1A16),
    star = Color(0xFFF3C04B),
    notice = Color(0xFFDFE8E7),
    onNotice = Color(0xFF152020),
    noticeAction = Color(0xFF00696B),
    match = Color(0xFF6B5700),
    currentMatch = Color(0xFFC96A12),
    tiles = DarkTiles
)

val DarkPalette = darkPalette(0xFF0E1515, 0xFF172020, 0xFF1B2626, 0xFF273434, 0xFF364545)

/** For screens that switch black pixels off. */
val BlackPalette = darkPalette(0xFF000000, 0xFF0B1010, 0xFF101717, 0xFF1D2828, 0xFF2A3636)

val LocalPalette = staticCompositionLocalOf { LightPalette }
