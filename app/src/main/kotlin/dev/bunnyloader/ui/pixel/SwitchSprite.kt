package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R

@Composable
fun SwitchSprite(on: Boolean, onToggle: () -> Unit) {
    val sheet = pixelImage(R.drawable.ic_switch)
    Box(Modifier.pixelClickable(onToggle).padding(4.dp)) {
        SpriteFrame(R.drawable.ic_switch, sheet.width, sheet.height / 2, if (on) 1 else 0, 52.dp)
    }
}
