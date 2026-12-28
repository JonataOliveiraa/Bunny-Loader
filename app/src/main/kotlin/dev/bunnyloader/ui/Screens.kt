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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.steam.SteamTag
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.components.DownloadCount
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.explore.SourceTab
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.SortButton
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.formatSize
import kotlinx.coroutines.delay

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
internal fun SteamExplore(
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
