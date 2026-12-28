package dev.bunnyloader.ui.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun <T> SortButton(sort: T, options: List<T>, label: @Composable (T) -> String, onSort: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(0) }
    Box {
        Row(
            Modifier.onSizeChanged { height = it.height }
                .pixelPanel(fill = if (open) Bl.TitleFill else Bl.Select, raised = !open)
                .pixelClickable { open = !open }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PixelText(tr("SortLabel"), size = Ts.Small, color = Bl.TextFaint)
            PixelText(label(sort), size = Ts.Small, color = Bl.PressedText)
            PixelIcon(R.drawable.ic_seta_dir, 14.dp, Modifier.rotate(if (open) -90f else 90f))
        }
        if (open) {
            Popup(
                alignment = Alignment.TopEnd,
                offset = IntOffset(0, height + 4),
                onDismissRequest = { open = false },
                properties = PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier.width(IntrinsicSize.Max)
                        .pixelPanel(corner = PixelCorner.LARGE).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (option in options) {
                        val on = option == sort
                        Box(
                            Modifier.fillMaxWidth()
                                .then(if (on) Modifier.pixelPanel(fill = Bl.TitleFill) else Modifier)
                                .pixelClickable { onSort(option); open = false }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            PixelText(label(option), size = Ts.Body, color = if (on) Bl.PressedText else Bl.Text)
                        }
                    }
                }
            }
        }
    }
}
