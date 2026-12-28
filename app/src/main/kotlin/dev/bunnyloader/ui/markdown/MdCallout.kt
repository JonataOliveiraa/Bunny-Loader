package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix

@Composable
internal fun MdCallout(block: MdBlock.Callout, ctx: MdContext) {
    val (label, tint) = when (block.kind) {
        "tip", "dica" -> tr("Tip") to Color(0xFF5FB86A)
        "important", "importante" -> tr("Important") to Color(0xFFA77BE0)
        "warning", "aviso" -> tr("Warning") to Color(0xFFE8B23F)
        "caution", "cuidado", "danger", "perigo" -> tr("Caution") to Bl.Bad
        else -> tr("Note") to Color(0xFF6FA3E8)
    }
    Column(
        Modifier.fillMaxWidth().pixelPanel(fill = tint.mix(ctx.style.panel, 0.78f)).padding(10.dp),
    ) {
        PixelText(block.title.ifEmpty { label }, size = Ts.Item, color = tint.mix(Color.White, 0.35f),
            modifier = Modifier.padding(bottom = if (block.children.isEmpty()) 0.dp else 6.dp))
        MarkdownView(block.children, ctx)
    }
}
