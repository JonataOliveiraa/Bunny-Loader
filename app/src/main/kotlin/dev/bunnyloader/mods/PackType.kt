package dev.bunnyloader.mods

enum class PackType(val label: String) {
    MOD("Mods"),
    TEXTURE("Textures"),
    FONT("Fonts");

    companion object {
        private val ALIASES = mapOf(
            "texture" to TEXTURE, "textures" to TEXTURE, "textura" to TEXTURE, "texturas" to TEXTURE,
            "resourcepack" to TEXTURE, "resource-pack" to TEXTURE,
            "font" to FONT, "fonts" to FONT, "fonte" to FONT, "fontes" to FONT,
        )

        fun of(type: String): PackType = ALIASES[type.trim().lowercase()] ?: MOD
    }
}
