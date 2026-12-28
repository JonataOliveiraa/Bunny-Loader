package dev.bunnyloader.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.BuildConfig
import dev.bunnyloader.R
import dev.bunnyloader.game.BootLog
import dev.bunnyloader.game.BundledRuntime
import dev.bunnyloader.game.SaveFiles
import dev.bunnyloader.launcher.ImportCancelled
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.LanguageNames
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.mods.compareVersions
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.store.RemoteCatalog
import dev.bunnyloader.store.RemoteStatus
import dev.bunnyloader.ui.components.AuthorStrip
import dev.bunnyloader.ui.components.DownloadCount
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.components.ModBanner
import dev.bunnyloader.ui.components.ModIcon
import dev.bunnyloader.ui.components.ModRow
import dev.bunnyloader.ui.components.categoryColor
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelSelect
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.SelectCheckbox
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelImage
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.pixel.selectedBorder
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.PixelFont
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.util.Prefs
import dev.bunnyloader.util.formatCount
import dev.bunnyloader.util.formatSize
import dev.bunnyloader.work.PackageDownload
import dev.bunnyloader.work.label
import dev.bunnyloader.work.running
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun InicioTab(shell: Shell, onOpen: (String) -> Unit) {
    val sway = remember { LogoSway() }
    val scroll = rememberLazyListState()
    val catalogEntries = shell.catalogEntries
    val featured = remember(shell.featuredUids, catalogEntries, shell.entries) {
        shell.featuredUids.mapNotNull { uid -> catalogEntries.firstOrNull { it.uid == uid } }
            .ifEmpty {
                listOfNotNull(shell.entries.firstOrNull { it.manifest.featured } ?: shell.entries.firstOrNull())
            }
    }
    val counts = shell.downloadCounts
    val curated = remember(shell.popularUids, catalogEntries) {
        shell.popularUids.mapNotNull { uid -> catalogEntries.firstOrNull { it.uid == uid } }
    }
    val ranked = curated.isNotEmpty() || counts.isNotEmpty()
    val popular = remember(catalogEntries, counts, featured, curated) {
        when {
            curated.isNotEmpty() -> curated.take(POPULAR_COUNT)
            !ranked -> catalogEntries.filter { e -> featured.none { it.uid == e.uid } }.take(3)
            else -> catalogEntries.filter { (counts[it.uid] ?: 0L) > 0L }
                .sortedByDescending { counts[it.uid] }.take(POPULAR_COUNT)
        }
    }

    PauseListAnimations({ scroll.isScrollInProgress }) {
        StorePullToRefresh(shell, Modifier.fillMaxSize()) {
            LazyColumn(
                state = scroll,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 16.dp),
            ) {
                item(key = "header") { HomeHeader(shell, sway) }
                if (featured.isNotEmpty()) {
                    item(key = "featured") {
                        Column(Modifier.padding(horizontal = EdgePad)) {
                            SectionTitle(tr("Featured"), icon = R.drawable.ic_fav_on)
                            FeaturedCarousel(featured, shell, onOpen)
                        }
                    }
                }
                if (popular.isNotEmpty()) {
                    item(key = "popular-title") {
                        Column(Modifier.padding(horizontal = EdgePad)) {
                            SectionTitle(tr("Popular"), icon = R.drawable.ic_download)
                            if (ranked) {
                                PixelText(tr("MostDownloadedDescription"), size = Ts.Small, color = Bl.TextDim,
                                    modifier = Modifier.padding(start = 2.dp, bottom = 8.dp))
                            }
                        }
                    }
                    items(popular, key = { "popular:" + it.uid }, contentType = { "package" }) { e ->
                        StoreRow(e, shell, onOpen, Modifier.padding(horizontal = EdgePad).padding(bottom = 8.dp))
                    }
                }
            }
            PixelScrollbar(scroll, Modifier.fillMaxSize())
        }
    }
}

private const val POPULAR_COUNT = RemoteCatalog.POPULAR_LIMIT

@Composable
private fun HomeHeader(shell: Shell, sway: LogoSway) {
    Column {
        TitleLogo(sway)
        RemoteStatusLine(shell, Modifier.padding(horizontal = EdgePad).padding(top = 6.dp))
    }
}

@Composable
private fun FeaturedCarousel(entries: List<Catalog.Entry>, shell: Shell, onOpen: (String) -> Unit) {
    if (entries.size == 1) {
        FeaturedCard(entries.single(), shell, onOpen)
        return
    }
    val pager = rememberPagerState { entries.size }
    val paused = LocalAnimationsPaused.current
    LaunchedEffect(pager, entries.size, paused) {
        while (true) {
            delay(FEATURED_TURN_MS)
            if (!paused() && !pager.isScrollInProgress) pager.animateScrollToPage((pager.currentPage + 1) % entries.size)
        }
    }
    HorizontalPager(pager, pageSpacing = 8.dp, verticalAlignment = Alignment.Top,
        key = { entries[it].uid }) { page ->
        Box(Modifier.padding(end = 4.dp, bottom = 5.dp)) { FeaturedCard(entries[page], shell, onOpen) }
    }
    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.Center) {
        for (i in entries.indices) {
            val on = i == pager.currentPage
            val description = tr("FeaturedPosition", i + 1, entries.size)
            Box(Modifier.padding(horizontal = 3.dp).size(if (on) 16.dp else 8.dp, 8.dp)
                .pixelPanel(fill = if (on) Bl.PressedText else Bl.TitleFill)
                .semantics { contentDescription = description })
        }
    }
}

private const val FEATURED_TURN_MS = 7_000L
private const val FEATURED_SUMMARY_LINES = 3

