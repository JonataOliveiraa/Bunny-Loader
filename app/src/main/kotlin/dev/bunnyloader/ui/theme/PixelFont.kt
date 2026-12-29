package dev.bunnyloader.ui.theme

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import dev.bunnyloader.R
import dev.bunnyloader.localization.UiLocalization

private val BunnyFont = FontFamily(Font(R.font.bunny))

val PixelFont: FontFamily
    get() = if (UiLocalization.language == "vi") FontFamily.Default else BunnyFont
