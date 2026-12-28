package dev.bunnyloader.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.store.FeaturedCard
import dev.bunnyloader.ui.theme.Bl
import kotlinx.coroutines.delay

private const val FEATURED_TURN_MS = 7_000L

@Composable
internal fun FeaturedCarousel(entries: List<Catalog.Entry>, shell: Shell, onOpen: (String) -> Unit) {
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
