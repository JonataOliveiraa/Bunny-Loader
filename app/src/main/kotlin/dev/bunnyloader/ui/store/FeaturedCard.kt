package dev.bunnyloader.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.AuthorStrip
import dev.bunnyloader.ui.components.DownloadCount
import dev.bunnyloader.ui.components.ModBanner
import dev.bunnyloader.ui.components.ModIcon
import dev.bunnyloader.ui.components.categoryColor
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.work.PackageDownload
import dev.bunnyloader.work.label
import dev.bunnyloader.work.running

private const val FEATURED_SUMMARY_LINES = 3

@Composable
internal fun FeaturedCard(
    entry: Catalog.Entry,
    shell: Shell,
    onOpen: (String) -> Unit,
    fill: Color = Bl.Panel,
    isNew: Boolean = false,
) {
    PixelCard(Modifier.fillMaxWidth(), fill = fill, onClick = { onOpen(entry.uid) }) {
        Column(Modifier.padding(8.dp)) {
            Box(Modifier.fillMaxWidth()) {
                ModBanner(entry, shell.catalog,
                    Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 146.dp).aspectRatio(3.6f))
                if (isNew) NewBadge(entry.uid, Modifier.align(Alignment.TopEnd).padding(8.dp))

                Box(Modifier.align(Alignment.BottomStart).offset(x = 12.dp, y = 28.dp)) {
                    ModIcon(entry, shell.catalog, 64.dp)
                }
            }

            Column(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .padding(start = 88.dp, top = 10.dp, end = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PixelText(
                    entry.manifest.nameFor(UiLocalization.language), size = Ts.Head, color = Bl.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                AuthorStrip(entry, shell.catalog, Modifier.height(22.dp), maxLines = 1)
            }

            PixelText(
                entry.manifest.summaryFor(UiLocalization.language),
                size = Ts.Body, color = Bl.TextDim,
                maxLines = FEATURED_SUMMARY_LINES, minLines = FEATURED_SUMMARY_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )

            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelTag(entry.manifest.category, categoryColor(entry.manifest.category))
                StoreStatusTag(entry, shell)
                shell.online.downloadCounts[entry.uid]?.let { DownloadCount(it) }
                Spacer(Modifier.weight(1f))
                PixelText(tr("ViewDetails"), size = Ts.Small, color = Bl.PressedText)
                PixelIcon(R.drawable.ic_seta_esq, 16.dp, Modifier.rotate(180f))
            }
        }
    }
}

@Composable
private fun StoreStatusTag(entry: Catalog.Entry, shell: Shell) {
    val download = shell.downloads[entry.uid]
    when {
        download is PackageDownload.Downloading && download.progress < 1f ->
            PixelTag("${(download.progress * 100).toInt()}%")
        download != null && download.running -> PixelTag(download.label())
        shell.updates.available(entry.uid) != null -> PixelTag(tr("Update"), Bl.Good)
        entry.uid in shell.library.installed -> PixelTag(tr("Installed"))
    }
}
