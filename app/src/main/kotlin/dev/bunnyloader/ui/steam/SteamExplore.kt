package dev.bunnyloader.ui.steam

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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.SortButton
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.delay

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
                    contentPadding = PaddingValues(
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
