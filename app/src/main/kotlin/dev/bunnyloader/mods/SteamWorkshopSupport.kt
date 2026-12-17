package dev.bunnyloader.mods

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull


internal object SteamWorkshopSupport {
    const val DETAILS_URL =
        "https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/"
    const val MAX_DETAILS_BYTES = 1L shl 20
    const val MAX_BROWSE_BYTES = 2L shl 20
    const val MAX_PREVIEW_BYTES = 2L shl 20
    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 30_000
    const val DOWNLOAD_DEADLINE_MS = 10 * 60 * 1000L
    const val MAX_REDIRECTS = 5

    val json = Json { ignoreUnknownKeys = true }

    fun connect(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("User-Agent", "BunnyLoader")
        conn.setRequestProperty("Accept", "application/json")
        return conn
    }

    fun readCapped(input: java.io.InputStream, limit: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    fun stringOf(element: JsonElement?): String =
        (element as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun longOf(element: JsonElement?): Long =
        stringOf(element).toLongOrNull() ?: -1L

    fun unsignedLongOf(element: JsonElement?): Long =
        stringOf(element).toULongOrNull()?.toLong() ?: 0L
}