@Composable
private fun FeaturedCard(
    entry: Catalog.Entry,
    shell: Shell,
    onOpen: (String) -> Unit,
    fill: Color = Bl.Panel,
    isNew: Boolean = false,
) {
    PixelCard(Modifier.fillMaxWidth(), fill = fill, onClick = { onOpen(entry.uid) }) {
        Column(Modifier.padding(8.dp)) {
            Box(Modifier.fillMaxWidth()) {
                ModBanner(entry, shell.catalog,
                    Modifier.fillMaxWidth().heightIn(min = 100.dp, max = 146.dp).aspectRatio(3.6f))
                if (isNew) NewBadge(entry.uid, Modifier.align(Alignment.TopEnd).padding(8.dp))

                Box(Modifier.align(Alignment.BottomStart).offset(x = 12.dp, y = 28.dp)) {
                    ModIcon(entry, shell.catalog, 64.dp)
                }
            }

            Column(
                Modifier.fillMaxWidth().heightIn(min = 64.dp)
                    .padding(start = 88.dp, top = 10.dp, end = 8.dp, bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PixelText(
                    entry.manifest.nameFor(UiLocalization.language), size = Ts.Head, color = Bl.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                AuthorStrip(entry, shell.catalog, Modifier.height(22.dp), maxLines = 1)
            }

            PixelText(
                entry.manifest.summaryFor(UiLocalization.language),
                size = Ts.Body, color = Bl.TextDim,
                maxLines = FEATURED_SUMMARY_LINES, minLines = FEATURED_SUMMARY_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            )

            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 10.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelTag(entry.manifest.category, categoryColor(entry.manifest.category))
                StoreStatusTag(entry, shell)
                shell.downloadCounts[entry.uid]?.let { DownloadCount(it) }
                Spacer(Modifier.weight(1f))
                PixelText(tr("ViewDetails"), size = Ts.Small, color = Bl.PressedText)
                PixelIcon(R.drawable.ic_seta_esq, 16.dp, Modifier.rotate(180f))
            }
        }
    }
}

private const val NEW_SPOTLIGHT = 3

@Composable
fun ExplorarTab(shell: Shell, onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var steamSource by rememberSaveable { mutableStateOf(false) }
    var type by rememberSaveable { mutableStateOf(PackType.MOD) }
    val ctx = LocalContext.current
    val prefs = remember(ctx) { Prefs(ctx) }
    var sort by rememberSaveable {
        mutableStateOf(ExploreSort.entries.firstOrNull { it.name == prefs.exploreSort } ?: ExploreSort.POPULAR)
    }
    val all = shell.catalogEntries
    val search = rememberPackageSearchIndex(all)
    val counts = remember(all) { all.flatMap { it.manifest.packTypes }.groupingBy { it }.eachCount() }
    val downloads = shell.downloadCounts
    val language = UiLocalization.language
    val list = remember(all, type, query, search, sort, downloads, language) {
        sortExplore(searchPackages(all, query, type, index = search), sort, downloads, language)
    }
    val newest = remember(all) {
        val now = System.currentTimeMillis()
        all.filter { it.remote?.isNew(now) == true }.sortedByDescending { it.remote?.publishedMillis }
    }
    val newIds = remember(newest) { newest.map { it.uid }.toSet() }
    val spotlight = remember(newest, type, query, sort) {
        if (query.isNotBlank() || sort == ExploreSort.NEWEST) emptyList()
        else newest.filter { type in it.manifest.packTypes }.take(NEW_SPOTLIGHT)
    }
    val state = rememberLazyListState()
    LaunchedEffect(type, query, sort) { state.scrollToItem(0) }

    Column(Modifier.fillMaxSize()) {
        PixelText(tr(if (steamSource) "SteamWorkshop" else "Explore"), size = Ts.Big,
            modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 12.dp))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = EdgePad, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SourceTab(tr("Explore"), !steamSource, Modifier.weight(1f)) { steamSource = false }
            SourceTab(tr("SteamWorkshop"), steamSource, Modifier.weight(1f)) { steamSource = true }
        }
        SearchField(
            query, { query = it }, Modifier.padding(start = EdgePad, end = EdgePad, bottom = 8.dp),
            placeholder = tr(if (steamSource) "SteamSearchPlaceholder" else "SearchPlaceholder"),
        )
        if (steamSource) {
            SteamExplore(shell, query, { query = it }, Modifier.weight(1f))
            return@Column
        }
        PackTypeTabs(type, counts, { type = it }, Modifier.padding(start = EdgePad, end = EdgePad, bottom = 8.dp))
        FilterResultLine(list.size, query.isNotBlank(),
            { query = "" }, Modifier.padding(horizontal = EdgePad, vertical = 6.dp)) {
            SortButton(sort, ExploreSort.entries, { it.label }) { sort = it; prefs.exploreSort = it.name }
        }
        RemoteStatusLine(shell, Modifier.padding(start = EdgePad, end = EdgePad, bottom = 8.dp))

        PauseListAnimations({ state.isScrollInProgress }) {
            StorePullToRefresh(shell, Modifier.weight(1f)) {
                LazyColumn(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = EdgePad, end = EdgePad, bottom = 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (spotlight.isNotEmpty()) {
                        item(key = "new-title", contentType = "title") { NewModsTitle() }
                        item(key = "new-featured", contentType = "new-featured") {
                            FeaturedCard(spotlight.first(), shell, onOpen, fill = Bl.NewPanel, isNew = true)
                        }
                        items(spotlight.drop(1), key = { "new:" + it.uid }, contentType = { "package" }) { e ->
                            StoreRow(e, shell, onOpen, isNew = true, fill = Bl.NewPanel)
                        }
                        item(key = "all-title", contentType = "title") { SectionTitle(tr("FilterAll")) }
                    }
                    items(list, key = { it.uid }, contentType = { "package" }) { e ->
                        StoreRow(e, shell, onOpen, isNew = e.uid in newIds)
                    }
                    if (list.isEmpty() && shell.remoteStatus != RemoteStatus.Loading) {
                        item { EmptyMessage(tr("NoPackagesMatchFilters")) }
                    }
                }
                PixelScrollbar(state, Modifier.fillMaxSize())
            }
        }
    }
}

@Composable
private fun SourceTab(text: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier.pixelPanel(fill = if (selected) Bl.TitleFill else Bl.Select, raised = selected)
            .pixelClickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        PixelText(text, size = Ts.Small, color = if (selected) Bl.PressedText else Bl.TextDim, maxLines = 1)
    }
}

@Composable
private fun SteamTagFilter(selected: Set<SteamTag>, onToggle: (SteamTag?) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = EdgePad),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SourceTab(tr("FilterAll"), selected.isEmpty(), Modifier) { onToggle(null) }
        for (tag in SteamTag.FILTERS) {
            SourceTab(tr(tag.label), tag in selected, Modifier) { onToggle(tag) }
        }
    }
}

@Composable
internal fun ImportDialogs(shell: Shell) {
    shell.pendingSubpacks?.let { pkg -> SubpackDialog(pkg, shell.pendingTitle, shell::answerSubpacks) }
}

