package dev.bunnyloader.ui.imports

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

@Composable
internal fun SubpackDialog(
    staged: ModRepository.StagedPackage,
    title: String?,
    onAnswer: (Set<String>?) -> Unit,
) {
    // Reimportar mantém a escolha: instalado vem marcado; primeira vez, todos os válidos.
    var selected by remember(staged) {
        mutableStateOf(
            staged.choices.filter { it.error == null && it.installed }
                .map { it.relPath }.toSet()
                .ifEmpty {
                    staged.choices.filter { it.error == null }.map { it.relPath }.toSet()
                },
        )
    }
    PixelDialog(tr("SubpacksTitle"), onDismiss = { onAnswer(null) }) {
        title?.let { PixelText(it, size = Ts.Body) }
        PixelText(tr("SubpacksHint"), size = Ts.Small, color = Bl.TextDim)
        Column(
            Modifier.fillMaxWidth().heightIn(max = 360.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (choice in staged.choices) {
                val valid = choice.error == null
                val checked = choice.relPath in selected
                Row(
                    Modifier.fillMaxWidth()
                        .pixelPanel(
                            fill = if (checked) Bl.EnabledPanel else Bl.DisabledPanel,
                            raised = false,
                        )
                        .then(
                            if (valid) {
                                Modifier.pixelClickable {
                                    selected = if (checked) {
                                        selected - choice.relPath
                                    } else {
                                        selected + choice.relPath
                                    }
                                }
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelText(
                        if (checked) "[x]" else "[ ]",
                        size = Ts.Body,
                        color = if (valid) Bl.PressedText else Bl.TextFaint,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                    Column(Modifier.weight(1f)) {
                        PixelText(
                            choice.name,
                            size = Ts.Body,
                            color = if (valid) Bl.Text else Bl.TextFaint,
                        )
                        PixelText(
                            listOf(choice.author, choice.version)
                                .filter { it.isNotBlank() }.joinToString(" · ") +
                                if (choice.installed) " · " + tr("SubpackInstalled") else "",
                            size = Ts.Small,
                            color = Bl.TextFaint,
                        )
                        choice.error?.let {
                            PixelText(it, size = Ts.Small, color = Bl.Bad)
                        }
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Cancel"), { onAnswer(null) }, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(
                tr("InstallSelected"),
                { if (selected.isNotEmpty()) onAnswer(selected) },
                Modifier.weight(1f),
                fill = Bl.TitleFill,
                fontSize = Ts.Body,
            )
        }
    }
}
