package dev.bunnyloader.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import dev.bunnyloader.DownloadNotice
import dev.bunnyloader.ImportNotice
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.CatalogProgress
import dev.bunnyloader.mods.CatalogSnapshot
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.ModOrder
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.RemoteCatalog
import dev.bunnyloader.mods.RemoteMod
import dev.bunnyloader.mods.SteamTextOnlyException
import dev.bunnyloader.mods.compareVersions
import dev.bunnyloader.mods.networkMessage
import dev.bunnyloader.mods.uidsWithTexts
import dev.bunnyloader.mods.UpdateNotice
import dev.bunnyloader.mods.dueModUpdates
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

class Shell private constructor(context: Context) {
    val catalog = Catalog(context)

    // Lista vive no Shell: desmontar a aba não pode resetar o scroll ao voltar.
    val packagesListState = androidx.compose.foundation.lazy.LazyListState()
    val steamListState = androidx.compose.foundation.lazy.LazyListState()
    private val repo by lazy { ModRepository(context) }
    val modSources = dev.bunnyloader.mods.ModSources(
        java.io.File(context.getExternalFilesDir(null) ?: context.filesDir, "ModSources"),
        { context.assets.open("templates/basic-sword.png") },
    )
    private val sourceBuilds = java.io.File(context.cacheDir, "ModBuilds")
    private val sourceContext = context.applicationContext
    val sourceLocations = dev.bunnyloader.mods.SourceLocations(sourceContext, modSources).apply {
        trees = Prefs(sourceContext).sourceTrees
    }
    var sourceFolders by mutableStateOf(sourceLocations.locations)
        private set
    var sourceProjects by mutableStateOf(emptyList<dev.bunnyloader.mods.ModSources.Project>())
        private set
    var sourceBusy by mutableStateOf(false)
        private set
    var sourceMessage by mutableStateOf<String?>(null)
        private set

