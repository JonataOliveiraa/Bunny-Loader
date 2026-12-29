package dev.bunnyloader.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.work.DownloadNotice
import dev.bunnyloader.work.PackageDownload
import dev.bunnyloader.work.PackageDownloads
import dev.bunnyloader.work.WorkBatch

/** Everything the user downloads, from the catalog or the Workshop, in one queue. */
class LauncherDownloads(
    private val core: LauncherCore,
    private val library: PackageLibrary,
    private val online: OnlineCatalog,
    private val questions: ImportQuestions,
) {
    private val batch: WorkBatch = WorkBatch {
        DownloadNotice.show(core.context, it) { queue.cancelAll() }
        noticing = it.active.isNotEmpty()
    }
    private val queue: PackageDownloads = PackageDownloads(core.scope, batch)

    /** Something running has a notification to show. */
    var noticing by mutableStateOf(false)
        private set
    val busy: Boolean get() = queue.busy

    internal operator fun get(id: String): PackageDownload? = queue[id]

    /** From the online catalog, or the copy inside the app when it isn't there. */
    fun start(entry: Catalog.Entry) {
        val mod = entry.remote ?: online.find(entry.uid)?.remote
        queue.start(if (mod != null) CatalogPackage(core, library, online, entry, mod) else BundledPackage(core, library, entry))
    }

    internal fun start(item: SteamWorkshop.Listing) = queue.start(SteamPackage(core, questions, item))

    fun cancel(id: String) = queue.cancel(id)
}
