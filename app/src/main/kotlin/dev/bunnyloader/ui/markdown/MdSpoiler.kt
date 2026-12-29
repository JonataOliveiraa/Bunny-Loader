package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix

@Composable
internal fun MdSpoiler(block: MdBlock.Container, ctx: MdContext) {
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().pixelPanel(fill = ctx.style.panel.mix(Bl.Night, 0.25f))) {
        Row(
            Modifier.fillMaxWidth().pixelClickable { open = !open }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelText(if (open) "-" else "+", size = Ts.Item, color = ctx.style.accent,
                modifier = Modifier.width(18.dp))
            MdText(block.title.ifEmpty { tr("Show") }, ctx, size = Ts.Item, color = ctx.style.heading,
                modifier = Modifier.weight(1f))
        }
        if (open) MarkdownView(block.children, ctx, Modifier.padding(start = 10.dp, end = 10.dp, bottom = 10.dp))
    }
}
