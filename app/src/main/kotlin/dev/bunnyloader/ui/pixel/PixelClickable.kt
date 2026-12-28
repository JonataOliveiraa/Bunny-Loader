package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier

fun Modifier.pixelClickable(onClick: () -> Unit): Modifier = pixelClickable(PixelCorner.SMALL, onClick)

fun Modifier.pixelClickable(corner: PixelCorner, onClick: () -> Unit): Modifier =
    clickable(interactionSource = null, indication = PressBorder.of(corner), onClick = onClick)
