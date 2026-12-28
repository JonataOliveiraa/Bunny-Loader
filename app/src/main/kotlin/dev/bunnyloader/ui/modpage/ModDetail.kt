package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.LocalRemoteMedia
import dev.bunnyloader.ui.markdown.MarkdownView
import dev.bunnyloader.ui.markdown.MdBlock
import dev.bunnyloader.ui.markdown.MdContext
import dev.bunnyloader.ui.markdown.MdStyle
import dev.bunnyloader.ui.pictures.PictureViewer
import dev.bunnyloader.ui.pictures.ViewerImage
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.parseHexColor
import kotlin.math.roundToInt

@Composable
fun ModDetail(entry: Catalog.Entry, shell: Shell, onBack: () -> Unit) {
    key(entry.uid) { ModDetailContent(entry, shell, onBack) }
}

@Composable
private fun ModDetailContent(entry: Catalog.Entry, shell: Shell, onBack: () -> Unit) {
    val catalog = shell.catalog
    entry.remote?.let { LaunchedEffect(entry.uid) { shell.online.requestPage(entry.uid) } }
    val m = entry.manifest
    val uriHandler = LocalUriHandler.current
    val style = remember(m.theme) {
        MdStyle(
            text = parseHexColor(m.theme.text) ?: Bl.TextDim,
            heading = parseHexColor(m.theme.heading) ?: Bl.Text,
            accent = parseHexColor(m.theme.accent) ?: Bl.PressedText,
            panel = parseHexColor(m.theme.panel) ?: Bl.Panel,
        )
    }
    val buttons = remember(m.theme) { PageButtons.of(m.theme) }
    val ctx = remember(entry, style, catalog, uriHandler) {
        MdContext(
            style = style,
            image = { rel -> catalog.resolve(entry, rel)?.let(catalog::loadPicture) },
            sprite = { kind, id ->
                catalog.loadBitmap("sprites/${if (kind == 'b') "buff" else "item"}/$id.png")
            },
            openUrl = { url -> runCatching { uriHandler.openUri(url) } },
        )
    }
    val pageSet = rememberPages(entry, catalog)
    val loading = pageSet == null || (pageSet.texts.waiting && entry.uid !in shell.online.failures)
    val media = LocalRemoteMedia.current(entry)
    // nothing to say: no tab and no box
    val pages = remember(pageSet, media) {
        val all = pageSet?.pages.orEmpty()
        val described = all.filterNot { it is Page.Description && it.blocks.isEmpty() && media.previews.isEmpty() }
        val soloCredit = m.credits.singleOrNull()?.let { it.role.isBlank() && it.link.isBlank() } == true
        // the header already names that author
        if (described.size < all.size && soloCredit) described.filterNot { it is Page.Credits } else described
    }
    val mediaVersion = "${media.remote?.download?.sha256 ?: media.manifest.version}:${media.mediaRevision}"
    val gallery = remember(media, UiLocalization.language) {
        buildList {
            media.iconAsset?.let { add(ViewerImage(it, tr("Icon"))) }
            media.bannerAsset?.let { add(ViewerImage(it, tr("Banner"))) }
            media.previews.forEach { add(ViewerImage(it)) }
        }
    }
    var viewing by remember { mutableStateOf<Int?>(null) }
    fun open(path: String?) {
        val index = gallery.indexOfFirst { it.path == path }
        if (index >= 0) viewing = index
    }
    var tab by rememberSaveable(entry.uid) { mutableStateOf(0) }
    val selected = tab.coerceIn(0, pages.lastIndex.coerceAtLeast(0))
    val scroll = rememberScrollState()
    var previousTab by remember { mutableIntStateOf(selected) }
    var tabsTop by remember { mutableIntStateOf(0) }
    LaunchedEffect(selected) {
        if (selected != previousTab) scroll.scrollTo(tabsTop)
        previousTab = selected
    }

    Box {
        Column(Modifier.fillMaxSize().verticalScroll(scroll)) {
            ModHeader(entry, shell, ctx, buttons, onBack, onOpenPicture = ::open)

            val tabs = !loading && (pages.size > 1 || pages.singleOrNull().let { it != null && it !is Page.Description })
            if (tabs) {
                TabStrip(pages.map { it.title }, selected, style,
                    Modifier.onGloballyPositioned { tabsTop = it.positionInParent().y.roundToInt() },
                ) { tab = it }
            }
            val page = pages.getOrNull(selected)
            if (loading || page != null) Column(
                Modifier.padding(horizontal = EdgePad)
                    .padding(top = if (tabs) 0.dp else 10.dp)
                    .pixelPanel(fill = style.panel, corner = PixelCorner.LARGE).padding(12.dp)
                    .fillMaxWidth(),
            ) {
                if (loading) {
                    PageLoading()
                } else key(selected) {
                    when (page) {
                        is Page.Description -> {
                            MarkdownView(page.blocks, ctx, progressive = true)
                            Previews(media.previews, catalog, mediaVersion, onOpen = ::open)
                        }
                        is Page.Changelog -> ChangelogView(page.blocks, m.version, ctx)
                        is Page.License -> LicenseView(m.license, page.blocks, ctx)
                        is Page.Credits -> CreditsView(entry, catalog, ctx)
                        is Page.Custom -> MarkdownView(page.blocks, ctx, progressive = true)
                        null -> Unit
                    }
                }
            }
            PixelText(entry.uid, size = Ts.Tiny, color = Bl.TextMuted,
                modifier = Modifier.padding(horizontal = EdgePad + 4.dp, vertical = 10.dp))
            Spacer(Modifier.height(10.dp))
        }
        PixelScrollbar(scroll, Modifier.fillMaxSize())
    }
    viewing?.let { start ->
        PictureViewer(gallery, start, catalog, mediaVersion) { viewing = null }
    }
}

@Composable
private fun LicenseView(name: String, blocks: List<MdBlock>, ctx: MdContext) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (name.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                PixelText(tr("License"), size = Ts.Body, color = Bl.TextFaint,
                    modifier = Modifier.padding(end = 10.dp))
                PixelTag(name, Bl.TitleFill)
            }
        }
        if (blocks.isEmpty()) {
            PixelText(tr("PackageMissingLicense"),
                size = Ts.Small, color = Bl.TextMuted)
        } else {
            MarkdownView(blocks, ctx, progressive = true)
        }
    }
}
