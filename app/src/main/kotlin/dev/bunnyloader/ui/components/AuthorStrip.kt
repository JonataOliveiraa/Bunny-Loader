package dev.bunnyloader.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun AuthorStrip(
    entry: Catalog.Entry,
    catalog: Catalog,
    modifier: Modifier = Modifier,
    maxLines: Int = 2,
) {
    val credits = entry.manifest.credits
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        val shown = credits.take(4)
        if (shown.isNotEmpty()) {
            Box(Modifier.width(22.dp + 15.dp * (shown.size - 1)).height(22.dp)) {
                shown.forEachIndexed { i, a ->
                    Box(Modifier.padding(start = 15.dp * i)) { AuthorAvatar(a, entry, catalog, 22.dp) }
                }
            }
        }
        PixelText(tr("ByAuthor", entry.manifest.authorLine), size = Ts.Small, color = Bl.TextFaint,
            maxLines = maxLines, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = if (shown.isEmpty()) 0.dp else 6.dp))
    }
}