@Composable
private fun SteamExplore(
    shell: Shell, query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val state = shell.steamListState

    LaunchedEffect(query, shell.steamTags, shell.steamSort) {
        delay(450)
        // same search on return: keep the scroll
        if (shell.loadSteam(query, reset = true)) state.scrollToItem(0)
    }
    LaunchedEffect(state, shell.steamItems.size, shell.steamLoading, shell.steamEnd) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (last >= shell.steamItems.size - 10 && shell.steamItems.isNotEmpty()) {
                    shell.loadSteam(query)
                }
            }
    }
    Column(modifier.fillMaxWidth()) {
        SteamTagFilter(shell.steamTags, shell::toggleSteamTag, Modifier.padding(bottom = 8.dp))
        FilterResultLine(shell.steamTotal, query.isNotBlank() || shell.steamTags.isNotEmpty(),
            { onQuery(""); shell.toggleSteamTag(null) },
            Modifier.padding(horizontal = EdgePad, vertical = 6.dp)) {
            SortButton(shell.steamSort, SteamWorkshop.Sort.entries, {
                tr(if (it == SteamWorkshop.Sort.TREND && query.isNotBlank()) "SortRelevance" else it.label)
            }) { shell.steamSort = it }
        }
        shell.steamError?.let { message ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = EdgePad, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PixelText(tr("Failed", message), size = Ts.Small, color = Bl.Bad,
                    modifier = Modifier.weight(1f))
                PixelButton(tr("TryAgain"), {
                    // keeps the pages already loaded
                    shell.loadSteam(query, reset = shell.steamItems.isEmpty(), retry = true)
                }, fontSize = Ts.Small)
            }
        }
        Box(Modifier.weight(1f)) {
            PauseListAnimations({ state.isScrollInProgress }) {
                LazyColumn(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = EdgePad, end = EdgePad, bottom = 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "steam-about", contentType = "about") {
                        PixelText(tr("SteamAbout"), size = Ts.Small, color = Bl.TextDim)
                    }
                    items(shell.steamItems, key = { "steam:" + it.id }, contentType = { "steam" }) { item ->
                        SteamRow(item, shell)
                    }
                    if (shell.steamLoading) {
                        item(key = "steam-loading", contentType = "loading") {
                            PixelText(tr("SteamLoading"), size = Ts.Small, color = Bl.TextDim,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                align = TextAlign.Center)
                        }
                    } else if (shell.steamItems.isEmpty() && shell.steamError == null) {
                        item(key = "steam-empty", contentType = "empty") {
                            EmptyMessage(tr("SteamNoResults"))
                        }
                    }
                }
            }
            PixelScrollbar(state, Modifier.fillMaxSize())
        }
    }
}

@Composable
private fun SteamRow(item: SteamWorkshop.Listing, shell: Shell) {
    val preview by produceState(shell.steamPreview(item), item.id) {
        if (value == null) value = shell.loadSteamPreview(item)
    }
    PixelCard(Modifier.fillMaxWidth(), onClick = { shell.openSteam(item) }) {
        Column(Modifier.padding(10.dp).fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(64.dp).pixelPanel(fill = Bl.Select, raised = false),
                    contentAlignment = Alignment.Center,
                ) {
                    if (preview != null) {
                        Image(
                            bitmap = preview!!, contentDescription = item.title,
                            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        PixelText("Steam", size = Ts.Small, color = Bl.TextFaint)
                    }
                }
                Column(Modifier.weight(1f).padding(start = 10.dp)) {
                    PixelText(item.title, size = Ts.Item, color = Bl.Text,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (item.tags.isNotEmpty()) {
                        PixelText(item.tags.map { tag -> SteamTag.of(tag)?.let { tr(it.label) } ?: tag }
                            .joinToString(" · "), size = Ts.Small,
                            color = Bl.TextFaint, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelText(formatSize(item.fileSize), size = Ts.Small, color = Bl.TextFaint,
                    maxLines = 1)
                if (item.subscriptions > 0) DownloadCount(item.subscriptions)
                androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                SteamDownloadButton(item, shell, wide = false)
            }
            DownloadResult(item.id, shell)
        }
    }
}

@Composable
private fun StoreRow(
    entry: Catalog.Entry,
    shell: Shell,
    onOpen: (String) -> Unit,
    modifier: Modifier = Modifier,
    isNew: Boolean = false,
    fill: Color = Bl.Panel,
) {
    ModRow(entry, shell.catalog, { onOpen(entry.uid) }, modifier, fill = fill, downloads = shell.downloadCounts[entry.uid],
        footer = {
            DownloadSlot(entry.uid, shell, Modifier.padding(top = 8.dp), size = Ts.Small) {}
            DownloadResult(entry.uid, shell, onlyFailure = true)
        },
    ) {
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (isNew) NewBadge(entry.uid)
            if (!shell.download(entry.uid).running) StoreDownloadButton(entry, shell)
        }
    }
}

/** Small, so the row keeps its height; the progress goes under it. */
@Composable
private fun StoreDownloadButton(entry: Catalog.Entry, shell: Shell) {
    val update = shell.updateFor(entry.uid)
    val description = tr("DownloadMod")
    when {
        update != null -> PixelButton(tr("Update"), { shell.downloadPackage(update) },
            fill = Bl.Good, fontSize = Ts.Small, padX = 10.dp)
        entry.uid in shell.installed -> PixelTag(tr("Installed"))
        else -> Box(
            Modifier.size(44.dp).pixelPanel(fill = Bl.Button)
                .semantics { contentDescription = description }
                .pixelClickable { shell.downloadPackage(entry) },
            contentAlignment = Alignment.Center,
        ) { PixelIcon(R.drawable.ic_download, 20.dp) }
    }
}

@Composable
private fun StoreStatusTag(entry: Catalog.Entry, shell: Shell) {
    val download = shell.download(entry.uid)
    when {
        download is PackageDownload.Downloading && download.progress < 1f ->
            PixelTag("${(download.progress * 100).toInt()}%")
        download != null && download.running -> PixelTag(download.label())
        shell.updateFor(entry.uid) != null -> PixelTag(tr("Update"), Bl.Good)
        entry.uid in shell.installed -> PixelTag(tr("Installed"))
    }
}

@Composable
private fun NewModsTitle() {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        Box(Modifier.pixelPanel(fill = Bl.NewTitleFill)
            .padding(horizontal = 12.dp, vertical = 5.dp)) {
            PixelText(tr("NewInCatalog"), size = Ts.Head, color = Bl.Text)
        }
    }
}

@Composable
private fun NewBadge(uid: String, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var visible by remember(uid) { mutableStateOf(NewBadgeClock.remainingMs(context, uid) > 0) }
    if (visible) {
        LaunchedEffect(uid) {
            delay(NewBadgeClock.remainingMs(context, uid))
            visible = false
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible,
        modifier = modifier,
        enter = androidx.compose.animation.EnterTransition.None,
        exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(NEW_BADGE_FADE_MS)),
    ) {
        Image(
            bitmap = pixelImage(R.drawable.ic_new),
            contentDescription = tr("New"),
            filterQuality = FilterQuality.None,
            modifier = Modifier.size(NEW_BADGE_WIDTH, NEW_BADGE_WIDTH * 10f / 21f),
        )
    }
}

private val NEW_BADGE_WIDTH = 30.dp
private const val NEW_BADGE_FADE_MS = 220

internal object NewBadgeClock {
    private const val SHOW_MS = 10L * 60 * 1000
    private var prefs: android.content.SharedPreferences? = null

    fun remainingMs(context: android.content.Context, uid: String): Long {
        val store = prefs ?: context.applicationContext
            .getSharedPreferences("new_badges", android.content.Context.MODE_PRIVATE).also { prefs = it }
        val now = System.currentTimeMillis()
        val seen = store.getLong(uid, 0L).takeIf { it > 0 } ?: now.also { store.edit().putLong(uid, it).apply() }
        return (seen + SHOW_MS - now).coerceAtLeast(0)
    }
}

@Composable
private fun RemoteStatusLine(shell: Shell, modifier: Modifier = Modifier) {
    val status = shell.remoteStatus
    if (status !is RemoteStatus.Failed) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PixelText(
            tr("OnlineCatalog", status.message) +
                if (shell.remote.isEmpty()) "" else tr("ShowingCachedList"),
            size = Ts.Small, color = Bl.Bad, modifier = Modifier.weight(1f),
        )
        PixelButton(tr("TryAgain"), { shell.refreshRemote(force = true) },
            fontSize = Ts.Small)
    }
}

