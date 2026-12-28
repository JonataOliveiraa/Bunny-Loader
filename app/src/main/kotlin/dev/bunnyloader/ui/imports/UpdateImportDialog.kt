package dev.bunnyloader.ui.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.compareVersions
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun UpdateImportDialog(file: ModManifest, installed: ModManifest, onAnswer: (Boolean) -> Unit) {
    PixelDialog(tr("UpdateModQuestion"), onDismiss = { onAnswer(false) }) {
        PixelText(tr("AlreadyInstalled", installed.nameFor(UiLocalization.language)), size = Ts.Body)
        PixelText(tr("InstalledVersionAndFile", installed.version, file.version),
            size = Ts.Small, color = Bl.TextDim)
        val order = compareVersions(file.version, installed.version)
        if (order == 0) {
            PixelText(tr("SameVersionReinstall"), size = Ts.Small, color = Bl.TextFaint)
        } else if (order < 0) {
            PixelText(tr("FileOlderThanInstalled"), size = Ts.Small, color = Bl.Bad)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Cancel"), { onAnswer(false) }, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(tr("Update"), { onAnswer(true) }, Modifier.weight(1f), fill = Bl.TitleFill,
                fontSize = Ts.Body)
        }
    }
}
