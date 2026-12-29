package dev.bunnyloader.ui.search

import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.PackType
import dev.bunnyloader.ui.text.TerrariaTags
import java.text.Collator
import java.util.Locale

internal fun searchPackages(
    packages: List<Catalog.Entry>, query: String = "", type: PackType? = null,
    category: String? = null, index: PackageSearchIndex? = null,
    language: String = index?.language ?: "pt-BR",
): List<Catalog.Entry> {
    val terms = searchText(query).split(SEARCH_SPACE).filter { it.isNotEmpty() }
    val search = if (terms.isEmpty()) null else (index?.takeIf { it.language == language }
        ?: PackageSearchIndex(packages, language))
    val wantedCategory = category?.let(::searchText)
    return packages.filter {
        (type == null || type in it.manifest.packTypes) &&
            (wantedCategory == null || searchText(it.manifest.category) == wantedCategory) &&
            (search == null || search.matches(it.uid, terms))
    }
}

internal fun filterPackages(
    packages: List<Catalog.Entry>, enabled: Set<String>, status: PackageStatus, sort: PackageSort,
    type: PackType? = null, query: String = "", category: String? = null,
    index: PackageSearchIndex? = null,
    language: String = index?.language ?: "pt-BR",
): List<Catalog.Entry> {
    val shown = searchPackages(packages, query, type, category, index, language).filter {
        when (status) {
            PackageStatus.ALL -> true
            PackageStatus.ENABLED -> it.uid in enabled
            PackageStatus.DISABLED -> it.uid !in enabled
        }
    }
    val sorted = when (sort) {
        PackageSort.LOAD -> shown
        PackageSort.SIZE_ASC -> shown.sortedBy { it.sizeBytes }
        PackageSort.SIZE_DESC -> shown.sortedByDescending { it.sizeBytes }
        PackageSort.NAME -> {
            val names = Collator.getInstance(Locale.forLanguageTag(language)).apply { strength = Collator.PRIMARY }
            shown.sortedWith { a, b -> names.compare(TerrariaTags.plain(a.manifest.nameFor(language)), TerrariaTags.plain(b.manifest.nameFor(language))) }
        }
    }
    return sorted.sortedBy { it.uid !in enabled }
}

internal fun sortExplore(
    packages: List<Catalog.Entry>, sort: ExploreSort, downloads: Map<String, Long>,
    language: String = "pt-BR",
): List<Catalog.Entry> {
    val names = Collator.getInstance(Locale.forLanguageTag(language)).apply { strength = Collator.PRIMARY }
    val byName = Comparator<Catalog.Entry> { a, b -> names.compare(TerrariaTags.plain(a.manifest.nameFor(language)), TerrariaTags.plain(b.manifest.nameFor(language))) }
    return packages.sortedWith(when (sort) {
        ExploreSort.POPULAR -> compareByDescending<Catalog.Entry> { downloads[it.uid] ?: -1L }.then(byName)
        ExploreSort.NEWEST -> compareByDescending<Catalog.Entry> { it.remote?.publishedMillis ?: Long.MIN_VALUE }.then(byName)
        ExploreSort.NAME -> byName
        ExploreSort.LIGHTEST -> compareBy<Catalog.Entry> { it.sizeBytes }.then(byName)
        ExploreSort.HEAVIEST -> compareByDescending<Catalog.Entry> { it.sizeBytes }.then(byName)
    })
}
