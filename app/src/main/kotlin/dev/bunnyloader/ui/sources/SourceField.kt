package dev.bunnyloader.ui.sources

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun SourceField(label: String, value: String, onChange: (String) -> Unit) {
    PixelText(label, size = Ts.Small, color = Bl.TextFaint)
    BasicTextField(value, onChange, singleLine = true,
        textStyle = TextStyle(color = Bl.Text, fontSize = Ts.Body.sp), cursorBrush = SolidColor(Bl.PressedText),
        modifier = Modifier.fillMaxWidth().pixelPanel(fill = Bl.FrameFill, raised = false).padding(10.dp))
}
