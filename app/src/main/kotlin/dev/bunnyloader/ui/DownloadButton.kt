package dev.bunnyloader.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.work.PackageDownload
import dev.bunnyloader.work.label
import dev.bunnyloader.work.running

/** [idle] until this package starts, then how its own download is going. */
@Composable
internal fun DownloadSlot(
    id: String, shell: Shell, modifier: Modifier = Modifier, wide: Boolean = true, size: Int = Ts.Item,
    idle: @Composable () -> Unit,
) {
    val state = shell.download(id)
    if (state == null || !state.running) {
        idle()
        return
    }
    val progress = when (state) {
        is PackageDownload.Downloading -> state.progress
        PackageDownload.Installing -> 1f
        else -> 0f
    }
    Row(modifier.height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(
            (if (wide) Modifier.weight(1f) else Modifier.widthIn(min = 150.dp)).pixelPanel(Bl.FrameFill, raised = false),
            contentAlignment = Alignment.Center,
        ) {
            Box(Modifier.matchParentSize().padding(3.dp)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).background(Bl.Good))
            }
            PixelText(state.label(), size = size, maxLines = 1,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp))
        }
        if (state != PackageDownload.Installing) {
            Box(
                Modifier.fillMaxHeight().width(40.dp).pixelPanel(fill = Bl.Button)
                    .semantics { contentDescription = tr("Cancel") }
                    .pixelClickable { shell.cancelDownload(id) },
                contentAlignment = Alignment.Center,
            ) { PixelIcon(R.drawable.ic_fechar, 16.dp) }
        }
    }
}

@Composable
internal fun DownloadResult(id: String, shell: Shell, modifier: Modifier = Modifier, onlyFailure: Boolean = false) {
    val result = shell.download(id) as? PackageDownload.Finished ?: return
    if (result.ok && onlyFailure) return
    PixelText(result.message, size = Ts.Small, color = if (result.ok) Bl.PressedText else Bl.Bad,
        modifier = modifier.padding(top = 6.dp))
}
