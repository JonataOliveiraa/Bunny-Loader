package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, icon: Int? = null) {
    Box(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp)) {
        Row(
            Modifier.pixelPanel(fill = Bl.TitleFill)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) PixelIcon(icon, 20.dp, Modifier.padding(end = 8.dp))
            PixelText(text, size = Ts.Head, color = Bl.Text)
        }
    }
}
