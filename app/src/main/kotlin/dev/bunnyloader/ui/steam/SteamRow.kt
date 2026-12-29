package dev.bunnyloader.ui.steam

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.components.DownloadCount
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.formatSize

@Composable
internal fun SteamRow(item: SteamWorkshop.Listing, shell: Shell) {
    val preview by produceState(shell.steam.previews.cached(item), item.id) {
        if (value == null) value = shell.steam.previews.load(item)
    }
    PixelCard(Modifier.fillMaxWidth(), onClick = { shell.steam.open = item }) {
        Column(Modifier.padding(10.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).pixelPanel(fill = Bl.Select, raised = false),
                    contentAlignment = Alignment.Center,
                ) {
                    if (preview != null) {
                        Image(
                            bitmap = preview!!, contentDescription = item.title,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PixelText("Steam", size = Ts.Small, color = Bl.TextFaint)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    PixelText(item.title, size = Ts.Item, color = Bl.Text,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.tags.isNotEmpty()) {
                        PixelText(item.tags.map { tag -> SteamTag.of(tag)?.let { tr(it.label) } ?: tag }
                            .joinToString(" · "), size = Ts.Small,
                            color = Bl.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelText(formatSize(item.fileSize), size = Ts.Small, color = Bl.TextFaint,
                    maxLines = 1)
                if (item.subscriptions > 0) DownloadCount(item.subscriptions)
                Spacer(Modifier.weight(1f))
                SteamDownloadButton(item, shell, wide = false)
            }
            DownloadResult(item.id, shell.downloads)
        }
    }
}
