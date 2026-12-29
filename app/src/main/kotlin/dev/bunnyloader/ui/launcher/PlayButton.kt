package dev.bunnyloader.ui.launcher

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.pixelDisk
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.mix

@Composable
internal fun PlayButton(onStart: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val fill = if (pressed) Bl.ButtonPressed else Bl.TitleFill
    val disk = remember(fill, pressed) {
        pixelDisk(
            43, outline = if (pressed) Bl.PressedBorder else Bl.Outline, fill = fill,
            light = fill.mix(Color.White, 0.3f), dark = fill.mix(Bl.Night, 0.45f),
        )
    }
    Box(
        modifier.size(86.dp)
            .clip(CircleShape)
            .clickable(interaction, indication = null, onClick = onStart),
        contentAlignment = Alignment.Center,
    ) {
        Image(disk, tr("Play"), Modifier.size(86.dp),
            filterQuality = FilterQuality.None)
        PixelIcon(R.drawable.ic_start, 44.dp, Modifier.offset(x = 3.dp, y = if (pressed) 3.dp else 1.dp))
    }
}
