package dev.bunnyloader.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable

@Composable
internal fun RoundIcon(res: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).framePanel().pixelClickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(res, 20.dp)
    }
}
