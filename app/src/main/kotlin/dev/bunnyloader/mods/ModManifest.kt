package dev.bunnyloader.mods

import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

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

@Serializable
data class Author(
    val name: String,
    val role: String = "",
    val avatar: String = "",
    val color: String = "",
    val link: String = "",
)

@Serializable
data class PackLink(
    val title: String,
    val url: String,
)

@Serializable
data class PackPage(
    val title: String,
    val file: String,
)

@Serializable
data class PackTheme(
    val accent: String = "",
    val panel: String = "",
    val text: String = "",
    val heading: String = "",
    val button: String = "",
    val buttonText: String = "",
    val background: String = "",
    val backgroundMode: String = "",
    val backgroundScale: JsonPrimitive? = null,
    val backgroundDim: JsonPrimitive? = null,
) {
    val tileScale: Float get() = backgroundScale?.content?.toFloatOrNull()?.takeIf { it > 0f }?.coerceAtMost(16f) ?: 2f
    val dim: Float get() = backgroundDim?.content?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 0f
}

object AuthorListSerializer :
    JsonTransformingSerializer<List<Author>>(ListSerializer(Author.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val items = if (element is JsonArray) element else JsonArray(listOf(element))
        return JsonArray(items.map {
            if (it is JsonPrimitive) JsonObject(mapOf("name" to it)) else it
        })
    }
}
