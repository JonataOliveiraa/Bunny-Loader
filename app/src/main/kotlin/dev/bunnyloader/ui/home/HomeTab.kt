package dev.bunnyloader.ui.home

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.store.RemoteCatalog
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.store.RemoteStatusLine
import dev.bunnyloader.ui.store.StorePullToRefresh
import dev.bunnyloader.ui.store.StoreRow
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts

private const val POPULAR_COUNT = RemoteCatalog.POPULAR_LIMIT

@Composable
fun HomeTab(shell: Shell, onOpen: (String) -> Unit) {
    val sway = remember { LogoSway() }
    val scroll = rememberLazyListState()
    val catalogEntries = shell.catalogEntries
    val featured = remember(shell.online.featured, catalogEntries, shell.library.bundled) {
        shell.online.featured.mapNotNull { uid -> catalogEntries.firstOrNull { it.uid == uid } }
            .ifEmpty {
                listOfNotNull(shell.library.bundled.firstOrNull { it.manifest.featured } ?: shell.library.bundled.firstOrNull())
            }
    }
    val counts = shell.online.downloadCounts
    val curated = remember(shell.online.popular, catalogEntries) {
        shell.online.popular.mapNotNull { uid -> catalogEntries.firstOrNull { it.uid == uid } }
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
        StorePullToRefresh(shell.online, Modifier.fillMaxSize()) {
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

@Composable
private fun HomeHeader(shell: Shell, sway: LogoSway) {
    Column {
        TitleLogo(sway)
        RemoteStatusLine(shell.online, Modifier.padding(horizontal = EdgePad).padding(top = 6.dp))
    }
}
