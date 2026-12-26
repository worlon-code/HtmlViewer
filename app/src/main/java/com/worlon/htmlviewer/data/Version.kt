package com.worlon.htmlviewer.data

/** Compares version names such as "v0.0.9" and "0.0.10" number by number. */
object Version {
    fun isNewer(candidate: String, current: String): Boolean {
        val a = numbers(candidate) ?: return false
        val b = numbers(current) ?: return false
        for (i in 0 until maxOf(a.size, b.size)) {
            val difference = a.getOrElse(i) { 0 } - b.getOrElse(i) { 0 }
            if (difference != 0) return difference > 0
        }
        return false
    }

    private fun numbers(version: String): List<Int>? {
        val parts = version.trim().removePrefix("v").substringBefore('-').split('.')
        return parts.map { it.toIntOrNull() ?: return null }
    }
}
