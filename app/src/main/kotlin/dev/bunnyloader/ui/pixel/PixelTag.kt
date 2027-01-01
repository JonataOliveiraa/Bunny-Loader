package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.PixelFont
import dev.bunnyloader.ui.theme.Ts

@Composable
fun PixelTag(text: String, fill: Color = Bl.TitleFill, modifier: Modifier = Modifier) {
    Box(
        modifier
            .pixelPanel(fill = fill)
            .padding(horizontal = 8.dp, vertical = 3.dp),
    ) {
        Text(remember(text) { TerrariaTags.annotated(text) }, fontFamily = PixelFont, fontSize = Ts.Small.sp, color = Color.White)
    }
}