    fun sourceTask(operation: () -> String) {
        if (sourceBusy) return
        sourceBusy = true
        sourceMessage = null
        scope.launch {
            try {
                sourceMessage = withContext(Dispatchers.IO) { operation() }
                sourceProjects = withContext(Dispatchers.IO) { sourceLocations.list() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sourceMessage = tr("Failed", e.message)
            } finally {
                sourceBusy = false
            }
        }
    }

    fun refreshSources() = sourceTask { "" }

    fun addSourceFolder(uri: Uri) {
        sourceTask {
            try {
                sourceContext.contentResolver.takePersistableUriPermission(uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            } catch (e: Exception) {
                throw IllegalArgumentException(tr("FolderPermissionFailed"), e)
            }
            sourceLocations.validateTree(uri)
            val updated = Prefs(sourceContext).sourceTrees + uri.toString()
            Prefs(sourceContext).sourceTrees = updated
            sourceLocations.trees = updated
            val folders = sourceLocations.locations
            scope.launch { sourceFolders = folders }
            tr("SourceLocationAdded")
        }
    }

    fun removeSourceFolder(id: String) {
        if (id.isEmpty()) return
        sourceTask {
            val updated = Prefs(sourceContext).sourceTrees - id
            Prefs(sourceContext).sourceTrees = updated
            sourceLocations.trees = updated
            val folders = sourceLocations.locations
            scope.launch { sourceFolders = folders }
            runCatching {
                sourceContext.contentResolver.releasePersistableUriPermission(Uri.parse(id),
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
            tr("SourceLocationRemoved")
        }
    }

    fun sourceFolderUri(key: String): Uri = sourceLocations.folderUri(key)

    fun createSource(
        id: String,
        name: String,
        author: String,
        basicSword: String = "",
        language: String = UiLocalization.language,
        location: String = "",
        onCreated: (dev.bunnyloader.mods.ModSources.Project) -> Unit,
    ) {
        sourceTask {
            val project = sourceLocations.create(id.trim(), name.trim(), author.trim(), basicSword.trim(), language, location)
            scope.launch { onCreated(project) }
            tr("ProjectCreated")
        }
    }

    fun openInEditor(project: dev.bunnyloader.mods.ModSources.Project): Boolean {
        if (project.folder.isEmpty()) return false
        val tree = runCatching { sourceLocations.editorTree(project.sourceRoot) }.getOrNull() ?: return false
        return dev.bunnyloader.mods.EditorLauncher.open(sourceContext, tree, project.folder)
    }

    fun buildSource(key: String, install: Boolean, destination: Uri? = null) {
        if (sourceBusy) return
        sourceBusy = true
        sourceMessage = null
        scope.launch {
            try {
                val (result, outputPath) = installLock.withLock {
                    require(!install || !importBusy) {
                        tr("WaitForImport")
                    }
                    withContext(Dispatchers.IO) {
                        val output = java.io.File(sourceBuilds, "source-${java.util.UUID.randomUUID()}.bl")
                        try {
                            val manifest = sourceLocations.build(key, output)
                            if (destination != null) {
                                requireNotNull(sourceContext.contentResolver.openOutputStream(destination, "wt")) {
                                    "não consegui criar o arquivo"
                                }.use { target -> output.inputStream().use { it.copyTo(target) } }
                            }
                            if (install) {
                                repo.import(output).getOrThrow()
                                if (Prefs(sourceContext).enableOnInstall) repo.setEnabled(manifest.uid, true)
                            }
                            manifest to output.absolutePath
                        } finally {
                            if (install || destination != null) output.delete()
                        }
                    }
                }
                sourceProjects = withContext(Dispatchers.IO) { sourceLocations.list() }
                sourceMessage = if (install) tr("ModBuiltAndInstalled", result.name)
                    else if (destination != null) tr("ModExported", result.name)
                    else tr("PackageCreated", outputPath)
                if (install) rescan()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sourceMessage = tr("Failed", e.message)
            } finally {
                sourceBusy = false
            }
        }
    }

    var installed by mutableStateOf(emptySet<String>())
        private set
    var enabled by mutableStateOf(emptySet<String>())
        private set
    var entries by mutableStateOf(emptyList<Catalog.Entry>())
        private set
    var refreshingPackages by mutableStateOf(true)
        private set
    var packageError by mutableStateOf<String?>(null)
        private set
    private var refreshRequested = false
    private var refreshRunning = false
    private var sizeJob: kotlinx.coroutines.Job? = null

    var imported by mutableStateOf(emptyList<Catalog.Entry>())
        private set
    var packages by mutableStateOf(emptyList<Catalog.Entry>())
        private set
    var removing by mutableStateOf(emptySet<String>())
        private set
    private var installedVersions by mutableStateOf(emptyMap<String, String>())

    private val remoteCatalog = RemoteCatalog(context, catalog)
    private val scope = MainScope()
    private val installLock = Mutex()
    private val fileSlots = Semaphore(2)
    private val filesInFlight = mutableSetOf<String>()
    private val filesLoaded = mutableSetOf<String>()
    private val remoteMedia = StoreMedia()
    private val noticePrefs = context.getSharedPreferences("mod_update_notices", Context.MODE_PRIVATE)
    private var announced = noticePrefs.all.mapNotNull { (uid, value) ->
        (value as? String)?.let { uid to UpdateNotice(it, noticePrefs.getLong(uid + SHOWN_AT, 0L)) }
    }.toMap()

    var updateNotices by mutableStateOf(emptyList<Catalog.Entry>())
        private set

    var remote by mutableStateOf(emptyList<Catalog.Entry>())
        private set
    var remoteStatus by mutableStateOf<RemoteStatus>(RemoteStatus.Idle)
        private set
    var remoteProgress by mutableStateOf<CatalogProgress?>(null)
        private set
    var featuredUids by mutableStateOf(emptyList<String>())
        private set
    var downloadCounts by mutableStateOf(emptyMap<String, Long>())
        private set
    var popularUids by mutableStateOf(emptyList<String>())
        private set
    private var remoteFetchedAt = 0L
    private var remoteCacheLoaded = false

    /** Something running has a notification to show. */
    var noticing by mutableStateOf(false)
        private set
    private val downloadBatch: WorkBatch = WorkBatch { batch ->
        DownloadNotice.show(sourceContext, batch) { packageDownloads.cancelAll() }
        refreshNoticing()
    }
    private val packageDownloads: PackageDownloads = PackageDownloads(scope, downloadBatch)
    private val importBatch: WorkBatch = WorkBatch { batch ->
        ImportNotice.show(sourceContext, batch)
        refreshNoticing()
    }

    private fun refreshNoticing() {
        noticing = downloadBatch.active.isNotEmpty() || importBatch.active.isNotEmpty()
    }

    init {
        scope.launch {
            try {
                entries = installLock.withLock {
                    withContext(Dispatchers.IO) {
                        repo.clearStaging()
                        // picked files of an import that was cut short
                        for (kept in sourceContext.contentResolver.persistedUriPermissions) {
                            if (!android.provider.DocumentsContract.isTreeUri(kept.uri)) keepAccess(kept.uri, false)
                        }
                        for (left in listOf("steam", "download")) {
                            java.io.File(sourceContext.cacheDir, left).deleteRecursively()
                        }
                        catalog.seedOnFirstRun()
                        catalog.refreshInstalledOnUpdate()
                        catalog.seedBench()
                        catalog.entries
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                packageError = e.message ?: tr("PackagesPrepareFailed")
            }
            rescan()
        }
    }

    private var screens = 0

    /** With something still running it waits for the next screen, see [obtain]. */
    fun close() {
        if (--screens > 0) return
        steamOpen = null
        if (packageDownloads.busy || importBusy || questions.isNotEmpty()) return
        scope.cancel()
        shared = null
    }

    companion object {
        // one per process: Android may open a second launcher screen, and it has to see the same downloads
        private var shared: Shell? = null

        fun obtain(context: Context): Shell {
            val shell = shared?.also(Shell::rescan) ?: Shell(context).also { shared = it }
            shell.screens++
            return shell
        }
    }

    private val mergedCatalog = derivedStateOf {
        val builtIn = entries.map { it.uid }.toSet()
        (entries + remote.filter { it.uid !in builtIn }).sortedBy { it.manifest.nameFor(UiLocalization.language).lowercase() }
    }
    val catalogEntries: List<Catalog.Entry> get() = mergedCatalog.value
    fun entry(uid: String) = entries.firstOrNull { it.uid == uid }
        ?: imported.firstOrNull { it.uid == uid }
        ?: remote.firstOrNull { it.uid == uid }?.let(::mediaEntry)

    fun mediaEntry(entry: Catalog.Entry): Catalog.Entry = remoteMedia.entryFor(entry)

    fun updateFor(uid: String): Catalog.Entry? {
        val local = installedVersions[uid] ?: return null
        return remote.firstOrNull { it.uid == uid }
            ?.takeIf { compareVersions(it.manifest.version, local) > 0 }
    }

    fun installedVersion(uid: String): String? = installedVersions[uid]

    fun isUpdated(entry: Catalog.Entry): Boolean =
        installedVersions[entry.uid]?.let { compareVersions(it, entry.manifest.version) >= 0 } == true

    fun markUpdateNoticesShown() {
        val notices = updateNotices.filterNot(::isUpdated)
        if (notices.isEmpty()) return
        val now = System.currentTimeMillis()
        noticePrefs.edit().apply {
            for (entry in notices) {
                putString(entry.uid, entry.manifest.version)
                putLong(entry.uid + SHOWN_AT, now)
            }
        }.apply()
        announced = announced + notices.associate { it.uid to UpdateNotice(it.manifest.version, now) }
    }

    fun dismissUpdateNotices() {
        updateNotices = emptyList()
    }

    fun updateAllNotices() {
        updateNotices.forEach { entry -> updateFor(entry.uid)?.let(::downloadPackage) }
    }

    private fun offerUpdateNotices(available: List<Catalog.Entry>) {
        if (updateNotices.isNotEmpty()) return
        val due = dueModUpdates(installedVersions,
            available.associate { it.uid to it.manifest.version }, announced, System.currentTimeMillis())
        updateNotices = available.filter { it.uid in due }.sortedBy { it.manifest.nameFor(UiLocalization.language).lowercase() }
    }

    fun refreshRemote(force: Boolean = false) {
        if (!RemoteCatalog.ENABLED || remoteStatus == RemoteStatus.Loading) return
        if (!force && System.currentTimeMillis() - remoteFetchedAt < REMOTE_TTL_MS) return
        remoteStatus = RemoteStatus.Loading
        remoteProgress = null
        scope.launch {
            if (!remoteCacheLoaded) {
                showRemote(withContext(Dispatchers.IO) { remoteCatalog.cached() })
                remoteCacheLoaded = true
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    remoteCatalog.refresh { progress ->
                        scope.launch {
                            if (remoteStatus == RemoteStatus.Loading &&
                                progress.completed >= (remoteProgress?.completed ?: 0)) {
                                remoteProgress = progress
                            }
                        }
                    }
                }
            }
            result.onSuccess {
                showRemote(it)
                remoteFetchedAt = System.currentTimeMillis()
                remoteStatus = RemoteStatus.Ready
                offerUpdateNotices(it.entries)
            }.onFailure {
                remoteStatus = RemoteStatus.Failed(networkMessage(it))
                offerUpdateNotices(remote)
            }
        }
    }

    private fun showRemote(snapshot: CatalogSnapshot) {
        remote = snapshot.entries
        featuredUids = snapshot.featured
        downloadCounts = snapshot.downloads
        popularUids = snapshot.popular
    }

    internal fun download(id: String): PackageDownload? = packageDownloads[id]

    fun cancelDownload(id: String) = packageDownloads.cancel(id)

    /** From the online catalog, or the copy inside the app when it isn't there. */
    fun downloadPackage(entry: Catalog.Entry) {
        val mod = entry.remote ?: remote.firstOrNull { it.uid == entry.uid }?.remote
        packageDownloads.start(if (mod != null) CatalogPackage(entry, mod) else BundledPackage(entry))
    }

    internal fun downloadSteam(item: dev.bunnyloader.mods.SteamWorkshop.Listing) =
        packageDownloads.start(SteamPackage(item.id, item.title, item.fileSize))

    private inner class CatalogPackage(entry: Catalog.Entry, private val mod: RemoteMod) : PackageSource {
        override val id = mod.uid
        override val size = mod.download.size
        override val title = entry.manifest.nameFor(UiLocalization.language)
        private var file: java.io.File? = null

        override fun fetch(onProgress: (Float) -> Unit) { file = remoteCatalog.download(mod, onProgress) }

        override suspend fun install(onAsk: () -> Unit): String {
            val manifest = installLock.withLock {
                withContext(Dispatchers.IO) { repo.import(checkNotNull(file)).getOrThrow() }
            }
            discard()
            // before the rescan, or the button would show again for a moment
            installed = installed + manifest.uid
            installedVersions = installedVersions + (manifest.uid to manifest.version)
            rescan()
            return tr("InstalledCount", title)
        }

        override fun discard() { file?.delete() }
    }

    private inner class BundledPackage(private val entry: Catalog.Entry) : PackageSource {
        override val id = entry.uid
        override val size = entry.sizeBytes
        override val title = entry.manifest.nameFor(UiLocalization.language)

        override fun fetch(onProgress: (Float) -> Unit) = Unit // already in the app

        override suspend fun install(onAsk: () -> Unit): String {
            installLock.withLock { withContext(Dispatchers.IO) { catalog.install(entry) } }
            installed = installed + entry.uid
            rescan()
            return tr("InstalledCount", title)
        }

        override fun discard() = Unit
    }

    private inner class SteamPackage(
        override val id: String, override val title: String, override val size: Long,
    ) : PackageSource {
        private val zip = java.io.File(sourceContext.cacheDir, "steam/$id.zip")
        private var picture: ByteArray? = null

        override fun fetch(onProgress: (Float) -> Unit) {
            val item = dev.bunnyloader.mods.SteamWorkshop.fetchItem(id)
            try {
                dev.bunnyloader.mods.SteamWorkshop.download(item, zip, onProgress)
            } catch (e: SteamTextOnlyException) {
                throw Exception(tr("SteamTextOnly"), e)
            }
            // Preview vira icon.png se faltar; falhar aqui não derruba a importação.
            picture = dev.bunnyloader.mods.SteamWorkshop.downloadPreview(item.previewUrl)
        }

        override suspend fun install(onAsk: () -> Unit): String? {
            val staged = installLock.withLock {
                withContext(Dispatchers.IO) {
                    repo.stage(zip, steamId = id, resourcePackOnly = true, steamPreview = picture)
                }
            }
            discard()
            val withTexts = staged.getOrThrow().uidsWithTexts()
            val result = CompletableDeferred<Result<List<ModManifest>>>()
            if (handleStaged(staged, title) { result.complete(it) }) onAsk()
            val manifests = result.await().getOrElse { if (it is ImportCancelled) return null else throw it }
            return tr(if (manifests.any { it.uid in withTexts }) "SteamImportedNoTexts" else "SteamImported", title)
        }

        override fun discard() { zip.delete() }
    }

    fun requestRemoteFiles(uid: String, rels: List<String>) = fetchRemoteFiles(uid, rels) {}

    var storeFailures by mutableStateOf(emptySet<String>())
        private set

    fun requestStorePage(uid: String) {
        val mod = remote.firstOrNull { it.uid == uid }?.remote ?: return
        val (texts, media) = mod.files.partition { it.endsWith(".md", ignoreCase = true) || it in Catalog.MANIFESTS }
        fetchRemoteFiles(uid, texts) { fetchRemoteFiles(uid, media) {} }
    }

    private fun fetchRemoteFiles(uid: String, rels: List<String>, then: () -> Unit) {
        val entry = remote.firstOrNull { it.uid == uid } ?: return
        val mod = entry.remote ?: return
        val prefix = "$uid|${mod.download.sha256}|"
        val missing = rels.distinct().filter {
            it in mod.files && prefix + it !in filesLoaded && prefix + it !in filesInFlight
        }
        if (missing.isEmpty()) {
            then()
            return
        }
        val keys = missing.map { prefix + it }
        filesInFlight.addAll(keys)
        storeFailures = storeFailures - uid
        scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) {
                    fileSlots.withPermit { remoteCatalog.ensureFiles(mod, missing) }
                }
                if (fresh != null) {
                    remoteMedia.publish(fresh)
                    filesLoaded.addAll(keys)
                    then()
                } else {
                    storeFailures = storeFailures + uid
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                storeFailures = storeFailures + uid
            } finally {
                filesInFlight.removeAll(keys.toSet())
            }
        }
    }

    var importProgress by mutableStateOf<Float?>(null)
        private set
    // here, not in PacotesTab: survives a tab switch while the card is minimized
    var importNotice by mutableStateOf<Pair<String, Boolean>?>(null)

    var importTitle by mutableStateOf<String?>(null)
        private set
    var importIcon by mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
        private set
    var importMinimized by mutableStateOf(false)

    // all picked files, questions included. Steam downloads run beside it
    var importBusy by mutableStateOf(false)
        private set

    // Sem isso o card reseta entre arquivos da cadeia.
    fun resetImportCard() {
        if (importBusy) return
        importMinimized = false
        importTitle = null
        importIcon = null
    }

    /** One at a time on screen; [title] only for those that came from Steam. */
    private class Question(
        val pkg: ModRepository.StagedPackage,
        val title: String?,
        val onResult: (Result<List<ModManifest>>) -> Unit,
    )

    private var questions by mutableStateOf(emptyList<Question>())
    val asking: Boolean get() = questions.isNotEmpty()
    val pendingUpdate: ModRepository.StagedPackage?
        get() = questions.firstOrNull()?.pkg?.takeIf { it.choices.isEmpty() }
    val pendingSubpacks: ModRepository.StagedPackage?
        get() = questions.firstOrNull()?.pkg?.takeIf { it.choices.isNotEmpty() }
    val pendingTitle: String? get() = questions.firstOrNull()?.title

    private class PickedFile(val uri: Uri, val name: String, val size: Long) {
        val id = java.util.UUID.randomUUID().toString()
    }

    fun importPackage(uri: Uri, onResult: (Result<List<ModManifest>>) -> Unit) =
        importFiles(listOf(uri)) { onResult(it.single().second) }

    fun importPackages(uris: List<Uri>, onDone: (Int, Int, List<String>) -> Unit) = importFiles(uris) { results ->
        val failed = results.mapNotNull { (name, result) ->
            result.exceptionOrNull()?.takeIf { it !is ImportCancelled }?.let {
                listOfNotNull(name, it.message?.takeIf(String::isNotBlank)).joinToString(": ")
            }
        }
        onDone(results.count { it.second.isSuccess }, results.count { it.second.exceptionOrNull() is ImportCancelled }, failed)
    }

    /** Read one at a time, also with the app in the background. [onDone] gets each file's name and result. */
    private fun importFiles(uris: List<Uri>, onDone: (List<Pair<String, Result<List<ModManifest>>>>) -> Unit) {
        if (importBusy) {
            onDone(uris.map { displayName(sourceContext, it) to Result.failure(IllegalStateException(tr("ImportBusy"))) })
            return
        }
        importBusy = true
        importProgress = 0f
        scope.launch {
            val results = try {
                val files = withContext(Dispatchers.IO) {
                    uris.take(MAX_KEPT_FILES).forEach { keepAccess(it, true) }
                    uris.map { PickedFile(it, displayName(sourceContext, it), repo.sizeOf(it)) }
                }
                for (file in files) noteImport(file, WorkBatch.State.WAITING)
                // a question doesn't hold the other files
                files.map { it to importFile(it) }.also { importProgress = null }
                    .map { (file, answer) -> file.name to answer.await() }
            } finally {
                importProgress = null
                importBusy = false
            }
            resetImportCard()
            onDone(results)
        }
    }

    private suspend fun importFile(file: PickedFile): CompletableDeferred<Result<List<ModManifest>>> {
        importTitle = file.name
        importIcon = null
        importProgress = 0f
        noteImport(file, WorkBatch.State.IMPORTING)
        val staged = installLock.withLock {
            withContext(Dispatchers.IO) {
                repo.stage(file.uri, progressReporter { p ->
                    importProgress = p
                    noteImport(file, WorkBatch.State.IMPORTING, p)
                }).also { keepAccess(file.uri, false) }
            }
        }
        val answer = CompletableDeferred<Result<List<ModManifest>>>()
        val asks = handleStaged(staged, null) { result ->
            noteResult(file, result)
            answer.complete(result)
        }
        if (asks) noteImport(file, WorkBatch.State.ASKING)
        else answer.await() // the next one may be an update of this one
        return answer
    }

    private fun noteResult(file: PickedFile, result: Result<List<ModManifest>>) {
        result.onSuccess {
            val title = it.singleOrNull()?.nameFor(UiLocalization.language)
            noteImport(file, WorkBatch.State.INSTALLED,
                message = if (title != null) tr("InstalledCount", title) else tr("InstalledMany", it.size))
        }.onFailure {
            if (it is ImportCancelled) importBatch.remove(file.id)
            else noteImport(file, WorkBatch.State.FAILED, message = tr("Failed", it.message))
        }
    }

    private fun noteImport(file: PickedFile, state: WorkBatch.State, progress: Float = 0f, message: String = "") {
        if (WorkBatch.worthNotice(file.size)) importBatch.update(file.id, file.name, state, progress, message)
    }

    // the picker's own permission ends with the screen
    private fun keepAccess(uri: Uri, keep: Boolean) {
        val read = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching {
            if (keep) sourceContext.contentResolver.takePersistableUriPermission(uri, read)
            else sourceContext.contentResolver.releasePersistableUriPermission(uri, read)
        }
    }

    // Oficina fora da aba: trocar de página não perde lista/scroll nem refaz a busca.
    internal var steamItems by mutableStateOf(emptyList<dev.bunnyloader.mods.SteamWorkshop.Listing>())
        private set
    var steamLoading by mutableStateOf(false)
        private set
    var steamError by mutableStateOf<String?>(null)
        private set
    var steamEnd by mutableStateOf(false)
        private set
    var steamTotal by mutableStateOf<Int?>(null)
        private set
    internal var steamTags by mutableStateOf(emptySet<dev.bunnyloader.mods.SteamTag>())
        private set
    internal var steamSort by mutableStateOf(dev.bunnyloader.mods.SteamWorkshop.Sort.TREND)
    internal var steamOpen by mutableStateOf<dev.bunnyloader.mods.SteamWorkshop.Listing?>(null)
    private var steamSearch: dev.bunnyloader.mods.SteamWorkshop.Search? = null
    private var steamPage = 0
    private var steamGeneration = 0
    private val steamPreviewCache = object : LinkedHashMap<String, androidx.compose.ui.graphics.ImageBitmap>(24, 0.75f, true) {
        override fun removeEldestEntry(
            eldest: MutableMap.MutableEntry<String, androidx.compose.ui.graphics.ImageBitmap>?,
        ): Boolean = size > 24
    }

    // reads the state on tap: two quick taps must not undo each other. null = all
    internal fun toggleSteamTag(tag: dev.bunnyloader.mods.SteamTag?) {
        steamTags = when (tag) {
            null -> emptySet()
            in steamTags -> steamTags - tag
            else -> steamTags + tag
        }
    }

    fun loadSteam(query: String, reset: Boolean = false, retry: Boolean = false): Boolean {
        val search = dev.bunnyloader.mods.SteamWorkshop.Search(query.trim().take(80), steamTags, steamSort)
        val changed = steamSearch != search
        // new search wins over a running one (generation drops the old reply)
        if (steamLoading && !(reset && changed)) return false
        // after an error only the button retries; the scroll would loop
        if (!reset && !retry && steamError != null) return false
        // Sem guarda de "já tem itens": ela impedia a página 2; sem reset = paginação.
        if (!reset && steamSearch != null && changed) return false
        // Mesma busca ao voltar não recarrega; reset é busca nova ou TryAgain vazio/erro.
        if (reset && !changed && steamItems.isNotEmpty() &&
            steamError == null
        ) return false
        if (reset || changed) {
            steamSearch = search
            steamPage = 0
            steamItems = emptyList()
            steamTotal = null
            steamEnd = false
            steamGeneration++
        }
        if (steamEnd) return false
        val generation = steamGeneration
        val nextPage = steamPage + 1
        steamLoading = true
        steamError = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { dev.bunnyloader.mods.SteamWorkshop.browse(search, nextPage) }
            }
            if (generation != steamGeneration) return@launch
            steamLoading = false
            result.onSuccess { found ->
                steamPage = nextPage
                val known = steamItems.mapTo(HashSet()) { it.id }
                val fresh = found.items.filter { it.id !in known }
                steamItems = steamItems + fresh
                // Sem item novo, parar: senão a paginação entra em loop infinito.
                steamEnd = found.last || (found.total == null && fresh.isEmpty())
                steamTotal = found.total
            }.onFailure {
                steamError = networkMessage(it)
            }
        }
        return true
    }

    internal fun steamPreview(item: dev.bunnyloader.mods.SteamWorkshop.Listing): androidx.compose.ui.graphics.ImageBitmap? =
        synchronized(steamPreviewCache) { steamPreviewCache[item.id] }

    internal fun openSteam(item: dev.bunnyloader.mods.SteamWorkshop.Listing) {
        steamOpen = item
    }

    // full size for the zoom viewer, which reads files
    internal suspend fun steamPictureFile(item: dev.bunnyloader.mods.SteamWorkshop.Listing): String? =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = java.io.File(sourceContext.cacheDir, "steam-picture")
                dir.listFiles()?.firstOrNull { it.nameWithoutExtension == item.id }?.let { return@runCatching it.path }
                val bytes = dev.bunnyloader.mods.SteamWorkshop.downloadPreview(item.previewUrl)
                    ?: return@runCatching null
                dir.deleteRecursively()
                dir.mkdirs()
                val gif = bytes.size > 3 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF"
                val part = java.io.File(dir, "part")
                part.writeBytes(bytes)
                java.io.File(dir, item.id + if (gif) ".gif" else ".img").also { part.renameTo(it) }.path
            }.getOrNull()
        }

    internal suspend fun loadSteamPreview(
        item: dev.bunnyloader.mods.SteamWorkshop.Listing,
    ): androidx.compose.ui.graphics.ImageBitmap? {
        steamPreview(item)?.let { return it }
        if (item.previewUrl.isBlank()) return null
        val bytes = withContext(Dispatchers.IO) {
            dev.bunnyloader.mods.SteamWorkshop.downloadPreview(item.previewUrl)
        } ?: return null
        val bitmap = withContext(Dispatchers.Default) {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 192) sample *= 2
            val options = android.graphics.BitmapFactory.Options().apply { inSampleSize = sample }
            android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                ?.let { it.asImageBitmap() }
        } ?: return null
        synchronized(steamPreviewCache) { steamPreviewCache[item.id] = bitmap }
        return bitmap
    }

    private fun progressReporter(show: (Float) -> Unit): (Float) -> Unit {
        var shown = -1
        return { p ->
            val pct = (p * 100).toInt()
            if (pct != shown) {
                shown = pct
                scope.launch { show(p) }
            }
        }
    }

    /** True when the user has to answer something first. */
    private fun handleStaged(
        staged: Result<ModRepository.StagedPackage>,
        title: String?,
        onResult: (Result<List<ModManifest>>) -> Unit,
    ): Boolean {
        val pkg = staged.getOrElse {
            onResult(Result.failure(it))
            return false
        }
        if (pkg.choices.isEmpty() && pkg.installed == null) {
            finishImport(onResult) { repo.commit(pkg).map { listOf(it) } }
            return false
        }
        questions = questions + Question(pkg, title, onResult)
        return true
    }

    fun answerUpdate(update: Boolean) {
        val question = questions.firstOrNull()?.takeIf { it.pkg.choices.isEmpty() } ?: return
        answer(question, update) { repo.commit(question.pkg).map { listOf(it) } }
    }

    /** selected null = cancelou; senão instala os subpacks marcados. */
    fun answerSubpacks(selected: Set<String>?) {
        val question = questions.firstOrNull()?.takeIf { it.pkg.choices.isNotEmpty() } ?: return
        answer(question, selected != null) { repo.commitSubpacks(question.pkg, selected.orEmpty()) }
    }

    private fun answer(question: Question, accepted: Boolean, commit: () -> Result<List<ModManifest>>) {
        questions = questions - question
        if (accepted) {
            finishImport(question.onResult, commit)
        } else {
            scope.launch(Dispatchers.IO) { repo.discard(question.pkg) }
            question.onResult(Result.failure(ImportCancelled()))
        }
    }

    private fun measurePackages(entries: List<Catalog.Entry>, cache: android.content.SharedPreferences) {
        sizeJob?.cancel()
        sizeJob = scope.launch {
            val sizes = withContext(Dispatchers.IO) {
                val edits = cache.edit()
                val measured = entries.associateWith { entry ->
                    var total = 0L
                    for (file in java.io.File(entry.assetDir).walkTopDown()) {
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

    private fun finishImport(
        onResult: (Result<List<ModManifest>>) -> Unit,
        commit: () -> Result<List<ModManifest>>,
    ) {
        scope.launch {
            val result = installLock.withLock { withContext(Dispatchers.IO) { commit() } }
            onResult(result)
            rescan()
        }
    }

    fun exportMod(uid: String, uri: Uri): Result<Unit> = repo.export(uid, uri)

    fun uninstall(uid: String) {
        mutatePackages { catalog.uninstall(uid) }
    }

    fun uninstallMany(uids: Collection<String>, afterMs: Long = 0) {
        val targets = uids.toSet() - removing
        if (targets.isEmpty()) return
        removing = removing + targets
        scope.launch {
            delay(afterMs)
            mutatePackages { for (uid in targets) catalog.uninstall(uid) }
            removing = removing - targets
        }
    }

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

    fun setEnabled(uid: String, on: Boolean) {
        val entry = packages.firstOrNull { it.uid == uid } ?: return
        if (entry.manifest.isOutdated || (uid in enabled) == on) return
        val order = packages.map { it.uid }
        val changed = if (on) ModOrder.activate(order, uid, enabled) else order
        repo.setEnabled(uid, on)
        enabled = if (on) enabled + uid else enabled - uid
        publishOrder(ModOrder.enabledFirst(changed, enabled))
    }

    fun moveMod(uid: String, direction: Int) {
        publishOrder(ModOrder.move(packages.map { it.uid }, uid, direction, enabled))
    }

    fun moveModTo(uid: String, targetUid: String) {
        publishOrder(ModOrder.moveTo(packages.map { it.uid }, uid, targetUid, enabled))
    }

    private fun publishOrder(order: List<String>) {
        if (order == packages.map { it.uid }) return
        repo.saveOrder(order)
        val byUid = packages.associateBy { it.uid }
        packages = order.map { byUid.getValue(it) }
    }

    private fun mutatePackages(operation: () -> Unit) {
        scope.launch {
            try {
                installLock.withLock { withContext(Dispatchers.IO) { operation() } }
                packageError = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                packageError = e.message ?: tr("PackagesChangeFailed")
            }
            rescan()
        }
    }

    fun rescan() {
        val cache = sourceContext.getSharedPreferences("packageSizes", 0)
        refreshRequested = true
        if (refreshRunning) return
        refreshRunning = true
        scope.launch {
            refreshingPackages = true
            try {
                while (refreshRequested) {
                    refreshRequested = false
                    val scanned = installLock.withLock {
                        withContext(Dispatchers.IO) {
                            repo.list().mapNotNull { m -> repo.dirOf(m.uid)?.let { catalog.fromDisk(m, it, cache.getLong(m.uid, -1L)) } }
                        }
                    }
                    enabled = scanned.filter { !it.manifest.isOutdated && repo.isEnabled(it.uid) }
                        .map { it.uid }.toSet()
                    val byUid = scanned.associateBy { it.uid }
                    packages = ModOrder.resolve(scanned.map { it.uid }, repo.savedOrder(), enabled)
                        .map { byUid.getValue(it) }
                    installed = byUid.keys
                    installedVersions = scanned.associate { it.uid to it.manifest.version }
                    val catalogIds = entries.map { it.uid }.toSet()
                    imported = packages.filter { it.uid !in catalogIds }
                    updateNotices = updateNotices.filter { it.uid in installedVersions }
                    measurePackages(scanned, cache)
                    if (remoteStatus == RemoteStatus.Ready || remoteStatus is RemoteStatus.Failed) {
                        offerUpdateNotices(remote)
                    }
                }
                dev.bunnyloader.game.AotImages.requestSync(sourceContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                packageError = e.message ?: tr("PackagesReadFailed")
            } finally {
                refreshingPackages = false
                refreshRunning = false
            }
        }
    }
}

class ImportCancelled : Exception("import cancelled")

sealed interface RemoteStatus {
    data object Idle : RemoteStatus
    data object Loading : RemoteStatus
    data object Ready : RemoteStatus
    data class Failed(val message: String) : RemoteStatus
}

private const val SHOWN_AT = "@shownAt"

// Android drops the oldest kept permissions past its limit, the source folders among them
private const val MAX_KEPT_FILES = 50

private const val REMOTE_TTL_MS = 10 * 60 * 1000L
