package dev.bunnyloader.ui.pictures

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import dev.bunnyloader.R
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import kotlin.math.max
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PictureViewer(
    images: List<ViewerImage>,
    start: Int,
    catalog: Catalog,
    version: String,
    onDismiss: () -> Unit,
) {
    if (images.isEmpty()) return
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        val pager = rememberPagerState(start.coerceIn(0, images.lastIndex)) { images.size }
        val scope = rememberCoroutineScope()
        var zoomed by remember { mutableStateOf(false) }
        LaunchedEffect(pager.currentPage) { zoomed = false }

        Column(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.94f)).safeDrawingPadding()) {
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val current = images[pager.currentPage]
                PixelText(
                    if (current.label.isNotBlank()) current.label
                    else "${pager.currentPage + 1} / ${images.size}",
                    size = Ts.Item, color = Bl.Text,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                Box(
                    Modifier.size(42.dp).framePanel().pixelClickable(onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    PixelIcon(R.drawable.ic_fechar, 22.dp)
                }
            }
            HorizontalPager(
                pager, Modifier.weight(1f).fillMaxWidth(), pageSpacing = 16.dp,
                userScrollEnabled = !zoomed,
                key = { images[it].path },
            ) { page ->
                ZoomablePicture(
                    catalog, images[page].path, version,
                    active = page == pager.currentPage,
                    onZoomChange = { if (page == pager.currentPage) zoomed = it },
                    onTapOutside = onDismiss,
                )
            }
            if (images.size > 1) {
                ViewerStrip(images, pager.currentPage, catalog, version) { index ->
                    scope.launch { pager.animateScrollToPage(index) }
                }
            }
        }
    }
}

@Composable
private fun ViewerStrip(
    images: List<ViewerImage>,
    current: Int,
    catalog: Catalog,
    version: String,
    onSelect: (Int) -> Unit,
) {
    val list = rememberLazyListState()
    LaunchedEffect(current) {
        val visible = list.layoutInfo.visibleItemsInfo
        if (visible.none { it.index == current && it.offset >= 0 &&
                it.offset + it.size <= list.layoutInfo.viewportEndOffset }) {
            list.animateScrollToItem(max(0, current - 1))
        }
    }
    LazyRow(
        Modifier.fillMaxWidth().height(72.dp),
        state = list,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
    ) {
        itemsIndexed(images, key = { _, it -> it.path }) { index, image ->
            val picture = rememberPackagePicture(catalog, image.path, version)
            val on = index == current
            Box(
                Modifier.size(60.dp)
                    .framePanel(border = if (on) Bl.PressedBorder else Bl.FrameBorder)
                    .pixelClickable { onSelect(index) }
                    .padding(2.dp)
                    .clipToBounds()
                    .graphicsLayer { alpha = if (on) 1f else 0.6f },
            ) {
                if (picture != null) PictureFrames(picture, Modifier.fillMaxSize(), PictureFit.Crop, whole = false)
            }
        }
    }
}

@Composable
internal fun rememberViewerPicture(catalog: Catalog, path: String, version: String): IconAnimation? {
    val picture by produceState<IconAnimation?>(null, catalog, path, version) {
        value = null
        value = withContext(MediaDispatcher) { catalog.loadViewerPicture(path) }
    }
    return picture
}
