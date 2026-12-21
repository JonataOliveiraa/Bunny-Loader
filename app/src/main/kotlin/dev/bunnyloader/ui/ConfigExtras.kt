package dev.bunnyloader.ui

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.os.Build
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.game.SaveExport
import dev.bunnyloader.game.SaveFiles
import dev.bunnyloader.game.TerrariaSaves
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun displayName(context: Context, uri: Uri): String =
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: "arquivo"

@Composable
fun SavesCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val scope = rememberCoroutineScope()
    val saves by produceState(Pair(emptyList<SaveFiles.Save>(), emptyList<SaveFiles.Save>()), version) {
        value = withContext(Dispatchers.IO) { SaveFiles.worlds(ctx) to SaveFiles.players(ctx) }
    }
    val (worlds, players) = saves
    var busy by remember { mutableStateOf(false) }
    var exporting by rememberSaveable { mutableStateOf<SaveFiles.Kind?>(null) }
    var pending by rememberSaveable { mutableStateOf<String?>(null) }
    var shared by rememberSaveable { mutableStateOf<Uri?>(null) }
    var asking by remember { mutableStateOf<SaveFiles.Kind?>(null) }
    var report by remember { mutableStateOf<List<Pair<String, Boolean>>>(emptyList()) }

    var showTerraria by rememberSaveable { mutableStateOf(false) }
    var terrariaFolders by remember { mutableStateOf(TerrariaSaves.folders(ctx)) }
    var transfer by remember { mutableStateOf<String?>(null) }

    var mapFolder by remember { mutableStateOf<TerrariaSaves.MapFolder?>(null) }
    fun copyTerraria(tree: Uri, extra: Uri? = null) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                val results = withContext(Dispatchers.IO) { TerrariaSaves.copy(ctx, tree, extra) }
                val missing = results?.firstNotNullOfOrNull { it.exceptionOrNull() as? TerrariaSaves.MapFolder }
                mapFolder = missing
                transfer = when {
                    missing != null -> null
                    results == null -> tr("TerrariaFolderHint")
                    results.isEmpty() -> tr("TerrariaEmpty")
                    else -> tr("TerrariaResult", results.count { it.getOrNull() != null },
                        results.count { it.isSuccess && it.getOrNull() == null }, results.count { it.isFailure })
                }
                terrariaFolders = TerrariaSaves.folders(ctx)
                version++
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                transfer = tr("Failed", e.message)
            } finally {
                busy = false
            }
        }
    }

    val mapPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        val pending = mapFolder
        mapFolder = null
        if (pending != null && uri != null) copyTerraria(pending.parent, uri)
    }
    mapFolder?.let { pending ->
        PixelDialog(tr("FromTerraria"), onDismiss = { mapFolder = null }) {
            PixelText("Terraria → Players → " + pending.name, size = Ts.Body)
            PixelButton(tr("FromTerraria"), {
                mapPicker.launch(android.provider.DocumentsContract.buildDocumentUri(pending.parent.authority!!, pending.id))
            }, Modifier.fillMaxWidth(), icon = R.drawable.ic_folder, fontSize = Ts.Body)
            PixelButton(tr("Cancel"), { mapFolder = null }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }
    val treePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) copyTerraria(uri)
    }

    fun pickerFor(kind: SaveFiles.Kind) = { uris: List<Uri> ->
        if (!busy && uris.isNotEmpty()) {
            busy = true
            scope.launch {
                try {
                    val results = withContext(Dispatchers.IO) {
                        val picked = uris.map { uri ->
                            SaveFiles.Picked(displayName(ctx, uri)) { ctx.contentResolver.openInputStream(uri) }
                        }
                        SaveFiles.import(ctx, kind, picked)
                    }
                    report = results.map { r ->
                        r.fold({ tr("SaveImported", tr(kind.label).replaceFirstChar { it.uppercase() }, it) to true },
                            { tr("Failed", it.message) to false })
                    }
                    version++
                } finally {
                    busy = false
                }
            }
        }
    }

    fun export(kind: SaveFiles.Kind, name: String, uri: Uri?) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                shared = withContext(Dispatchers.IO) { SaveExport.write(ctx, kind, name, uri) }
            } catch (e: java.util.concurrent.CancellationException) {
                throw e
            } catch (e: Exception) {
                report = listOf(tr("Failed", e.message) to false)
            } finally {
                busy = false
            }
        }
    }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        val name = pending
        pending = null
        if (name != null && uri != null) {
            export(if (name.endsWith(".wld")) SaveFiles.Kind.WORLD else SaveFiles.Kind.PLAYER, name, uri)
        }
    }
    val worldPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(), pickerFor(SaveFiles.Kind.WORLD))
    val playerPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(), pickerFor(SaveFiles.Kind.PLAYER))

    PixelCard(modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            PixelText(tr("WorldsAndCharacters"), size = Ts.Item)
            PixelText(
                tr("ImportSavesDescription", worlds.size, players.size),
                size = Ts.Small, color = Bl.TextFaint,
            )
            PixelButton(tr("FromTerraria"), {
                if (!busy) {
                    showTerraria = true
                }
            }, Modifier.fillMaxWidth().padding(vertical = 8.dp), icon = R.drawable.ic_folder, fontSize = Ts.Body)
            if (terrariaFolders.isNotEmpty()) {
                PixelButton(tr("TerrariaDisconnect"), {
                    if (!busy) {
                        terrariaFolders.forEach { tree -> runCatching { TerrariaSaves.forget(ctx, tree) } }
                        terrariaFolders = TerrariaSaves.folders(ctx)
                    }
                }, Modifier.fillMaxWidth(), fontSize = Ts.Small)
            }
            PixelText(tr("SaveZipHint"), size = Ts.Small, color = Bl.TextDim)
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelButton(tr("ImportWorld"), { if (!busy) asking = SaveFiles.Kind.WORLD },
                    Modifier.weight(1f), icon = R.drawable.ic_folder, fontSize = Ts.Small)
                PixelButton(tr("ImportCharacter"), { if (!busy) asking = SaveFiles.Kind.PLAYER },
                    Modifier.weight(1f), icon = R.drawable.ic_folder, fontSize = Ts.Small)
            }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelButton(tr("ExportWorld"), { if (!busy && worlds.isNotEmpty()) exporting = SaveFiles.Kind.WORLD }, Modifier.weight(1f),
                    icon = R.drawable.ic_folder, fill = if (worlds.isEmpty() || busy) Bl.Panel else Bl.Button, fontSize = Ts.Small)
                PixelButton(tr("ExportCharacter"), { if (!busy && players.isNotEmpty()) exporting = SaveFiles.Kind.PLAYER }, Modifier.weight(1f),
                    icon = R.drawable.ic_folder, fill = if (players.isEmpty() || busy) Bl.Panel else Bl.Button, fontSize = Ts.Small)
            }
            if (busy) PixelText(tr("SaveWorking"), size = Ts.Small, color = Bl.PressedText)
        }
    }

    if (showTerraria) {
        PixelDialog(tr("FromTerraria"), onDismiss = { showTerraria = false }) {
            PixelText(tr("CloseGameBeforeImport"), size = Ts.Small, color = Bl.TextDim)
            PixelText(tr("TerrariaFolderHint"), size = Ts.Body)
            PixelText(tr("TerrariaVersionHint"), size = Ts.Small, color = Bl.TextDim)
            for (kind in SaveFiles.Kind.values()) {
                PixelButton(kind.dir, {
                    showTerraria = false
                    val tree = terrariaFolders.firstOrNull { TerrariaSaves.kind(it) == kind }
                    if (tree == null) treePicker.launch(TerrariaSaves.initial(kind)) else copyTerraria(tree)
                }, Modifier.fillMaxWidth(), icon = R.drawable.ic_folder, fontSize = Ts.Body)
            }
            PixelButton(tr("Cancel"), { showTerraria = false }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }
    transfer?.let { message ->
        PixelDialog(tr("FromTerraria"), onDismiss = { transfer = null }) {
            PixelText(message, size = Ts.Body)
            PixelButton("OK", { transfer = null }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }

    exporting?.let { kind ->
        val world = kind == SaveFiles.Kind.WORLD
        PixelDialog(tr(if (world) "ExportWorld" else "ExportCharacter"), onDismiss = { exporting = null }) {
            Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (save in if (world) worlds else players) {
                    PixelButton(save.name + " · " + save.file, {
                        exporting = null
                        if (Build.VERSION.SDK_INT >= 29) export(kind, save.file, null)
                        else {
                            pending = save.file
                            create.launch(save.file + ".zip")
                        }
                    }, Modifier.fillMaxWidth(), fontSize = Ts.Small)
                }
            }
            PixelButton(tr("Cancel"), { exporting = null }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }

    shared?.let { uri ->
        PixelDialog(tr("SaveExported"), onDismiss = { shared = null }) {
            if (Build.VERSION.SDK_INT >= 29) PixelText("Download/BunnyLoader/", size = Ts.Body)
            PixelButton(tr("ShareSave"), {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/zip"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri(null, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                ctx.startActivity(Intent.createChooser(send, null))
                shared = null
            }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
            PixelButton(tr("Close"), { shared = null }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }

    asking?.let { kind ->
        ImportWarning(kind, onCancel = { asking = null }) {
            asking = null
            (if (kind == SaveFiles.Kind.WORLD) worldPicker else playerPicker).launch(arrayOf("*/*"))
        }
    }
    if (report.isNotEmpty()) {
        val ok = report.all { it.second }
        PixelDialog(if (ok) tr("Imported") else tr("WorldsAndCharacters"), onDismiss = { report = emptyList() }) {
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                for ((text, good) in report) {
                    PixelText(text, size = Ts.Body, color = if (good) Bl.TextDim else Bl.Bad)
                }
            }
            if (ok) {
                PixelText(tr("ImportedHint"), size = Ts.Small, color = Bl.TextFaint)
            }
            PixelButton("OK", { report = emptyList() }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }
}

@Composable
private fun ImportWarning(kind: SaveFiles.Kind, onCancel: () -> Unit, onContinue: () -> Unit) {
    val world = kind == SaveFiles.Kind.WORLD
    PixelDialog(if (world) tr("ImportWorld") else tr("ImportCharacter"), onDismiss = onCancel) {
        val lines = buildList {
            add(tr("CloseGameBeforeImport"))
            add(tr("ImportNoOverwrite", tr(kind.label)))
            if (world) {
                add(tr("ImportWorldModsHint"))
                add(tr("JourneyWorldsNeedJourneyCharacters"))
            } else {
                add(tr("ImportCharacterModsHint"))
            }
            add(tr("ImportTrustWarning"))
        }
        for (line in lines) {
            Row {
                PixelText("•", size = Ts.Body, color = Bl.PressedText, modifier = Modifier.padding(end = 8.dp))
                PixelText(line, size = Ts.Small, color = Bl.TextDim)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Cancel"), onCancel, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(tr("ChooseFiles"), onContinue, Modifier.weight(1f), fill = Bl.TitleFill,
                fontSize = Ts.Body)
        }
    }
}

@Composable
fun PixelDialog(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().pixelPanel(corner = PixelCorner.LARGE).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PixelText(title, size = Ts.Head)
            content()
        }
    }
}

private enum class LegalText(val title: String, val file: String) {
    LICENSE("License", "LICENSE.md"),
    THIRD_PARTY("ThirdParties", "THIRD_PARTY_NOTICES.md"),
}

@Composable
fun LicensesCard(modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val uriHandler = LocalUriHandler.current
    var open by remember { mutableStateOf<LegalText?>(null) }

    PixelCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            PixelText(tr("License"), size = Ts.Item)
            PixelText(
                tr("LicenseSummary"),
                size = Ts.Small, color = Bl.TextFaint,
            )
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (text in LegalText.entries) {
                    PixelButton(tr(text.title), { open = text }, Modifier.weight(1f),
                        fontSize = Ts.Small)
                }
            }
        }
    }

    open?.let { text ->
        val blocks by produceState<List<MdBlock>?>(null, text) {
            value = withContext(Dispatchers.IO) {
                runCatching { ctx.assets.open("legal/${text.file}").bufferedReader().use { it.readText() } }
                    .map(Markdown::parse).getOrDefault(emptyList())
            }
        }
        val md = remember(uriHandler) {
            MdContext(
                style = MdStyle(),
                image = { null },
                sprite = { _, _ -> null },
                openUrl = { url -> runCatching { uriHandler.openUri(url) } },
            )
        }
        PixelDialog(tr(text.title), onDismiss = { open = null }) {
            Box(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState())) {
                when {
                    blocks == null -> Unit
                    blocks!!.isEmpty() -> PixelText(tr("TextNotInApk"), size = Ts.Small, color = Bl.Bad)
                    else -> MarkdownView(blocks!!, md)
                }
            }
            PixelButton(tr("Close"), { open = null }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
        }
    }
}
