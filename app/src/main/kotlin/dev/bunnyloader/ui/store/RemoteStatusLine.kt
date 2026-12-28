package dev.bunnyloader.ui.store

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.store.RemoteStatus
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun RemoteStatusLine(shell: Shell, modifier: Modifier = Modifier) {
    val status = shell.online.status
    if (status !is RemoteStatus.Failed) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PixelText(
            tr("OnlineCatalog", status.message) +
                if (shell.online.entries.isEmpty()) "" else tr("ShowingCachedList"),
            size = Ts.Small, color = Bl.Bad, modifier = Modifier.weight(1f),
        )
        PixelButton(tr("TryAgain"), { shell.online.refresh(force = true) },
            fontSize = Ts.Small)
    }
}
