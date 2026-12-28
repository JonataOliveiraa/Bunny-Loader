package dev.bunnyloader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateValue
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Author
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.PackTheme
import dev.bunnyloader.mods.readModChangelog
import dev.bunnyloader.mods.readModDescription
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelImage
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.ui.theme.parseHexColor
import dev.bunnyloader.util.formatCount
import dev.bunnyloader.util.formatDate
import dev.bunnyloader.util.formatSize
import dev.bunnyloader.util.hostOf
import dev.bunnyloader.util.isWebUrl
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun ModDetail(entry: Catalog.Entry, shell: Shell, onBack: () -> Unit) {
    key(entry.uid) { ModDetailContent(entry, shell, onBack) }
}

@Composable
private fun ModDetailContent(entry: Catalog.Entry, shell: Shell, onBack: () -> Unit) {
    val catalog = shell.catalog
    entry.remote?.let { LaunchedEffect(entry.uid) { shell.requestStorePage(entry.uid) } }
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
    val loading = pageSet == null || (pageSet.texts.waiting && entry.uid !in shell.storeFailures)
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
            Header(entry, shell, ctx, buttons, onBack, onOpenPicture = ::open)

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

private class PageButtons(
    val fill: Color,
    val text: Color,
    val pressed: Color,
    val toggle: Color,
    val link: Color,
    val linkText: Color?,
) {
    companion object {
        fun of(theme: PackTheme): PageButtons {
            val own = parseHexColor(theme.button)
            val text = parseHexColor(theme.buttonText)
            return PageButtons(
                fill = own ?: Bl.Button,
                text = text ?: Color.White,
                pressed = own?.mix(Bl.Night, 0.35f) ?: Bl.ButtonPressed,
                toggle = own?.mix(Bl.Night, 0.25f) ?: Bl.Select,
                link = own ?: Bl.Select,
                linkText = text,
            )
        }
    }
}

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

private sealed class Page(private val sourceTitle: String) {
    val title: String get() = if (this is Custom) sourceTitle else tr(sourceTitle)
    class Description(val blocks: List<MdBlock>) : Page("Description")
    class Changelog(val blocks: List<MdBlock>) : Page("Changelog")
    class License(val blocks: List<MdBlock>) : Page("License")
    class Credits : Page("Credits")
    class Custom(title: String, val blocks: List<MdBlock>) : Page(title)
}

private class PageSet(val texts: PageTexts, val pages: List<Page>)

private data class PageTexts(
    val description: String,
    val changelog: String?,
    val license: String?,
    val custom: List<Pair<String, String>>,
    val waiting: Boolean,
)

@Composable
private fun rememberPages(entry: Catalog.Entry, catalog: Catalog): PageSet? {
    val language = UiLocalization.language
    val media = LocalRemoteMedia.current(entry)
    var set by remember { mutableStateOf<PageSet?>(null) }
    LaunchedEffect(media, catalog, language) {
        val previous = set?.texts
        val next = withContext(MediaDispatcher) {
            val texts = readPageTexts(media, catalog, language)
            if (texts == previous) null else PageSet(texts, parsePages(texts, media.manifest))
        }
        if (next != null) set = next
    }
    return set
}

private fun readPageTexts(entry: Catalog.Entry, catalog: Catalog, language: String): PageTexts {
    val m = entry.manifest
    val read = { rel: String -> catalog.readText(entry, rel) }
    return PageTexts(
        description = readModDescription(m, language, read),
        changelog = readModChangelog(language, read),
        license = read(Catalog.LICENSE),
        custom = m.pages.filter { it.title.isNotBlank() }.mapNotNull { p -> read(p.file)?.let { p.title to it } },
        waiting = entry.remote?.files.orEmpty().any { it.endsWith(".md", ignoreCase = true) && !catalog.exists(entry, it) },
    )
}

private fun parsePages(texts: PageTexts, m: ModManifest): List<Page> = buildList {
    add(Page.Description(Markdown.parse(texts.description)))
    texts.changelog?.let { add(Page.Changelog(Markdown.parse(it))) }
    if (texts.license != null || m.license.isNotBlank()) {
        add(Page.License(texts.license?.let(Markdown::parse).orEmpty()))
    }
    if (m.credits.isNotEmpty()) add(Page.Credits())
    for ((title, text) in texts.custom) add(Page.Custom(title, Markdown.parse(text)))
}

@Composable
private fun PageLoading() {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(LOADING_DELAY_MS)
        visible = true
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (visible) {
            LoadingSprite(32.dp)
            PixelText(tr("LoadingModPage"), size = Ts.Small, color = Bl.TextDim,
                modifier = Modifier.padding(start = 10.dp))
        }
    }
}

