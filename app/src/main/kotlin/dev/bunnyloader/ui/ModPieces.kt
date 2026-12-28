package dev.bunnyloader.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.bunnyloader.R
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.localization.tr
import dev.bunnyloader.media.IconAnimation
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.util.formatCount
import dev.bunnyloader.util.formatSize
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

fun categoryColor(category: String): Color = when (category) {
    "Textura" -> Bl.TitleFill
    "Armas" -> Color(0xFF5B4FA8)
    "Jogabilidade" -> Color(0xFF3F7A9E)
    "Cheat" -> Color(0xFF7A4A9E)
    else -> Bl.Select
}

fun categoryIcon(category: String): Int = when (category) {
    "Textura", "Jogabilidade" -> R.drawable.ic_tab_inicio
    "Armas" -> R.drawable.ic_tab_pacotes
    "Cheat" -> R.drawable.ic_bunny_head
    else -> R.drawable.ic_config
}

val LocalRemoteFiles = androidx.compose.runtime.staticCompositionLocalOf<(String, List<String>) -> Unit> {
    { _, _ -> }
}

val LocalRemoteMedia = androidx.compose.runtime.staticCompositionLocalOf<(Catalog.Entry) -> Catalog.Entry> {
    { it }
}

private suspend fun awaitListIdle(paused: () -> Boolean) {
    if (paused()) snapshotFlow { paused() }.first { !it }
}

@Composable
private fun RequestMedia(uid: String, version: String, file: String) {
    val request = LocalRemoteFiles.current
    val paused = LocalAnimationsPaused.current
    LaunchedEffect(uid, version, file) {
        awaitListIdle(paused)
        request(uid, listOf(file))
    }
}

@Composable
fun ModIcon(entry: Catalog.Entry, catalog: Catalog, size: androidx.compose.ui.unit.Dp) {
    val media = LocalRemoteMedia.current(entry)
    val remote = media.remote
    if (remote != null && media.iconAsset == null) {
        RequestMedia(entry.uid, remote.download.sha256, remote.iconFile)
    }
    val path = media.iconAsset
    val animated = path != null && path.endsWith(".gif", ignoreCase = true)
    val revision = "${remote?.download?.sha256 ?: entry.manifest.version}:${media.mediaRevision}"
    val gif = if (animated) rememberIconAnimation(catalog, path!!, revision) else null
    if (animated && gif?.done == true && gif.animation == null && remote != null && Catalog.ICON in remote.files) {
        RequestMedia(entry.uid, remote.download.sha256, Catalog.ICON)
    }
    val paused = LocalAnimationsPaused.current
    val still = when {
        path == null || animated && gif?.done != true || gif?.animation != null -> null
        else -> {
            val cached = if (animated) null else catalog.cachedIconBitmap(path)
            cached ?: produceState<ImageBitmap?>(null, path, revision) {
                awaitListIdle(paused)
                value = withContext(MediaDispatcher) {
                    if (animated) catalog.loadIconBitmap(path.dropLast(4) + ".png") ?: catalog.loadIconBitmap(path)
                    else catalog.loadIconBitmap(path)
                }
            }.value
        }
    }
    Box(Modifier.size(size).framePanel().padding(2.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        when {
            gif?.animation != null -> PictureFrames(gif.animation, Modifier.fillMaxSize(), PictureFit.Crop)
            still != null -> Image(still, null, filterQuality = FilterQuality.None,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            animated && gif?.done != true -> Unit
            else -> PixelIcon(categoryIcon(entry.manifest.category), size - 8.dp)
        }
    }
}

private class IconLoad(val animation: IconAnimation?, val done: Boolean)

@Composable
private fun rememberIconAnimation(catalog: Catalog, path: String, version: String): IconLoad {
    val paused = LocalAnimationsPaused.current
    val load by produceState(IconLoad(null, false), path, version) {
        value = IconLoad(null, false)
        awaitListIdle(paused)
        value = IconLoad(withContext(MediaDispatcher) { catalog.loadAnimation(path) }, true)
    }
    return load
}

@Composable
fun ModBanner(entry: Catalog.Entry, catalog: Catalog, modifier: Modifier = Modifier) {
    val media = LocalRemoteMedia.current(entry)
    val remote = media.remote
    val hasBanner = media.bannerAsset != null || (remote != null && Catalog.BANNERS.any { it in remote.files })
    if (remote != null && media.bannerAsset == null && hasBanner) {
        RequestMedia(entry.uid, remote.download.sha256, remote.bannerFile)
    }
    if (remote != null && !hasBanner && media.iconAsset == null) {
        RequestMedia(entry.uid, remote.download.sha256, remote.iconFile)
    }
    val revision = "${remote?.download?.sha256 ?: media.manifest.version}:${media.mediaRevision}"
    val own = rememberPackagePicture(catalog, media.bannerAsset, revision)
    val iconPath = media.iconAsset.takeIf { !hasBanner }
    val paused = LocalAnimationsPaused.current
    val blurred by produceState<IconAnimation?>(null, iconPath, revision) {
        value = iconPath?.let { path ->
            awaitListIdle(paused)
            withContext(MediaDispatcher) {
                val icon = if (path.endsWith(".gif", ignoreCase = true)) catalog.loadAnimation(path)?.frames?.firstOrNull()
                else catalog.loadIconBitmap(path)
                icon?.let { catalog.loadBlurredIcon(path, it) }?.let { IconAnimation(listOf(it), intArrayOf(0)) }
            }
        }
    }
    Box(modifier.framePanel().padding(2.dp).clipToBounds()) {
        val first = own?.frames?.first()
        val soft = blurred
        if ((own == null || first == null) && soft != null) {
            PictureFrames(soft, Modifier.fillMaxSize(), PictureFit.Crop, FilterQuality.Low)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        } else if (own == null || first == null) {
            if (!hasBanner && iconPath != null) Unit
            else PixelIcon(categoryIcon(entry.manifest.category), 64.dp, Modifier.align(Alignment.Center))
        } else if (first.width < first.height * 1.8f) {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.22f }) {
                PictureFrames(own, Modifier.fillMaxSize(), PictureFit.Crop)
            }
            PictureFrames(own, Modifier.fillMaxSize(), PictureFit.Fit)
        } else {
            PictureFrames(own, Modifier.fillMaxSize(), PictureFit.Crop)
        }
    }
}

