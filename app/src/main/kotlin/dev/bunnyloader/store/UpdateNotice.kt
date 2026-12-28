package dev.bunnyloader.store

import dev.bunnyloader.mods.compareVersions

internal data class UpdateNotice(val version: String, val shownAt: Long)

internal const val UPDATE_REMIND_MS = 12L * 60 * 60 * 1000

internal fun dueModUpdates(
    installed: Map<String, String>,
    available: Map<String, String>,
    announced: Map<String, UpdateNotice>,
    now: Long,
): Set<String> = available.filter { (uid, version) ->
    val local = installed[uid]
    val seen = announced[uid]
    local != null && compareVersions(version, local) > 0 &&
        (seen == null || compareVersions(version, seen.version) > 0 || now - seen.shownAt >= UPDATE_REMIND_MS)
}.keys
