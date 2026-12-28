package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.markdown.MarkdownView
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun LicenseView(name: String, blocks: List<MdBlock>, ctx: MdContext) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (name.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PixelText(tr("License"), size = Ts.Body, color = Bl.TextFaint,
                    modifier = Modifier.padding(end = 10.dp))
                PixelTag(name, Bl.TitleFill)
            }
        }
        if (blocks.isEmpty()) {
            PixelText(tr("PackageMissingLicense"),
                size = Ts.Small, color = Bl.TextMuted)
        } else {
            MarkdownView(blocks, ctx, progressive = true)
        }
    }
}
