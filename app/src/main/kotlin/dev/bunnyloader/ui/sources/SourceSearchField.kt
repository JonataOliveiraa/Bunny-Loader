package dev.bunnyloader.ui.sources

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun SourceSearchField(value: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().pixelPanel(fill = Bl.Select, raised = false).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PixelIcon(R.drawable.ic_lupa, 18.dp, Modifier.padding(end = 6.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) PixelText(tr("SearchProjects"), size = Ts.Tiny, color = Bl.TextMuted)
            BasicTextField(value, onChange, singleLine = true,
                textStyle = TextStyle(color = Bl.Text, fontSize = Ts.Small.sp), cursorBrush = SolidColor(Bl.PressedText),
                modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) PixelText("×", size = Ts.Body,
            modifier = Modifier.semantics { contentDescription = tr("ClearSearch") }.pixelClickable { onChange("") }.padding(5.dp))
    }
}
