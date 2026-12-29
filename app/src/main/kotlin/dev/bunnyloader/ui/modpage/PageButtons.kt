package dev.bunnyloader.ui.modpage

import androidx.compose.ui.graphics.Color
import dev.bunnyloader.mods.PackTheme
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.ui.theme.parseHexColor

internal class PageButtons(
    val fill: Color,
    val text: Color,
    val pressed: Color,
    val toggle: Color,
    val link: Color,
    val linkText: Color?,
) {
    companion object {
        fun of(theme: PackTheme): PageButtons {
            val own = parseHexColor(theme.button)
            val text = parseHexColor(theme.buttonText)
            return PageButtons(
                fill = own ?: Bl.Button,
                text = text ?: Color.White,
                pressed = own?.mix(Bl.Night, 0.35f) ?: Bl.ButtonPressed,
                toggle = own?.mix(Bl.Night, 0.25f) ?: Bl.Select,
                link = own ?: Bl.Select,
                linkText = text,
            )
        }
    }
}
