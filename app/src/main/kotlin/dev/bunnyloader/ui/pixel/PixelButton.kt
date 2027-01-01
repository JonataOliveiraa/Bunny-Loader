package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.PixelFont
import dev.bunnyloader.ui.theme.Ts

@Composable
fun PixelButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Bl.Button,
    textColor: Color = Color.White,
    icon: Int? = null,
    fontSize: Int = Ts.Item,
    pressedFill: Color = Bl.ButtonPressed,
    padX: Dp = 18.dp,
    padY: Dp = 10.dp,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    Box(
        modifier
            .pixelPanel(
                fill = if (pressed) pressedFill else fill,
                raised = !pressed,
                outline = if (pressed) Bl.PressedBorder else Bl.Outline,
            )
            .clickable(interaction, indication = null, onClick = onClick)
            .padding(horizontal = padX, vertical = padY),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                PixelIcon(icon, 18.dp, Modifier.padding(end = 8.dp))
            }
            Text(
                remember(text) { TerrariaTags.annotated(text) },
                fontFamily = PixelFont,
                fontSize = fontSize.sp,
                fontWeight = FontWeight.Normal,
                color = textColor,
            )
        }
    }
}
