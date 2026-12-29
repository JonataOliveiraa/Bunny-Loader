package dev.bunnyloader.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.LocalAnimationsPaused
import kotlinx.coroutines.flow.first

val LocalRemoteFiles = staticCompositionLocalOf<(String, List<String>) -> Unit> {
    { _, _ -> }
}

val LocalRemoteMedia = staticCompositionLocalOf<(Catalog.Entry) -> Catalog.Entry> {
    { it }
}

internal suspend fun awaitListIdle(paused: () -> Boolean) {
    if (paused()) snapshotFlow { paused() }.first { !it }
}

@Composable
internal fun RequestMedia(uid: String, version: String, file: String) {
    val request = LocalRemoteFiles.current
    val paused = LocalAnimationsPaused.current
    LaunchedEffect(uid, version, file) {
        awaitListIdle(paused)
        request(uid, listOf(file))
    }
}
