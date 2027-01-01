package dev.bunnyloader.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Author
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.pixel.PixelText
import dev.bunnyloader.ui.pixel.framePanel
import dev.bunnyloader.ui.text.TerrariaTags
import dev.bunnyloader.ui.theme.Bl
import dev.bunnyloader.ui.theme.Ts
import dev.bunnyloader.ui.theme.mix
import dev.bunnyloader.ui.theme.parseHexColor
import kotlinx.coroutines.withContext

@Composable
fun AuthorAvatar(author: Author, entry: Catalog.Entry, catalog: Catalog, size: Dp) {
    val media = LocalRemoteMedia.current(entry)
    val bmp = produceState<ImageBitmap?>(null, media, author, catalog) {
        value = withContext(MediaDispatcher) { findAvatar(author, media, catalog) }
    }.value
    val sizePx = with(LocalDensity.current) { size.toPx() }
    val tint = parseHexColor(author.color) ?: Bl.TitleFill
    Box(
        Modifier.size(size).framePanel(fill = if (bmp == null) tint.mix(Bl.Night, 0.5f) else Bl.FrameFill),
        contentAlignment = Alignment.Center,
    ) {
        if (bmp != null) {
            Image(bmp, TerrariaTags.plain(author.name), contentScale = ContentScale.Crop,
                filterQuality = if (bmp.width < sizePx) FilterQuality.None else FilterQuality.Medium,
                modifier = Modifier.fillMaxSize().padding(2.dp))
        } else {
            PixelText(TerrariaTags.plain(author.name).take(1).uppercase(), size = if (size >= 40.dp) Ts.Big else Ts.Tiny)
        }
    }
}

private fun findAvatar(author: Author, entry: Catalog.Entry, catalog: Catalog): ImageBitmap? {
    val candidates = if (author.avatar.isNotBlank()) {
        listOf(author.avatar)
    } else {
        val plainName = TerrariaTags.plain(author.name)
        val slug = plainName.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-')
        listOf(plainName, slug).distinct().filter { it.isNotBlank() }
            .flatMap { base -> AVATAR_EXTENSIONS.map { "$base.$it" } }
    }
    return candidates.asSequence()
        .map { "${Catalog.AUTHORS}/$it" }
        .filter { catalog.exists(entry, it) }
        .mapNotNull { rel -> catalog.resolve(entry, rel)?.let(catalog::loadAvatarBitmap) }
        .firstOrNull()
}

private val AVATAR_EXTENSIONS = listOf("png", "jpg", "jpeg", "webp", "gif")
