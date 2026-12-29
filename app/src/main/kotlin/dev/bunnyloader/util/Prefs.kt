package dev.bunnyloader.util

import android.content.Context

class Prefs(context: Context) {
    private val p = context.getSharedPreferences(NAME, Context.MODE_PRIVATE)

    var enableOnInstall: Boolean
        get() = p.getBoolean(ENABLE_ON_INSTALL, true)
        set(v) = p.edit().putBoolean(ENABLE_ON_INSTALL, v).apply()

    var errorPanel: Boolean
        get() = p.getBoolean(ERROR_PANEL, true)
        set(v) = p.edit().putBoolean(ERROR_PANEL, v).apply()

    var verboseLog: Boolean
        get() = p.getBoolean(VERBOSE_LOG, false)
        set(v) = p.edit().putBoolean(VERBOSE_LOG, v).apply()

    var devChannel: Boolean
        get() = p.getBoolean(DEV_CHANNEL, false)
        set(v) = p.edit().putBoolean(DEV_CHANNEL, v).apply()

    var quickStart: Boolean
        get() = p.getBoolean(QUICK_START, false)
        set(v) = p.edit().putBoolean(QUICK_START, v).apply()

    var quickPlayer: String
        get() = p.getString(QUICK_PLAYER, "") ?: ""
        set(v) = p.edit().putString(QUICK_PLAYER, v).apply()

    var quickWorld: String
        get() = p.getString(QUICK_WORLD, "") ?: ""
        set(v) = p.edit().putString(QUICK_WORLD, v).apply()

    var devModMenu: Boolean
        get() = p.getBoolean(DEV_MOD_MENU, true)
        set(v) = p.edit().putBoolean(DEV_MOD_MENU, v).apply()

    var devEditor: Boolean
        get() = p.getBoolean(DEV_EDITOR, true)
        set(v) = p.edit().putBoolean(DEV_EDITOR, v).apply()

    var devRestart: Boolean
        get() = p.getBoolean(DEV_RESTART, true)
        set(v) = p.edit().putBoolean(DEV_RESTART, v).apply()

    var sourceTrees: Set<String>
        get() = p.getStringSet(SOURCE_TREES, emptySet())?.toSet() ?: emptySet()
        set(value) = p.edit().putStringSet(SOURCE_TREES, value.toSet()).apply()

    var launchedBefore: Boolean
        get() = p.getBoolean(GAME_CHECK_DONE, false)
        set(v) = p.edit().putBoolean(GAME_CHECK_DONE, v).apply()

    val quickWorldFile: String
        get() = quickWorld.takeIf { quickStart && it != TITLE_ONLY } ?: ""

    var discordPresence: Boolean
        get() = p.getBoolean(DISCORD_PRESENCE, true)
        set(v) = p.edit().putBoolean(DISCORD_PRESENCE, v).apply()

    var exploreSort: String
        get() = p.getString(EXPLORE_SORT, "") ?: ""
        set(v) = p.edit().putString(EXPLORE_SORT, v).apply()

    companion object {
        const val NAME = "settings"
        const val EXPLORE_SORT = "exploreSort"
        const val ENABLE_ON_INSTALL = "enableOnInstall"
        const val ERROR_PANEL = "errorPanel"
        const val DEV_CHANNEL = "devChannel"
        const val VERBOSE_LOG = "verboseLog"
        const val QUICK_START = "quickStart"
        const val QUICK_PLAYER = "quickPlayer"
        const val QUICK_WORLD = "quickWorld"
        const val DEV_MOD_MENU = "devModMenu"
        const val DEV_EDITOR = "devEditor"
        const val DEV_RESTART = "devRestart"
        const val SOURCE_TREES = "sourceTrees"
        const val GAME_CHECK_DONE = "gameCheckDone"
        const val DISCORD_PRESENCE = "discordPresence"
        const val TITLE_ONLY = "-"
    }
}
