package dev.bunnyloader.launcher

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.sources.EditorLauncher
import dev.bunnyloader.sources.ModSources
import dev.bunnyloader.sources.SourceLocations
import dev.bunnyloader.util.Prefs
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The mod sources on this device: where they are, new projects and builds. */
class SourceProjects(
    private val core: LauncherCore,
    private val library: PackageLibrary,
    private val imports: PackageImports,
) {
    private val context = core.context
    private val prefs = Prefs(context)
    private val sources = ModSources(
        File(context.getExternalFilesDir(null) ?: context.filesDir, "ModSources"),
        { context.assets.open("templates/basic-sword.png") },
    )
    private val locations = SourceLocations(context, sources).apply { trees = prefs.sourceTrees }
    private val builds = File(context.cacheDir, "ModBuilds")

    val defaultFolder: String get() = sources.root.absolutePath
    var folders by mutableStateOf(locations.locations)
        private set
    var projects by mutableStateOf(emptyList<ModSources.Project>())
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set

    /** One at a time; what [operation] returns becomes the message. */
    private fun task(operation: suspend () -> String) {
        if (busy) return
        busy = true
        message = null
        core.scope.launch {
            try {
                message = operation()
                projects = withContext(Dispatchers.IO) { locations.list() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                message = tr("Failed", e.message)
            } finally {
                busy = false
            }
        }
    }

    private fun fileTask(operation: () -> String) = task { withContext(Dispatchers.IO) { operation() } }

    fun refresh() = task { "" }

    fun addFolder(uri: Uri) = fileTask {
        try {
            context.contentResolver.takePersistableUriPermission(uri, READ_WRITE)
        } catch (e: Exception) {
            throw IllegalArgumentException(tr("FolderPermissionFailed"), e)
        }
        locations.validateTree(uri)
        useTrees(prefs.sourceTrees + uri.toString())
        tr("SourceLocationAdded")
    }

    fun removeFolder(id: String) {
        if (id.isEmpty()) return
        fileTask {
            useTrees(prefs.sourceTrees - id)
            runCatching { context.contentResolver.releasePersistableUriPermission(Uri.parse(id), READ_WRITE) }
            tr("SourceLocationRemoved")
        }
    }

    private fun useTrees(trees: Set<String>) {
        prefs.sourceTrees = trees
        locations.trees = trees
        val updated = locations.locations
        core.scope.launch { folders = updated }
    }

    fun folderUri(key: String): Uri = locations.folderUri(key)

    fun create(
        id: String,
        name: String,
        author: String,
        basicSword: String = "",
        language: String = UiLocalization.language,
        location: String = "",
        onCreated: (ModSources.Project) -> Unit,
    ) = fileTask {
        val project = locations.create(id.trim(), name.trim(), author.trim(), basicSword.trim(), language, location)
        core.scope.launch { onCreated(project) }
        tr("ProjectCreated")
    }

    fun openInEditor(project: ModSources.Project): Boolean {
        if (project.folder.isEmpty()) return false
        val tree = runCatching { locations.editorTree(project.sourceRoot) }.getOrNull() ?: return false
        return EditorLauncher.open(context, tree, project.folder)
    }

    /** Neither [install] nor [destination]: the package stays in the app's cache. */
    fun build(key: String, install: Boolean, destination: Uri? = null) = task {
        val (manifest, path) = core.exclusive {
            require(!install || !imports.busy) { tr("WaitForImport") }
            buildPackage(key, install, destination)
        }
        if (install) library.rescan()
        when {
            install -> tr("ModBuiltAndInstalled", manifest.name)
            destination != null -> tr("ModExported", manifest.name)
            else -> tr("PackageCreated", path)
        }
    }

    private fun buildPackage(key: String, install: Boolean, destination: Uri?): Pair<ModManifest, String> {
        val output = File(builds, "source-${UUID.randomUUID()}.bl")
        try {
            val manifest = locations.build(key, output)
            if (destination != null) {
                requireNotNull(context.contentResolver.openOutputStream(destination, "wt")) {
                    "não consegui criar o arquivo"
                }.use { target -> output.inputStream().use { it.copyTo(target) } }
            }
            if (install) {
                core.installer.import(output).getOrThrow()
                if (prefs.enableOnInstall) core.repo.setEnabled(manifest.uid, true)
            }
            return manifest to output.absolutePath
        } finally {
            if (install || destination != null) output.delete()
        }
    }

    private companion object {
        const val READ_WRITE = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
    }
}
