package dev.bunnyloader.ui.steam

import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.FilterTab
import dev.bunnyloader.ui.search.SortButton
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.delay

@Composable
internal fun SteamExplore(
    shell: Shell, query: String, onQuery: (String) -> Unit, modifier: Modifier = Modifier,
) {
    val state = shell.steam.listState

    LaunchedEffect(query, shell.steam.tags, shell.steam.sort) {
        delay(450)
        // same search on return: keep the scroll
        if (shell.steam.load(query, reset = true)) state.scrollToItem(0)
    }
    LaunchedEffect(state, shell.steam.items.size, shell.steam.loading, shell.steam.ended) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last ->
                if (last >= shell.steam.items.size - 10 && shell.steam.items.isNotEmpty()) {
                    shell.steam.load(query)
                }
            }
    }
    Column(modifier.fillMaxWidth()) {
        SteamTagFilter(shell.steam.tags, shell.steam::toggleTag, Modifier.padding(bottom = 8.dp))
        FilterResultLine(shell.steam.total, query.isNotBlank() || shell.steam.tags.isNotEmpty(),
            { onQuery(""); shell.steam.toggleTag(null) },
            Modifier.padding(horizontal = EdgePad, vertical = 6.dp)) {
            SortButton(shell.steam.sort, SteamWorkshop.Sort.entries, {
                tr(if (it == SteamWorkshop.Sort.TREND && query.isNotBlank()) "SortRelevance" else it.label)
            }) { shell.steam.sort = it }
        }
        shell.steam.error?.let { message ->
            Row(
                Modifier.fillMaxWidth().padding(horizontal = EdgePad, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PixelText(tr("Failed", message), size = Ts.Small, color = Bl.Bad,
                    modifier = Modifier.weight(1f))
                PixelButton(tr("TryAgain"), {
                    // keeps the pages already loaded
                    shell.steam.load(query, reset = shell.steam.items.isEmpty(), retry = true)
                }, fontSize = Ts.Small)
            }
        }
        Box(Modifier.weight(1f)) {
            PauseListAnimations({ state.isScrollInProgress }) {
                LazyColumn(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = EdgePad, end = EdgePad, bottom = 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item(key = "steam-about", contentType = "about") {
                        PixelText(tr("SteamAbout"), size = Ts.Small, color = Bl.TextDim)
                    }
                    items(shell.steam.items, key = { "steam:" + it.id }, contentType = { "steam" }) { item ->
                        SteamRow(item, shell)
                    }
                    if (shell.steam.loading) {
                        item(key = "steam-loading", contentType = "loading") {
                            PixelText(tr("SteamLoading"), size = Ts.Small, color = Bl.TextDim,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                align = TextAlign.Center)
                        }
                    } else if (shell.steam.items.isEmpty() && shell.steam.error == null) {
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
private fun SteamTagFilter(selected: Set<SteamTag>, onToggle: (SteamTag?) -> Unit, modifier: Modifier) {
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = EdgePad),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        FilterTab(tr("FilterAll"), selected.isEmpty(), Modifier) { onToggle(null) }
        for (tag in SteamTag.FILTERS) {
            FilterTab(tr(tag.label), tag in selected, Modifier) { onToggle(tag) }
        }
    }
}
