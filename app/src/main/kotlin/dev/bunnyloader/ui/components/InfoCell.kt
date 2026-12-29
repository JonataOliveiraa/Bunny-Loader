package dev.bunnyloader.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 2.dp)) {
        PixelText(label, size = Ts.Tiny, color = Bl.TextMuted)
        PixelText(value, size = Ts.Small, color = Bl.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
