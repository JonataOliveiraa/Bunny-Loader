package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun Field(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        PixelText(label, size = Ts.Small, color = Bl.TextFaint)
        PixelText(value, size = Ts.Body, color = Bl.Text)
    }
}