@Composable
private fun SearchField(
    value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier,
    placeholder: String = tr("SearchPlaceholder"), clearable: Boolean = true,
) {
    Box(modifier.fillMaxWidth().pixelPanel(fill = Bl.Select, raised = false)
        .padding(horizontal = 12.dp, vertical = 10.dp)) {
        if (value.isEmpty()) {
            PixelText(placeholder, size = Ts.Body, color = Bl.TextMuted)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontFamily = PixelFont, fontSize = Ts.Body.sp, color = Bl.Text,
                ),
                cursorBrush = SolidColor(Bl.PressedText),
                modifier = Modifier.weight(1f),
            )
            if (clearable && value.isNotEmpty()) {
                Box(Modifier.semantics { contentDescription = tr("ClearSearch") }
                    .pixelClickable { onChange("") }.padding(4.dp)) {
                    PixelIcon(R.drawable.ic_fechar, 18.dp)
                }
            }
        }
    }
}

@Composable
fun PacotesTab(shell: Shell, onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(PackType.MOD) }
    val search = rememberPackageSearchIndex(shell.packages)
    val packages = remember(shell.packages, shell.enabled, type, query, search) {
        filterPackages(shell.packages, shell.enabled, PackageStatus.ALL, PackageSort.LOAD, type, query, index = search)
    }
    val counts = remember(shell.packages) { shell.packages.flatMap { it.manifest.packTypes }.groupingBy { it }.eachCount() }
    val manualOrder = query.isBlank()
    // A posição vive no Shell: voltar do detalhe não reseta a lista.
    val state = shell.packagesListState
    var lastFilter by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(type, query) {
        val key = "$type|$query"
        if (lastFilter != null && lastFilter != key) state.scrollToItem(0)
        lastFilter = key
    }
    var moves by remember { mutableIntStateOf(0) }
    var animateMoves by remember { mutableStateOf(false) }
    var movedUid by remember { mutableStateOf<String?>(null) }
    val animateNextMove = { uid: String -> animateMoves = true; movedUid = uid; moves++ }
    LaunchedEffect(moves) {
        if (moves == 0) return@LaunchedEffect
        delay(MOVE_MS + 250L)
        animateMoves = false
    }
    var asking by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(shell.packages) {
        val installed = shell.packages.map { it.uid }.toSet()
        if (selected.any { it !in installed }) selected = selected intersect installed
    }
    val importing = shell.importBusy
    val reportImport: (Result<List<ModManifest>>) -> Unit = { result ->
        shell.importNotice = result.fold(
            onSuccess = { installed ->
                if (installed.size == 1) {
                    tr("InstalledCount", installed[0].nameFor(UiLocalization.language)) to true
                } else {
                    tr("InstalledMany", installed.size) to true
                }
            },
            onFailure = {
                if (it is ImportCancelled) tr("ImportCancelled") to true
                else tr("Failed", it.message) to false
            },
        )
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.size == 1) {
            shell.importPackage(uris[0], reportImport)
        } else if (uris.isNotEmpty()) {
            shell.importPackages(uris) { installed, cancelled, failures ->
                val summary = buildString {
                    append(tr("ImportSummary", installed, failures.size, cancelled))
                    failures.take(3).forEach { append("\n").append(it) }
                    if (failures.size > 3) append("\n").append(tr("ImportFailedMore", failures.size - 3))
                }
                shell.importNotice = summary to failures.isEmpty()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = EdgePad, end = EdgePad, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelText(tr("Packages"), size = Ts.Big, modifier = Modifier.weight(1f))
            PixelText(if (selecting) tr("SelectedCount", selected.size)
                      else tr("EnabledOfTotal", shell.enabled.size, shell.installed.size),
                size = Ts.Body, color = Bl.TextDim)
            PixelButton(
                if (selecting) tr("Cancel") else tr("SelectPackages"),
                { selecting = !selecting; if (!selecting) selected = emptySet() },
                Modifier.padding(start = 10.dp), fontSize = Ts.Small, padX = 10.dp, padY = 6.dp,
            )
        }

        Box(Modifier.padding(start = EdgePad, end = EdgePad, top = 10.dp)) {
            PixelButton(
                if (importing) tr("Importing") else tr("ImportPackage"),
                { if (!importing) asking = true },
                Modifier.fillMaxWidth(),
                icon = R.drawable.ic_folder,
            )
        }
        if (confirmDelete) {
            PixelDialog(tr("Remove"), onDismiss = { confirmDelete = false }) {
                PixelText(tr("DeleteSelectedConfirm", selected.size), size = Ts.Body, color = Bl.TextDim)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton(tr("Cancel"), { confirmDelete = false }, Modifier.weight(1f), fontSize = Ts.Body)
                    PixelButton(tr("Remove"), {
                        shell.uninstallMany(selected, afterMs = 780)
                        selected = emptySet(); selecting = false; confirmDelete = false
                    }, Modifier.weight(1f), fill = Bl.TitleFill, fontSize = Ts.Body)
                }
            }
        }
        if (asking) {
            PixelDialog(tr("ImportPackage"), onDismiss = { asking = false }) {
                for (line in listOf(
                    tr("ImportPackageWarning"),
                    tr("ImportPackageFormat"),
                    tr("ImportReplaceHint"),
                )) {
                    Row {
                        PixelText("•", size = Ts.Body, color = Bl.PressedText, modifier = Modifier.padding(end = 8.dp))
                        PixelText(line, size = Ts.Small, color = Bl.TextDim)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton(tr("Cancel"), { asking = false }, Modifier.weight(1f), fontSize = Ts.Body)
                    PixelButton(tr("ChooseFile"), { asking = false; picker.launch(arrayOf("*/*")) },
                        Modifier.weight(1f), fill = Bl.TitleFill, fontSize = Ts.Body)
                }
            }
        }
        shell.importNotice?.let { (texto, ok) ->
            PixelText(texto, size = Ts.Small, color = if (ok) Bl.TextDim else Bl.Bad,
                modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 6.dp))
        }
        shell.packageError?.let {
            PixelText(it, size = Ts.Small, color = Bl.Bad, modifier = Modifier.padding(horizontal = EdgePad))
        }
        SearchField(query, { query = it }, Modifier.padding(start = EdgePad, end = EdgePad, top = 10.dp))
        PackTypeTabs(type, counts, { type = it }, Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp))
        FilterResultLine(packages.size, query.isNotBlank(), { query = "" },
            Modifier.padding(start = EdgePad, end = EdgePad, top = 6.dp))
        if (selecting && selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = EdgePad, end = EdgePad, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelButton(tr("EnableSelected"), {
                    shell.setEnabledMany(selected, true); selected = emptySet(); selecting = false
                }, Modifier.weight(1f), fontSize = Ts.Body)
                PixelButton(tr("DisableSelected"), {
                    shell.setEnabledMany(selected, false); selected = emptySet(); selecting = false
                }, Modifier.weight(1f), fontSize = Ts.Body)
                PixelButton(tr("Remove"), { confirmDelete = true },
                    Modifier.weight(1f), fontSize = Ts.Body)
            }
        }
        PixelText(if (manualOrder) tr("ReorderHint")
                  else tr("ClearSearchToReorder"), size = Ts.Small, color = Bl.TextDim,
            modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp))

        DraggablePackageList(
            state = state,
            uids = remember(packages) { packages.map { it.uid } },
            enabledUids = shell.enabled,
            reorderEnabled = manualOrder && !selecting,
            onDrop = shell::moveModTo,
            animateMoves = animateMoves && shell.removing.isEmpty(),
            raisedUid = movedUid,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            empty = { EmptyMessage(if (shell.refreshingPackages && shell.packages.isEmpty()) tr("ReadingPackages")
                           else if (shell.installed.isEmpty()) tr("PackagesEmpty")
                           else tr("NoPackagesInThisFilter")) },
        ) { index, modifier, preview ->
            val e = packages[index]
            val fill = if (preview) Bl.PressedBorder else if (e.uid in shell.enabled) Bl.EnabledPanel else Bl.DisabledPanel
            val dust = if (e.uid in shell.removing) rememberDust(e.uid) else null
            Box(modifier) {
            ModRow(e, shell.catalog, {
                if (!preview) {
                    if (selecting) {
                        selected = if (e.uid in selected) selected - e.uid else selected + e.uid
                    } else onOpen(e.uid)
                }
            }, (if (preview || selecting && e.uid in selected) Modifier.selectedBorder() else Modifier)
                .then(if (dust != null) Modifier.erasedBy(dust) else Modifier),
                fill = fill, faint = if (preview) Bl.Text else Bl.TextFaint, besideIcon = if (selecting) ({
                SelectCheckbox(e.uid in selected)
            }) else if (manualOrder) ({
                val canMoveUp = index > 0 && (packages[index - 1].uid in shell.enabled) == (e.uid in shell.enabled)
                val canMoveDown = index < packages.lastIndex && (packages[index + 1].uid in shell.enabled) == (e.uid in shell.enabled)
                ModOrderButtons(e.manifest.nameFor(UiLocalization.language), canMoveUp, canMoveDown,
                    { if (!preview) { animateNextMove(e.uid); shell.moveModTo(e.uid, packages[index - 1].uid) } },
                    { if (!preview) { animateNextMove(e.uid); shell.moveModTo(e.uid, packages[index + 1].uid) } })
            }) else null) {
                SwitchSprite(e.uid in shell.enabled) {
                    if (!preview) {
                        if (state.anchoredAt(e.uid)) {
                            state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                        }
                        animateNextMove(e.uid)
                        shell.setEnabled(e.uid, e.uid !in shell.enabled)
                    }
                }
            }
            if (dust != null) DustOverlay(e.uid, dust)
            }
        }
    }
}

