package dev.bunnyloader.ui.sources

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
fun SourceLocationsSettings(shell: Shell) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) shell.sources.addFolder(uri)
    }
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelText(tr("SourceLocationsDescription"), size = Ts.Small, color = Bl.TextDim)
        for (folder in shell.sources.folders) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (folder.id.isEmpty()) PixelText(tr("DefaultFolder"), size = Ts.Small)
                    PixelText(folder.label, size = Ts.Tiny, color = Bl.TextFaint)
                }
                if (folder.id.isNotEmpty()) PixelButton(tr("RemoveSourceLocation"), {
                    if (!shell.sources.busy) shell.sources.removeFolder(folder.id)
                }, fontSize = Ts.Tiny)
            }
        }
        PixelButton(tr("AddFolder"), { if (!shell.sources.busy) picker.launch(null) },
            Modifier.fillMaxWidth(), fontSize = Ts.Small)
        shell.sources.message?.takeIf { it.isNotBlank() }?.let { PixelText(it, size = Ts.Tiny, color = Bl.TextDim) }
    }
}
