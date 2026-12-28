package dev.bunnyloader.ui

import androidx.compose.runtime.mutableStateMapOf
import dev.bunnyloader.localization.tr
import dev.bunnyloader.util.networkMessage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

internal sealed interface PackageDownload {
    data object Waiting : PackageDownload
    data class Downloading(val progress: Float) : PackageDownload
    data object Installing : PackageDownload
    data class Finished(val message: String, val ok: Boolean) : PackageDownload
}

internal val PackageDownload?.running: Boolean get() = this != null && this !is PackageDownload.Finished

/** One package on its way in, wherever it comes from. Made anew for each download. */
internal interface PackageSource {
    val id: String
    val title: String

    /** Bytes; 0 or less = unknown. */
    val size: Long

    /** Blocking; [onProgress] throws once cancelled. */
    fun fetch(onProgress: (Float) -> Unit)

    /** [onAsk] = it now waits for the user. Returns the message to show, null if the user gave up. */
    suspend fun install(onAsk: () -> Unit): String?

    /** Drops what [fetch] left on disk. */
    fun discard()
}

/** The only downloader: catalog and Workshop share its queue, states and notification. */
internal class PackageDownloads(
    private val scope: CoroutineScope,
    private val batch: WorkBatch,
    atOnce: Int = 3,
) {
    private val slots = Semaphore(atOnce)
    private val states = mutableStateMapOf<String, PackageDownload>()
    private val jobs = mutableMapOf<String, Job>()

    val busy: Boolean get() = states.values.any { it.running }

    operator fun get(id: String): PackageDownload? = states[id]

    fun start(source: PackageSource) {
        val id = source.id
        if (states[id].running) return
        val previous = jobs[id]
        states[id] = PackageDownload.Waiting
        note(source, WorkBatch.State.WAITING)
        jobs[id] = scope.launch {
            val self = coroutineContext.job
            try {
                previous?.join() // a cancelled one may still be cleaning the same files
                slots.withPermit {
                    downloading(source, 0f)
                    withContext(Dispatchers.IO) {
                        var shown = 0
                        source.fetch { p ->
                            ensureActive()
                            val pct = (p * 100).toInt()
                            if (pct != shown) {
                                shown = pct
                                scope.launch {
                                    if (jobs[id] === self && states[id] is PackageDownload.Downloading) downloading(source, p)
                                }
                            }
                        }
                    }
                }
                states[id] = PackageDownload.Installing
                note(source, WorkBatch.State.INSTALLING)
                val message = source.install { note(source, WorkBatch.State.ASKING) }
                if (message == null) {
                    states.remove(id)
                    batch.remove(id)
                } else finish(source, message, ok = true)
            } catch (e: CancellationException) {
                source.discard()
                throw e
            } catch (e: Exception) {
                source.discard()
                finish(source, tr("Failed", networkMessage(e)), ok = false)
            }
        }
    }

    /** Only until it starts installing: that can't stop halfway. */
    fun cancel(id: String) {
        val state = states[id]
        if (state != PackageDownload.Waiting && state !is PackageDownload.Downloading) return
        jobs[id]?.cancel()
        states.remove(id)
        batch.remove(id)
    }

    fun cancelAll() = states.keys.toList().forEach(::cancel)

    private fun note(source: PackageSource, state: WorkBatch.State, progress: Float = 0f, message: String = "") {
        if (WorkBatch.worthNotice(source.size)) batch.update(source.id, source.title, state, progress, message)
    }

    private fun downloading(source: PackageSource, progress: Float) {
        states[source.id] = PackageDownload.Downloading(progress)
        note(source, WorkBatch.State.DOWNLOADING, progress)
    }

    private fun finish(source: PackageSource, message: String, ok: Boolean) {
        states[source.id] = PackageDownload.Finished(message, ok)
        // answered after its batch ended: the user is already in the app
        if (source.id in batch) {
            note(source,
                if (ok) WorkBatch.State.INSTALLED else WorkBatch.State.FAILED, message = message)
        }
    }
}
