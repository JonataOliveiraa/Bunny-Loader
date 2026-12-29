package dev.bunnyloader.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.components.ModRow
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.work.running

@Composable
internal fun StoreRow(
    entry: Catalog.Entry,
    shell: Shell,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    isNew: Boolean = false,
    fill: Color = Bl.Panel,
) {
    ModRow(entry, shell.catalog, { onOpen(entry.uid) }, modifier, fill = fill, downloads = shell.online.downloadCounts[entry.uid],
        footer = {
            DownloadSlot(entry.uid, shell.downloads, Modifier.padding(top = 8.dp), size = Ts.Small) {}
            DownloadResult(entry.uid, shell.downloads, onlyFailure = true)
        },
    ) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isNew) NewBadge(entry.uid)
            if (!shell.downloads[entry.uid].running) StoreDownloadButton(entry, shell)
        }
    }
}

/** Small, so the row keeps its height; the progress goes under it. */
@Composable
private fun StoreDownloadButton(entry: Catalog.Entry, shell: Shell) {
    val update = shell.updates.available(entry.uid)
    val description = tr("DownloadMod")
    when {
        update != null -> PixelButton(tr("Update"), { shell.downloads.start(update) },
            fill = Bl.Good, fontSize = Ts.Small, padX = 10.dp)
        entry.uid in shell.library.installed -> PixelTag(tr("Installed"))
        else -> Box(
            Modifier.size(44.dp).pixelPanel(fill = Bl.Button)
                .semantics { contentDescription = description }
                .pixelClickable { shell.downloads.start(entry) },
            contentAlignment = Alignment.Center,
        ) { PixelIcon(R.drawable.ic_download, 20.dp) }
    }
}
