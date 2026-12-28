package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun Setting(title: String, help: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.padding(12.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            PixelText(title, size = Ts.Item)
            PixelText(help, size = Ts.Small, color = Bl.TextFaint)
        }
        SwitchSprite(on, { onChange(!on) })
    }
}
