package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.AuthorAvatar
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.ui.theme.parseHexColor
import dev.bunnyloader.util.hostOf
import dev.bunnyloader.util.isWebUrl

@Composable
internal fun CreditsView(entry: Catalog.Entry, catalog: Catalog, ctx: MdContext) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (author in entry.manifest.credits) {
            val link = author.link.takeIf(::isWebUrl)
            Row(
                Modifier.fillMaxWidth()
                    .pixelPanel(fill = ctx.style.panel.mix(Bl.Night, 0.25f))
                    .then(if (link != null) Modifier.pixelClickable { ctx.openUrl(link) } else Modifier)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuthorAvatar(author, entry, catalog, 56.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    PixelText(author.name, size = Ts.Item,
                        color = parseHexColor(author.color) ?: ctx.style.heading)
                    if (author.role.isNotBlank()) {
                        PixelText(author.role, size = Ts.Small, color = Bl.TextFaint)
                    }
                    if (link != null) {
                        PixelText(hostOf(link), size = Ts.Tiny, color = ctx.style.accent,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}
