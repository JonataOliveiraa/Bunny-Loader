package dev.bunnyloader.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pictures.PictureFit
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.framePanel
import kotlinx.coroutines.withContext

@Composable
fun ModIcon(entry: Catalog.Entry, catalog: Catalog, size: Dp) {
    val media = LocalRemoteMedia.current(entry)
    val remote = media.remote
    if (remote != null && media.iconAsset == null) {
        RequestMedia(entry.uid, remote.download.sha256, remote.iconFile)
    }
    val path = media.iconAsset
    val animated = path != null && path.endsWith(".gif", ignoreCase = true)
    val revision = "${remote?.download?.sha256 ?: entry.manifest.version}:${media.mediaRevision}"
    val gif = if (animated) rememberIconAnimation(catalog, path!!, revision) else null
    if (animated && gif?.done == true && gif.animation == null && remote != null && Catalog.ICON in remote.files) {
        RequestMedia(entry.uid, remote.download.sha256, Catalog.ICON)
    }
    val paused = LocalAnimationsPaused.current
    val still = when {
        path == null || animated && gif?.done != true || gif?.animation != null -> null
        else -> {
            val cached = if (animated) null else catalog.cachedIconBitmap(path)
            cached ?: produceState<ImageBitmap?>(null, path, revision) {
                awaitListIdle(paused)
                value = withContext(MediaDispatcher) {
                    if (animated) catalog.loadIconBitmap(path.dropLast(4) + ".png") ?: catalog.loadIconBitmap(path)
                    else catalog.loadIconBitmap(path)
                }
            }.value
        }
    }
    Box(Modifier.size(size).framePanel().padding(2.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        when {
            gif?.animation != null -> PictureFrames(gif.animation, Modifier.fillMaxSize(), PictureFit.Crop)
            still != null -> Image(still, null, filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            animated && gif?.done != true -> Unit
            else -> PixelIcon(categoryIcon(entry.manifest.category), size - 8.dp)
        }
    }
}

private class IconLoad(val animation: IconAnimation?, val done: Boolean)

@Composable
private fun rememberIconAnimation(catalog: Catalog, path: String, version: String): IconLoad {
    val paused = LocalAnimationsPaused.current
    val load by produceState(IconLoad(null, false), path, version) {
        value = IconLoad(null, false)
        awaitListIdle(paused)
        value = IconLoad(withContext(MediaDispatcher) { catalog.loadAnimation(path) }, true)
    }
    return load
}
