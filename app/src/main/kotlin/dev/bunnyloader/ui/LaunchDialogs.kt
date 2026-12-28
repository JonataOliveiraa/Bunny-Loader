package dev.bunnyloader.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.bunnyloader.game.Eligibility
import dev.bunnyloader.localization.LanguageNames
import dev.bunnyloader.localization.UiLocalization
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

@Composable
fun LanguageConfirmDialog(onConfirm: () -> Unit) {
    val context = LocalContext.current
    val current = UiLocalization.language
    val confirm = {
        UiLocalization.select(context, current)
        onConfirm()
    }
    PixelDialog(tr("Language"), onDismiss = confirm) {
        PixelText(tr("LanguageConfirmDescription"), size = Ts.Small, color = Bl.TextFaint)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (pair in LanguageNames.chunked(2)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((code, name) in pair) {
                        val on = code == current
                        PixelButton(
                            name, { UiLocalization.select(context, code) }, Modifier.weight(1f),
                            fill = if (on) Bl.ButtonPressed else Bl.Button,
                            textColor = if (on) Bl.PressedText else Bl.Text,
                            fontSize = Ts.Body,
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        Spacer(Modifier.height(2.dp))
        PixelButton(tr("Confirm"), confirm, Modifier.fillMaxWidth())
    }
}
