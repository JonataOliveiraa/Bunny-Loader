package dev.bunnyloader.ui

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.CatalogProgress
import dev.bunnyloader.mods.CatalogSnapshot
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.ModOrder
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.RemoteCatalog
import dev.bunnyloader.mods.SteamTextOnlyException
import dev.bunnyloader.mods.compareVersions
import dev.bunnyloader.mods.networkMessage
import dev.bunnyloader.mods.uidsWithTexts
import dev.bunnyloader.mods.UpdateNotice
import dev.bunnyloader.mods.dueModUpdates
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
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

class Shell(context: Context) {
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
                    require(!install || (pendingUpdate == null && importProgress == null)) {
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
    private val downloadSlots = Semaphore(3)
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

    var downloads by mutableStateOf(emptyMap<String, Float>())
        private set
    var downloadErrors by mutableStateOf(emptyMap<String, String>())
        private set

    init {
        scope.launch {
            try {
                entries = installLock.withLock {
                    withContext(Dispatchers.IO) {
                        repo.clearStaging()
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

    fun close() = scope.cancel()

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
        updateNotices.forEach { entry -> updateFor(entry.uid)?.let(::installRemote) }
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

    fun installRemote(entry: Catalog.Entry) {
        val mod = entry.remote ?: return
        if (mod.uid in downloads) return
        downloads = downloads + (mod.uid to 0f)
        downloadErrors = downloadErrors - mod.uid
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    downloadSlots.withPermit {
                        var shown = -1
                        val file = remoteCatalog.download(mod) { p ->
                            val pct = (p * 100).toInt()
                            if (pct != shown) {
                                shown = pct
                                scope.launch {
                                    if (mod.uid in downloads) downloads = downloads + (mod.uid to p)
                                }
                            }
                        }
                        try {
                            installLock.withLock { repo.import(file).getOrThrow() }
                        } finally {
                            file.delete()
                        }
                    }
                }
            }
            result.onSuccess { installedVersions = installedVersions + (it.uid to it.version) }
            downloads = downloads - mod.uid
            result.onFailure {
                downloadErrors = downloadErrors + (mod.uid to networkMessage(it))
            }
            rescan()
        }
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

    fun install(entry: Catalog.Entry) {
        if (entry.uid in downloads) return
        downloads = downloads + (entry.uid to 0f)
        downloadErrors = downloadErrors - entry.uid
        scope.launch {
            var shown = -1
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    installLock.withLock {
                        catalog.install(entry) { p ->
                            val pct = (p * 100).toInt()
                            if (pct != shown) {
                                shown = pct
                                scope.launch {
                                    if (entry.uid in downloads) downloads = downloads + (entry.uid to p)
                                }
                            }
                        }
                    }
                }
            }
            downloads = downloads - entry.uid
            result.onFailure {
                downloadErrors = downloadErrors + (entry.uid to (it.message ?: tr("PackagesChangeFailed")))
            }
            rescan()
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
    // only while downloading; installing can't stop halfway
    var importCancel by mutableStateOf<(() -> Unit)?>(null)
        private set
    private var steamJob: Job? = null

    // Sem isso o card reseta entre arquivos da cadeia.
    var importChainActive = false

    fun resetImportCard() {
        if (importChainActive) return
        importMinimized = false
        importTitle = null
        importIcon = null
    }

    var pendingUpdate by mutableStateOf<ModRepository.StagedPackage?>(null)
        private set
    var pendingSubpacks by mutableStateOf<ModRepository.StagedPackage?>(null)
        private set
    private var pendingResult: ((Result<List<ModManifest>>) -> Unit)? = null

    val importBusy: Boolean
        get() = importProgress != null || pendingUpdate != null || pendingSubpacks != null

    fun importPackage(uri: Uri, onResult: (Result<List<ModManifest>>) -> Unit) {
        if (importBusy) {
            onResult(Result.failure(IllegalStateException(tr("ImportBusy"))))
            return
        }
        importTitle = displayName(sourceContext, uri)
        importIcon = null
        importProgress = 0f
        scope.launch {
            val staged = installLock.withLock {
                withContext(Dispatchers.IO) {
                    repo.stage(uri, progressReporter())
                }
            }
            handleStaged(staged, onResult)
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
    var steamMessage by mutableStateOf<String?>(null)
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
        steamMessage = null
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

    internal fun importSteamListing(item: dev.bunnyloader.mods.SteamWorkshop.Listing) {
        if (importBusy) return
        steamMessage = null
        importTitle = item.title
        importIcon = null
        importSteam(item.id) { result, unusedTexts ->
            steamMessage = result.fold(
                onSuccess = { tr(if (unusedTexts) "SteamImportedNoTexts" else "SteamImported", item.title) },
                onFailure = { if (it is ImportCancelled) null else tr("Failed", it.message) },
            )
        }
    }

    private fun importSteam(id: String, onResult: (Result<List<ModManifest>>, Boolean) -> Unit) {
        if (importBusy) return
        importProgress = 0f
        val previous = steamJob
        val job = scope.launch {
            // a cancelled one may still be cleaning the same files
            previous?.join()
            val progress = progressReporter()
            val zip = java.io.File(sourceContext.cacheDir, "steam/$id.zip")
            // Download fora do installLock; só o stage (.import compartilhada) entra na fila.
            val downloaded = try {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val item = dev.bunnyloader.mods.SteamWorkshop.fetchItem(id)
                        dev.bunnyloader.mods.SteamWorkshop.download(item, zip) { p ->
                            ensureActive()
                            progress(p * 0.8f)
                        }
                        // Preview vira icon.png se faltar; falhar aqui não derruba a importação.
                        val preview = dev.bunnyloader.mods.SteamWorkshop
                            .downloadPreview(item.previewUrl)
                        Triple(id, zip, preview)
                    }.recoverCatching {
                        throw Exception(
                            if (it is SteamTextOnlyException) tr("SteamTextOnly") else networkMessage(it), it,
                        )
                    }
                }
            } catch (e: CancellationException) {
                zip.delete()
                throw e
            }
            importCancel = null
            val staged = downloaded.mapCatching { (id, zip, preview) ->
                try {
                    installLock.withLock {
                        withContext(Dispatchers.IO) {
                            repo.stage(
                                zip,
                                onProgress = { p -> progress(0.8f + p * 0.15f) },
                                steamId = id,
                                resourcePackOnly = true,
                                steamPreview = preview,
                            ).getOrThrow()
                        }
                    }
                } finally {
                    zip.delete()
                }
            }
            val withTexts = staged.getOrNull()?.uidsWithTexts().orEmpty()
            handleStaged(staged) { result ->
                onResult(result, result.getOrNull().orEmpty().any { it.uid in withTexts })
            }
        }
        steamJob = job
        importCancel = {
            importCancel = null
            job.cancel()
            importProgress = null
            onResult(Result.failure(ImportCancelled()), false)
        }
    }

    private fun progressReporter(): (Float) -> Unit {
        var shown = -1
        return { p ->
            val pct = (p * 100).toInt()
            if (pct != shown) {
                shown = pct
                scope.launch { if (importProgress != null) importProgress = p }
            }
        }
    }

    private fun handleStaged(
        staged: Result<ModRepository.StagedPackage>,
        onResult: (Result<List<ModManifest>>) -> Unit,
    ) {
        staged.fold(
            onSuccess = { pkg ->
                when {
                    pkg.choices.isNotEmpty() -> {
                        importMinimized = false
                        importProgress = null
                        pendingResult = onResult
                        pendingSubpacks = pkg
                    }
                    pkg.installed != null -> {
                        importMinimized = false
                        importProgress = null
                        pendingResult = onResult
                        pendingUpdate = pkg
                    }
                    else -> finishImport(pkg, onResult)
                }
            },
            onFailure = {
                importProgress = null
                onResult(Result.failure(it))
            },
        )
    }

    fun importPackages(uris: List<Uri>, onDone: (Int, Int, List<String>) -> Unit) {
        if (uris.isEmpty()) {
            onDone(0, 0, emptyList())
            return
        }
        importChainActive = true
        var installed = 0
        var cancelled = 0
        val failures = mutableListOf<String>()
        fun next(index: Int) {
            if (index >= uris.size) {
                importChainActive = false
                resetImportCard()
                onDone(installed, cancelled, failures)
                return
            }
            importPackage(uris[index]) { result ->
                result.fold(
                    onSuccess = { installed++ },
                    onFailure = {
                        if (it is ImportCancelled) cancelled++
                        else failures += listOfNotNull(
                            displayName(sourceContext, uris[index]),
                            it.message?.takeIf(String::isNotBlank),
                        ).joinToString(": ")
                    },
                )
                next(index + 1)
            }
        }
        next(0)
    }

    fun answerUpdate(update: Boolean) {
        val pkg = pendingUpdate ?: return
        val onResult = pendingResult
        pendingUpdate = null
        pendingResult = null
        if (update) {
            importProgress = 0.95f
            finishImport(pkg, onResult ?: {})
        } else {
            scope.launch(Dispatchers.IO) { repo.discard(pkg) }
            onResult?.invoke(Result.failure(ImportCancelled()))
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

    /** selected null = cancelou; senão instala os subpacks marcados. */
    fun answerSubpacks(selected: Set<String>?) {
        val pkg = pendingSubpacks ?: return
        val onResult = pendingResult
        pendingSubpacks = null
        pendingResult = null
        if (selected == null) {
            scope.launch(Dispatchers.IO) { repo.discard(pkg) }
            onResult?.invoke(Result.failure(ImportCancelled()))
            return
        }
        importProgress = 0.95f
        scope.launch {
            val result = installLock.withLock {
                withContext(Dispatchers.IO) { repo.commitSubpacks(pkg, selected) }
            }
            importProgress = null
            onResult?.invoke(result)
            rescan()
        }
    }

    private fun finishImport(
        pkg: ModRepository.StagedPackage,
        onResult: (Result<List<ModManifest>>) -> Unit,
    ) {
        scope.launch {
            val result = installLock.withLock { withContext(Dispatchers.IO) { repo.commit(pkg) } }
            importProgress = null
            onResult(result.map { listOf(it) })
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

private const val REMOTE_TTL_MS = 10 * 60 * 1000L
