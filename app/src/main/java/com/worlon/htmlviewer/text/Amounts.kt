package com.worlon.htmlviewer.text

import java.util.Locale

/** Sizes and counts the way the app writes them. */
object Amounts {
    private val UNITS = listOf("KB", "MB", "GB", "TB")

    fun size(bytes: Long): String {
        if (bytes < 1024) return "$bytes B"
        var value = bytes / 1024.0
        var unit = 0
        // From 1023.5 on it would be written as 1024.
        while (value >= 1023.5 && unit < UNITS.lastIndex) {
            value /= 1024
            unit++
        }
        val digits = if (value < 99.95) "%.1f" else "%.0f"
        return String.format(Locale.getDefault(), digits, value) + " " + UNITS[unit]
    }

    fun number(count: Int): String = String.format(Locale.getDefault(), "%,d", count)

    /** "1 file" or "3 files". */
    fun of(count: Int, one: String, many: String = one + "s"): String = "${number(count)} ${if (count == 1) one else many}"
}
