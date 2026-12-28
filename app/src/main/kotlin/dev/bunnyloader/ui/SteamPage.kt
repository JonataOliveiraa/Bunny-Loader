package dev.bunnyloader.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.steam.SteamBbCode
import dev.bunnyloader.steam.SteamPictures
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.components.InfoCell
import dev.bunnyloader.ui.components.RoundIcon
import dev.bunnyloader.ui.markdown.Markdown
import dev.bunnyloader.ui.markdown.MarkdownView
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.markdown.MdStyle
import dev.bunnyloader.ui.pictures.PictureFit
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pictures.PictureViewer
import dev.bunnyloader.ui.pictures.ViewerImage
import dev.bunnyloader.ui.pictures.rememberPackagePicture
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.util.formatCount
import dev.bunnyloader.util.formatDate
import dev.bunnyloader.util.formatSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

/** Page of a Workshop pack before it is downloaded; mirrors [ModDetail]. */
@Composable
internal fun SteamDetail(item: SteamWorkshop.Listing, shell: Shell, onBack: () -> Unit) {
    key(item.id) { SteamDetailContent(item, shell, onBack) }
}

@Composable
private fun SteamDetailContent(item: SteamWorkshop.Listing, shell: Shell, onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val scroll = rememberScrollState()
    val preview by produceState(shell.steamPreview(item), item.id) {
        if (value == null) value = shell.loadSteamPreview(item)
    }
    val description by produceState(emptyList<MdBlock>(), item.description) {
        value = withContext(MediaDispatcher) { Markdown.parse(SteamBbCode.toMarkdown(item.description)) }
    }
    val ctx = remember(uriHandler) {
        MdContext(
            style = MdStyle(),
            image = { null },
            sprite = { _, _ -> null },
            openUrl = { url -> runCatching { uriHandler.openUri(url) } },
        )
    }
    val url = "https://steamcommunity.com/sharedfiles/filedetails/?id=${item.id}"
    val installed = remember(shell.packages, url) { shell.packages.any { e -> e.manifest.links.any { it.url == url } } }
    var viewing by remember { mutableStateOf<Pair<List<ViewerImage>, Int>?>(null) }
    var opening by remember { mutableStateOf<Job?>(null) }
    val openPicture = {
        if (opening?.isActive != true) opening = scope.launch {
            shell.steamPictureFile(item)?.let { viewing = listOf(ViewerImage(it, item.title)) to 0 }
        }
    }
    // null = still downloading; a picture that fails leaves the list
    var pictures by remember { mutableStateOf(emptyMap<String, SteamExtra?>()) }
    val pictureDir = java.io.File(LocalContext.current.cacheDir, "steam-pictures")
    LaunchedEffect(Unit) {
        val urls = withContext(Dispatchers.IO) { runCatching { SteamPictures.urls(item.id) }.getOrDefault(emptyList()) }
        pictures = urls.associateWith { null }
        val gate = Semaphore(2)
        for (url in urls) launch {
            val extra = gate.withPermit { withContext(Dispatchers.IO) { readablePicture(pictureDir, url) } }
            pictures = if (extra == null) pictures - url else pictures + (url to extra)
        }
    }
    // read only inside the pieces that change, so an arriving picture doesn't redo the page
    val banner by remember { derivedStateOf { pictures.values.firstOrNull()?.path } }
    val listed by remember { derivedStateOf { pictures.values.drop(1) } }
    val openExtra = { path: String ->
        val ready = pictures.values.mapNotNull { it?.path }
        viewing = ready.map { ViewerImage(it) } to ready.indexOf(path)
    }

    Box {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            Column(
                Modifier.padding(horizontal = EdgePad).padding(top = 10.dp, bottom = 12.dp)
                    .pixelPanel(fill = Bl.Panel, corner = PixelCorner.LARGE).padding(6.dp),
            ) {
                SteamCover(item, preview, { banner }, shell, onBack, openPicture, openExtra)
                Column(Modifier.fillMaxWidth().padding(start = 86.dp, top = 6.dp, end = 4.dp).heightIn(min = 26.dp)) {
                    PixelText(item.title, size = Ts.Big, color = Bl.Text)
                    if (item.author.isNotEmpty()) SteamAuthor(item.author)
                }
                Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)) {
                    if (installed || item.tags.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().padding(top = 12.dp).horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (installed) PixelTag(tr("Installed"), Bl.Good)
                            for (tag in item.tags) PixelTag(SteamTag.of(tag)?.let { tr(it.label) } ?: tag)
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 12.dp)
                            .pixelPanel(fill = Bl.Panel.mix(Bl.Night, 0.35f), raised = false)
                            .padding(horizontal = 8.dp, vertical = 8.dp),
                    ) {
                        if (item.updatedSeconds > 0) {
                            InfoCell(tr("Updated"), formatDate(isoDate(item.updatedSeconds)), Modifier.weight(1.4f))
                        }
                        InfoCell(tr("Size"), formatSize(item.fileSize), Modifier.weight(1f))
                        if (item.subscriptions > 0) {
                            InfoCell(tr("Downloads"), formatCount(item.subscriptions), Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    SteamDownloadButton(item, shell, wide = true)
                    DownloadResult(item.id, shell)
                    Row(Modifier.padding(top = 10.dp)) {
                        PixelButton(tr("SteamWorkshop"), { ctx.openUrl(url) }, fill = Bl.Select,
                            textColor = Bl.PressedText, fontSize = Ts.Small)
                    }
                }
            }
            SteamDescription(description, ctx, { listed }, shell, openExtra)
            Spacer(Modifier.height(20.dp))
        }
        PixelScrollbar(scroll, Modifier.fillMaxSize())
    }
    viewing?.let { (images, start) ->
        PictureViewer(images, start, shell.catalog, item.id) { viewing = null }
    }
}

