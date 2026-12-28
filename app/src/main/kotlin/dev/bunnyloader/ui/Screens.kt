package dev.bunnyloader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.store.RemoteCatalog
import dev.bunnyloader.store.RemoteStatus
import dev.bunnyloader.ui.components.DownloadCount
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.search.ExploreSort
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.PackTypeTabs
import dev.bunnyloader.ui.search.SearchField
import dev.bunnyloader.ui.search.SortButton
import dev.bunnyloader.ui.search.rememberPackageSearchIndex
import dev.bunnyloader.ui.search.searchPackages
import dev.bunnyloader.ui.search.sortExplore
import dev.bunnyloader.ui.store.FeaturedCard
import dev.bunnyloader.ui.store.RemoteStatusLine
import dev.bunnyloader.ui.store.StorePullToRefresh
import dev.bunnyloader.ui.store.StoreRow
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.Prefs
import dev.bunnyloader.util.formatSize
import kotlinx.coroutines.delay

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
private fun NewModsTitle() {
    Box(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp)) {
        Box(Modifier.pixelPanel(fill = Bl.NewTitleFill)
            .padding(horizontal = 12.dp, vertical = 5.dp)) {
            PixelText(tr("NewInCatalog"), size = Ts.Head, color = Bl.Text)
        }
    }
}