@Composable
private fun LoadingSprite(size: Dp) {
    val strip = pixelImage(R.drawable.spr_loading)
    val frames = (strip.height / strip.width).coerceAtLeast(1)
    val frame by rememberInfiniteTransition(label = "loading").animateValue(
        0, frames, Int.VectorConverter,
        infiniteRepeatable(tween(frames * LOADING_FRAME_MS, easing = LinearEasing)), label = "frame",
    )
    Canvas(Modifier.size(size)) {
        val side = strip.width
        drawImage(
            strip,
            srcOffset = IntOffset(0, frame.coerceIn(0, frames - 1) * side),
            srcSize = IntSize(side, side),
            dstSize = IntSize(this.size.width.roundToInt(), this.size.height.roundToInt()),
            filterQuality = FilterQuality.None,
        )
    }
}

private const val LOADING_DELAY_MS = 250L
private const val LOADING_FRAME_MS = 125

@Composable
private fun Cover(entry: Catalog.Entry, shell: Shell, onBack: () -> Unit, onOpenPicture: (String?) -> Unit) {
    var favorite by remember { mutableStateOf(false) }
    val media = LocalRemoteMedia.current(entry)
    Box(Modifier.fillMaxWidth()) {
        ModBanner(entry, shell.catalog, Modifier.fillMaxWidth().height(170.dp)
            .then(if (media.bannerAsset != null) Modifier.pixelClickable { onOpenPicture(media.bannerAsset) }
            else Modifier))
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            RoundIcon(R.drawable.ic_seta_esq, onBack)
            RoundIcon(
                if (favorite) R.drawable.ic_fav_on else R.drawable.ic_fav_off,
                { favorite = !favorite },
            )
        }
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = 8.dp, y = 26.dp)
                .then(if (media.iconAsset != null) Modifier.pixelClickable { onOpenPicture(media.iconAsset) }
                else Modifier),
        ) {
            ModIcon(entry, shell.catalog, 68.dp)
        }
    }
}

