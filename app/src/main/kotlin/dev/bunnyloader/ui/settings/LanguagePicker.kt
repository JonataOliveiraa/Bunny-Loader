package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.LanguageNames
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelSelect
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun LanguagePicker() {
    val context = LocalContext.current
    val options = listOf("") + LanguageNames.map { it.first }
    val names = listOf(tr("Automatic")) + LanguageNames.map { it.second }
    val index = options.indexOf(UiLocalization.choice).coerceAtLeast(0)
    PixelCard(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            PixelText(tr("Language"), size = Ts.Item)
            PixelText(
                tr("LanguageDescription"),
                size = Ts.Small, color = Bl.TextFaint,
            )
            PixelSelect(
                names[index],
                label = tr("Language"),
                onPrev = { UiLocalization.select(context, options[(index - 1).mod(options.size)]) },
                onNext = { UiLocalization.select(context, options[(index + 1).mod(options.size)]) },
                modifier = Modifier.padding(top = 10.dp),
            )
        }
    }
}
