package dev.bunnyloader.launcher

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.ModRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Installs the packages that were read, asking the user first when one needs an answer. */
class ImportQuestions(private val core: LauncherCore, private val onInstalled: () -> Unit) {
    /** One at a time on screen; [title] only for those that came from Steam. */
    private class Question(
        val pkg: ModRepository.StagedPackage,
        val title: String?,
        val onResult: (Result<List<ModManifest>>) -> Unit,
    )

    private var questions by mutableStateOf(emptyList<Question>())
    val asking: Boolean get() = questions.isNotEmpty()
    val update: ModRepository.StagedPackage?
        get() = questions.firstOrNull()?.pkg?.takeIf { it.choices.isEmpty() }
    val subpacks: ModRepository.StagedPackage?
        get() = questions.firstOrNull()?.pkg?.takeIf { it.choices.isNotEmpty() }
    val title: String? get() = questions.firstOrNull()?.title

    /** True when the user has to answer something first. */
    fun install(
        staged: Result<ModRepository.StagedPackage>,
        title: String?,
        onResult: (Result<List<ModManifest>>) -> Unit,
    ): Boolean {
        val pkg = staged.getOrElse {
            onResult(Result.failure(it))
            return false
        }
        if (pkg.choices.isEmpty() && pkg.installed == null) {
            finish(onResult) { core.repo.commit(pkg).map { listOf(it) } }
            return false
        }
        questions = questions + Question(pkg, title, onResult)
        return true
    }

    fun answerUpdate(accepted: Boolean) {
        val question = questions.firstOrNull()?.takeIf { it.pkg.choices.isEmpty() } ?: return
        answer(question, accepted) { core.repo.commit(question.pkg).map { listOf(it) } }
    }

    /** null = cancelled. */
    fun answerSubpacks(selected: Set<String>?) {
        val question = questions.firstOrNull()?.takeIf { it.pkg.choices.isNotEmpty() } ?: return
        answer(question, selected != null) { core.repo.commitSubpacks(question.pkg, selected.orEmpty()) }
    }

    private fun answer(question: Question, accepted: Boolean, commit: () -> Result<List<ModManifest>>) {
        questions = questions - question
        if (accepted) {
            finish(question.onResult, commit)
        } else {
            core.scope.launch(Dispatchers.IO) { core.repo.discard(question.pkg) }
            question.onResult(Result.failure(ImportCancelled()))
        }
    }

    private fun finish(
        onResult: (Result<List<ModManifest>>) -> Unit,
        commit: () -> Result<List<ModManifest>>,
    ) {
        core.scope.launch {
            onResult(core.exclusive(commit))
            onInstalled()
        }
    }
}
