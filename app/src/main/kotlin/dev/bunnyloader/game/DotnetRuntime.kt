package dev.bunnyloader.game

import android.content.Context
import java.io.File

object DotnetRuntime {
    private const val FOLDER = "dotnet"
    private const val STAMP = ".stamp"

    fun prepare(ctx: Context): String {
        val names = ctx.assets.list(FOLDER).orEmpty()
        if (names.isEmpty()) return ""
        loadCrypto()
        val dir = File(ctx.filesDir, FOLDER)
        val stamp = ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime.toString()
        val stampFile = File(dir, STAMP)
        if (stampFile.isFile && stampFile.readText() == stamp) return dir.absolutePath
        dir.deleteRecursively()
        dir.mkdirs()
        for (name in names) {
            ctx.assets.open("$FOLDER/$name").use { input ->
                File(dir, name).outputStream().use { input.copyTo(it) }
            }
        }
        stampFile.writeText(stamp)
        return dir.absolutePath
    }

    private fun loadCrypto() {
        try {
            System.loadLibrary("System.Security.Cryptography.Native.Android")
        } catch (_: UnsatisfiedLinkError) {}
    }
}
