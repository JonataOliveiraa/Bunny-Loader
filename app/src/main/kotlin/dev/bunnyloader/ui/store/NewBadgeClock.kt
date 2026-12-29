package dev.bunnyloader.ui.store

import android.content.Context
import android.content.SharedPreferences

internal object NewBadgeClock {
    private const val SHOW_MS = 10L * 60 * 1000
    private var prefs: SharedPreferences? = null

    fun remainingMs(context: Context, uid: String): Long {
        val store = prefs ?: context.applicationContext
            .getSharedPreferences("new_badges", Context.MODE_PRIVATE).also { prefs = it }
        val now = System.currentTimeMillis()
        val seen = store.getLong(uid, 0L).takeIf { it > 0 } ?: now.also { store.edit().putLong(uid, it).apply() }
        return (seen + SHOW_MS - now).coerceAtLeast(0)
    }
}