@Composable
fun ModRow(
    entry: Catalog.Entry,
    catalog: Catalog,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fill: Color = Bl.Panel,
    faint: Color = Bl.TextFaint,
    downloads: Long? = null,
    besideIcon: @Composable (() -> Unit)? = null,
    footer: @Composable (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val sizeLabel = remember(entry.sizeBytes) { formatSize(entry.sizeBytes) }
    PixelCard(modifier.fillMaxWidth(), fill = fill, onClick = onClick) {
        Column(Modifier.padding(10.dp).fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            besideIcon?.invoke()
            ModIcon(entry, catalog, 64.dp)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                PixelText(
                    entry.manifest.nameFor(UiLocalization.language),
                    size = Ts.Item, color = Bl.Text,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                PixelText(
                    tr("ByAuthor", entry.manifest.authorLine),
                    size = Ts.Small, color = faint,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
                Row(
                    Modifier.padding(top = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PixelTag(entry.manifest.category, categoryColor(entry.manifest.category))
                    if (entry.manifest.isOutdated) {
                        PixelTag(tr("LegacyFormat"), Bl.Bad, Modifier.padding(start = 8.dp))
                    }
                    PixelText(
                        sizeLabel,
                        size = Ts.Small, color = faint,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                    if (downloads != null) DownloadCount(downloads, Modifier.padding(start = 10.dp))
                }
            }
            trailing?.invoke()
        }
        footer?.invoke()
        }
    }
}

@Composable
fun ModOrderButtons(name: String, canUp: Boolean, canDown: Boolean, onUp: () -> Unit, onDown: () -> Unit) {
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

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, icon: Int? = null) {
    Box(modifier.fillMaxWidth().padding(top = 18.dp, bottom = 8.dp)) {
        Row(
            Modifier.pixelPanel(fill = Bl.TitleFill)
                .padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) PixelIcon(icon, 20.dp, Modifier.padding(end = 8.dp))
            PixelText(text, size = Ts.Head, color = Bl.Text)
        }
    }
}

@Composable
fun DownloadCount(count: Long, modifier: Modifier = Modifier, color: Color = Bl.TextFaint) {
    val description = tr("DownloadCount", count)
    Row(
        modifier.semantics(mergeDescendants = true) { contentDescription = description },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PixelIcon(R.drawable.ic_download, 14.dp)
        PixelText(formatCount(count), size = Ts.Small, color = color, modifier = Modifier.padding(start = 4.dp))
    }
}

@Composable
fun PackTypeTabs(
    selected: PackType,
    counts: Map<PackType, Int>,
    onSelect: (PackType) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (type in PackType.entries) {
            val on = type == selected
            Box(
                Modifier.weight(1f)
                    .pixelPanel(fill = if (on) Bl.TitleFill else Bl.Select, raised = on)
                    .pixelClickable { onSelect(type) }
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                PixelText("${tr(type.label)} ${counts[type] ?: 0}", size = Ts.Small,
                    color = if (on) Bl.PressedText else Bl.TextDim, maxLines = 1)
            }
        }
    }
}