@Composable
private fun Header(
    entry: Catalog.Entry, shell: Shell, ctx: MdContext, buttons: PageButtons, onBack: () -> Unit,
    onOpenPicture: (String?) -> Unit,
) {
    val m = entry.manifest
    val installed = entry.uid in shell.installed
    val on = entry.uid in shell.enabled
    var exportMessage by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
    val exporter = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-bunnyloader-mod")
    ) { uri ->
        if (uri != null) {
            exportMessage = shell.exportMod(entry.uid, uri).fold(
                onSuccess = { tr("ModExported", m.nameFor(UiLocalization.language)) to true },
                onFailure = { tr("Failed", it.message) to false },
            )
        }
    }

    Column(
        Modifier.padding(horizontal = EdgePad).padding(top = 10.dp, bottom = 12.dp)
            .pixelPanel(fill = ctx.style.panel, corner = PixelCorner.LARGE).padding(6.dp),
    ) {
        Cover(entry, shell, onBack, onOpenPicture)
        Column(Modifier.fillMaxWidth().padding(start = 86.dp, top = 6.dp, end = 4.dp).heightIn(min = 26.dp)) {
            PixelText(m.nameFor(UiLocalization.language), size = Ts.Big, color = ctx.style.heading)
            AuthorStrip(entry, shell.catalog, Modifier.padding(top = 4.dp))
        }
        Column(Modifier.padding(start = 6.dp, end = 6.dp, bottom = 6.dp)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PixelTag(m.category, categoryColor(m.category))
            if (m.isOutdated) PixelTag(tr("LegacyFormat"), Bl.Bad, Modifier.padding(start = 8.dp))
        }

        Row(
            Modifier.fillMaxWidth().padding(top = 12.dp)
                .pixelPanel(fill = ctx.style.panel.mix(Bl.Night, 0.35f), raised = false)
                .padding(horizontal = 8.dp, vertical = 8.dp),
        ) {
            InfoCell(tr("Version"), "v${m.version}", Modifier.weight(1f))
            if (m.updated.isNotBlank()) InfoCell(tr("Updated"), formatDate(m.updated), Modifier.weight(1.4f))
            InfoCell(tr("Size"), formatSize(entry.sizeBytes), Modifier.weight(1f))
            shell.downloadCounts[entry.uid]?.let {
                InfoCell(tr("Downloads"), formatCount(it), Modifier.weight(1f))
            }
            if (m.license.isNotBlank()) InfoCell(tr("License"), m.license, Modifier.weight(1f))
        }

        Spacer(Modifier.height(12.dp))
        val update = shell.updateFor(entry.uid)
        if (!installed) {
            DownloadSlot(entry.uid, shell) {
                PixelButton(
                    tr("DownloadMod"), { shell.downloadPackage(entry) },
                    Modifier.fillMaxWidth(), icon = R.drawable.ic_start,
                    fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed,
                )
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.weight(1f).pixelPanel(fill = buttons.toggle, raised = false)
                        .padding(start = 12.dp, top = 2.dp, bottom = 2.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PixelText(if (on) tr("On") else tr("Off"), size = Ts.Item,
                            color = if (on) Bl.PressedText else Bl.TextFaint,
                            modifier = Modifier.weight(1f))
                        SwitchSprite(on) { shell.setEnabled(entry.uid, !on) }
                    }
                }
                PixelButton(tr("Remove"), { shell.uninstall(entry.uid) },
                    icon = R.drawable.ic_trash, fontSize = Ts.Body,
                    fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed)
            }
            if (update != null) {
                DownloadSlot(entry.uid, shell, Modifier.padding(top = 8.dp), size = Ts.Body) {
                    PixelButton(
                        tr("UpdateToVersion", update.manifest.version), { shell.downloadPackage(update) },
                        Modifier.fillMaxWidth().padding(top = 8.dp), icon = R.drawable.ic_start,
                        fontSize = Ts.Body,
                        fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed,
                    )
                }
            }
            PixelButton(tr("ExportBl"), {
                exporter.launch("${m.id.replace(Regex("[^A-Za-z0-9._-]"), "_")}.bl")
            }, Modifier.fillMaxWidth().padding(top = 8.dp), icon = R.drawable.ic_folder,
                fontSize = Ts.Body,
                fill = buttons.fill, textColor = buttons.text, pressedFill = buttons.pressed)
            exportMessage?.let { (message, ok) ->
                PixelText(message, size = Ts.Small, color = if (ok) Bl.TextDim else Bl.Bad,
                    modifier = Modifier.padding(top = 6.dp))
            }
        }
        DownloadResult(entry.uid, shell, onlyFailure = true)

        val links = m.links.filter { it.title.isNotBlank() && isWebUrl(it.url) }
        if (links.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(top = 10.dp).horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (link in links) {
                    PixelButton(link.title, { ctx.openUrl(link.url) },
                        fill = buttons.link, textColor = buttons.linkText ?: ctx.style.accent,
                        pressedFill = buttons.pressed, fontSize = Ts.Small)
                }
            }
        }
        }
    }
}

