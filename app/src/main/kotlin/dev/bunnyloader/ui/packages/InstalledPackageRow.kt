package dev.bunnyloader.ui.packages

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import dev.bunnyloader.launcher.PackageLibrary
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.ModRow
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.pixel.selectedBorder
import dev.bunnyloader.ui.theme.Bl

/** An installed package: its color says if it is on, and it turns to dust when removed. */
@Composable
internal fun InstalledPackageRow(
    entry: Catalog.Entry, catalog: Catalog, library: PackageLibrary, preview: Boolean, selected: Boolean,
    modifier: Modifier, onClick: () -> Unit, onToggle: () -> Unit, besideIcon: @Composable (() -> Unit)?,
) {
    val on = entry.uid in library.enabled
    val dust = if (entry.uid in library.removing) rememberDust(entry.uid) else null
    Box(modifier) {
        ModRow(
            entry, catalog, onClick,
            (if (preview || selected) Modifier.selectedBorder() else Modifier)
                .then(if (dust != null) Modifier.erasedBy(dust) else Modifier),
            fill = if (preview) Bl.PressedBorder else if (on) Bl.EnabledPanel else Bl.DisabledPanel,
            faint = if (preview) Bl.Text else Bl.TextFaint,
            besideIcon = besideIcon,
        ) {
            SwitchSprite(on, onToggle)
        }
        if (dust != null) DustOverlay(entry.uid, dust)
    }
}
