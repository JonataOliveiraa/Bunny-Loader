package dev.bunnyloader.ui.packages

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.ImportCancelled
import dev.bunnyloader.launcher.PackageImports
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.ui.pixel.EmptyMessage
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.search.FilterResultLine
import dev.bunnyloader.ui.search.PackTypeTabs
import dev.bunnyloader.ui.search.PackageSort
import dev.bunnyloader.ui.search.PackageStatus
import dev.bunnyloader.ui.search.SearchField
import dev.bunnyloader.ui.search.filterPackages
import dev.bunnyloader.ui.search.rememberPackageSearchIndex
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.EdgePad
import dev.bunnyloader.ui.theme.Ts
import kotlinx.coroutines.delay

@Composable
fun PackagesTab(shell: Shell, onOpen: (String) -> Unit) {
    val library = shell.library
    var query by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf(PackType.MOD) }
    val search = rememberPackageSearchIndex(library.packages)
    val packages = remember(library.packages, library.enabled, type, query, search) {
        filterPackages(library.packages, library.enabled, PackageStatus.ALL, PackageSort.LOAD, type, query, index = search)
    }
    val counts = remember(library.packages) { library.packages.flatMap { it.manifest.packTypes }.groupingBy { it }.eachCount() }
    val manualOrder = query.isBlank()
    val state = library.listState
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
    LaunchedEffect(library.packages) {
        val installed = library.packages.map { it.uid }.toSet()
        if (selected.any { it !in installed }) selected = selected intersect installed
    }
    val endSelection = { selecting = false; selected = emptySet() }
    val pickFiles = rememberPackagePicker(shell.imports)

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = EdgePad, end = EdgePad, top = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PixelText(tr("Packages"), size = Ts.Big, modifier = Modifier.weight(1f))
            PixelText(if (selecting) tr("SelectedCount", selected.size)
                      else tr("EnabledOfTotal", library.enabled.size, library.installed.size),
                size = Ts.Body, color = Bl.TextDim)
            PixelButton(
                if (selecting) tr("Cancel") else tr("SelectPackages"),
                { if (selecting) endSelection() else selecting = true },
                Modifier.padding(start = 10.dp), fontSize = Ts.Small, padX = 10.dp, padY = 6.dp,
            )
        }

        Box(Modifier.padding(start = EdgePad, end = EdgePad, top = 10.dp)) {
            PixelButton(
                if (shell.imports.busy) tr("Importing") else tr("ImportPackage"),
                { if (!shell.imports.busy) asking = true },
                Modifier.fillMaxWidth(),
                icon = R.drawable.ic_folder,
            )
        }
        if (confirmDelete) {
            RemoveSelectedDialog(selected.size, onDismiss = { confirmDelete = false }) {
                library.uninstallMany(selected, afterMs = DUST_MS + 60L)
                endSelection(); confirmDelete = false
            }
        }
        if (asking) ImportPackageDialog(onDismiss = { asking = false }) { asking = false; pickFiles() }
        shell.imports.message?.let { (text, ok) ->
            PixelText(text, size = Ts.Small, color = if (ok) Bl.TextDim else Bl.Bad,
                modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 6.dp))
        }
        library.error?.let {
            PixelText(it, size = Ts.Small, color = Bl.Bad, modifier = Modifier.padding(horizontal = EdgePad))
        }
        SearchField(query, { query = it }, Modifier.padding(start = EdgePad, end = EdgePad, top = 10.dp))
        PackTypeTabs(type, counts, { type = it }, Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp))
        FilterResultLine(packages.size, query.isNotBlank(), { query = "" },
            Modifier.padding(start = EdgePad, end = EdgePad, top = 6.dp))
        if (selecting && selected.isNotEmpty()) {
            SelectionActions(
                onEnable = { library.setEnabledMany(selected, true); endSelection() },
                onDisable = { library.setEnabledMany(selected, false); endSelection() },
                onRemove = { confirmDelete = true },
                Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp),
            )
        }
        PixelText(if (manualOrder) tr("ReorderHint")
                  else tr("ClearSearchToReorder"), size = Ts.Small, color = Bl.TextDim,
            modifier = Modifier.padding(start = EdgePad, end = EdgePad, top = 8.dp))

        DraggablePackageList(
            state = state,
            uids = remember(packages) { packages.map { it.uid } },
            enabledUids = library.enabled,
            reorderEnabled = manualOrder && !selecting,
            onDrop = library::move,
            animateMoves = animateMoves && library.removing.isEmpty(),
            raisedUid = movedUid,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            empty = { EmptyMessage(if (library.refreshing && library.packages.isEmpty()) tr("ReadingPackages")
                           else if (library.installed.isEmpty()) tr("PackagesEmpty")
                           else tr("NoPackagesInThisFilter")) },
        ) { index, modifier, preview ->
            val entry = packages[index]
            val sameSide = { other: Int -> (packages[other].uid in library.enabled) == (entry.uid in library.enabled) }
            val moveTo = { other: Int ->
                if (!preview) { animateNextMove(entry.uid); library.move(entry.uid, packages[other].uid) }
            }
            InstalledPackageRow(
                entry, shell.catalog, library, preview, selected = selecting && entry.uid in selected, modifier,
                onClick = {
                    if (!preview) {
                        if (selecting) {
                            selected = if (entry.uid in selected) selected - entry.uid else selected + entry.uid
                        } else onOpen(entry.uid)
                    }
                },
                onToggle = {
                    if (!preview) {
                        if (state.anchoredAt(entry.uid)) {
                            state.requestScrollToItem(state.firstVisibleItemIndex, state.firstVisibleItemScrollOffset)
                        }
                        animateNextMove(entry.uid)
                        library.setEnabled(entry.uid, entry.uid !in library.enabled)
                    }
                },
                besideIcon = if (selecting) ({
                    SelectCheckbox(entry.uid in selected)
                }) else if (manualOrder) ({
                    ModOrderButtons(TerrariaTags.plain(entry.manifest.nameFor(UiLocalization.language)),
                        index > 0 && sameSide(index - 1), index < packages.lastIndex && sameSide(index + 1),
                        { moveTo(index - 1) }, { moveTo(index + 1) })
                }) else null,
            )
        }
    }
}

