package dev.bunnyloader.ui.packages

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos

internal const val MOVE_MS = 420
internal const val LIST_HEAD = 1
private val LazyListItemInfo.uidIndex get() = index - LIST_HEAD

internal fun LazyListState.anchoredAt(uid: String): Boolean =
    layoutInfo.visibleItemsInfo.firstOrNull { it.index == firstVisibleItemIndex }?.key == uid

// the list may have scrolled past the group, so the dropped card can be off screen
internal suspend fun LazyListState.reveal(index: Int) {
    withFrameNanos { }
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }
    val bottom = layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding
    when {
        item == null -> animateScrollToItem(index)
        item.offset < 0 -> animateScrollBy(item.offset.toFloat())
        item.offset + item.size > bottom -> animateScrollBy((item.offset + item.size - bottom).toFloat())
    }
}

internal class PackageDragState(private val list: LazyListState) {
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
