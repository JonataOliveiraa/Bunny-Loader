package dev.bunnyloader.launcher

import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.work.PackageSource

/** The copy of a mod that comes inside the app. */
internal class BundledPackage(
    private val core: LauncherCore,
    private val library: PackageLibrary,
    private val entry: Catalog.Entry,
) : PackageSource {
    override val id = entry.uid
    override val size = entry.sizeBytes
    override val title = entry.manifest.nameFor(UiLocalization.language)

    override fun fetch(onProgress: (Float) -> Unit) = Unit // already in the app

    override suspend fun install(onAsk: () -> Unit): String {
        core.exclusive { core.catalog.install(entry) }
        library.markInstalled(entry.uid)
        return tr("InstalledCount", title)
    }

    override fun discard() = Unit
}
