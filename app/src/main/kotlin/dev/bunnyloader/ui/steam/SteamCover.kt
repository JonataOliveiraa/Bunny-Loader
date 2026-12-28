package dev.bunnyloader.ui.steam

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.components.RoundIcon
import dev.bunnyloader.ui.pictures.PictureFit
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pictures.rememberPackagePicture
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.withContext

@Composable
internal fun SteamCover(
    item: SteamWorkshop.Listing, preview: ImageBitmap?, bannerOf: () -> String?, shell: Shell, onBack: () -> Unit,
    onOpenPicture: () -> Unit, onOpenBanner: (String) -> Unit,
) {
    val bannerPath = bannerOf()
    val banner = rememberPackagePicture(shell.catalog, bannerPath)
    val blurred by produceState<ImageBitmap?>(null, preview) {
        value = preview?.let { withContext(MediaDispatcher) { shell.catalog.loadBlurredIcon("steam:${item.id}", it) } }
    }
    val open = if (preview != null) Modifier.pixelClickable(onOpenPicture) else Modifier
    Box(Modifier.fillMaxWidth()) {
        val openCover = if (banner != null && bannerPath != null) Modifier.pixelClickable { onOpenBanner(bannerPath) } else open
        Box(Modifier.fillMaxWidth().height(170.dp).then(openCover).framePanel().padding(2.dp).clipToBounds()) {
            if (banner != null) {
                PictureFrames(banner, Modifier.fillMaxSize(), PictureFit.Crop, pictureFilter(banner.frames.first()))
            } else blurred?.let {
                Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, filterQuality = FilterQuality.Low)
                Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
            }
        }
        Box(Modifier.padding(8.dp)) { RoundIcon(R.drawable.ic_seta_esq, onBack) }
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = 8.dp, y = 26.dp).size(68.dp).then(open)
                .framePanel().padding(2.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (preview != null) Image(preview, item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else PixelText("Steam", size = Ts.Small, color = Bl.TextFaint)
        }
    }
}

@Composable
internal fun SteamAuthor(name: String) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).framePanel(fill = Bl.TitleFill.mix(Bl.Night, 0.5f)), contentAlignment = Alignment.Center) {
            PixelText(name.take(1).uppercase(), size = Ts.Tiny)
        }
        PixelText(tr("ByAuthor", name), size = Ts.Small, color = Bl.TextFaint, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
    }
}

internal fun isoDate(seconds: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date(seconds * 1000))
