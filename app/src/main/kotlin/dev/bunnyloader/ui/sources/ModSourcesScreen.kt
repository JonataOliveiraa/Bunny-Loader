package dev.bunnyloader.ui.sources

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.SourceProjects
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.sources.ModSources
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts

@Composable
fun ModSourcesScreen(sources: SourceProjects, onBack: () -> Unit) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var exportProject by rememberSaveable { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    val busy = sources.busy
    val visible = LocalTabVisible.current
    BackHandler(enabled = visible) { onBack() }
    LaunchedEffect(visible) { if (visible) sources.refresh() }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val key = exportProject
        exportProject = null
        if (uri != null && key != null) sources.build(key, false, uri)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = EdgePad)) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.semantics { contentDescription = tr("Back") }.pixelClickable(onBack).padding(8.dp)) {
                PixelIcon(R.drawable.ic_seta_esq, 18.dp)
            }
            PixelText(tr("ModSources"), size = Ts.Head, modifier = Modifier.padding(start = 8.dp))
        }
        if (busy) PixelText(tr("Working"), size = Ts.Small, color = Bl.TextFaint)
        (localError ?: sources.message)?.takeIf { it.isNotBlank() }?.let {
            PixelText(it, size = Ts.Small, color = Bl.TextDim, modifier = Modifier.padding(bottom = 8.dp))
        }
        SourceSearchField(query, { query = it })
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.semantics { contentDescription = tr("RefreshList") }
                .pixelClickable { if (!busy) sources.refresh() }.padding(10.dp)) {
                PixelIcon(R.drawable.ic_refresh, 20.dp)
            }
            PixelButton(tr("SourceLocations"), { settings = true }, Modifier.weight(1f), fontSize = Ts.Tiny)
            PixelButton(tr("CreateMod"), { if (!busy) creating = true }, Modifier.weight(1f), fontSize = Ts.Tiny)
        }
        val filtered = filterSourceProjects(sources.projects, query, UiLocalization.language)
        if (filtered.isEmpty() && !busy) {
            PixelText(if (sources.projects.isEmpty()) tr("NoProjects")
                else tr("NoProjectsMatch"), size = Ts.Body)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(bottom = 12.dp)) {
            items(filtered, key = { "${it.sourceRoot}:${it.key}" }) { entry ->
                SourceProjectCard(entry, sources, onError = { localError = it }, onExport = {
                    exportProject = entry.key
                    exporter.launch("${entry.manifest?.id ?: "mod"}.bl")
                })
            }
        }
    }
    NewProjectDialog(creating, sources, onDismiss = { creating = false }) { project, open ->
        query = ""
        if (open) localError = if (sources.openInEditor(project)) null else tr("EditorUnavailable")
    }
    if (settings) PixelDialog(tr("SourceLocations"), onDismiss = { settings = false }) {
        SourceLocationsSettings(sources)
    }
}

internal fun filterSourceProjects(
    projects: List<ModSources.Project>, query: String, language: String,
): List<ModSources.Project> {
    val term = TerrariaTags.plain(query).trim()
    if (term.isEmpty()) return projects
    return projects.filter { entry ->
        listOf(entry.manifest?.nameFor(language) ?: entry.name, entry.name, entry.manifest?.id.orEmpty(),
            entry.manifest?.author.orEmpty()).any { TerrariaTags.plain(it).contains(term, ignoreCase = true) }
    }
}

@Composable
private fun SourceSearchField(value: String, onChange: (String) -> Unit) {
    Row(Modifier.fillMaxWidth().pixelPanel(fill = Bl.Select, raised = false).padding(9.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PixelIcon(R.drawable.ic_lupa, 18.dp, Modifier.padding(end = 6.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) PixelText(tr("SearchProjects"), size = Ts.Tiny, color = Bl.TextMuted)
            BasicTextField(value, onChange, singleLine = true,
                textStyle = TextStyle(color = Bl.Text, fontSize = Ts.Small.sp), cursorBrush = SolidColor(Bl.PressedText),
                modifier = Modifier.fillMaxWidth())
        }
        if (value.isNotEmpty()) PixelText("×", size = Ts.Body,
            modifier = Modifier.semantics { contentDescription = tr("ClearSearch") }.pixelClickable { onChange("") }.padding(5.dp))
    }
}

@Composable
private fun SourceLocationsSettings(sources: SourceProjects) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) sources.addFolder(uri)
    }
    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelText(tr("SourceLocationsDescription"), size = Ts.Small, color = Bl.TextDim)
        for (folder in sources.folders) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (folder.id.isEmpty()) PixelText(tr("DefaultFolder"), size = Ts.Small)
                    PixelText(folder.label, size = Ts.Tiny, color = Bl.TextFaint)
                }
                if (folder.id.isNotEmpty()) PixelButton(tr("RemoveSourceLocation"), {
                    if (!sources.busy) sources.removeFolder(folder.id)
                }, fontSize = Ts.Tiny)
            }
        }
        PixelButton(tr("AddFolder"), { if (!sources.busy) picker.launch(null) },
            Modifier.fillMaxWidth(), fontSize = Ts.Small)
        sources.message?.takeIf { it.isNotBlank() }?.let { PixelText(it, size = Ts.Tiny, color = Bl.TextDim) }
    }
}
