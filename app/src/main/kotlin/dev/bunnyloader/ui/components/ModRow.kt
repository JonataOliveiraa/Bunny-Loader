package dev.bunnyloader.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.formatSize

@Composable
fun ModRow(
    entry: Catalog.Entry,
    catalog: Catalog,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Bl.Panel,
    faint: Color = Bl.TextFaint,
    downloads: Long? = null,
    besideIcon: @Composable (() -> Unit)? = null,
    footer: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val sizeLabel = remember(entry.sizeBytes) { formatSize(entry.sizeBytes) }
    PixelCard(modifier.fillMaxWidth(), fill = fill, onClick = onClick) {
        Column(Modifier.padding(10.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            besideIcon?.invoke()
            ModIcon(entry, catalog, 64.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                PixelText(
                    entry.manifest.nameFor(UiLocalization.language),
                    size = Ts.Item, color = Bl.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                PixelText(
                    tr("ByAuthor", entry.manifest.authorLine),
                    size = Ts.Small, color = faint,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelTag(entry.manifest.category, categoryColor(entry.manifest.category))
                    if (entry.manifest.isOutdated) {
                        PixelTag(tr("LegacyFormat"), Bl.Bad, Modifier.padding(start = 8.dp))
                    }
                    PixelText(
                        sizeLabel,
                        size = Ts.Small, color = faint,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                    if (downloads != null) DownloadCount(downloads, Modifier.padding(start = 10.dp))
                }
            }
            trailing?.invoke()
        }
        footer?.invoke()
        }
    }
}
