package dev.bunnyloader.ui.markdown

import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import dev.bunnyloader.ui.theme.Bl

data class MdStyle(
    val text: Color = Bl.TextDim,
    val heading: Color = Bl.Text,
    val accent: Color = Bl.PressedText,
    val panel: Color = Bl.Panel,
)
