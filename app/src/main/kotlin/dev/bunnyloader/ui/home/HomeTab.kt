package dev.bunnyloader.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.OnlineCatalog
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.store.RemoteCatalog
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.store.FeaturedCard
import dev.bunnyloader.ui.store.RemoteStatusLine
import dev.bunnyloader.ui.store.StorePullToRefresh
import dev.bunnyloader.ui.store.StoreRow
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.delay

private const val FEATURED_TURN_MS = 7_000L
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
                item(key = "header") { HomeHeader(shell.online, sway) }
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
private fun HomeHeader(online: OnlineCatalog, sway: LogoSway) {
    Column {
        TitleLogo(sway)
        RemoteStatusLine(online, Modifier.padding(horizontal = EdgePad).padding(top = 6.dp))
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
