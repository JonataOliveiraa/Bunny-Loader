package dev.bunnyloader.ui.modpage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

/** Download, or everything that can be done with the installed mod. */
@Composable
internal fun ColumnScope.ModActions(entry: Catalog.Entry, shell: Shell, buttons: PageButtons) {
    val m = entry.manifest
    val installed = entry.uid in shell.library.installed
    val on = entry.uid in shell.library.enabled
    var exportMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-bunnyloader-mod")
    ) { uri ->
        if (uri != null) {
            exportMessage = shell.library.export(entry.uid, uri).fold(
                onSuccess = { tr("ModExported", m.nameFor(UiLocalization.language)) to true },
                onFailure = { tr("Failed", it.message) to false },
            )
        }
    }

    val update = shell.updates.available(entry.uid)
    if (!installed) {
        DownloadSlot(entry.uid, shell.downloads) {
            PixelButton(
                tr("DownloadMod"), { shell.downloads.start(entry) },
                Modifier.fillMaxWidth(), icon = R.drawable.ic_start,
                fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed,
            )
        }
    } else {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).pixelPanel(fill = buttons.toggle, raised = false)
                    .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PixelText(if (on) tr("On") else tr("Off"), size = Ts.Item,
                        color = if (on) Bl.PressedText else Bl.TextFaint,
                        modifier = Modifier.weight(1f))
                    SwitchSprite(on) { shell.library.setEnabled(entry.uid, !on) }
                }
            }
            PixelButton(tr("Remove"), { shell.library.uninstall(entry.uid) },
                icon = R.drawable.ic_trash, fontSize = Ts.Body,
                fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed)
        }
        if (update != null) {
            DownloadSlot(entry.uid, shell.downloads, Modifier.padding(top = 8.dp), size = Ts.Body) {
                PixelButton(
                    tr("UpdateToVersion", update.manifest.version), { shell.downloads.start(update) },
                    Modifier.fillMaxWidth().padding(top = 8.dp), icon = R.drawable.ic_start,
                    fontSize = Ts.Body,
                    fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed,
                )
            }
        }
        PixelButton(tr("ExportBl"), {
            exporter.launch("${m.id.replace(Regex("[^A-Za-z0-9._-]"), "_")}.bl")
        }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = R.drawable.ic_folder,
            fontSize = Ts.Body,
            fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed)
        exportMessage?.let { (message, ok) ->
            PixelText(message, size = Ts.Small, color = if (ok) Bl.TextDim else Bl.Bad,
                modifier = Modifier.padding(top = 6.dp))
        }
    }
    DownloadResult(entry.uid, shell.downloads, onlyFailure = true)
}
