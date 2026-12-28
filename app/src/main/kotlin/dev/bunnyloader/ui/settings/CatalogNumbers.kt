package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.formatCount

@Composable
internal fun CatalogNumbers(shell: Shell, modifier: Modifier = Modifier) {
    val total = remember(shell.online.downloadCounts) { shell.online.downloadCounts.values.sum() }
    Row(modifier.fillMaxWidth()) {
        NumberCell("${shell.catalogEntries.size}", tr("StatInCatalog"), Modifier.weight(1f))
        if (total > 0) NumberCell(formatCount(total), tr("StatDownloads"), Modifier.weight(1f))
        NumberCell("${shell.library.installed.size}", tr("StatInstalled"), Modifier.weight(1f))
    }
}

@Composable
private fun NumberCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PixelText(value, size = Ts.Head, color = Bl.PressedText)
        PixelText(label, size = Ts.Small, color = Bl.TextFaint)
    }
}
