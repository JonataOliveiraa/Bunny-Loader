package dev.bunnyloader.mods

import kotlinx.serialization.Serializable

@Serializable
data class ModManifest(
    val uid: String = "",
    val id: String,
    val name: String,
    val version: String,
    val author: String = "",
    @Serializable(with = AuthorListSerializer::class)
    val authors: List<Author> = emptyList(),
    val category: String = "Mod",
    val type: String = "",
    val summary: String = "",
    val description: String = "",
    val license: String = "",
    val links: List<PackLink> = emptyList(),
    val pages: List<PackPage> = emptyList(),
    val theme: PackTheme = PackTheme(),
    val updated: String = "",
    val featured: Boolean = false,
    val blVersion: Int = 1,
    val gameVersion: List<Long> = emptyList(),
    val dependencies: List<String> = emptyList(),
    val localizedNames: Map<String, String> = emptyMap(),
    val localizedSummaries: Map<String, String> = emptyMap(),
) {
    fun nameFor(language: String): String =
        localizedText(localizedNames, language) ?: name

    fun summaryFor(language: String): String =
        localizedText(localizedSummaries, language) ?: summary

    val hasValidUid: Boolean get() = isValidUid(uid)

    val entryNames: List<String> get() = listOf("$id.dll", "$id.cs")

    val packType: PackType get() = PackType.of(type)

    val packTypes: Set<PackType> get() = PackType.kinds(type)

    val credits: List<Author>
        get() = authors.filter { it.name.isNotBlank() }.ifEmpty {
            if (author.isBlank()) emptyList() else listOf(Author(author))
        }

    val authorLine: String
        get() {
            val names = credits.map { it.name }
            return when (names.size) {
                0 -> "autor desconhecido"
                1 -> names[0]
                else -> names.dropLast(1).joinToString(", ") + " e " + names.last()
            }
        }

    val isOutdated: Boolean get() = blVersion < ModRepository.MIN_BL_VERSION

    companion object {
        private val UID = Regex(
            "^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$"
        )

        fun isValidUid(uid: String): Boolean = UID.matches(uid)
    }
}
