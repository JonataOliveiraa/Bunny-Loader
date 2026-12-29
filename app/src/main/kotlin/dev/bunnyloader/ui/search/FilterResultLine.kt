package dev.bunnyloader.ui.search

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun FilterResultLine(
    count: Int?, active: Boolean, onReset: () -> Unit, modifier: Modifier = Modifier,
    trailing: @Composable (() -> Unit)? = null,
) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PixelText(count?.let { tr(if (it == 1) "PackageCountOne" else "PackageCountOther", it) }.orEmpty(),
            size = Ts.Small, color = Bl.TextDim, modifier = Modifier.weight(1f))
        if (active) {
            Box(Modifier.pixelClickable(onReset).padding(horizontal = 8.dp, vertical = 4.dp)) {
                PixelText(tr("ClearSearch"), size = Ts.Small, color = Bl.PressedText)
            }
        }
        trailing?.invoke()
    }
}
