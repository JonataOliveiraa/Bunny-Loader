package dev.bunnyloader.ui.launcher

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.game.Eligibility
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
fun GameBlockedDialog(status: Eligibility.Status, onDismiss: () -> Unit) {
    val context = LocalContext.current
    PixelDialog(tr(status.titleKey), onDismiss = onDismiss) {
        PixelText(tr(status.messageKey), size = Ts.Body, color = Bl.TextFaint)
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Close"), onDismiss, Modifier.weight(1f))
            if (status == Eligibility.Status.NOT_INSTALLED) {
                PixelButton(tr("OpenPlayStore"), {
                    Eligibility.openStore(context)
                    onDismiss()
                }, Modifier.weight(1f))
            }
        }
    }
}
