package dev.bunnyloader.ui

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import dev.bunnyloader.ui.pixel.PauseListAnimations
import dev.bunnyloader.ui.pixel.PixelScrollbar
import dev.bunnyloader.ui.theme.EdgePad
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlinx.coroutines.launch

internal const val MOVE_MS = 420
private const val LIST_HEAD = 1
private const val HEAD_KEY = "list-head"
private val LazyListItemInfo.uidIndex get() = index - LIST_HEAD

internal fun LazyListState.anchoredAt(uid: String): Boolean =
    layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItemIndex }?.key == uid

// the list may have scrolled past the group, so the dropped card can be off screen
private suspend fun LazyListState.reveal(index: Int) {
    withFrameNanos { }
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    val bottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    when {
        item == null -> animateScrollToItem(index)
        item.offset < 0 -> animateScrollBy(item.offset.toFloat())
        item.offset + item.size > bottom -> animateScrollBy((item.offset + item.size - bottom).toFloat())
    }
}

@Suppress("DEPRECATION")
private fun vibrateDragStart(vibrator: Vibrator?) {
    if (vibrator?.hasVibrator() != true) return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        vibrator.vibrate(VibrationEffect.createOneShot(40L, VibrationEffect.DEFAULT_AMPLITUDE))
    } else {
        vibrator.vibrate(40L)
    }
}

private data class PackageDrag(
    val uid: String, val from: Int, val height: Int,
    val top: Float, val to: Int, val uids: List<String>,
    val enabledUids: Set<String>, val allowedIndices: Set<Int>,
    val highest: Float = top, val lowest: Float = top,
)

private class PackageDragState(private val list: LazyListState) {
    var current by mutableStateOf<PackageDrag?>(null)
        private set

    fun start(y: Float, uids: List<String>, enabledUids: Set<String>): Boolean {
        val info = list.layoutInfo
        val contentY = y + info.viewportStartOffset
        val item = info.visibleItemsInfo.firstOrNull { contentY >= it.offset && contentY < it.offset + it.size }
            ?: return false
        val uid = item.key as? String ?: return false
        if (uids.getOrNull(item.uidIndex) != uid) return false
        val allowed = uids.indices.filter { (uids[it] in enabledUids) == (uid in enabledUids) }.toSet()
        current = PackageDrag(uid, item.uidIndex, item.size, (item.offset - info.viewportStartOffset).toFloat(),
            item.uidIndex, uids, enabledUids, allowed)
        return true
    }

    fun move(delta: Float) {
        current = current?.let {
            val top = it.top + delta
            it.copy(top = top, highest = minOf(it.highest, top), lowest = maxOf(it.lowest, top))
        }
        updateTarget()
    }

    fun updateTarget() {
        val drag = current ?: return
        val info = list.layoutInfo
        val slots = info.visibleItemsInfo.filter { it.uidIndex >= 0 }
            .map { PackageDragSlot(it.uidIndex, it.offset - info.viewportStartOffset, it.size) }
        if (slots.none { it.index in drag.allowedIndices }) return
        current = drag.copy(to = packageDropIndex(drag.from, drag.top + drag.height / 2f, slots, drag.allowedIndices))
    }

    fun scrollPull(edge: Float, slop: Float): Float {
        val drag = current ?: return 0f
        val info = list.layoutInfo
        val pull = packageEdgePull(
            drag.top, drag.height.toFloat(), info.beforeContentPadding.toFloat(),
            (info.viewportEndOffset - info.viewportStartOffset - info.afterContentPadding).toFloat(), edge)
        // a card picked up beside the edge waits until it is dragged that way
        return when {
            pull < 0f && drag.top < drag.lowest - slop && list.canScrollBackward -> pull
            pull > 0f && drag.top > drag.highest + slop && list.canScrollForward -> pull
            else -> 0f
        }
    }

    fun finish(): Pair<String, String>? {
        val drag = current
        current = null
        return drag?.takeIf { it.highest != it.lowest }?.let { it.uid to it.uids[it.to] }
    }

    fun cancel() { current = null }
}