@Composable
private fun rememberDust(seed: String): () -> Float {
    var progress by remember(seed) { mutableStateOf(0f) }
    LaunchedEffect(seed) {
        val start = withFrameMillis { it }
        while (progress < 1f) {
            withFrameMillis { frame ->
                progress = ((frame - start) / 720f).coerceIn(0f, 1f)
            }
        }
    }
    return { progress }
}

/** Cuts the card open from the middle, so the scenery shows instead of a flat color. */
private fun Modifier.erasedBy(progress: () -> Float) =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithContent {
        drawContent()
        drawRect(Color.Black, alpha = progress() * 0.92f, blendMode = BlendMode.DstOut)
        val half = size.width / 2f * progress()
        drawRect(Color.Black, Offset(size.width / 2f - half, 0f), Size(half * 2f, size.height), blendMode = BlendMode.Clear)
    }

@Composable
private fun androidx.compose.foundation.layout.BoxScope.DustOverlay(seed: String, dust: () -> Float) {
    val particles = remember(seed) {
        val random = kotlin.random.Random(seed.hashCode())
        val colors = listOf(Bl.TextFaint, Bl.TextDim, Bl.PressedText, Bl.TitleFill)
        List(140) {
            listOf(random.nextFloat(), random.nextFloat(), random.nextFloat(), random.nextFloat())
                .let { it to colors[random.nextInt(colors.size)] }
        }
    }
    Canvas(Modifier.matchParentSize()) {
        val progress = dust()
        for ((values, color) in particles) {
            val x = values[0] * size.width
            val y = values[1] * size.height
            val startAt = kotlin.math.abs(x - size.width / 2f) / (size.width / 2f)
            if (progress > startAt) {
                val dt = (progress - startAt) * 1.6f
                val dir = if (x >= size.width / 2f) 1f else -1f
                val px = x + dir * (20f + values[2] * 70f) * dt
                val py = y + (-24f + values[3] * 30f) * dt + 44f * dt * dt
                drawRect(color, Offset(px, py), Size(5f, 5f))
            }
        }
    }
}

