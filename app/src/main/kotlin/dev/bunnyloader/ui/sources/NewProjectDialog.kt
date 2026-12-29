package dev.bunnyloader.ui.sources

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.launcher.SourceProjects
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.sources.ModSources
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

/** Always in the screen, so what was typed is still there after the dialog closes. */
@Composable
internal fun NewProjectDialog(
    visible: Boolean, sources: SourceProjects, onDismiss: () -> Unit,
    onCreated: (project: ModSources.Project, open: Boolean) -> Unit,
) {
    var id by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var sword by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    if (!visible) return
    val create = { open: Boolean ->
        if (!sources.busy) {
            onDismiss()
            sources.create(id, name, author, sword, UiLocalization.language, location) { project ->
                id = ""; name = ""; author = ""; sword = ""
                onCreated(project, open)
            }
        }
    }
    PixelDialog(tr("CreateMod"), onDismiss = onDismiss) {
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SourceField(tr("InternalName"), id) { id = it }
            SourceField(tr("ModName"), name) { name = it }
            SourceField(tr("Author"), author) { author = it }
            SourceField(tr("BasicSwordName"), sword) { sword = it }
            PixelText(tr("ProjectLocation"), size = Ts.Small)
            for (folder in sources.folders) {
                PixelButton((if (location == folder.id) "✓ " else "") + folder.label,
                    { location = folder.id }, Modifier.fillMaxWidth(), fontSize = Ts.Tiny)
            }
            PixelButton(tr("Create"), { create(false) }, Modifier.fillMaxWidth(), fontSize = Ts.Small)
            PixelButton(tr("CreateAndOpenInEditor"), { create(true) }, Modifier.fillMaxWidth(), fontSize = Ts.Small)
        }
    }
}

@Composable
private fun SourceField(label: String, value: String, onChange: (String) -> Unit) {
    PixelText(label, size = Ts.Small, color = Bl.TextFaint)
    BasicTextField(value, onChange, singleLine = true,
        textStyle = TextStyle(color = Bl.Text, fontSize = Ts.Body.sp), cursorBrush = SolidColor(Bl.PressedText),
        modifier = Modifier.fillMaxWidth().pixelPanel(fill = Bl.FrameFill, raised = false).padding(10.dp))
}
