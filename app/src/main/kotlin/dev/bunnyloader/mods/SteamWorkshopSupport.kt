package dev.bunnyloader.mods

import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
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

    fun responseObject(text: String): JsonObject? {
        val root = runCatching { json.parseToJsonElement(text) as? JsonObject }.getOrNull()
            ?: throw SteamWorkshop.SteamException("a Steam respondeu num formato que este app não lê")
        return root["response"] as? JsonObject
    }

    fun fetchDetails(ids: List<String>, cap: Long, error: (Int) -> String): String {
        val body = buildString {
            append("itemcount=").append(ids.size)
            ids.forEachIndexed { index, id ->
                append("&publishedfileids%5B").append(index).append("%5D=")
                    .append(URLEncoder.encode(id, "UTF-8"))
            }
        }
        val conn = connect(DETAILS_URL)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.encodeToByteArray()) }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw SteamWorkshop.SteamException(error(code))
            }
            val bytes = conn.inputStream.use { SteamPipeSupport.readCapped(it, cap) }
                ?: throw SteamWorkshop.SteamException("a resposta da Steam veio grande demais")
            return bytes.decodeToString()
        } finally {
            conn.disconnect()
        }
    }

    fun invalidReason(detail: JsonObject): String? {
        val id = stringOf(detail["publishedfileid"])
        if (longOf(detail["result"]) != 1L) {
            return "item $id não encontrado ou privado na Steam Workshop"
        }
        val appId = longOf(detail["consumer_app_id"])
        if (appId != SteamWorkshop.TERRARIA_APP_ID) {
            return "este item não é do Terraria (app $appId); só resource packs do Terraria entram"
        }
        if (longOf(detail["banned"]) == 1L) return "este item foi banido na Steam Workshop"
        val visibility = detail["visibility"]?.let { longOf(it) }
        if (visibility != null && visibility != 0L) {
            return "este item não é público na Steam Workshop"
        }
        return null
    }

    fun isHostOrSubdomain(host: String, vararg domains: String): Boolean =
        domains.any { host == it || host.endsWith(".$it") }

    fun checkedCdnUrl(
        raw: String,
        allowed: (String) -> Boolean,
        parseError: String,
        rejectError: (String?) -> String,
        checkScheme: Boolean = false,
    ): String {
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
            ?: throw SteamWorkshop.SteamException(parseError)
        val host = uri.host?.lowercase()
        if ((checkScheme && uri.scheme?.lowercase() !in setOf("https", "http")) ||
            host == null || !allowed(host) || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 80 && uri.port != 443)
        ) throw SteamWorkshop.SteamException(rejectError(host))
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host${uri.rawPath.orEmpty()}$query"
    }

    fun movePart(part: File, dest: File) {
        dest.delete()
        if (!part.renameTo(dest)) {
            part.copyTo(dest, overwrite = true)
            part.delete()
        }
    }

    fun stringOf(element: JsonElement?): String =
        (element as? JsonPrimitive)?.contentOrNull.orEmpty()

    fun longOf(element: JsonElement?): Long =
        stringOf(element).toLongOrNull() ?: -1L

    fun unsignedLongOf(element: JsonElement?): Long =
        stringOf(element).toULongOrNull()?.toLong() ?: 0L
}
