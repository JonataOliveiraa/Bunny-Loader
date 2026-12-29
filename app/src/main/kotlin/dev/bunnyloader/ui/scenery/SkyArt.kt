package dev.bunnyloader.ui.scenery

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlin.random.Random

internal class Star(val x: Float, val y: Float, val phase: Float)

internal class SkyArt {
    val stars = Random(11).let { r -> List(90) { Star(r.nextFloat(), r.nextFloat() * 0.55f, r.nextFloat() * 6.28f) } }
    val moon: ImageBitmap by lazy {
        val side = MOON_RADIUS * 2 + 1
        Bitmap.createBitmap(moonPixels(moonAge(System.currentTimeMillis())), side, side, Bitmap.Config.ARGB_8888)
            .asImageBitmap()
    }
}
