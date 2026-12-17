package dev.bunnyloader.mods

import java.net.URI

internal object SteamWorkshopIds {
        fun parse(input: String): String {
        val text = input.trim()
        if (text.isEmpty()) {
            throw SteamWorkshop.SteamException("cole o ID ou o link do item da Steam Workshop")
        }
        if (text.all { it.isDigit() }) return checked(text)
        val uri = runCatching { URI(text) }.getOrNull()
            ?: throw SteamWorkshop.SteamException("isto não é um ID nem um link da Steam Workshop: \"$text\"")
        val id = when (uri.scheme?.lowercase()) {
            "steam" -> {
                val parts = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
                if (uri.host.equals("url", ignoreCase = true) &&
                    parts.size == 2 && parts[0].equals("CommunityFilePage", ignoreCase = true)
                ) parts[1] else null
            }
            "https", "http" -> {
                val host = uri.host?.lowercase()
                val path = uri.path.orEmpty().trimEnd('/')
                if (host in setOf("steamcommunity.com", "www.steamcommunity.com") &&
                    (path.endsWith("/sharedfiles/filedetails") ||
                        path.endsWith("/workshop/filedetails"))
                ) {
                    uri.rawQuery.orEmpty().split('&')
                        .firstOrNull { it.startsWith("id=") }
                        ?.substringAfter('=')
                } else null
            }
            else -> null
        }
        if (id == null || id.isEmpty() || !id.all { it.isDigit() }) {
            throw SteamWorkshop.SteamException(
                "link não reconhecido: cole o ID do item ou o link " +
                    "steamcommunity.com/sharedfiles/filedetails/?id=...",
            )
        }
        return checked(id)
    }

    fun checked(id: String): String {
        val normalized = id.trimStart('0')
        if (normalized.isEmpty() || normalized.length > 19) {
            throw SteamWorkshop.SteamException("ID da Steam Workshop inválido: \"$id\"")
        }
        return normalized
    }
}
