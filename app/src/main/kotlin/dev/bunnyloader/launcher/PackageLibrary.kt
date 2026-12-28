package dev.bunnyloader.launcher

import android.content.SharedPreferences
import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.game.AotImages
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModOrder
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The packages on this device: the ones that come with the app and the installed ones. */
class PackageLibrary(private val core: LauncherCore, private val onScanned: () -> Unit) {
    private val repo get() = core.repo
    private val catalog = core.catalog

    var bundled by mutableStateOf(emptyList<Catalog.Entry>())
        private set

    /** Installed, in the order they load. */
    var packages by mutableStateOf(emptyList<Catalog.Entry>())
        private set

    /** Installed ones that don't come with the app. */
    var imported by mutableStateOf(emptyList<Catalog.Entry>())
        private set
    var installed by mutableStateOf(emptySet<String>())
        private set
    var enabled by mutableStateOf(emptySet<String>())
        private set
    var removing by mutableStateOf(emptySet<String>())
        private set
    var versions by mutableStateOf(emptyMap<String, String>())
        private set
    var refreshing by mutableStateOf(true)
        private set
    var error by mutableStateOf<String?>(null)
        private set

    // here, not in the tab: coming back from a mod's page keeps the scroll
    val listState = LazyListState()

    private var refreshRequested = false
    private var refreshRunning = false
    private var sizeJob: Job? = null

    /** The first read; [cleanUp] drops what a closed app left behind. */
    fun load(cleanUp: () -> Unit) {
        core.scope.launch {
            try {
                bundled = core.exclusive {
                    core.installer.clearStaging()
                    cleanUp()
                    catalog.seedOnFirstRun()
                    catalog.refreshInstalledOnUpdate()
                    catalog.seedBench()
                    catalog.entries
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("PackagesPrepareFailed")
            }
            rescan()
        }
    }

    fun rescan() {
        val cache = core.context.getSharedPreferences("packageSizes", 0)
        refreshRequested = true
        if (refreshRunning) return
        refreshRunning = true
        core.scope.launch {
            refreshing = true
            try {
                while (refreshRequested) {
                    refreshRequested = false
                    val scanned = core.exclusive {
                        repo.list().mapNotNull { m -> repo.dirOf(m.uid)?.let { catalog.fromDisk(m, it, cache.getLong(m.uid, -1L)) } }
                    }
                    enabled = scanned.filter { !it.manifest.isOutdated && repo.isEnabled(it.uid) }
                        .map { it.uid }.toSet()
                    val byUid = scanned.associateBy { it.uid }
                    packages = ModOrder.resolve(scanned.map { it.uid }, repo.savedOrder(), enabled)
                        .map { byUid.getValue(it) }
                    installed = byUid.keys
                    versions = scanned.associate { it.uid to it.manifest.version }
                    val bundledIds = bundled.map { it.uid }.toSet()
                    imported = packages.filter { it.uid !in bundledIds }
                    measure(scanned, cache)
                    onScanned()
                }
                AotImages.requestSync(core.context)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("PackagesReadFailed")
            } finally {
                refreshing = false
                refreshRunning = false
            }
        }
    }

    private fun measure(entries: List<Catalog.Entry>, cache: SharedPreferences) {
        sizeJob?.cancel()
        sizeJob = core.scope.launch {
            val sizes = withContext(Dispatchers.IO) {
                val edits = cache.edit()
                val measured = entries.associateWith { entry ->
                    var total = 0L
                    for (file in File(entry.assetDir).walkTopDown()) {
                        ensureActive()
                        if (file.isFile) total += file.length()
                    }
                    if (total != entry.sizeBytes) edits.putLong(entry.uid, total)
                    total
                }
                ensureActive()
                edits.apply()
                measured
            }
            fun updated(entry: Catalog.Entry): Catalog.Entry {
                val bytes = sizes[entry] ?: return entry
                return if (entry.sizeBytes == bytes) entry else entry.copy(sizeBytes = bytes)
            }
            packages = packages.map(::updated)
            imported = imported.map(::updated)
        }
    }

    /** Shown before the rescan ends, or the download button would come back for a moment. */
    fun markInstalled(uid: String, version: String? = null) {
        installed = installed + uid
        if (version != null) versions = versions + (uid to version)
        rescan()
    }

    fun export(uid: String, uri: Uri): Result<Unit> = repo.export(uid, uri)

    fun uninstall(uid: String) = change { catalog.uninstall(uid) }

    fun uninstallMany(uids: Collection<String>, afterMs: Long = 0) {
        val targets = uids.toSet() - removing
        if (targets.isEmpty()) return
        removing = removing + targets
        core.scope.launch {
            delay(afterMs)
            change { for (uid in targets) catalog.uninstall(uid) }
            removing = removing - targets
        }
    }

    private fun change(operation: () -> Unit) {
        core.scope.launch {
            try {
                core.exclusive(operation)
                error = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: tr("PackagesChangeFailed")
            }
            rescan()
        }
    }

    fun setEnabled(uid: String, on: Boolean) = setEnabledMany(listOf(uid), on)

    fun setEnabledMany(uids: Collection<String>, on: Boolean) {
        val targets = packages.filter {
            it.uid in uids && !it.manifest.isOutdated && (it.uid in enabled) != on
        }
        if (targets.isEmpty()) return
        val order = packages.map { it.uid }
        val changed = if (on) targets.asReversed().fold(order) { acc, e -> ModOrder.activate(acc, e.uid, enabled) } else order
        for (entry in targets) repo.setEnabled(entry.uid, on)
        val targetUids = targets.map { it.uid }.toSet()
        enabled = if (on) enabled + targetUids else enabled - targetUids
        publishOrder(ModOrder.enabledFirst(changed, enabled))
    }

    fun move(uid: String, targetUid: String) =
        publishOrder(ModOrder.moveTo(packages.map { it.uid }, uid, targetUid, enabled))

    private fun publishOrder(order: List<String>) {
        if (order == packages.map { it.uid }) return
        repo.saveOrder(order)
        val byUid = packages.associateBy { it.uid }
        packages = order.map { byUid.getValue(it) }
    }
}
