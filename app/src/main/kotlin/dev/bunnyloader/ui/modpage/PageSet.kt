package dev.bunnyloader.ui.modpage

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.media.MediaDispatcher
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.ui.components.LocalRemoteMedia
import dev.bunnyloader.ui.markdown.Markdown
import kotlinx.coroutines.withContext

internal class PageSet(val texts: PageTexts, val pages: List<Page>)

@Composable
internal fun rememberPages(entry: Catalog.Entry, catalog: Catalog): PageSet? {
    val language = UiLocalization.language
    val media = LocalRemoteMedia.current(entry)
    var set by remember { mutableStateOf<PageSet?>(null) }
    LaunchedEffect(media, catalog, language) {
        val previous = set?.texts
        val next = withContext(MediaDispatcher) {
            val texts = readPageTexts(media, catalog, language)
            if (texts == previous) null else PageSet(texts, parsePages(texts, media.manifest))
        }
        if (next != null) set = next
    }
    return set
}

private fun parsePages(texts: PageTexts, m: ModManifest): List<Page> = buildList {
    add(Page.Description(Markdown.parse(texts.description)))
    texts.changelog?.let { add(Page.Changelog(Markdown.parse(it))) }
    if (texts.license != null || m.license.isNotBlank()) {
        add(Page.License(texts.license?.let(Markdown::parse).orEmpty()))
    }
    if (m.credits.isNotEmpty()) add(Page.Credits())
    for ((title, text) in texts.custom) add(Page.Custom(title, Markdown.parse(text)))
}
