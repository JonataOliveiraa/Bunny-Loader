package dev.bunnyloader.mods

enum class PackType(val label: String) {
    MOD("Mods"),
    TEXTURE("Textures"),
    FONT("Fonts"),
    SOUND("Sounds");

    companion object {
        private val ALIASES = mapOf(
            "texture" to TEXTURE, "textures" to TEXTURE, "textura" to TEXTURE, "texturas" to TEXTURE,
            "resourcepack" to TEXTURE, "resource-pack" to TEXTURE,
            "font" to FONT, "fonts" to FONT, "fonte" to FONT, "fontes" to FONT,
            "sound" to SOUND, "sounds" to SOUND, "som" to SOUND, "sons" to SOUND,
            "audio" to SOUND, "music" to SOUND, "musica" to SOUND, "música" to SOUND,
        )

        fun kinds(type: String): Set<PackType> {
            val tokens = type.lowercase().split('+', ',', ';', ' ').map { it.trim() }.filter { it.isNotEmpty() }
            return tokens.mapNotNull { ALIASES[it] }.toSet().ifEmpty { setOf(MOD) }
        }

        /** Som primeiro: capa de pack de som o classificava como textura e escondia da aba Sons. */
        fun of(type: String): PackType {
            val kinds = kinds(type)
            return when {
                SOUND in kinds -> SOUND
                TEXTURE in kinds -> TEXTURE
                FONT in kinds -> FONT
                else -> MOD
            }
        }
    }
}
