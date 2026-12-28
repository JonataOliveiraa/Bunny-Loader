package dev.bunnyloader.ui.markdown

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun MdCodeBlock(block: MdBlock.Code) {
    Box(Modifier.fillMaxWidth().pixelPanel(fill = Bl.FrameFill, raised = false)) {
        Text(
            block.text,
            fontFamily = FontFamily.Monospace, fontSize = Ts.Small.sp, color = Bl.TextDim,
            softWrap = false,
            modifier = Modifier.horizontalScroll(rememberScrollState()).padding(10.dp),
        )
        if (block.lang.isNotEmpty()) {
            PixelText(block.lang, size = Ts.Tiny, color = Bl.TextMuted,
                modifier = Modifier.align(Alignment.TopEnd).padding(4.dp))
        }
    }
}
