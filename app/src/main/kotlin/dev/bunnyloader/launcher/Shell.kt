package dev.bunnyloader.launcher

import android.content.Context
import androidx.compose.runtime.derivedStateOf
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.text.TerrariaTags
import java.io.File
import kotlinx.coroutines.cancel

/** The launcher's state. It outlives its screens while something is still running. */
class Shell private constructor(context: Context) {
    private val core = LauncherCore(context)
    val catalog: Catalog get() = core.catalog

    val library: PackageLibrary = PackageLibrary(core) { updates.onLibraryScanned() }
    val online: OnlineCatalog = OnlineCatalog(core) { updates.offer() }
    val updates: ModUpdates = ModUpdates(context, library, online)
    val questions = ImportQuestions(core, library::rescan)
    val imports = PackageImports(core, questions)
    val downloads = LauncherDownloads(core, library, online, questions)
    val steam = SteamBrowser(core)
    val sources = SourceProjects(core, library, imports)

    init {
        library.load {
            imports.releaseKeptFiles()
            for (left in listOf("steam", "download")) File(context.cacheDir, left).deleteRecursively()
        }
    }

    private val merged = derivedStateOf {
        val bundled = library.bundled.map { it.uid }.toSet()
        (library.bundled + online.entries.filter { it.uid !in bundled })
            .sortedBy { TerrariaTags.plain(it.manifest.nameFor(UiLocalization.language)).lowercase() }
    }

    /** The bundled packages and the online ones, by name. */
    val catalogEntries: List<Catalog.Entry> get() = merged.value

    fun entry(uid: String): Catalog.Entry? = library.bundled.firstOrNull { it.uid == uid }
        ?: library.imported.firstOrNull { it.uid == uid }
        ?: online.find(uid)?.let(online::withMedia)

    fun updateAll() = updates.offered.forEach { entry -> updates.available(entry.uid)?.let(downloads::start) }

    /** Something running has a notification to show. */
    val noticing: Boolean get() = downloads.noticing || imports.noticing

    private var screens = 0

    /** With something still running it waits for the next screen, see [obtain]. */
    fun close() {
        if (--screens > 0) return
        steam.open = null
        if (downloads.busy || imports.busy || questions.asking) return
        core.scope.cancel()
        shared = null
    }

    companion object {
        // one per process: Android may open a second launcher screen, and it has to see the same downloads
        private var shared: Shell? = null

        fun obtain(context: Context): Shell {
            val shell = shared?.also { it.library.rescan() } ?: Shell(context).also { shared = it }
            shell.screens++
            return shell
        }
    }
}
