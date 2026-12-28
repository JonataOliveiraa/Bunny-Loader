package dev.bunnyloader.ui.imports

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.launcher.Shell
import dev.bunnyloader.localization.tr
import dev.bunnyloader.ui.pixel.PixelButton
import dev.bunnyloader.ui.pixel.PixelCard
import dev.bunnyloader.ui.pixel.PixelDialog
import dev.bunnyloader.ui.pixel.PixelIcon
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.pixelPanel
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts

// Pergunta pendente sempre volta ao diálogo, mesmo minimizado.
@Composable
fun ImportOverlay(shell: Shell, modifier: Modifier = Modifier) {
    val progress = shell.importProgress
    val pending = shell.asking
    var lastProgress by remember { mutableStateOf(0f) }
    if (progress != null) lastProgress = progress
    LaunchedEffect(progress, pending) {
        if (progress == null && !pending) shell.resetImportCard()
    }
    shell.pendingUpdate?.let { pkg ->
        UpdateImportDialog(pkg.manifest, pkg.installed ?: pkg.manifest, shell::answerUpdate)
    }
    if (progress != null && !pending && !shell.importMinimized) {
        ImportProgressDialog(shell, progress)
    }
    AnimatedVisibility(
        visible = progress != null && !pending && shell.importMinimized,
        modifier = modifier,
        enter = slideInVertically(tween(250)) { it / 2 } + fadeIn(tween(250)) +
            scaleIn(tween(250), initialScale = 0.85f, transformOrigin = TransformOrigin(1f, 1f)),
        exit = slideOutVertically(tween(200)) { it / 2 } + fadeOut(tween(200)) +
            scaleOut(tween(200), targetScale = 0.85f, transformOrigin = TransformOrigin(1f, 1f)),
    ) {
        ImportMiniCard(shell, progress ?: lastProgress)
    }
}

@Composable
private fun ImportProgressDialog(shell: Shell, progress: Float) {
    val pct = (progress.coerceIn(0f, 1f) * 100).toInt()
    PixelDialog(tr("ImportingPackage"), onDismiss = { shell.importMinimized = true }) {
        shell.importTitle?.let {
            PixelText(it, size = Ts.Body, color = Bl.Text, maxLines = 2,
                overflow = TextOverflow.Ellipsis)
        }
        ImportBar(progress, 22.dp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            PixelText(tr("PercentDone", pct), size = Ts.Body, color = Bl.TextDim,
                modifier = Modifier.weight(1f))
            PixelButton(tr("Minimize"), { shell.importMinimized = true },
                fill = Bl.TitleFill, fontSize = Ts.Small)
        }
    }
}

@Composable
private fun ImportMiniCard(shell: Shell, progress: Float) {
    val pct = (progress.coerceIn(0f, 1f) * 100).toInt()
    PixelCard(Modifier.width(176.dp), onClick = { shell.importMinimized = false }) {
        Column(
            Modifier.padding(10.dp).fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                Modifier.size(56.dp).pixelPanel(fill = Bl.Select, raised = false),
                contentAlignment = Alignment.Center,
            ) {
                val icon = shell.importIcon
                if (icon != null) {
                    Image(icon, shell.importTitle, Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop)
                } else {
                    PixelIcon(R.drawable.ic_tab_pacotes, 36.dp)
                }
            }
            PixelText(
                shell.importTitle ?: tr("ImportingPackage"),
                size = Ts.Small, color = Bl.Text, maxLines = 2,
                overflow = TextOverflow.Ellipsis, align = TextAlign.Center,
            )
            ImportBar(progress, 14.dp)
            PixelText(tr("PercentDone", pct), size = Ts.Small, color = Bl.TextDim)
        }
    }
}

@Composable
private fun ImportBar(progress: Float, height: Dp) {
    Box(Modifier.fillMaxWidth().height(height).pixelPanel(Bl.FrameFill, raised = false)) {
        Box(
            Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).height(height).padding(3.dp)
                .background(Bl.Good),
        )
    }
}
