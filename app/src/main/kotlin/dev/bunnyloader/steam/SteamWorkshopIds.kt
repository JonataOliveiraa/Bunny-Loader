package dev.bunnyloader.steam

internal object SteamWorkshopIds {
    fun checked(id: String): String {
        val normalized = id.trimStart('0')
        if (normalized.isEmpty() || normalized.length > 19) {
            throw SteamWorkshop.SteamException("ID da Steam Workshop inválido: \"$id\"")
        }
        return normalized
    }
}
