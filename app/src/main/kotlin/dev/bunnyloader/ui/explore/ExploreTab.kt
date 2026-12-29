package dev.bunnyloader.ui.explore

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.store.RemoteStatus
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.search.ExploreSort
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.FilterTab
import dev.bunnyloader.ui.search.PackTypeTabs
import dev.bunnyloader.ui.search.SearchField
import dev.bunnyloader.ui.search.SortButton
import dev.bunnyloader.ui.search.rememberPackageSearchIndex
import dev.bunnyloader.ui.search.searchPackages
import dev.bunnyloader.ui.search.sortExplore
import dev.bunnyloader.ui.steam.SteamExplore
import dev.bunnyloader.ui.store.FeaturedCard
import dev.bunnyloader.ui.store.RemoteStatusLine
import dev.bunnyloader.ui.store.StorePullToRefresh
import dev.bunnyloader.ui.store.StoreRow
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.Prefs

private const val NEW_SPOTLIGHT = 3

@Composable
fun ExploreTab(shell: Shell, onOpen: (String) -> Unit) {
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
    val downloads = shell.online.downloadCounts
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
            FilterTab(tr("Explore"), !steamSource, Modifier.weight(1f)) { steamSource = false }
            FilterTab(tr("SteamWorkshop"), steamSource, Modifier.weight(1f)) { steamSource = true }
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
        RemoteStatusLine(shell.online, Modifier.padding(start = EdgePad, end = EdgePad, bottom = 8.dp))

        PauseListAnimations({ state.isScrollInProgress }) {
            StorePullToRefresh(shell.online, Modifier.weight(1f)) {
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
                    if (list.isEmpty() && shell.online.status != RemoteStatus.Loading) {
                        item { EmptyMessage(tr("NoPackagesMatchFilters")) }
                    }
                }
                PixelScrollbar(state, Modifier.fillMaxSize())
            }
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