@Composable
internal fun InfoCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 2.dp)) {
        PixelText(label, size = Ts.Tiny, color = Bl.TextMuted)
        PixelText(value, size = Ts.Small, color = Bl.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun TabStrip(
    titles: List<String>, selected: Int, style: MdStyle,
    modifier: Modifier = Modifier, onSelect: (Int) -> Unit,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = EdgePad).horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        titles.forEachIndexed { i, title ->
            val on = i == selected
            Box(
                Modifier.then(if (on) Modifier else Modifier.padding(top = 4.dp))
                    .pixelPanel(fill = if (on) style.panel else style.panel.mix(Bl.Night, 0.45f))
                    .drawBehind {
                        if (on) {
                            val b = 2.dp.toPx()
                            drawRect(style.accent, Offset(b, b), Size(size.width - 2 * b, 3.dp.toPx()))
                        }
                    }
                    .semantics {
                        role = Role.Tab
                        this.selected = on
                    }
                    .pixelClickable { onSelect(i) },
            ) {
                PixelText(title, size = if (on) Ts.Item else Ts.Body,
                    color = if (on) style.accent else Bl.TextFaint,
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 11.dp, bottom = 8.dp))
            }
        }
    }
}

@Composable
private fun Previews(previews: List<String>, catalog: Catalog, version: String, onOpen: (String) -> Unit) {
    if (previews.isEmpty()) return
    SectionTitle(tr("Images"))
    LazyRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(previews, key = { it }) { p ->
            val picture = rememberPackagePicture(catalog, p, version)
            val first = picture?.frames?.first()
            if (picture != null && first != null) {
                val width = 92.dp * first.width / first.height.coerceAtLeast(1)
                PictureFrames(picture, Modifier.size(width + 4.dp, 96.dp).framePanel()
                    .pixelClickable { onOpen(p) }.padding(2.dp))
            } else {
                Spacer(Modifier.size(160.dp, 96.dp).framePanel())
            }
        }
    }
}

private val VERSION_HEAD = Regex(
    "^\\[?v?(\\d+(?:\\.\\d+)+[\\w.+-]*)]?(?:\\s*[-–—(]?\\s*\\(?(\\d{4}-\\d{2}-\\d{2})\\)?)?\\s*[-–—:]?\\s*(.*)$",
    RegexOption.IGNORE_CASE,
)

