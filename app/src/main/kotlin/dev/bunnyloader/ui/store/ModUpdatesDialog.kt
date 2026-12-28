package dev.bunnyloader.ui.store

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.components.DownloadResult
import dev.bunnyloader.ui.components.DownloadSlot
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCorner
import dev.bunnyloader.ui.pixel.PixelTag
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.work.PackageDownload
import dev.bunnyloader.work.running

@Composable
fun ModUpdatesDialog(shell: Shell) {
    val notices = shell.updates.offered
    if (notices.isEmpty()) return

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(notices, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) shell.updates.markShown()
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) shell.updates.markShown()
        onDispose { lifecycle.removeObserver(observer) }
    }

    val pending = notices.filter { !shell.updates.isUpdated(it) && !shell.downloads[it.uid].running }
    val busy = notices.any { shell.downloads[it.uid].running }
    val allDone = notices.all(shell.updates::isUpdated)
    Dialog(onDismissRequest = shell.updates::dismiss) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().heightIn(max = 600.dp).pixelPanel(corner = PixelCorner.LARGE)
            .padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PixelText(tr("ModUpdates"), size = Ts.Head)
            PixelText(if (allDone) tr("ModUpdatesAllDone")
                      else tr("ModUpdatesAvailable"),
                size = Ts.Body, color = Bl.TextDim)
            LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(max = 300.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(notices, key = { it.uid }) { entry -> UpdateNoticeRow(entry, shell) }
            }
            if (pending.size > 1) {
                PixelButton(tr("UpdateAllCount", pending.size), shell::updateAll,
                    Modifier.fillMaxWidth(), fill = Bl.Good, fontSize = Ts.Body)
            }
            PixelButton(
                when {
                    allDone -> tr("Done")
                    busy -> tr("ContinueInBackground")
                    else -> tr("NotNow")
                },
                shell.updates::dismiss, Modifier.fillMaxWidth(), fontSize = Ts.Body,
            )
        }
    }
}

@Composable
private fun UpdateNoticeRow(entry: Catalog.Entry, shell: Shell) {
    val done = shell.updates.isUpdated(entry)
    Column(Modifier.fillMaxWidth().pixelPanel(fill = if (done) Bl.EnabledPanel else Bl.Select, raised = false)
        .padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        PixelText(entry.manifest.nameFor(UiLocalization.language), size = Ts.Item)
        val download = shell.downloads[entry.uid]
        when {
            done -> Row(verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PixelTag(tr("Updated"), Bl.Good)
                PixelText("v${entry.manifest.version}", size = Ts.Small, color = Bl.TextDim)
            }
            download.running -> {
                PixelText(tr("VersionChange", shell.library.versions[entry.uid], entry.manifest.version),
                    size = Ts.Small, color = Bl.TextDim)
                DownloadSlot(entry.uid, shell.downloads, size = Ts.Body) {}
            }
            else -> {
                PixelText(tr("InstalledAndNewVersion", shell.library.versions[entry.uid], entry.manifest.version),
                    size = Ts.Small, color = Bl.TextDim)
                PixelButton(tr(if (download is PackageDownload.Finished && !download.ok) "TryAgain" else "Update"),
                    { shell.downloads.start(entry) }, Modifier.fillMaxWidth(), fontSize = Ts.Body)
            }
        }
        if (!done) DownloadResult(entry.uid, shell.downloads, onlyFailure = true)
    }
}
