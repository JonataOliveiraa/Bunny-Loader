package dev.bunnyloader.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
fun PackTypeTabs(
    selected: PackType,
    counts: Map<PackType, Int>,
    onSelect: (PackType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (type in PackType.entries) {
            val on = type == selected
            Box(
                Modifier.weight(1f)
                    .pixelPanel(fill = if (on) Bl.TitleFill else Bl.Select, raised = on)
                    .pixelClickable { onSelect(type) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                PixelText("${tr(type.label)} ${counts[type] ?: 0}", size = Ts.Small,
                    color = if (on) Bl.PressedText else Bl.TextDim, maxLines = 1)
            }
        }
    }
}