@Composable
private fun ChangelogView(blocks: List<MdBlock>, current: String, ctx: MdContext) {
    val intro = mutableListOf<MdBlock>()
    val versions = mutableListOf<Triple<MatchResult, MutableList<MdBlock>, Int>>()
    for (b in blocks) {
        val head = (b as? MdBlock.Heading)?.takeIf { it.level <= 2 }?.let { VERSION_HEAD.matchEntire(it.text.trim()) }
        when {
            head != null -> versions += Triple(head, mutableListOf(), versions.size)
            versions.isEmpty() -> intro += b
            else -> versions.last().second += b
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val shownIntro = intro.filterNot { it is MdBlock.Heading && it.level == 1 && versions.isNotEmpty() }
        if (shownIntro.isNotEmpty()) MarkdownView(shownIntro, ctx)
        for ((head, body, index) in versions) {
            VersionCard(head.groupValues[1], head.groupValues[2], head.groupValues[3],
                body, current, index == 0, ctx)
        }
    }
}

@Composable
private fun VersionCard(
    version: String, date: String, title: String,
    body: List<MdBlock>, current: String, openFirst: Boolean, ctx: MdContext,
) {
    val isCurrent = version.removePrefix("v") == current.removePrefix("v")
    var open by rememberSaveable(version) { mutableStateOf(openFirst || isCurrent) }
    val st = ctx.style
    Column(
        Modifier.fillMaxWidth().pixelPanel(
            fill = st.panel.mix(Bl.Night, if (open) 0.15f else 0.3f), raised = !open,
        ),
    ) {
        Row(
            Modifier.fillMaxWidth().pixelClickable { open = !open }.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelTag("v$version", if (isCurrent) st.accent.mix(Bl.Night, 0.45f) else Bl.TitleFill)
            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                if (title.isNotBlank()) {
                    MdText(title, ctx, size = Ts.Body, color = st.heading)
                }
                if (date.isNotBlank()) {
                    PixelText(formatDate(date), size = Ts.Tiny, color = Bl.TextMuted)
                }
            }
            if (isCurrent) PixelTag(tr("Current"), st.accent.mix(Bl.Night, 0.45f), Modifier.padding(end = 8.dp))
            PixelText(if (open) "-" else "+", size = Ts.Head, color = st.accent)
        }
        if (open && body.isNotEmpty()) {
            MarkdownView(body, ctx, Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp))
        }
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

@Composable
private fun CreditsView(entry: Catalog.Entry, catalog: Catalog, ctx: MdContext) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (author in entry.manifest.credits) {
            val link = author.link.takeIf(::isWebUrl)
            Row(
                Modifier.fillMaxWidth()
                    .pixelPanel(fill = ctx.style.panel.mix(Bl.Night, 0.25f))
                    .then(if (link != null) Modifier.pixelClickable { ctx.openUrl(link) } else Modifier)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AuthorAvatar(author, entry, catalog, 56.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    PixelText(author.name, size = Ts.Item,
                        color = parseHexColor(author.color) ?: ctx.style.heading)
                    if (author.role.isNotBlank()) {
                        PixelText(author.role, size = Ts.Small, color = Bl.TextFaint)
                    }
                    if (link != null) {
                        PixelText(hostOf(link), size = Ts.Tiny, color = ctx.style.accent,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
    }
}

@Composable
internal fun AuthorStrip(
    entry: Catalog.Entry,
    catalog: Catalog,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    val credits = entry.manifest.credits
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val shown = credits.take(4)
        if (shown.isNotEmpty()) {
            Box(Modifier.width(22.dp + 15.dp * (shown.size - 1)).height(22.dp)) {
                shown.forEachIndexed { i, a ->
                    Box(Modifier.padding(start = 15.dp * i)) { AuthorAvatar(a, entry, catalog, 22.dp) }
                }
            }
        }
        PixelText(tr("ByAuthor", entry.manifest.authorLine), size = Ts.Small, color = Bl.TextFaint,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (shown.isEmpty()) 0.dp else 6.dp))
    }
}

@Composable
fun AuthorAvatar(author: Author, entry: Catalog.Entry, catalog: Catalog, size: Dp) {
    val media = LocalRemoteMedia.current(entry)
    val bmp = produceState<ImageBitmap?>(null, media, author, catalog) {
        value = withContext(MediaDispatcher) { findAvatar(author, media, catalog) }
    }.value
    val sizePx = with(LocalDensity.current) { size.toPx() }
    val tint = parseHexColor(author.color) ?: Bl.TitleFill
    Box(
        Modifier.size(size).framePanel(fill = if (bmp == null) tint.mix(Bl.Night, 0.5f) else Bl.FrameFill),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(bmp, author.name, contentScale = ContentScale.Crop,
                filterQuality = if (bmp.width < sizePx) FilterQuality.None else FilterQuality.Medium,
                modifier = Modifier.fillMaxSize().padding(2.dp))
        } else {
            PixelText(author.name.take(1).uppercase(), size = if (size >= 40.dp) Ts.Big else Ts.Tiny)
        }
    }
}

private fun findAvatar(author: Author, entry: Catalog.Entry, catalog: Catalog): ImageBitmap? {
    val candidates = if (author.avatar.isNotBlank()) {
        listOf(author.avatar)
    } else {
        val slug = author.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        listOf(author.name, slug).distinct().filter { it.isNotBlank() }
            .flatMap { base -> AVATAR_EXTENSIONS.map { "$base.$it" } }
    }
    return candidates.asSequence()
        .map { "${Catalog.AUTHORS}/$it" }
        .filter { catalog.exists(entry, it) }
        .mapNotNull { rel -> catalog.resolve(entry, rel)?.let(catalog::loadAvatarBitmap) }
        .firstOrNull()
}

private val AVATAR_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp", "gif")

@Composable
internal fun RoundIcon(res: Int, onClick: () -> Unit) {
    Box(
        Modifier.size(38.dp).framePanel().pixelClickable(onClick),
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(res, 20.dp)
    }
}
