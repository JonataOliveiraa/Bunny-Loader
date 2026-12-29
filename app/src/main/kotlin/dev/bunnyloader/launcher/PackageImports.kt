package dev.bunnyloader.launcher

import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.util.displayName
import dev.bunnyloader.work.ImportNotice
import dev.bunnyloader.work.WorkBatch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The files the user picks, read one at a time, also with the app in the background. */
class PackageImports(private val core: LauncherCore, private val questions: ImportQuestions) {
    private val batch: WorkBatch = WorkBatch {
        ImportNotice.show(core.context, it)
        noticing = it.active.isNotEmpty()
    }

    /** Something running has a notification to show. */
    var noticing by mutableStateOf(false)
        private set

    /** All the picked files, questions included; the Steam downloads run beside it. */
    var busy by mutableStateOf(false)
        private set
    var progress by mutableStateOf<Float?>(null)
        private set
    var title by mutableStateOf<String?>(null)
        private set
    var minimized by mutableStateOf(false)

    // here, not in the tab: survives a tab switch while the card is minimized
    var message by mutableStateOf<Pair<String, Boolean>?>(null)

    fun start(uri: Uri, onResult: (Result<List<ModManifest>>) -> Unit) =
        readAll(listOf(uri)) { onResult(it.single().second) }

    /** [onDone] gets how many were installed, how many cancelled, and what went wrong with the others. */
    fun start(uris: List<Uri>, onDone: (Int, Int, List<String>) -> Unit) = readAll(uris) { results ->
        val failed = results.mapNotNull { (name, result) ->
            result.exceptionOrNull()?.takeIf { it !is ImportCancelled }?.let {
                listOfNotNull(name, it.message?.takeIf(String::isNotBlank)).joinToString(": ")
            }
        }
        onDone(results.count { it.second.isSuccess }, results.count { it.second.exceptionOrNull() is ImportCancelled }, failed)
    }

    /** Not between two files of the same batch. */
    fun resetCard() {
        if (busy) return
        minimized = false
        title = null
    }

    private fun readAll(uris: List<Uri>, onDone: (List<Pair<String, Result<List<ModManifest>>>>) -> Unit) {
        if (busy) {
            onDone(uris.map { displayName(core.context, it) to Result.failure(IllegalStateException(tr("ImportBusy"))) })
            return
        }
        busy = true
        progress = 0f
        core.scope.launch {
            val results = try {
                val files = withContext(Dispatchers.IO) {
                    uris.take(MAX_KEPT_FILES).forEach { keepAccess(it, true) }
                    uris.map { PickedFile(it, displayName(core.context, it), core.installer.sizeOf(it)) }
                }
                for (file in files) note(file, WorkBatch.State.WAITING)
                // a question doesn't hold the other files
                files.map { it to read(it) }.also { progress = null }
                    .map { (file, answer) -> file.name to answer.await() }
            } finally {
                progress = null
                busy = false
            }
            resetCard()
            onDone(results)
        }
    }

    private suspend fun read(file: PickedFile): CompletableDeferred<Result<List<ModManifest>>> {
        title = file.name
        progress = 0f
        note(file, WorkBatch.State.IMPORTING)
        val staged = core.exclusive {
            core.installer.stage(file.uri, progressReporter { p ->
                progress = p
                note(file, WorkBatch.State.IMPORTING, p)
            }).also { keepAccess(file.uri, false) }
        }
        val answer = CompletableDeferred<Result<List<ModManifest>>>()
        val asks = questions.install(staged, null) { result ->
            noteResult(file, result)
            answer.complete(result)
        }
        if (asks) note(file, WorkBatch.State.ASKING)
        else answer.await() // the next one may be an update of this one
        return answer
    }

    private fun progressReporter(show: (Float) -> Unit): (Float) -> Unit {
        var shown = -1
        return { p ->
            val pct = (p * 100).toInt()
            if (pct != shown) {
                shown = pct
                core.scope.launch { show(p) }
            }
        }
    }

    private fun note(file: PickedFile, state: WorkBatch.State, progress: Float = 0f, message: String = "") {
        if (WorkBatch.worthNotice(file.size)) batch.update(file.id, file.name, state, progress, message)
    }

    private fun noteResult(file: PickedFile, result: Result<List<ModManifest>>) {
        result.onSuccess {
            val name = it.singleOrNull()?.nameFor(UiLocalization.language)
            note(file, WorkBatch.State.INSTALLED,
                message = if (name != null) tr("InstalledCount", name) else tr("InstalledMany", it.size))
        }.onFailure {
            if (it is ImportCancelled) batch.remove(file.id)
            else note(file, WorkBatch.State.FAILED, message = tr("Failed", it.message))
        }
    }

    // the picker's own permission ends with the screen
    private fun keepAccess(uri: Uri, keep: Boolean) {
        val read = Intent.FLAG_GRANT_READ_URI_PERMISSION
        runCatching {
            if (keep) core.context.contentResolver.takePersistableUriPermission(uri, read)
            else core.context.contentResolver.releasePersistableUriPermission(uri, read)
        }
    }

    /** The files of an import that was cut short; the source folders keep their permission. */
    fun releaseKeptFiles() {
        for (kept in core.context.contentResolver.persistedUriPermissions) {
            if (!DocumentsContract.isTreeUri(kept.uri)) keepAccess(kept.uri, false)
        }
    }

    private companion object {
        // Android drops the oldest kept permissions past its limit, the source folders among them
        const val MAX_KEPT_FILES = 50
    }
}
