package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.LocalRemoteMedia
import dev.bunnyloader.ui.components.ModBanner
import dev.bunnyloader.ui.components.ModIcon
import dev.bunnyloader.ui.components.RoundIcon
import dev.bunnyloader.ui.pixel.pixelClickable

@Composable
internal fun ModCover(entry: Catalog.Entry, shell: Shell, onBack: () -> Unit, onOpenPicture: (String?) -> Unit) {
    var favorite by remember { mutableStateOf(false) }
    val media = LocalRemoteMedia.current(entry)
    Box(Modifier.fillMaxWidth()) {
        ModBanner(entry, shell.catalog, Modifier.fillMaxWidth().height(170.dp)
            .then(if (media.bannerAsset != null) Modifier.pixelClickable { onOpenPicture(media.bannerAsset) }
            else Modifier))
        Row(
            Modifier.fillMaxWidth().padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            RoundIcon(R.drawable.ic_seta_esq, onBack)
            RoundIcon(
                if (favorite) R.drawable.ic_fav_on else R.drawable.ic_fav_off,
                { favorite = !favorite },
            )
        }
        Box(
            Modifier.align(Alignment.BottomStart).offset(x = 8.dp, y = 26.dp)
                .then(if (media.iconAsset != null) Modifier.pixelClickable { onOpenPicture(media.iconAsset) }
                else Modifier),
        ) {
            ModIcon(entry, shell.catalog, 68.dp)
        }
    }
}
