package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import dev.bunnyloader.ui.theme.Bl

@Composable
fun PixelCard(
    modifier: Modifier = Modifier,
    fill: Color = Bl.Panel,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val base = modifier.pixelPanel(fill = fill, corner = PixelCorner.LARGE)
    Box(if (onClick != null) base.pixelClickable(PixelCorner.LARGE, onClick) else base, content = content)
}
