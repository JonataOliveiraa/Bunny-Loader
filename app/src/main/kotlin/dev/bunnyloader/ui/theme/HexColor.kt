package dev.bunnyloader.ui.theme

import androidx.compose.ui.graphics.Color

fun parseHexColor(s: String?): Color? {
    val hex = s?.trim()?.removePrefix("#") ?: return null
    val v = hex.toLongOrNull(16) ?: return null
    return when (hex.length) {
        3 -> {
            val r = (v shr 8) and 0xF; val g = (v shr 4) and 0xF; val b = v and 0xF
            Color(0xFF000000 or (r * 17 shl 16) or (g * 17 shl 8) or (b * 17))
        }
        6 -> Color(0xFF000000 or v)
        8 -> Color(v)
        else -> null
    }
}
