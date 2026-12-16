package dev.bunnyloader.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import dev.bunnyloader.R

object Bl {
    val BackdropTop = Color(0xFF12152B)
    val BackdropBottom = Color(0xFF232A50)

    val Panel = Color(0xFF2B335A)

    val Button = Color(0xFF323471)
    val ButtonPressed = Color(0xFF717BD5)

    val Select = Color(0xFF32407D)

    val FrameBorder = Color(0xFF4E5275)
    val FrameFill = Color(0xFF1A1E39)

    val TitleFill = Color(0xFF4A5DAA)

    val PressedBorder = Color(0xFFEBE27F)
    val PressedText = Color(0xFFF9E141)

    val DragBorder = Color(0xFF74E65B)

    val Outline = Color(0xFF131625)
    val Night = Color(0xFF0D0F1A)

    val Ink = Color(0xFF000000)

    val GamePanel = Color(0xFF3F5297)

    val SlotGold = Color(0xFFE9B43A)
    val SlotGoldOutline = Color(0xFF3A2608)

    val Text = Color.White
    val TextDim = Color(0xFFD5DAF2)
    val TextFaint = Color(0xFFA6AED6)
    val TextMuted = Color(0xFF7C85B6)
    val Bad = Color(0xFFE0603F)
    val Good = Color(0xFF3F8F4E)

    val EnabledPanel = Color(0xFF2B5A3A)
    val DisabledPanel = Panel

    val NewPanel = Color(0xFF5A4A2B)
    val NewTitleFill = Color(0xFFA9822C)

    val Discord = Color(0xFF5865F2)
    val DiscordDeep = Color(0xFF3B44A8)
    val DiscordText = Color(0xFFE3E6FF)
}

private val BunnyFont = FontFamily(Font(R.font.bunny))

val PixelFont: FontFamily
    get() = if (UiLocalization.language == "vi") FontFamily.Default else BunnyFont

object Ts {
    val Tiny = 12
    val Small = 14
    val Body = 16
    val Item = 18
    val Head = 22
    val Big = 26
}