/** What can be done with every selected package at once. */
@Composable
private fun SelectionActions(
    onEnable: () -> Unit, onDisable: () -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        PixelButton(tr("EnableSelected"), onEnable, Modifier.weight(1f), fontSize = Ts.Body)
        PixelButton(tr("DisableSelected"), onDisable, Modifier.weight(1f), fontSize = Ts.Body)
        PixelButton(tr("Remove"), onRemove, Modifier.weight(1f), fontSize = Ts.Body)
    }
}

@Composable
private fun RemoveSelectedDialog(count: Int, onDismiss: () -> Unit, onRemove: () -> Unit) {
    PixelDialog(tr("Remove"), onDismiss = onDismiss) {
        PixelText(tr("DeleteSelectedConfirm", count), size = Ts.Body, color = Bl.TextDim)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PixelButton(tr("Cancel"), onDismiss, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(tr("Remove"), onRemove, Modifier.weight(1f), fill = Bl.TitleFill, fontSize = Ts.Body)
        }
    }
}

@Composable
private fun SelectCheckbox(checked: Boolean) {
    Box(
        Modifier.padding(end = 10.dp).size(28.dp)
            .pixelPanel(fill = if (checked) Bl.TitleFill else Bl.FrameFill, raised = checked),
        contentAlignment = Alignment.Center,
    ) {
        if (checked) {
            Canvas(Modifier.size(18.dp)) {
                val points = listOf(
                    Offset(size.width * 0.12f, size.height * 0.52f),
                    Offset(size.width * 0.38f, size.height * 0.78f),
                    Offset(size.width * 0.88f, size.height * 0.22f),
                )
                for (i in 0 until points.lastIndex) drawLine(
                    Bl.PressedText, points[i], points[i + 1], strokeWidth = 4f, cap = StrokeCap.Square)
            }
        }
    }
}

@Composable
private fun ModOrderButtons(name: String, canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit) {
    Column(Modifier.padding(end = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        ModOrderArrow(tr("MoveUp", name), true, canUp, onUp)
        ModOrderArrow(tr("MoveDown", name), false, canDown, onDown)
    }
}

@Composable
private fun ModOrderArrow(description: String, up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        Modifier.size(30.dp).pixelPanel(fill = Bl.Select, raised = enabled)
            .semantics { contentDescription = description }
            .clickable(interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        PixelIcon(R.drawable.ic_seta_esq, 18.dp,
            Modifier.rotate(if (up) 90f else 270f), alpha = if (enabled) 1f else 0.3f)
    }
}

/** What to know before choosing a file. */
@Composable
private fun ImportPackageDialog(onDismiss: () -> Unit, onChoose: () -> Unit) {
    PixelDialog(tr("ImportPackage"), onDismiss = onDismiss) {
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
            PixelButton(tr("Cancel"), onDismiss, Modifier.weight(1f), fontSize = Ts.Body)
            PixelButton(tr("ChooseFile"), onChoose, Modifier.weight(1f), fill = Bl.TitleFill, fontSize = Ts.Body)
        }
    }
}

/** Opens Android's file picker and imports what comes back; the outcome goes to [PackageImports.message]. */
@Composable
private fun rememberPackagePicker(imports: PackageImports): () -> Unit {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.size == 1) {
            imports.start(uris[0]) { imports.message = summary(it) }
        } else if (uris.isNotEmpty()) {
            imports.start(uris) { installed, cancelled, failures ->
                imports.message = summary(installed, cancelled, failures) to failures.isEmpty()
            }
        }
    }
    return { picker.launch(arrayOf("*/*")) }
}

private fun summary(result: Result<List<ModManifest>>): Pair<String, Boolean> = result.fold(
    onSuccess = { installed ->
        val single = installed.singleOrNull()
        if (single != null) tr("InstalledCount", single.nameFor(UiLocalization.language)) to true
        else tr("InstalledMany", installed.size) to true
    },
    onFailure = {
        if (it is ImportCancelled) tr("ImportCancelled") to true
        else tr("Failed", it.message) to false
    },
)

private fun summary(installed: Int, cancelled: Int, failures: List<String>) = buildString {
    append(tr("ImportSummary", installed, failures.size, cancelled))
    failures.take(3).forEach { append("\n").append(it) }
    if (failures.size > 3) append("\n").append(tr("ImportFailedMore", failures.size - 3))
}
