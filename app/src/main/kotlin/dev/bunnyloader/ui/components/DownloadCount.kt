package dev.bunnyloader.ui.components

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.formatCount

@Composable
fun DownloadCount(count: Long, modifier: Modifier = Modifier, color: Color = Bl.TextFaint) {
    val description = tr("DownloadCount", count)
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PixelIcon(R.drawable.ic_download, 14.dp)
        PixelText(formatCount(count), size = Ts.Small, color = color, modifier = Modifier.padding(start = 4.dp))
    }
}
