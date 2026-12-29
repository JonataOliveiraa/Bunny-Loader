package dev.bunnyloader.launcher

import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.resourcepacks.uidsWithTexts
import dev.bunnyloader.steam.SteamTextOnlyException
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.work.PackageSource
import java.io.File
import kotlinx.coroutines.CompletableDeferred

/** A resource pack from the Workshop, turned into a package once it is here. */
internal class SteamPackage(
    private val core: LauncherCore,
    private val questions: ImportQuestions,
    item: SteamWorkshop.Listing,
) : PackageSource {
    override val id = item.id
    override val title = item.title
    override val size = item.fileSize
    private val zip = File(core.context.cacheDir, "steam/$id.zip")
    private var picture: ByteArray? = null

    override fun fetch(onProgress: (Float) -> Unit) {
        val item = SteamWorkshop.fetchItem(id)
        try {
            SteamWorkshop.download(item, zip, onProgress)
        } catch (e: SteamTextOnlyException) {
            throw Exception(tr("SteamTextOnly"), e)
        }
        // becomes icon.png if the pack has none; without it the pack still comes in
        picture = SteamWorkshop.downloadPreview(item.previewUrl)
    }

    override suspend fun install(onAsk: () -> Unit): String? {
        val staged = core.exclusive {
            core.installer.stage(zip, steamId = id, resourcePackOnly = true, steamPreview = picture)
        }
        discard()
        val withTexts = staged.getOrThrow().uidsWithTexts()
        val result = CompletableDeferred<Result<List<ModManifest>>>()
        if (questions.install(staged, title) { result.complete(it) }) onAsk()
        val manifests = result.await().getOrElse { if (it is ImportCancelled) return null else throw it }
        return tr(if (manifests.any { it.uid in withTexts }) "SteamImportedNoTexts" else "SteamImported", title)
    }

    override fun discard() { zip.delete() }
}
