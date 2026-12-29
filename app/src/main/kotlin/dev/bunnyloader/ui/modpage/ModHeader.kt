package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.AuthorStrip
import dev.bunnyloader.ui.components.InfoCell
import dev.bunnyloader.ui.components.categoryColor
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.util.formatCount
import dev.bunnyloader.util.formatDate
import dev.bunnyloader.util.formatSize
import dev.bunnyloader.util.isWebUrl

@Composable
internal fun ModHeader(
    entry: Catalog.Entry, shell: Shell, ctx: MdContext, buttons: PageButtons, onBack: () -> Unit,
    onOpenPicture: (String?) -> Unit,
) {
    val m = entry.manifest
    Column(
        Modifier.padding(horizontal = EdgePad).padding(top = 10.dp, bottom = 12.dp)
            .pixelPanel(fill = ctx.style.panel, corner = PixelCorner.LARGE).padding(6.dp),
    ) {
        ModCover(entry, shell, onBack, onOpenPicture)
        Column(Modifier.fillMaxWidth().padding(start = 86.dp, top = 6.dp, end = 4.dp).heightIn(min = 26.dp)) {
            PixelText(m.nameFor(UiLocalization.language), size = Ts.Big, color = ctx.style.heading)
            AuthorStrip(entry, shell.catalog, Modifier.padding(top = 4.dp))
        }
        Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                PixelTag(m.category, categoryColor(m.category))
                if (m.isOutdated) PixelTag(tr("LegacyFormat"), Bl.Bad, Modifier.padding(start = 8.dp))
            }

            Row(
                Modifier.fillMaxWidth().padding(top = 12.dp)
                    .pixelPanel(fill = ctx.style.panel.mix(Bl.Night, 0.35f), raised = false)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            ) {
                InfoCell(tr("Version"), "v${m.version}", Modifier.weight(1f))
                if (m.updated.isNotBlank()) InfoCell(tr("Updated"), formatDate(m.updated), Modifier.weight(1.4f))
                InfoCell(tr("Size"), formatSize(entry.sizeBytes), Modifier.weight(1f))
                shell.online.downloadCounts[entry.uid]?.let {
                    InfoCell(tr("Downloads"), formatCount(it), Modifier.weight(1f))
                }
                if (m.license.isNotBlank()) InfoCell(tr("License"), m.license, Modifier.weight(1f))
            }

            Spacer(Modifier.height(12.dp))
            ModActions(entry, shell, buttons)

            val links = m.links.filter { it.title.isNotBlank() && isWebUrl(it.url) }
            if (links.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (link in links) {
                        PixelButton(link.title, { ctx.openUrl(link.url) },
                            fill = buttons.link, textColor = buttons.linkText ?: ctx.style.accent,
                            pressedFill = buttons.pressed, fontSize = Ts.Small)
                    }
                }
            }
        }
    }
}
