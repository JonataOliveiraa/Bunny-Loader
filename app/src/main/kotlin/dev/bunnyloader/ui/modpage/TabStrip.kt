package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.markdown.MdStyle
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix

@Composable
internal fun TabStrip(
    titles: List<String>, selected: Int, style: MdStyle,
    modifier: Modifier = Modifier, onSelect: (Int) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = EdgePad).horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        titles.forEachIndexed { i, title ->
            val on = i == selected
            Box(
                Modifier.then(if (on) Modifier else Modifier.padding(top = 4.dp))
                    .pixelPanel(fill = if (on) style.panel else style.panel.mix(Bl.Night, 0.45f))
                    .drawBehind {
                        if (on) {
                            val b = 2.dp.toPx()
                            drawRect(style.accent, Offset(b, b), Size(size.width - 2 * b, 3.dp.toPx()))
                        }
                    }
                    .semantics {
                        role = Role.Tab
                        this.selected = on
                    }
                    .pixelClickable { onSelect(i) },
            ) {
                PixelText(title, size = if (on) Ts.Item else Ts.Body,
                    color = if (on) style.accent else Bl.TextFaint,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 8.dp))
            }
        }
    }
}
