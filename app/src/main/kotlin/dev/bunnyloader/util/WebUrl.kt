package dev.bunnyloader.util

internal fun isWebUrl(url: String) = url.startsWith("https://") || url.startsWith("http://")

internal fun hostOf(url: String): String {
    val host = url.substringAfter("://").substringBefore('/').removePrefix("www.").ifBlank { url }
    return if (host.equals("steamcommunity.com", ignoreCase = true)) "steam.com" else host
}
