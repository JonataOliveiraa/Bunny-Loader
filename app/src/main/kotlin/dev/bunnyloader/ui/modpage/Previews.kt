package dev.bunnyloader.ui.modpage

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pictures.PictureFrames
import dev.bunnyloader.ui.pictures.rememberPackagePicture
import dev.bunnyloader.ui.pixel.SectionTitle
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.pixel.pixelClickable

@Composable
internal fun Previews(previews: List<String>, catalog: Catalog, version: String, onOpen: (String) -> Unit) {
    if (previews.isEmpty()) return
    SectionTitle(tr("Images"))
    LazyRow(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(previews, key = { it }) { p ->
            val picture = rememberPackagePicture(catalog, p, version)
            val first = picture?.frames?.first()
            if (picture != null && first != null) {
                val width = 92.dp * first.width / first.height.coerceAtLeast(1)
                PictureFrames(picture, Modifier.size(width + 4.dp, 96.dp).framePanel()
                    .pixelClickable { onOpen(p) }.padding(2.dp))
            } else {
                Spacer(Modifier.size(160.dp, 96.dp).framePanel())
            }
        }
    }
}
