package dev.bunnyloader.ui.pixel

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.unit.dp
import dev.bunnyloader.ui.theme.Bl
import kotlinx.coroutines.delay

@Composable
fun PixelScrollbar(state: ScrollState, modifier: Modifier = Modifier) {
    Scrollbar(
        scrolling = state.isScrollInProgress,
        value = { state.value },
        max = { state.maxValue },
        viewport = { state.viewportSize },
        modifier = modifier,
    )
}

@Composable
fun PixelScrollbar(state: LazyListState, modifier: Modifier = Modifier) {
    Scrollbar(
        scrolling = state.isScrollInProgress,
        value = {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo
            val avg = if (visible.isEmpty()) 0 else visible.sumOf { it.size } / visible.size
            state.firstVisibleItemIndex * avg + state.firstVisibleItemScrollOffset
        },
        max = {
            val info = state.layoutInfo
            val visible = info.visibleItemsInfo
            val avg = if (visible.isEmpty()) 0 else visible.sumOf { it.size } / visible.size
            (info.totalItemsCount * avg - info.viewportSize.height).coerceAtLeast(1)
        },
        viewport = { state.layoutInfo.viewportSize.height },
        modifier = modifier,
    )
}

@Composable
private fun Scrollbar(
    scrolling: Boolean,
    value: () -> Int,
    max: () -> Int,
    viewport: () -> Int,
    modifier: Modifier = Modifier,
) {
    var show by remember { mutableStateOf(false) }
    val alpha by animateFloatAsState(if (show) 1f else 0f, label = "scrollbar")

    LaunchedEffect(scrolling) {
        if (!scrolling) delay(900)
        show = scrolling
    }

    Canvas(modifier.fillMaxHeight().wrapContentWidth(Alignment.End).width(4.dp)) {
        if (alpha == 0f) return@Canvas
        val v = value()
        val m = max().coerceAtLeast(1)
        val port = viewport().coerceAtLeast(1)
        val total = port + m
        val thumb = size.height * (port.toFloat() / total).coerceAtMost(1f)
        val y = (v.toFloat() / m).coerceIn(0f, 1f) * (size.height - thumb)
        drawRect(Bl.ButtonPressed.copy(alpha = alpha * 0.9f), Offset(0f, y), Size(size.width, thumb))
    }
}