@Composable
private fun rememberPackageSearchIndex(packages: List<Catalog.Entry>): PackageSearchIndex {
    val manifests = packages.map { it.manifest }.toSet()
    val language = UiLocalization.language
    return remember(manifests, language) { PackageSearchIndex(packages, language) }
}

@Composable
private fun FilterResultLine(
    count: Int?, active: Boolean, onReset: () -> Unit, modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PixelText(count?.let { tr(if (it == 1) "PackageCountOne" else "PackageCountOther", it) }.orEmpty(),
            size = Ts.Small, color = Bl.TextDim, modifier = Modifier.weight(1f))
        if (active) {
            Box(Modifier.pixelClickable(onReset).padding(horizontal = 8.dp, vertical = 4.dp)) {
                PixelText(tr("ClearSearch"), size = Ts.Small, color = Bl.PressedText)
            }
        }
        trailing?.invoke()
    }
}

@Composable
private fun <T> SortButton(sort: T, options: List<T>, label: @Composable (T) -> String, onSort: (T) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var height by remember { mutableIntStateOf(0) }
    Box {
        Row(
            Modifier.onSizeChanged { height = it.height }
                .pixelPanel(fill = if (open) Bl.TitleFill else Bl.Select, raised = !open)
                .pixelClickable { open = !open }
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            PixelText(tr("SortLabel"), size = Ts.Small, color = Bl.TextFaint)
            PixelText(label(sort), size = Ts.Small, color = Bl.PressedText)
            PixelIcon(R.drawable.ic_seta_dir, 14.dp, Modifier.rotate(if (open) -90f else 90f))
        }
        if (open) {
            androidx.compose.ui.window.Popup(
                alignment = Alignment.TopEnd,
                offset = androidx.compose.ui.unit.IntOffset(0, height + 4),
                onDismissRequest = { open = false },
                properties = androidx.compose.ui.window.PopupProperties(focusable = true),
            ) {
                Column(
                    Modifier.width(androidx.compose.foundation.layout.IntrinsicSize.Max)
                        .pixelPanel(corner = PixelCorner.LARGE).padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    for (option in options) {
                        val on = option == sort
                        Box(
                            Modifier.fillMaxWidth()
                                .then(if (on) Modifier.pixelPanel(fill = Bl.TitleFill) else Modifier)
                                .pixelClickable { onSort(option); open = false }
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                        ) {
                            PixelText(label(option), size = Ts.Body, color = if (on) Bl.PressedText else Bl.Text)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConfigTab(shell: Shell) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scroll = rememberScrollState()
    var log by remember { mutableStateOf("") }
    val prefs = remember { Prefs(ctx) }
    var enableNewMods by remember { mutableStateOf(prefs.enableOnInstall) }
    var devChannel by remember { mutableStateOf(prefs.devChannel) }
    var errorPanel by remember { mutableStateOf(prefs.errorPanel) }
    var verboseLog by remember { mutableStateOf(prefs.verboseLog) }
    var modMenu by remember { mutableStateOf(prefs.devModMenu) }
    var editor by remember { mutableStateOf(prefs.devEditor) }
    var restart by remember { mutableStateOf(prefs.devRestart) }
    var discordPresence by remember { mutableStateOf(prefs.discordPresence) }
    var sourcesOpen by rememberSaveable { mutableStateOf(false) }
    if (sourcesOpen) {
        ModSourcesScreen(shell) { sourcesOpen = false }
        return
    }

    Box {
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = EdgePad)) {
            PixelText(tr("SettingsTitle"), size = Ts.Big, modifier = Modifier.padding(top = 12.dp))
            SectionTitle(tr("Community"))
            SettingsGroup(
                { CommunityLinks() },
                {
                    Setting(
                        tr("DiscordPresence"),
                        tr("DiscordPresenceDescription"),
                        discordPresence,
                    ) { discordPresence = it; prefs.discordPresence = it }
                },
            )

            SectionTitle(tr("Collection"))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("${shell.installed.size}", tr("StatInstalled"), Modifier.weight(1f))
                Stat("${shell.enabled.size}", tr("StatEnabled"), Modifier.weight(1f))
                Stat("${shell.catalogEntries.size}", tr("StatInCatalog"), Modifier.weight(1f))
            }

            SectionTitle(tr("WorldsAndCharacters"))
            SavesCard()

            SectionTitle(tr("Appearance"))
            LanguagePicker()

            SectionTitle(tr("Mods"))
            SettingsGroup(
                {
                    Setting(
                        tr("EnableOnInstall"),
                        tr("EnableOnInstallDescription"),
                        enableNewMods,
                    ) { enableNewMods = it; prefs.enableOnInstall = it }
                },
                {
                    Setting(
                        tr("ShowErrorsInGame"),
                        tr("ShowErrorsInGameDescription"),
                        errorPanel,
                    ) { errorPanel = it; prefs.errorPanel = it }
                },
                {
                    Setting(
                        tr("DetailedLog"),
                        tr("DetailedLogDescription"),
                        verboseLog,
                    ) { verboseLog = it; prefs.verboseLog = it }
                },
                {
                    Setting(
                        tr("FileCommandChannel"),
                        tr("FileCommandChannelDescription"),
                        devChannel,
                    ) { devChannel = it; prefs.devChannel = it }
                },
            )

            SectionTitle(tr("Developer"))
            PixelButton(tr("ModSources"), { sourcesOpen = true },
                Modifier.fillMaxWidth().padding(bottom = 10.dp), icon = R.drawable.ic_folder)
            SettingsGroup(
                { QuickStartSetting(prefs) },
                {
                    Setting(
                        tr("ModMenu"),
                        tr("ModMenuDescription"),
                        modMenu,
                    ) { modMenu = it; prefs.devModMenu = it }
                },
                {
                    Setting(
                        tr("CSharpEditor"),
                        tr("CSharpEditorDescription"),
                        editor,
                    ) { editor = it; prefs.devEditor = it }
                },
                {
                    Setting(
                        tr("Restart"),
                        tr("RestartDescription"),
                        restart,
                    ) { restart = it; prefs.devRestart = it }
                },
            )

            SectionTitle(tr("Diagnostics"))
            PixelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp)) {
                    PixelText(
                        tr("DiagnosticsDescription"),
                        size = Ts.Small, color = Bl.TextDim,
                    )
                    Row(
                        Modifier.padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PixelButton(tr("ViewReport"), { log = BootLog.read(ctx) },
                            fontSize = Ts.Small)
                        if (log.isNotEmpty()) {
                            PixelButton(tr("Copy"), {
                                clipboard.setText(AnnotatedString(log))
                            }, fontSize = Ts.Small)
                        }
                    }
                    if (log.isNotEmpty()) {
                        Box(
                            Modifier.fillMaxWidth().padding(top = 10.dp)
                                .pixelPanel(fill = Bl.FrameFill, raised = false).padding(8.dp)
                        ) {
                            Text(log, fontSize = Ts.Tiny.sp, color = Bl.TextDim)
                        }
                    }
                }
            }

            SectionTitle(tr("About"))
            PixelCard(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Field("Bunny Loader", "v${BuildConfig.VERSION_NAME}")
                        Spacer(Modifier.height(8.dp))
                        Field(
                            tr("BundledTerraria"),
                            "${BundledRuntime.VERSION_NAME} (${BundledRuntime.VERSION_CODE})",
                        )
                        Spacer(Modifier.height(8.dp))
                        SceneryCredit()
                    }
                    SettingsDivider()
                    CatalogNumbers(shell, Modifier.padding(vertical = 10.dp))
                }
            }
            LicensesCard(Modifier.padding(top = 8.dp))
            Spacer(Modifier.height(16.dp))
        }
        PixelScrollbar(scroll, Modifier.fillMaxSize())
    }
}

