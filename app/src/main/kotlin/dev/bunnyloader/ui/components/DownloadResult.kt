package dev.bunnyloader.ui.components

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.launcher.LauncherDownloads
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.work.PackageDownload

@Composable
internal fun DownloadResult(id: String, downloads: LauncherDownloads, modifier: Modifier = Modifier, onlyFailure: Boolean = false) {
    val result = downloads[id] as? PackageDownload.Finished ?: return
    if (result.ok && onlyFailure) return
    PixelText(result.message, size = Ts.Small, color = if (result.ok) Bl.PressedText else Bl.Bad,
        modifier = modifier.padding(top = 6.dp))
}
