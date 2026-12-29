package dev.bunnyloader.ui.steam

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.steam.SteamBbCode
import dev.bunnyloader.steam.SteamPictures
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.InfoCell
import dev.bunnyloader.ui.markdown.Markdown
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.markdown.MdStyle
import dev.bunnyloader.ui.pictures.PictureViewer
import dev.bunnyloader.ui.pictures.ViewerImage
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.util.formatCount
import dev.bunnyloader.util.formatDate
import dev.bunnyloader.util.formatSize
import java.io.File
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
    val preview by produceState(shell.steam.previews.cached(item), item.id) {
        if (value == null) value = shell.steam.previews.load(item)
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
    val installed = remember(shell.library.packages, url) { shell.library.packages.any { e -> e.manifest.links.any { it.url == url } } }
    var viewing by remember { mutableStateOf<Pair<List<ViewerImage>, Int>?>(null) }
    var opening by remember { mutableStateOf<Job?>(null) }
    val openPicture = {
        if (opening?.isActive != true) opening = scope.launch {
            shell.steam.previews.file(item)?.let { viewing = listOf(ViewerImage(it, item.title)) to 0 }
        }
    }
    // null = still downloading; a picture that fails leaves the list
    var pictures by remember { mutableStateOf(emptyMap<String, SteamExtra?>()) }
    val pictureDir = File(LocalContext.current.cacheDir, "steam-pictures")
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
                SteamCover(item, preview, { banner }, shell.catalog, onBack, openPicture, openExtra)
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
                    DownloadResult(item.id, shell.downloads)
                    Row(Modifier.padding(top = 10.dp)) {
                        PixelButton(tr("SteamWorkshop"), { ctx.openUrl(url) }, fill = Bl.Select,
                            textColor = Bl.PressedText, fontSize = Ts.Small)
                    }
                }
            }
            SteamDescription(description, ctx, { listed }, shell.catalog, openExtra)
            Spacer(Modifier.height(20.dp))
        }
        PixelScrollbar(scroll, Modifier.fillMaxSize())
    }
    viewing?.let { (images, start) ->
        PictureViewer(images, start, shell.catalog, item.id) { viewing = null }
    }
}
