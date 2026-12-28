package dev.bunnyloader.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.store.CatalogProgress
import dev.bunnyloader.store.CatalogSnapshot
import dev.bunnyloader.store.RemoteCatalog
import dev.bunnyloader.store.RemoteMod
import dev.bunnyloader.store.RemoteStatus
import dev.bunnyloader.store.StoreMedia
import dev.bunnyloader.util.networkMessage
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** The online catalog as last fetched, with the texts and pictures its pages ask for. */
class OnlineCatalog(private val core: LauncherCore, private val onRefreshed: () -> Unit) {
    private val remote = RemoteCatalog(core.context, core.catalog)

    var entries by mutableStateOf(emptyList<Catalog.Entry>())
        private set
    var status by mutableStateOf<RemoteStatus>(RemoteStatus.Idle)
        private set
    var progress by mutableStateOf<CatalogProgress?>(null)
        private set
    var featured by mutableStateOf(emptyList<String>())
        private set
    var popular by mutableStateOf(emptyList<String>())
        private set
    var downloadCounts by mutableStateOf(emptyMap<String, Long>())
        private set

    /** Mods whose page files didn't arrive. */
    var failures by mutableStateOf(emptySet<String>())
        private set

    private var fetchedAt = 0L
    private var cacheLoaded = false
    private val media = StoreMedia()
    private val fileSlots = Semaphore(2)
    private val filesInFlight = mutableSetOf<String>()
    private val filesLoaded = mutableSetOf<String>()

    fun find(uid: String): Catalog.Entry? = entries.firstOrNull { it.uid == uid }

    /** [entry] with the pictures fetched so far. */
    fun withMedia(entry: Catalog.Entry): Catalog.Entry = media.entryFor(entry)

    fun refresh(force: Boolean = false) {
        if (!RemoteCatalog.ENABLED || status == RemoteStatus.Loading) return
        if (!force && System.currentTimeMillis() - fetchedAt < KEEP_MS) return
        status = RemoteStatus.Loading
        progress = null
        core.scope.launch {
            if (!cacheLoaded) {
                show(withContext(Dispatchers.IO) { remote.cached() })
                cacheLoaded = true
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    remote.refresh { now ->
                        core.scope.launch {
                            if (status == RemoteStatus.Loading && now.completed >= (progress?.completed ?: 0)) {
                                progress = now
                            }
                        }
                    }
                }
            }
            result.onSuccess {
                show(it)
                fetchedAt = System.currentTimeMillis()
                status = RemoteStatus.Ready
            }.onFailure {
                status = RemoteStatus.Failed(networkMessage(it))
            }
            onRefreshed()
        }
    }

    private fun show(snapshot: CatalogSnapshot) {
        entries = snapshot.entries
        featured = snapshot.featured
        downloadCounts = snapshot.downloads
        popular = snapshot.popular
    }

    fun download(mod: RemoteMod, onProgress: (Float) -> Unit): File = remote.download(mod, onProgress)

    /** Everything the mod's page shows, texts first. */
    fun requestPage(uid: String) {
        val mod = find(uid)?.remote ?: return
        val (texts, pictures) = mod.files.partition { it.endsWith(".md", ignoreCase = true) || it in Catalog.MANIFESTS }
        fetch(uid, texts) { fetch(uid, pictures) {} }
    }

    fun requestFiles(uid: String, rels: List<String>) = fetch(uid, rels) {}

    private fun fetch(uid: String, rels: List<String>, then: () -> Unit) {
        val mod = find(uid)?.remote ?: return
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
        failures = failures - uid
        core.scope.launch {
            try {
                val fresh = withContext(Dispatchers.IO) {
                    fileSlots.withPermit { remote.ensureFiles(mod, missing) }
                }
                if (fresh != null) {
                    media.publish(fresh)
                    filesLoaded.addAll(keys)
                    then()
                } else {
                    failures = failures + uid
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                failures = failures + uid
            } finally {
                filesInFlight.removeAll(keys.toSet())
            }
        }
    }

    private companion object {
        const val KEEP_MS = 10 * 60 * 1000L
    }
}
