package dev.bunnyloader.store

import dev.bunnyloader.mods.Catalog

data class CatalogSnapshot(
    val entries: List<Catalog.Entry> = emptyList(),
    val featured: List<String> = emptyList(),
    val downloads: Map<String, Long> = emptyMap(),
    val popular: List<String> = emptyList(),
)
