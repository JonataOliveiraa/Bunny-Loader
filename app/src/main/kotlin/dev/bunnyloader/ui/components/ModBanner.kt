package dev.bunnyloader.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pictures.PictureFit
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pictures.rememberPackagePicture
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.framePanel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable
fun ModBanner(entry: Catalog.Entry, catalog: Catalog, modifier: Modifier = Modifier) {
    val media = LocalRemoteMedia.current(entry)
    val remote = media.remote
    val hasBanner = media.bannerAsset != null || (remote != null && Catalog.BANNERS.any { it in remote.files })
    if (remote != null && media.bannerAsset == null && hasBanner) {
        RequestMedia(entry.uid, remote.download.sha256, remote.bannerFile)
    }
    if (remote != null && !hasBanner && media.iconAsset == null) {
        RequestMedia(entry.uid, remote.download.sha256, remote.iconFile)
    }
    val revision = "${remote?.download?.sha256 ?: media.manifest.version}:${media.mediaRevision}"
    val own = rememberPackagePicture(catalog, media.bannerAsset, revision)
    val iconPath = media.iconAsset.takeIf { !hasBanner }
    val paused = LocalAnimationsPaused.current
    val blurred by produceState<IconAnimation?>(null, iconPath, revision) {
        value = iconPath?.let { path ->
            awaitListIdle(paused)
            withContext(MediaDispatcher) {
                val icon = if (path.endsWith(".gif", ignoreCase = true)) catalog.loadAnimation(path)?.frames?.firstOrNull()
                else catalog.loadIconBitmap(path)
                icon?.let { catalog.loadBlurredIcon(path, it) }?.let { IconAnimation(listOf(it), intArrayOf(0)) }
            }
        }
    }
    Box(modifier.framePanel().padding(2.dp).clipToBounds()) {
        val first = own?.frames?.first()
        val soft = blurred
        if ((own == null || first == null) && soft != null) {
            PictureFrames(soft, Modifier.fillMaxSize(), PictureFit.Crop, FilterQuality.Low)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        } else if (own == null || first == null) {
            if (!hasBanner && iconPath != null) Unit
            else PixelIcon(categoryIcon(entry.manifest.category), 64.dp, Modifier.align(Alignment.Center))
        } else if (first.width < first.height * 1.8f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.22f }) {
                PictureFrames(own, Modifier.fillMaxSize(), PictureFit.Crop)
            }
            PictureFrames(own, Modifier.fillMaxSize(), PictureFit.Fit)
        } else {
            PictureFrames(own, Modifier.fillMaxSize(), PictureFit.Crop)
        }
    }
}
