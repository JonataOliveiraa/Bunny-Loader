package dev.bunnyloader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
fun ModOrderButtons(name: String, canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit) {
    Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ModOrderArrow(tr("MoveUp", name), true, canUp, onUp)
        ModOrderArrow(tr("MoveDown", name), false, canDown, onDown)
    }
}

@Composable
private fun ModOrderArrow(description: String, up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(30.dp).pixelPanel(fill = Bl.Select, raised = enabled)
            .semantics { contentDescription = description }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(R.drawable.ic_seta_esq, 18.dp,
            Modifier.rotate(if (up) 90f else 270f), alpha = if (enabled) 1f else 0.3f)
    }
}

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
