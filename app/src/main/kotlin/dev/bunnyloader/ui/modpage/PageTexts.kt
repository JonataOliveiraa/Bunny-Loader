package dev.bunnyloader.ui.modpage

import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.readModChangelog
import dev.bunnyloader.mods.readModDescription

internal data class PageTexts(
    val description: String,
    val changelog: String?,
    val license: String?,
    val custom: List<Pair<String, String>>,
    val waiting: Boolean,
)

internal fun readPageTexts(entry: Catalog.Entry, catalog: Catalog, language: String): PageTexts {
    val m = entry.manifest
    val read = { rel: String -> catalog.readText(entry, rel) }
    return PageTexts(
        description = readModDescription(m, language, read),
        changelog = readModChangelog(language, read),
        license = read(Catalog.LICENSE),
        custom = m.pages.filter { it.title.isNotBlank() }.mapNotNull { p -> read(p.file)?.let { p.title to it } },
        waiting = entry.remote?.files.orEmpty().any { it.endsWith(".md", ignoreCase = true) && !catalog.exists(entry, it) },
    )
}
