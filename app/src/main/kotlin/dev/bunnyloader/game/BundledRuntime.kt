package dev.bunnyloader.game

import android.content.Context
import java.io.File

object BundledRuntime {
    private val LIBS = listOf("main", "unity", "il2cpp")

    const val VERSION_NAME = "1.4.5.8.6"
    const val VERSION_CODE = 301720L

    fun libDir(ctx: Context): File = File(ctx.applicationInfo.nativeLibraryDir)

    fun isPresent(ctx: Context): Boolean = File(libDir(ctx), "libil2cpp.so").isFile

    fun load(): String? {
        for (name in LIBS) {
            try {
                System.loadLibrary(name)
            } catch (t: Throwable) {
                return "lib$name.so: ${t.javaClass.simpleName}: ${t.message}"
            }
        }
        return null
    }

    fun pairipCheck(ctx: Context): String? {
        val unity = File(libDir(ctx), "libunity.so")
        if (!unity.isFile) return "libunity.so missing"
        val deps = ElfInfo.needed(unity)
        if (deps.isEmpty()) return null
        return if (deps.any { it == "libpairipcore.so" }) {
            "the bundled libunity depends on libpairipcore.so - wrong runtime in this build"
        } else {
            null
        }
    }

    fun describe(ctx: Context): String =
        libDir(ctx).listFiles()?.filter { it.name.endsWith(".so") }?.sortedBy { it.name }
            ?.joinToString(", ") { "${it.name}=${it.length()}" }
            ?: "(nativeLibraryDir empty or unreadable)"
}
