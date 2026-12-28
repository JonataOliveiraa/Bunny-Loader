package dev.bunnyloader.ui.packages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.ImportCancelled
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.ui.components.ModRow
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.SelectCheckbox
import dev.bunnyloader.ui.pixel.SwitchSprite
import dev.bunnyloader.ui.pixel.selectedBorder
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.PackTypeTabs
import dev.bunnyloader.ui.search.PackageSort
import dev.bunnyloader.ui.search.PackageStatus
import dev.bunnyloader.ui.search.SearchField
import dev.bunnyloader.ui.search.filterPackages
import dev.bunnyloader.ui.search.rememberPackageSearchIndex
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.delay

@Composable
fun PackagesTab(shell: Shell, onOpen: (String) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(PackType.MOD) }
    val search = rememberPackageSearchIndex(shell.library.packages)
    val packages = remember(shell.library.packages, shell.library.enabled, type, query, search) {
        filterPackages(shell.library.packages, shell.library.enabled, PackageStatus.ALL, PackageSort.LOAD, type, query, index = search)
    }
    val counts = remember(shell.library.packages) { shell.library.packages.flatMap { it.manifest.packTypes }.groupingBy { it }.eachCount() }
    val manualOrder = query.isBlank()
    // A posição vive no Shell: voltar do detalhe não reseta a lista.
    val state = shell.library.listState
    var lastFilter by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(type, query) {
        val key = "$type|$query"
        if (lastFilter != null && lastFilter != key) state.scrollToItem(0)
        lastFilter = key
    }
    var moves by remember { mutableIntStateOf(0) }
    var animateMoves by remember { mutableStateOf(false) }
    var movedUid by remember { mutableStateOf<String?>(null) }
    val animateNextMove = { uid: String -> animateMoves = true; movedUid = uid; moves++ }
    LaunchedEffect(moves) {
        if (moves == 0) return@LaunchedEffect
        delay(MOVE_MS + 250L)
        animateMoves = false
    }
    var asking by remember { mutableStateOf(false) }
    var selecting by rememberSaveable { mutableStateOf(false) }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(shell.library.packages) {
        val installed = shell.library.packages.map { it.uid }.toSet()
        if (selected.any { it !in installed }) selected = selected intersect installed
    }
    val importing = shell.imports.busy
    val reportImport: (Result<List<ModManifest>>) -> Unit = { result ->
        shell.imports.message = result.fold(
            onSuccess = { installed ->
                if (installed.size == 1) {
                    tr("InstalledCount", installed[0].nameFor(UiLocalization.language)) to true
                } else {
                    tr("InstalledMany", installed.size) to true
                }
            },
            onFailure = {
                if (it is ImportCancelled) tr("ImportCancelled") to true
                else tr("Failed", it.message) to false
            },
        )
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.size == 1) {
            shell.imports.start(uris[0], reportImport)
        } else if (uris.isNotEmpty()) {
            shell.imports.start(uris) { installed, cancelled, failures ->
                val summary = buildString {
                    append(tr("ImportSummary", installed, failures.size, cancelled))
                    failures.take(3).forEach { append("\n").append(it) }
                    if (failures.size > 3) append("\n").append(tr("ImportFailedMore", failures.size - 3))
                }
                shell.imports.message = summary to failures.isEmpty()
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = EdgePad, end = EdgePad, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelText(tr("Packages"), size = Ts.Big, modifier = Modifier.weight(1f))
            PixelText(if (selecting) tr("SelectedCount", selected.size)
                      else tr("EnabledOfTotal", shell.library.enabled.size, shell.library.installed.size),
                size = Ts.Body, color = Bl.TextDim)
            PixelButton(
                if (selecting) tr("Cancel") else tr("SelectPackages"),
                { selecting = !selecting; if (!selecting) selected = emptySet() },
                Modifier.padding(start = 10.dp), fontSize = Ts.Small, padX = 10.dp, padY = 6.dp,
            )
        }

        Box(Modifier.padding(start = EdgePad, end = EdgePad, top = 10.dp)) {
            PixelButton(
                if (importing) tr("Importing") else tr("ImportPackage"),
                { if (!importing) asking = true },
                Modifier.fillMaxWidth(),
                icon = R.drawable.ic_folder,
            )
        }
        if (confirmDelete) {
            PixelDialog(tr("Remove"), onDismiss = { confirmDelete = false }) {
                PixelText(tr("DeleteSelectedConfirm", selected.size), size = Ts.Body, color = Bl.TextDim)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton(tr("Cancel"), { confirmDelete = false }, Modifier.weight(1f), fontSize = Ts.Body)
                    PixelButton(tr("Remove"), {
                        shell.library.uninstallMany(selected, afterMs = 780)
                        selected = emptySet(); selecting = false; confirmDelete = false
                    }, Modifier.weight(1f), fill = Bl.TitleFill, fontSize = Ts.Body)
                }
            }
        }
        if (asking) {
            PixelDialog(tr("ImportPackage"), onDismiss = { asking = false }) {
                for (line in listOf(
                    tr("ImportPackageWarning"),
                    tr("ImportPackageFormat"),
                    tr("ImportReplaceHint"),
                )) {
                    Row {
                        PixelText("•", size = Ts.Body, color = Bl.PressedText, modifier = Modifier.padding(end = 8.dp))
                        PixelText(line, size = Ts.Small, color = Bl.TextDim)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PixelButton(tr("Cancel"), { asking = false }, Modifier.weight(1f), fontSize = Ts.Body)
                    PixelButton(tr("ChooseFile"), { asking = false; picker.launch(arrayOf("*/*")) },
                        Modifier.weight(1f), fill = Bl.TitleFill, fontSize = Ts.Body)
                }
            }
        }
        shell.imports.message?.let { (texto, ok) ->
            PixelText(texto, size = Ts.Small, color = if (ok) Bl.TextDim else Bl.Bad,
                modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 6.dp))
        }
        shell.library.error?.let {
            PixelText(it, size = Ts.Small, color = Bl.Bad, modifier = Modifier.padding(horizontal = EdgePad))
        }
        SearchField(query, { query = it }, Modifier.padding(start = EdgePad, end = EdgePad, top = 10.dp))
        PackTypeTabs(type, counts, { type = it }, Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp))
        FilterResultLine(packages.size, query.isNotBlank(), { query = "" },
            Modifier.padding(start = EdgePad, end = EdgePad, top = 6.dp))
        if (selecting && selected.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().padding(start = EdgePad, end = EdgePad, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PixelButton(tr("EnableSelected"), {
                    shell.library.setEnabledMany(selected, true); selected = emptySet(); selecting = false
                }, Modifier.weight(1f), fontSize = Ts.Body)
                PixelButton(tr("DisableSelected"), {
                    shell.library.setEnabledMany(selected, false); selected = emptySet(); selecting = false
                }, Modifier.weight(1f), fontSize = Ts.Body)
                PixelButton(tr("Remove"), { confirmDelete = true },
                    Modifier.weight(1f), fontSize = Ts.Body)
            }
        }
        PixelText(if (manualOrder) tr("ReorderHint")
                  else tr("ClearSearchToReorder"), size = Ts.Small, color = Bl.TextDim,
            modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp))

        DraggablePackageList(
            state = state,
            uids = remember(packages) { packages.map { it.uid } },
            enabledUids = shell.library.enabled,
            reorderEnabled = manualOrder && !selecting,
            onDrop = shell.library::move,
            animateMoves = animateMoves && shell.library.removing.isEmpty(),
            raisedUid = movedUid,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            empty = { EmptyMessage(if (shell.library.refreshing && shell.library.packages.isEmpty()) tr("ReadingPackages")
                           else if (shell.library.installed.isEmpty()) tr("PackagesEmpty")
                           else tr("NoPackagesInThisFilter")) },
        ) { index, modifier, preview ->
            val e = packages[index]
            val fill = if (preview) Bl.PressedBorder else if (e.uid in shell.library.enabled) Bl.EnabledPanel else Bl.DisabledPanel
            val dust = if (e.uid in shell.library.removing) rememberDust(e.uid) else null
            Box(modifier) {
            ModRow(e, shell.catalog, {
                if (!preview) {
                    if (selecting) {
                        selected = if (e.uid in selected) selected - e.uid else selected + e.uid
                    } else onOpen(e.uid)
                }
            }, (if (preview || selecting && e.uid in selected) Modifier.selectedBorder() else Modifier)
                .then(if (dust != null) Modifier.erasedBy(dust) else Modifier),
                fill = fill, faint = if (preview) Bl.Text else Bl.TextFaint, besideIcon = if (selecting) ({
                SelectCheckbox(e.uid in selected)
            }) else if (manualOrder) ({
                val canMoveUp = index > 0 && (packages[index - 1].uid in shell.library.enabled) == (e.uid in shell.library.enabled)
                val canMoveDown = index < packages.lastIndex && (packages[index + 1].uid in shell.library.enabled) == (e.uid in shell.library.enabled)
                ModOrderButtons(e.manifest.nameFor(UiLocalization.language), canMoveUp, canMoveDown,
                    { if (!preview) { animateNextMove(e.uid); shell.library.move(e.uid, packages[index - 1].uid) } },
                    { if (!preview) { animateNextMove(e.uid); shell.library.move(e.uid, packages[index + 1].uid) } })
            }) else null) {
                SwitchSprite(e.uid in shell.library.enabled) {
                    if (!preview) {
                        if (state.anchoredAt(e.uid)) {
                            state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                        }
                        animateNextMove(e.uid)
                        shell.library.setEnabled(e.uid, e.uid !in shell.library.enabled)
                    }
                }
            }
            if (dust != null) DustOverlay(e.uid, dust)
            }
        }
    }
}