@Composable
internal fun DraggablePackageList(
    state: LazyListState,
    uids: List<String>,
    enabledUids: Set<String>,
    reorderEnabled: Boolean,
    onDrop: (String, String) -> Unit,
    animateMoves: Boolean = false,
    raisedUid: String? = null,
    modifier: Modifier = Modifier,
    empty: @Composable () -> Unit,
    row: @Composable (Int, Modifier, Boolean) -> Unit,
) {
    val drag = remember(state) { PackageDragState(state) }
    val latestUids by rememberUpdatedState(uids)
    val latestEnabled by rememberUpdatedState(enabledUids)
    val latestDrop by rememberUpdatedState(onDrop)
    val active = drag.current?.takeIf { reorderEnabled && it.uids == uids && it.enabledUids == enabledUids }
    val context = LocalContext.current
    val vibrator = remember(context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            context.getSystemService(Vibrator::class.java)
        }
    }
    val gap = with(LocalDensity.current) { 8.dp.toPx() }
    val edge = with(LocalDensity.current) { 20.dp.toPx() }
    val slop = with(LocalDensity.current) { 8.dp.toPx() }
    val slow = with(LocalDensity.current) { 120.dp.toPx() }
    val fast = with(LocalDensity.current) { 1100.dp.toPx() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(uids, enabledUids, reorderEnabled) { drag.cancel() }
    LaunchedEffect(drag.current?.uid) {
        if (drag.current == null) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (drag.current != null) {
            val now = withFrameNanos { it }
            val seconds = ((now - last) / 1e9f).coerceAtMost(0.05f)
            last = now
            val pull = drag.scrollPull(edge, slop)
            if (pull != 0f) {
                state.scrollBy(sign(pull) * (slow + (fast - slow) * pull * pull) * seconds)
                drag.updateTarget()
            }
        }
    }
    PauseListAnimations({ state.isScrollInProgress || drag.current != null }) {
        Box(modifier.clipToBounds()) {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize().then(if (reorderEnabled) Modifier.pointerInput(drag) {
                    detectDragGesturesAfterLongPress(
                        onDragStart = { if (drag.start(it.y, latestUids, latestEnabled)) vibrateDragStart(vibrator) },
                        onDrag = { change, amount -> if (drag.current != null) { change.consume(); drag.move(amount.y) } },
                        onDragEnd = {
                            if (drag.current?.uids == latestUids && drag.current?.enabledUids == latestEnabled) {
                                drag.finish()?.let { (uid, target) ->
                                    val slot = latestUids.indexOf(target) + LIST_HEAD
                                    if (target != uid) {
                                        // keep the scroll position, not the first card's key
                                        state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                                        latestDrop(uid, target)
                                    }
                                    scope.launch { state.reveal(slot) }
                                }
                            } else drag.cancel()
                        },
                        onDragCancel = { drag.cancel() },
                    )
                } else Modifier),
                contentPadding = PaddingValues(start = EdgePad, end = EdgePad, top = 1.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                userScrollEnabled = active == null,
            ) {
                item(key = HEAD_KEY, contentType = "head") { Spacer(Modifier.fillMaxWidth().height(1.dp)) }
                itemsIndexed(uids, key = { _, uid -> uid }, contentType = { _, _ -> "package" }) { index, uid ->
                    val moving = active
                    val place = Modifier.animateItem(
                        fadeInSpec = null,
                        placementSpec = if (animateMoves && moving == null) tween(MOVE_MS, easing = FastOutSlowInEasing) else snap(),
                        fadeOutSpec = null,
                    )
                    row(index, place.zIndex(if (animateMoves && uid == raisedUid) 1f else 0f).graphicsLayer {
                        alpha = if (uid == moving?.uid) 0f else 1f
                        translationY = moving?.let { packageDragShift(index, it.from, it.to, it.height + gap) } ?: 0f
                    }, false)
                }
                if (uids.isEmpty()) item { empty() }
            }
            PixelScrollbar(state, Modifier.fillMaxSize())
            active?.let { moving ->
                Box(Modifier.offset { IntOffset(0, moving.top.roundToInt()) }.padding(horizontal = EdgePad)) {
                    row(moving.from, Modifier, true)
                }
            }
        }
    }
}
