package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix

@Composable
fun MdBlockView(block: MdBlock, ctx: MdContext) {
    val st = ctx.style
    when (block) {
        is MdBlock.Heading -> {
            val size = when (block.level) { 1 -> Ts.Big; 2 -> Ts.Head; 3 -> Ts.Item; else -> Ts.Body }
            Column(Modifier.fillMaxWidth().padding(top = if (block.level <= 2) 6.dp else 2.dp)) {
                MdText(block.text, ctx, size = size, color = st.heading)
                if (block.level <= 2) {
                    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(2.dp)
                        .pixelPanel(fill = st.accent.copy(alpha = if (block.level == 1) 0.9f else 0.45f),
                            outline = Color.Transparent))
                }
            }
        }
        is MdBlock.Paragraph -> MdText(block.text, ctx)
        is MdBlock.Code -> MdCodeBlock(block)
        is MdBlock.Rule -> Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(2.dp)
            .framePanel(border = Bl.FrameBorder, fill = Bl.FrameBorder))
        is MdBlock.Image -> MdImage(block, ctx)
        is MdBlock.Quote -> Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min)) {
            Box(Modifier.width(4.dp).fillMaxHeight().framePanel(border = st.accent.mix(Bl.Night, 0.4f),
                fill = st.accent.mix(Bl.Night, 0.4f)))
            MarkdownView(block.children, ctx.copyStyle(st.copy(text = st.text.mix(Bl.TextMuted, 0.35f))),
                Modifier.padding(start = 10.dp).weight(1f))
        }
        is MdBlock.Callout -> MdCallout(block, ctx)
        is MdBlock.ListBlock -> MdList(block, ctx)
        is MdBlock.Table -> MdTable(block, ctx)
        is MdBlock.Container -> when (block.kind) {
            "center", "centro" -> CompositionLocalProvider(LocalMdCenter provides true) {
                MarkdownView(block.children, ctx, Modifier.fillMaxWidth())
            }
            "spoiler", "details", "detalhes" -> MdSpoiler(block, ctx)
            "group", "grupo" -> MarkdownView(block.children, ctx, Modifier.fillMaxWidth())
            else -> Column(
                Modifier.fillMaxWidth().pixelPanel(fill = st.panel.mix(Bl.Night, 0.3f), raised = false)
                    .padding(10.dp),
            ) {
                if (block.title.isNotEmpty()) {
                    MdText(block.title, ctx, size = Ts.Item, color = st.heading,
                        modifier = Modifier.padding(bottom = 6.dp))
                }
                MarkdownView(block.children, ctx)
            }
        }
    }
}

private fun MdContext.copyStyle(style: MdStyle) = MdContext(style, image, sprite, openUrl)
