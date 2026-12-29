package dev.bunnyloader.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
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
import dev.bunnyloader.ui.theme.PixelFont
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun SearchField(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String = tr("SearchPlaceholder"), clearable: Boolean = true,
) {
    Box(modifier.fillMaxWidth().pixelPanel(fill = Bl.Select, raised = false)
        .padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty()) {
            PixelText(placeholder, size = Ts.Body, color = Bl.TextMuted)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = PixelFont, fontSize = Ts.Body.sp, color = Bl.Text,
                ),
                cursorBrush = SolidColor(Bl.PressedText),
                modifier = Modifier.weight(1f),
            )
            if (clearable && value.isNotEmpty()) {
                Box(Modifier.semantics { contentDescription = tr("ClearSearch") }
                    .pixelClickable { onChange("") }.padding(4.dp)) {
                    PixelIcon(R.drawable.ic_fechar, 18.dp)
                }
            }
        }
    }
}
