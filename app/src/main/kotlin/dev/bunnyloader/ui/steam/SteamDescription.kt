package dev.bunnyloader.ui.steam

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.markdown.MarkdownView
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.pictures.PictureFit
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pictures.rememberPackagePicture
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad

@Composable
internal fun SteamDescription(
    description: List<MdBlock>, ctx: MdContext, listed: () -> List<SteamExtra?>, catalog: Catalog, onOpen: (String) -> Unit,
) {
    val hasPictures by remember { derivedStateOf { listed().isNotEmpty() } }
    if (description.isEmpty() && !hasPictures) return
    Column(
        Modifier.padding(horizontal = EdgePad)
            .pixelPanel(fill = Bl.Panel, corner = PixelCorner.LARGE).padding(12.dp).fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (description.isNotEmpty()) {
            Column(Modifier.fillMaxWidth()) { MarkdownView(description, ctx, progressive = true) }
        }
        if (hasPictures) SteamPictureList(listed, catalog, onOpen)
    }
}

// in order and only growing at the end, so what is being read never jumps
@Composable
private fun SteamPictureList(listed: () -> List<SteamExtra?>, catalog: Catalog, onOpen: (String) -> Unit) {
    val all = listed()
    val ready = all.takeWhile { it != null }.filterNotNull()
    Column(
        Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (extra in ready) key(extra.path) { SteamPicture(extra, catalog, onOpen) }
        if (ready.size < all.size) Spacer(Modifier.fillMaxWidth().height(150.dp).framePanel())
    }
}

@Composable
private fun SteamPicture(extra: SteamExtra, catalog: Catalog, onOpen: (String) -> Unit) {
    val screen = LocalView.current
    var near by remember { mutableStateOf(false) } // decode only what is about to show
    val picture = rememberPackagePicture(catalog, extra.path.takeIf { near })
    val box = Modifier.widthIn(max = (extra.width * 3).dp).fillMaxWidth()
        .aspectRatio((extra.width.toFloat() / extra.height).coerceIn(0.75f, 4f))
        .onGloballyPositioned { if (!near && it.positionInWindow().y < screen.height * 1.5f) near = true }
        .framePanel()
    if (picture == null) Spacer(box)
    else PictureFrames(
        picture, box.pixelClickable { onOpen(extra.path) }.padding(2.dp),
        PictureFit.Fit, pictureFilter(picture.frames.first()),
    )
}
