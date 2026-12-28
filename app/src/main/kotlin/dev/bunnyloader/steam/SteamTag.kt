package dev.bunnyloader.steam

internal enum class SteamTag(val steamName: String, val label: String) {
    MODS("From Terraria Mods", "SteamTagMods"),
    CULTURE("Popular Culture", "SteamTagCulture"),
    FUN("Fun/Silly", "SteamTagFun"),
    HIGH_RES("High Resolution", "SteamTagHighRes"),
    MUSIC("Music", "SteamTagMusic"),
    LANGUAGE("Language/Translations", "SteamTagLanguage"),
    OVERHAUL("Overhaul", "SteamTagOverhaul"),
    TWEAKS("Tweaks", "SteamTagTweaks"),
    OTHER("Other Packs", "SteamTagOther");

    companion object {
        // pack texts are not used; the label stays for mixed packs
        val FILTERS = entries - LANGUAGE

        fun of(steamName: String): SteamTag? =
            entries.firstOrNull { it.steamName.equals(steamName, ignoreCase = true) }
    }
}
