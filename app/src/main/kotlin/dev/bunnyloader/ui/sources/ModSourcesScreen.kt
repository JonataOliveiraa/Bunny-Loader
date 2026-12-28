package dev.bunnyloader.ui.sources

import android.content.ClipData
import android.content.Intent
import android.provider.DocumentsContract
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.sources.ModSources
import dev.bunnyloader.ui.pixel.LocalTabVisible
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts

@Composable
fun ModSourcesScreen(shell: Shell, onBack: () -> Unit) {
    val context = LocalContext.current
    var creating by rememberSaveable { mutableStateOf(false) }
    var settings by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var exportProject by rememberSaveable { mutableStateOf<String?>(null) }
    var localError by remember { mutableStateOf<String?>(null) }
    val busy = shell.sources.busy
    val visible = LocalTabVisible.current
    BackHandler(enabled = visible) { onBack() }
    LaunchedEffect(visible) { if (visible) shell.sources.refresh() }
    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val key = exportProject
        exportProject = null
        if (uri != null && key != null) shell.sources.build(key, false, uri)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = EdgePad)) {
        Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.semantics { contentDescription = tr("Back") }.pixelClickable(onBack).padding(8.dp)) {
                PixelIcon(R.drawable.ic_seta_esq, 18.dp)
            }
            PixelText(tr("ModSources"), size = Ts.Head, modifier = Modifier.padding(start = 8.dp))
        }
        if (busy) PixelText(tr("Working"), size = Ts.Small, color = Bl.TextFaint)
        (localError ?: shell.sources.message)?.takeIf { it.isNotBlank() }?.let {
            PixelText(it, size = Ts.Small, color = Bl.TextDim, modifier = Modifier.padding(bottom = 8.dp))
        }
        SourceSearchField(query, { query = it })
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.semantics { contentDescription = tr("RefreshList") }
                .pixelClickable { if (!busy) shell.sources.refresh() }.padding(10.dp)) {
                PixelIcon(R.drawable.ic_refresh, 20.dp)
            }
            PixelButton(tr("SourceLocations"), { settings = true }, Modifier.weight(1f), fontSize = Ts.Tiny)
            PixelButton(tr("CreateMod"), { if (!busy) creating = true }, Modifier.weight(1f), fontSize = Ts.Tiny)
        }
        val filtered = filterSourceProjects(shell.sources.projects, query, UiLocalization.language)
        if (filtered.isEmpty() && !busy) {
            PixelText(if (shell.sources.projects.isEmpty()) tr("NoProjects")
                else tr("NoProjectsMatch"), size = Ts.Body)
        }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp),
            contentPadding = PaddingValues(bottom = 12.dp)) {
            items(filtered, key = { "${it.sourceRoot}:${it.key}" }) { entry ->
                PixelCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            Column(Modifier.weight(1f)) {
                                PixelText(entry.manifest?.nameFor(UiLocalization.language) ?: entry.name, size = Ts.Item)
                                PixelText(entry.manifest?.id ?: entry.name, size = Ts.Tiny, color = Bl.TextFaint)
                                PixelText(entry.sourceRoot.ifBlank { shell.sources.defaultFolder }, size = Ts.Tiny, color = Bl.TextFaint)
                                entry.error?.let { PixelText(it, size = Ts.Tiny, color = Bl.Bad) }
                            }
                            Box(Modifier.semantics { contentDescription = tr("OpenProjectFolder") }
                                .pixelClickable {
                                    if (!busy) {
                                        try {
                                            val uri = shell.sources.folderUri(entry.key)
                                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
                                                clipData = ClipData.newRawUri("Mod source", uri)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                                    or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                                            }
                                            context.startActivity(intent)
                                            localError = null
                                        } catch (_: Exception) {
                                            localError = tr("OpenFolderFailed")
                                        }
                                    }
                                }.padding(7.dp), contentAlignment = Alignment.Center) {
                                PixelIcon(R.drawable.ic_folder, 22.dp)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            PixelButton(tr("BuildAndInstall"), {
                                if (!busy && entry.error == null) shell.sources.build(entry.key, true)
                            }, Modifier.weight(1f), fontSize = Ts.Tiny)
                            PixelButton(tr("ExportBl"), {
                                if (!busy && entry.error == null) {
                                    exportProject = entry.key
                                    exporter.launch("${entry.manifest?.id ?: "mod"}.bl")
                                }
                            }, Modifier.weight(1f), fontSize = Ts.Tiny)
                        }
                        if (entry.folder.isNotEmpty()) {
                            PixelButton(tr("OpenInEditor"), {
                                if (!busy) localError = if (shell.sources.openInEditor(entry)) null else tr("EditorUnavailable")
                            }, Modifier.fillMaxWidth(), fontSize = Ts.Tiny)
                        }
                    }
                }
            }
        }
    }
    var id by rememberSaveable { mutableStateOf("") }
    var name by rememberSaveable { mutableStateOf("") }
    var author by rememberSaveable { mutableStateOf("") }
    var sword by rememberSaveable { mutableStateOf("") }
    var location by rememberSaveable { mutableStateOf("") }
    if (creating) {
        PixelDialog(tr("CreateMod"), onDismiss = { creating = false }) {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceField(tr("InternalName"), id) { id = it }
                SourceField(tr("ModName"), name) { name = it }
                SourceField(tr("Author"), author) { author = it }
                SourceField(tr("BasicSwordName"), sword) { sword = it }
                PixelText(tr("ProjectLocation"), size = Ts.Small)
                for (folder in shell.sources.folders) {
                    PixelButton((if (location == folder.id) "✓ " else "") + folder.label,
                        { location = folder.id }, Modifier.fillMaxWidth(), fontSize = Ts.Tiny)
                }
                PixelButton(tr("Create"), {
                    if (!busy) {
                        creating = false
                        shell.sources.create(id, name, author, sword, UiLocalization.language, location) {
                            query = ""
                            id = ""; name = ""; author = ""; sword = ""
                        }
                    }
                }, Modifier.fillMaxWidth(), fontSize = Ts.Small)
                PixelButton(tr("CreateAndOpenInEditor"), {
                    if (!busy) {
                        creating = false
                        shell.sources.create(id, name, author, sword, UiLocalization.language, location) { project ->
                            query = ""
                            id = ""; name = ""; author = ""; sword = ""
                            localError = if (shell.sources.openInEditor(project)) null else tr("EditorUnavailable")
                        }
                    }
                }, Modifier.fillMaxWidth(), fontSize = Ts.Small)
            }
        }
    }
    if (settings) PixelDialog(tr("SourceLocations"), onDismiss = { settings = false }) {
        SourceLocationsSettings(shell)
    }
}

internal fun filterSourceProjects(
    projects: List<ModSources.Project>, query: String, language: String,
): List<ModSources.Project> {
    val term = query.trim()
    if (term.isEmpty()) return projects
    return projects.filter { entry ->
        listOf(entry.manifest?.nameFor(language) ?: entry.name, entry.name, entry.manifest?.id.orEmpty(),
            entry.manifest?.author.orEmpty()).any { it.contains(term, ignoreCase = true) }
    }
}
