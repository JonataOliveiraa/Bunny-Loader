package dev.bunnyloader.mods

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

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