@Composable
private fun LanguagePicker() {
    val context = LocalContext.current
    val options = listOf("") + LanguageNames.map { it.first }
    val names = listOf(tr("Automatic")) + LanguageNames.map { it.second }
    val index = options.indexOf(UiLocalization.choice).coerceAtLeast(0)
    PixelCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            PixelText(tr("Language"), size = Ts.Item)
            PixelText(
                tr("LanguageDescription"),
                size = Ts.Small, color = Bl.TextFaint,
            )
            PixelSelect(
                names[index],
                label = tr("Language"),
                onPrev = { UiLocalization.select(context, options[(index - 1).mod(options.size)]) },
                onNext = { UiLocalization.select(context, options[(index + 1).mod(options.size)]) },
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}

@Composable
private fun QuickStartSetting(prefs: Prefs) {
    val ctx = LocalContext.current
    val visible = LocalTabVisible.current
    val saves by produceState<Pair<List<SaveFiles.Save>, List<SaveFiles.Save>>?>(null, ctx, visible) {
        if (visible) value = withContext(Dispatchers.IO) { SaveFiles.players(ctx) to SaveFiles.worlds(ctx) }
    }
    val players = saves?.first.orEmpty()
    val worlds = saves?.second.orEmpty()
    var on by remember { mutableStateOf(prefs.quickStart) }
    var playerFile by remember { mutableStateOf(prefs.quickPlayer) }
    var worldFile by remember { mutableStateOf(prefs.quickWorld) }

    val player = players.firstOrNull { it.file == playerFile } ?: players.firstOrNull()
    val fitting = worlds.filter { player == null || it.journey == player.journey }
    val worldOptions: List<SaveFiles.Save?> = if (player == null) listOf(null) else fitting + null
    val world = when (worldFile) {
        Prefs.TITLE_ONLY -> null
        else -> fitting.firstOrNull { it.file == worldFile } ?: fitting.firstOrNull()
    }

    androidx.compose.runtime.LaunchedEffect(on, saves, player?.file, world?.file) {
        if (!on || saves == null) return@LaunchedEffect
        prefs.quickPlayer = player?.file ?: ""
        prefs.quickWorld = world?.file ?: Prefs.TITLE_ONLY
    }

    Column(Modifier.padding(12.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 8.dp)) {
                PixelText(tr("QuickStart"), size = Ts.Item)
                PixelText(
                    tr("QuickStartDescription"),
                    size = Ts.Small, color = Bl.TextFaint,
                )
            }
            SwitchSprite(on) { on = !on; prefs.quickStart = on }
        }
        if (on) {
            if (saves == null) {
                PixelText(tr("LoadingCharactersAndWorlds"), size = Ts.Small,
                    modifier = Modifier.padding(top = 10.dp))
            } else if (player == null) {
                PixelText(
                    tr("NoSavedCharacters"),
                    size = Ts.Small, color = Bl.TextDim, modifier = Modifier.padding(top = 10.dp),
                )
            } else {
                PixelText(tr("Character"), size = Ts.Small, color = Bl.TextFaint,
                    modifier = Modifier.padding(top = 10.dp))
                val pi = players.indexOf(player)
                PixelSelect(
                    saveLabel(player),
                    onPrev = { playerFile = players[(pi - 1).mod(players.size)].file },
                    onNext = { playerFile = players[(pi + 1).mod(players.size)].file },
                    modifier = Modifier.padding(top = 4.dp),
                )
                PixelText(tr("World"), size = Ts.Small, color = Bl.TextFaint,
                    modifier = Modifier.padding(top = 8.dp))
                val wi = worldOptions.indexOf(world)
                val pickWorld = { i: Int ->
                    worldFile = worldOptions[i.mod(worldOptions.size)]?.file ?: Prefs.TITLE_ONLY
                }
                PixelSelect(
                    world?.let { saveLabel(it) } ?: tr("QuickStartNone"),
                    onPrev = { pickWorld(wi - 1) },
                    onNext = { pickWorld(wi + 1) },
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (fitting.isEmpty()) {
                    PixelText(
                        if (player.journey) tr("NoSavedJourneyWorlds") else tr("NoSavedWorlds"),
                        size = Ts.Small, color = Bl.TextDim, modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
        }
    }
}

private fun saveLabel(save: SaveFiles.Save) = if (save.journey) tr("JourneyWorldLabel", save.name) else save.name

@Composable
private fun Setting(title: String, help: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.padding(12.dp).fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            PixelText(title, size = Ts.Item)
            PixelText(help, size = Ts.Small, color = Bl.TextFaint)
        }
        SwitchSprite(on, { onChange(!on) })
    }
}

@Composable
private fun SettingsGroup(vararg rows: @Composable () -> Unit) {
    PixelCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.fillMaxWidth()) {
            rows.forEachIndexed { i, row ->
                if (i > 0) SettingsDivider()
                row()
            }
        }
    }
}

