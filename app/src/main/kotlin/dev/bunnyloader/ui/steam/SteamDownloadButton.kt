package dev.bunnyloader.ui.steam

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.steam.SteamWorkshop
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun SteamDownloadButton(item: SteamWorkshop.Listing, shell: Shell, wide: Boolean) {
    val size = if (wide) Ts.Item else Ts.Small
    DownloadSlot(item.id, shell.downloads, wide = wide, size = size) {
        PixelButton(tr("SteamDownload"), { shell.downloads.start(item) }, if (wide) Modifier.fillMaxWidth() else Modifier,
            icon = R.drawable.ic_start.takeIf { wide }, fontSize = size)
    }
}
