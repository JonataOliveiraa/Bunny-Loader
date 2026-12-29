package dev.bunnyloader.ui.steam

import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import dev.bunnyloader.steam.SteamPictures
import java.io.File

internal class SteamExtra(val path: String, val width: Int, val height: Int)

internal fun readablePicture(dir: File, url: String): SteamExtra? {
    val file = runCatching { SteamPictures.file(dir, url) }.getOrNull() ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth > 0 && bounds.outHeight > 0) return SteamExtra(file.path, bounds.outWidth, bounds.outHeight)
    file.delete()
    return null
}

// only small sprites stay sharp; the rest would get jagged edges
internal fun pictureFilter(image: ImageBitmap) =
    if (maxOf(image.width, image.height) <= 256) FilterQuality.None else FilterQuality.Low
