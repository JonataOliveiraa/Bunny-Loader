package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

private const val FIRST_BLOCKS = 4
private const val BLOCKS_PER_FRAME = 2
internal val LocalMdCenter = compositionLocalOf { false }

@Composable
fun MarkdownView(blocks: List<MdBlock>, ctx: MdContext, modifier: Modifier = Modifier, progressive: Boolean = false) {
    val shown = if (progressive) rememberShownBlocks(blocks) else blocks.size
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        var i = 0
        while (i < shown) {
            val b = blocks[i]
            val next = blocks.getOrNull(i + 1)
            if (b is MdBlock.Image && b.attrs.float != null && next != null) {
                FloatingImage(b, next, ctx)
                i += 2
            } else {
                MdBlockView(b, ctx)
                i++
            }
        }
    }
}

@Composable
private fun rememberShownBlocks(blocks: List<MdBlock>): Int {
    var shown by remember(blocks) { mutableIntStateOf(minOf(blocks.size, FIRST_BLOCKS)) }
    LaunchedEffect(blocks) {
        while (shown < blocks.size) {
            withFrameNanos { }
            shown = minOf(blocks.size, shown + BLOCKS_PER_FRAME)
        }
    }
    return shown
}
