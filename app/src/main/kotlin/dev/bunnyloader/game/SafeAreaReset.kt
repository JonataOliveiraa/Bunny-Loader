package dev.bunnyloader.game

import android.content.Context
import java.io.File

// Older versions saved the touch controls margin too narrow. Dropping it once
// makes the game write the default again.
object SafeAreaReset {
    private val entry = Regex("""[ \t]*"Safe[XY](?:Min|Max)(?:Ratio)?"[ \t]*:[ \t]*[-+.\dEe]+[ \t]*,?[ \t]*(?:\r?\n)?""")
    private val danglingComma = Regex(""",(\s*\}\s*)$""")

    // Only the :game process uses this file; "settings" belongs to the launcher.
    fun runOnce(context: Context) {
        val prefs = context.getSharedPreferences("safe_area", Context.MODE_PRIVATE)
        if (prefs.getBoolean("reset", false)) return
        val base = context.getExternalFilesDir(null)?.parentFile ?: return
        runCatching { reset(File(base, "config.json")) }
            .onSuccess {
                prefs.edit().putBoolean("reset", true).commit()
                if (it) BootLog.add(context, "touch controls margin reset to the default")
            }
            .onFailure { BootLog.add(context, "touch controls margin not reset: $it") }
    }

    internal fun reset(config: File): Boolean {
        if (!config.isFile) return false
        val before = config.readText(Charsets.ISO_8859_1)
        val after = withoutMargin(before)
        if (after == before) return false
        val temp = File(config.parentFile, "config.json.tmp")
        try {
            temp.writeText(after, Charsets.ISO_8859_1)
            if (!temp.renameTo(config)) temp.copyTo(config, overwrite = true)
        } finally {
            temp.delete()
        }
        return true
    }

    internal fun withoutMargin(json: String): String {
        val cut = entry.replace(json, "")
        return if (cut == json) json else danglingComma.replace(cut, "$1")
    }
}
