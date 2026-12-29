package dev.bunnyloader.mods

import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonTransformingSerializer

object AuthorListSerializer :
    JsonTransformingSerializer<List<Author>>(ListSerializer(Author.serializer())) {
    override fun transformDeserialize(element: JsonElement): JsonElement {
        val items = if (element is JsonArray) element else JsonArray(listOf(element))
        return JsonArray(items.map {
            if (it is JsonPrimitive) JsonObject(mapOf("name" to it)) else it
        })
    }
}
