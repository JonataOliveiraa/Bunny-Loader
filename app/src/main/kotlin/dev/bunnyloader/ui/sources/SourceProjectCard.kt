package dev.bunnyloader.ui.sources

import android.content.ClipData
import android.content.Intent
import android.provider.DocumentsContract
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.SourceProjects
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.sources.ModSources
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelClickable
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

/** One project in the list, with what can be done with it. */
@Composable
internal fun SourceProjectCard(
    entry: ModSources.Project, sources: SourceProjects, onError: (String?) -> Unit, onExport: () -> Unit,
) {
    val context = LocalContext.current
    val busy = sources.busy
    PixelCard(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                Column(Modifier.weight(1f)) {
                    PixelText(entry.manifest?.nameFor(UiLocalization.language) ?: entry.name, size = Ts.Item)
                    PixelText(entry.manifest?.id ?: entry.name, size = Ts.Tiny, color = Bl.TextFaint)
                    PixelText(entry.sourceRoot.ifBlank { sources.defaultFolder }, size = Ts.Tiny, color = Bl.TextFaint)
                    entry.error?.let { PixelText(it, size = Ts.Tiny, color = Bl.Bad) }
                }
                Box(Modifier.semantics { contentDescription = tr("OpenProjectFolder") }
                    .pixelClickable {
                        if (!busy) {
                            try {
                                val uri = sources.folderUri(entry.key)
                                val intent = Intent(Intent.ACTION_VIEW).apply {
                                    setDataAndType(uri, DocumentsContract.Document.MIME_TYPE_DIR)
                                    clipData = ClipData.newRawUri("Mod source", uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                                        or Intent.FLAG_GRANT_PREFIX_URI_PERMISSION)
                                }
                                context.startActivity(intent)
                                onError(null)
                            } catch (_: Exception) {
                                onError(tr("OpenFolderFailed"))
                            }
                        }
                    }.padding(7.dp), contentAlignment = Alignment.Center) {
                    PixelIcon(R.drawable.ic_folder, 22.dp)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                PixelButton(tr("BuildAndInstall"), {
                    if (!busy && entry.error == null) sources.build(entry.key, true)
                }, Modifier.weight(1f), fontSize = Ts.Tiny)
                PixelButton(tr("ExportBl"), {
                    if (!busy && entry.error == null) onExport()
                }, Modifier.weight(1f), fontSize = Ts.Tiny)
            }
            if (entry.folder.isNotEmpty()) {
                PixelButton(tr("OpenInEditor"), {
                    if (!busy) onError(if (sources.openInEditor(entry)) null else tr("EditorUnavailable"))
                }, Modifier.fillMaxWidth(), fontSize = Ts.Tiny)
            }
        }
    }
}
