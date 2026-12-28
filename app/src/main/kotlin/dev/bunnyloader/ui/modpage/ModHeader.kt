package dev.bunnyloader.ui.modpage

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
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
import dev.bunnyloader.ui.components.AuthorStrip
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.components.InfoCell
import dev.bunnyloader.ui.components.categoryColor
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SwitchSprite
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
