package dev.bunnyloader.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.game.BootLog
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

/** The report of the last time the game opened; [log] is empty until asked for. */
@Composable
internal fun DiagnosticsCard(log: String, onLog: (String) -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    PixelCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            PixelText(
                tr("DiagnosticsDescription"),
                size = Ts.Small, color = Bl.TextDim,
            )
            Row(
                Modifier.padding(top = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelButton(tr("ViewReport"), { onLog(BootLog.read(ctx)) },
                    fontSize = Ts.Small)
                if (log.isNotEmpty()) {
                    PixelButton(tr("Copy"), {
                        clipboard.setText(AnnotatedString(log))
                    }, fontSize = Ts.Small)
                }
            }
            if (log.isNotEmpty()) {
                Box(
                    Modifier.fillMaxWidth().padding(top = 10.dp)
                        .pixelPanel(fill = Bl.FrameFill, raised = false).padding(8.dp)
                ) {
                    Text(log, fontSize = Ts.Tiny.sp, color = Bl.TextDim)
                }
            }
        }
    }
}
