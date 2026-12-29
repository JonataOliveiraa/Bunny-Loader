package dev.bunnyloader.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import dev.bunnyloader.localization.UiLocalization
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.ui.text.TerrariaTags
import java.text.Normalizer
import java.util.Locale

private val SEARCH_MARKS = Regex("\\p{M}+")
internal val SEARCH_SPACE = Regex("\\s+")

internal fun searchText(value: String): String = SEARCH_MARKS
    .replace(Normalizer.normalize(TerrariaTags.plain(value), Normalizer.Form.NFD), "")
    .lowercase(Locale.ROOT).trim()

internal class PackageSearchIndex(packages: List<Catalog.Entry>, val language: String = "pt-BR") {
    private val textByUid = packages.associate { entry ->
        val m = entry.manifest
        entry.uid to searchText(listOf(m.nameFor(language), m.name, m.id, m.uid, m.category,
            m.summaryFor(language), m.summary, m.description, m.credits.joinToString(" ") { it.name }).joinToString(" "))
    }

    fun matches(uid: String, terms: List<String>): Boolean =
        textByUid[uid]?.let { text -> terms.all { it in text } } ?: false
}

@Composable
internal fun rememberPackageSearchIndex(packages: List<Catalog.Entry>): PackageSearchIndex {
    val manifests = packages.map { it.manifest }.toSet()
    val language = UiLocalization.language
    return remember(manifests, language) { PackageSearchIndex(packages, language) }
}