@Composable
internal fun SteamDownloadButton(item: SteamWorkshop.Listing, shell: Shell, wide: Boolean) {
    val size = if (wide) Ts.Item else Ts.Small
    DownloadSlot(item.id, shell, wide = wide, size = size) {
        PixelButton(tr("SteamDownload"), { shell.downloadSteam(item) }, if (wide) Modifier.fillMaxWidth() else Modifier,
            icon = R.drawable.ic_start.takeIf { wide }, fontSize = size)
    }
}

private class SteamExtra(val path: String, val width: Int, val height: Int)

private fun readablePicture(dir: java.io.File, url: String): SteamExtra? {
    val file = runCatching { SteamPictures.file(dir, url) }.getOrNull() ?: return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth > 0 && bounds.outHeight > 0) return SteamExtra(file.path, bounds.outWidth, bounds.outHeight)
    file.delete()
    return null
}

// only small sprites stay sharp; the rest would get jagged edges
private fun pictureFilter(image: ImageBitmap) =
    if (maxOf(image.width, image.height) <= 256) FilterQuality.None else FilterQuality.Low

@Composable
private fun SteamDescription(
    description: List<MdBlock>, ctx: MdContext, listed: () -> List<SteamExtra?>, shell: Shell, onOpen: (String) -> Unit,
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
        if (hasPictures) SteamPictureList(listed, shell, onOpen)
    }
}

// in order and only growing at the end, so what is being read never jumps
@Composable
private fun SteamPictureList(listed: () -> List<SteamExtra?>, shell: Shell, onOpen: (String) -> Unit) {
    val all = listed()
    val ready = all.takeWhile { it != null }.filterNotNull()
    Column(
        Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        for (extra in ready) key(extra.path) { SteamPicture(extra, shell, onOpen) }
        if (ready.size < all.size) Spacer(Modifier.fillMaxWidth().height(150.dp).framePanel())
    }
}

@Composable
private fun SteamPicture(extra: SteamExtra, shell: Shell, onOpen: (String) -> Unit) {
    val screen = LocalView.current
    var near by remember { mutableStateOf(false) } // decode only what is about to show
    val picture = rememberPackagePicture(shell.catalog, extra.path.takeIf { near })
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

@Composable
private fun SteamCover(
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
private fun SteamAuthor(name: String) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(22.dp).framePanel(fill = Bl.TitleFill.mix(Bl.Night, 0.5f)), contentAlignment = Alignment.Center) {
            PixelText(name.take(1).uppercase(), size = Ts.Tiny)
        }
        PixelText(tr("ByAuthor", name), size = Ts.Small, color = Bl.TextFaint, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 6.dp))
    }
}

private fun isoDate(seconds: Long): String =
    java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.ROOT).format(java.util.Date(seconds * 1000))
