package dev.bunnyloader.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun SceneryCredit() {
    val uriHandler = LocalUriHandler.current
    Column(Modifier.clickable { runCatching { uriHandler.openUri("https://craftpix.net/download/49620/") } }) {
        PixelText(tr("BackgroundScenery"), size = Ts.Small, color = Bl.TextFaint)
        PixelText("CraftPix.net", size = Ts.Body, color = Bl.PressedText)
    }
}
