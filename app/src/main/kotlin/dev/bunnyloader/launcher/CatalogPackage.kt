package dev.bunnyloader.launcher

import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.store.RemoteMod
import dev.bunnyloader.work.PackageSource
import java.io.File

/** A mod from the online catalog. */
internal class CatalogPackage(
    private val core: LauncherCore,
    private val library: PackageLibrary,
    private val online: OnlineCatalog,
    entry: Catalog.Entry,
    private val mod: RemoteMod,
) : PackageSource {
    override val id = mod.uid
    override val size = mod.download.size
    override val title = entry.manifest.nameFor(UiLocalization.language)
    private var file: File? = null

    override fun fetch(onProgress: (Float) -> Unit) { file = online.download(mod, onProgress) }

    override suspend fun install(onAsk: () -> Unit): String {
        val manifest = core.exclusive { core.installer.import(checkNotNull(file)).getOrThrow() }
        discard()
        library.markInstalled(manifest.uid, manifest.version)
        return tr("InstalledCount", title)
    }

    override fun discard() { file?.delete() }
}
