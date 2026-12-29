package dev.bunnyloader.ui.pixel

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.toArgb
import dev.bunnyloader.ui.theme.mix
import kotlin.math.sqrt

fun pixelDisk(diameter: Int, outline: Color, fill: Color, light: Color, dark: Color): ImageBitmap {
    val bitmap = Bitmap.createBitmap(diameter, diameter, Bitmap.Config.ARGB_8888)
    val r = diameter / 2f
    val colors = intArrayOf(outline.toArgb(), light.toArgb(), dark.toArgb(), fill.toArgb(),
        fill.mix(Color.White, 0.22f).toArgb())
    for (y in 0 until diameter) for (x in 0 until diameter) {
        val dx = x + 0.5f - r
        val dy = y + 0.5f - r
        val d = sqrt(dx * dx + dy * dy)
        val c = when {
            d > r -> 0
            d > r - 1.2f -> colors[0]
            d > r - 2.4f -> if (dx + dy < 0) colors[1] else colors[2]
            d > r - 4.6f && d < r - 3.4f && dy < -r * 0.45f && dx < 0 -> colors[4]
            else -> colors[3]
        }
        bitmap.setPixel(x, y, c)
    }
    return bitmap.asImageBitmap()
}
