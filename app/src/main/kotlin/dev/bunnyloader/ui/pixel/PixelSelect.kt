package dev.bunnyloader.ui.pixel

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
fun PixelSelect(value: String, onPrev: () -> Unit, onNext: () -> Unit,
                modifier: Modifier = Modifier, label: String? = null) {
    Row(
        modifier.fillMaxWidth().pixelPanel(fill = Bl.Select, raised = false).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.then(if (label != null) Modifier.semantics { contentDescription = tr("PreviousNamed", label) } else Modifier)
            .pixelClickable(onPrev).padding(8.dp)) {
            PixelIcon(R.drawable.ic_seta_esq, 22.dp)
        }
        PixelText(value, size = Ts.Item, align = TextAlign.Center,
            modifier = Modifier.weight(1f).wrapContentWidth(Alignment.CenterHorizontally))
        Box(Modifier.then(if (label != null) Modifier.semantics { contentDescription = tr("NextNamed", label) } else Modifier)
            .pixelClickable(onNext).padding(8.dp)) {
            PixelIcon(R.drawable.ic_seta_dir, 22.dp)
        }
    }
}
