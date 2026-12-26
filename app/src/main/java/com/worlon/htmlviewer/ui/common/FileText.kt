package com.worlon.htmlviewer.ui.common

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import com.worlon.htmlviewer.data.FileItem
import com.worlon.htmlviewer.text.Amounts
import java.util.Date

/** "5 min ago" for what is new, and a date for the rest. Null when the time is not known. */
fun timeText(context: Context, time: Long, now: Long = System.currentTimeMillis()): String? {
    val ago = now - time
    return when {
        time <= 0L -> null
        ago < DateUtils.MINUTE_IN_MILLIS && ago > -DateUtils.DAY_IN_MILLIS -> "just now"
        ago in 0 until DateUtils.HOUR_IN_MILLIS -> "${ago / DateUtils.MINUTE_IN_MILLIS} min ago"
        ago in 0 until DateUtils.DAY_IN_MILLIS -> "${ago / DateUtils.HOUR_IN_MILLIS} h ago"
        ago in 0 until DateUtils.DAY_IN_MILLIS * 7 -> Amounts.of((ago / DateUtils.DAY_IN_MILLIS).toInt(), "day") + " ago"
        else -> DateUtils.formatDateTime(context, time, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH)
    }
}

fun dateTimeText(context: Context, time: Long): String =
    DateFormat.getMediumDateFormat(context).format(Date(time)) + ", " + DateFormat.getTimeFormat(context).format(Date(time))

/** The line below a name in a list. [count] is how many things a folder holds, when that is known. */
fun noteOf(context: Context, item: FileItem, count: Int? = null): String =
    if (item.isDirectory) countText(count)
    else listOfNotNull(Amounts.size(item.size), timeText(context, item.lastModified)).joinToString(", ")

fun countText(count: Int?): String = when (count) {
    null -> "Folder"
    0 -> "Empty"
    else -> Amounts.of(count, "item")
}

/** "a.txt" for one, and "3 files" for more. */
fun nameOf(items: List<FileItem>): String = when {
    items.size == 1 -> items[0].name
    items.any { it.isDirectory } -> Amounts.of(items.size, "item")
    else -> Amounts.of(items.size, "file")
}