@Composable
private fun SettingsDivider() {
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(2.dp).background(Bl.Panel.mix(Bl.Night, 0.45f)))
        Box(Modifier.fillMaxWidth().height(2.dp).background(Bl.Panel.mix(Color.White, 0.08f)))
    }
}

@Composable
private fun Stat(value: String, label: String, modifier: Modifier = Modifier) {
    PixelCard(modifier) {
        Column(
            Modifier.fillMaxWidth().padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PixelText(value, size = Ts.Big, color = Bl.PressedText)
            PixelText(label, size = Ts.Small, color = Bl.TextFaint)
        }
    }
}

@Composable
private fun CatalogNumbers(shell: Shell, modifier: Modifier = Modifier) {
    val total = remember(shell.downloadCounts) { shell.downloadCounts.values.sum() }
    Row(modifier.fillMaxWidth()) {
        NumberCell("${shell.catalogEntries.size}", tr("StatInCatalog"), Modifier.weight(1f))
        if (total > 0) NumberCell(formatCount(total), tr("StatDownloads"), Modifier.weight(1f))
        NumberCell("${shell.installed.size}", tr("StatInstalled"), Modifier.weight(1f))
    }
}

@Composable
private fun NumberCell(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        PixelText(value, size = Ts.Head, color = Bl.PressedText)
        PixelText(label, size = Ts.Small, color = Bl.TextFaint)
    }
}

@Composable
private fun Field(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        PixelText(label, size = Ts.Small, color = Bl.TextFaint)
        PixelText(value, size = Ts.Body, color = Bl.Text)
    }
}

@Composable
internal fun UpdateImportDialog(file: ModManifest, installed: ModManifest, onAnswer: (Boolean) -> Unit) {
    PixelDialog(tr("UpdateModQuestion"), onDismiss = { onAnswer(false) }) {
        PixelText(tr("AlreadyInstalled", installed.nameFor(UiLocalization.language)), size = Ts.Body)
        PixelText(tr("InstalledVersionAndFile", installed.version, file.version),
            size = Ts.Small, color = Bl.TextDim)
        val order = compareVersions(file.version, installed.version)
        if (order == 0) {
            PixelText(tr("SameVersionReinstall"), size = Ts.Small, color = Bl.TextFaint)
        } else if (order < 0) {
            PixelText(tr("FileOlderThanInstalled"), size = Ts.Small, color = Bl.Bad)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Cancel"), { onAnswer(false) }, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(tr("Update"), { onAnswer(true) }, Modifier.weight(1f), fill = Bl.TitleFill,
                fontSize = Ts.Body)
        }
    }
}

@Composable
private fun SubpackDialog(
    staged: ModRepository.StagedPackage,
    title: String?,
    onAnswer: (Set<String>?) -> Unit,
) {
    // Reimportar mantém a escolha: instalado vem marcado; primeira vez, todos os válidos.
    var selected by remember(staged) {
        mutableStateOf(
            staged.choices.filter { it.error == null && it.installed }
                .map { it.relPath }.toSet()
                .ifEmpty {
                    staged.choices.filter { it.error == null }.map { it.relPath }.toSet()
                },
        )
    }
    PixelDialog(tr("SubpacksTitle"), onDismiss = { onAnswer(null) }) {
        title?.let { PixelText(it, size = Ts.Body) }
        PixelText(tr("SubpacksHint"), size = Ts.Small, color = Bl.TextDim)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (choice in staged.choices) {
                val valid = choice.error == null
                val checked = choice.relPath in selected
                Row(
                    Modifier.fillMaxWidth()
                        .pixelPanel(
                            fill = if (checked) Bl.EnabledPanel else Bl.DisabledPanel,
                            raised = false,
                        )
                        .then(
                            if (valid) {
                                Modifier.pixelClickable {
                                    selected = if (checked) {
                                        selected - choice.relPath
                                    } else {
                                        selected + choice.relPath
                                    }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelText(
                        if (checked) "[x]" else "[ ]",
                        size = Ts.Body,
                        color = if (valid) Bl.PressedText else Bl.TextFaint,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        PixelText(
                            choice.name,
                            size = Ts.Body,
                            color = if (valid) Bl.Text else Bl.TextFaint,
                        )
                        PixelText(
                            listOf(choice.author, choice.version)
                                .filter { it.isNotBlank() }.joinToString(" · ") +
                                if (choice.installed) " · " + tr("SubpackInstalled") else "",
                            size = Ts.Small,
                            color = Bl.TextFaint,
                        )
                        choice.error?.let {
                            PixelText(it, size = Ts.Small, color = Bl.Bad)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Cancel"), { onAnswer(null) }, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(
                tr("InstallSelected"),
                { if (selected.isNotEmpty()) onAnswer(selected) },
                Modifier.weight(1f),
                fill = Bl.TitleFill,
                fontSize = Ts.Body,
            )
        }
    }
}
