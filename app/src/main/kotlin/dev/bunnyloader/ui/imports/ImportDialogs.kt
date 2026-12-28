package dev.bunnyloader.ui.imports

import androidx.compose.runtime.Composable
import dev.bunnyloader.launcher.Shell

@Composable
internal fun ImportDialogs(shell: Shell) {
    shell.questions.subpacks?.let { pkg -> SubpackDialog(pkg, shell.questions.title, shell.questions::answerSubpacks) }
}
