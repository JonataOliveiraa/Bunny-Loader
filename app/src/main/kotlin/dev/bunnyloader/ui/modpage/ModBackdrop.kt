package dev.bunnyloader.ui.modpage

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.LocalRemoteMedia
import dev.bunnyloader.ui.pictures.PictureFit
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pictures.rememberPackagePicture
import dev.bunnyloader.ui.theme.parseHexColor

@Composable
fun ModBackdrop(entry: Catalog.Entry, catalog: Catalog, modifier: Modifier = Modifier) {
    val theme = entry.manifest.theme
    val source = theme.background.trim()
    if (source.isEmpty()) return
    val color = parseHexColor(source)
    val media = LocalRemoteMedia.current(entry)
    val path = if (color == null) catalog.resolve(media, source) else null
    val picture = rememberPackagePicture(catalog, path,
        "${media.remote?.download?.sha256 ?: media.manifest.version}:${media.mediaRevision}")
    if (color == null && picture == null) return
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(350), label = "backdrop")
    val density = LocalDensity.current
    Box(modifier.graphicsLayer { this.alpha = alpha }) {
        if (color != null) {
            Box(Modifier.fillMaxSize().background(color))
        } else if (picture != null) {
            val fit = if (theme.backgroundMode.equals("tile", ignoreCase = true)) {
                PictureFit.Tile(with(density) { theme.tileScale.dp.toPx() })
            } else {
                PictureFit.Crop
            }
            PictureFrames(picture, Modifier.fillMaxSize(), fit)
        }
        if (theme.dim > 0f) Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = theme.dim)))
    }
}
