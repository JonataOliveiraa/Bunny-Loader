package dev.bunnyloader.ui.imports

import androidx.compose.runtime.Composable
import dev.bunnyloader.launcher.Shell

@Composable
internal fun ImportDialogs(shell: Shell) {
    shell.pendingSubpacks?.let { pkg -> SubpackDialog(pkg, shell.pendingTitle, shell::answerSubpacks) }
}
