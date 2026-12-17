package dev.bunnyloader.mods

import java.net.HttpURLConnection
import java.net.URL
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

internal object SteamCdn {
    fun hosts(): List<String> {
        val text = httpGet(SteamPipeSupport.CDN_LIST_URL, SteamPipeSupport.MAX_JSON_BYTES)
            ?: SteamPipeSupport.fail("a Steam não devolveu a lista de servidores de download")
        val root = runCatching {
            Json.parseToJsonElement(text.decodeToString()) as? JsonObject
        }.getOrNull() ?: SteamPipeSupport.fail("a Steam respondeu num formato que este app não lê")
        val servers = (root["response"] as? JsonObject)?.get("servers") as? JsonArray
            ?: SteamPipeSupport.fail("a Steam não devolveu a lista de servidores de download")
        val hosts = servers.mapNotNull { entry ->
            val obj = entry as? JsonObject ?: return@mapNotNull null
            val host = (obj["host"] as? JsonPrimitive)?.contentOrNull?.lowercase()
                ?.takeIf { isSteamCdnHost(it) } ?: return@mapNotNull null
            val load = (obj["weighted_load"] as? JsonPrimitive)?.contentOrNull
                ?.toIntOrNull() ?: Int.MAX_VALUE
            host to load
        }.distinctBy { it.first }.sortedBy { it.second }.map { it.first }.take(12)
        if (hosts.isEmpty()) SteamPipeSupport.fail("nenhum servidor de download da Steam disponível")
        return hosts
    }

    fun isSteamCdnHost(host: String): Boolean =
        host == "steamcontent.com" || host.endsWith(".steamcontent.com") ||
            host == "steamstatic.com" || host.endsWith(".steamstatic.com") ||
            host == "steamusercontent.com" || host.endsWith(".steamusercontent.com")

    data class HttpResult(val status: Int, val bytes: ByteArray?)

    fun httpGet(url: String, cap: Long): ByteArray? = httpGetResult(url, cap).bytes

    fun httpGetResult(url: String, cap: Long): HttpResult {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = SteamPipeSupport.CONNECT_TIMEOUT_MS
            conn.readTimeout = SteamPipeSupport.READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", "BunnyLoader")
            val status = conn.responseCode
            if (status != HttpURLConnection.HTTP_OK) return HttpResult(status, null)
            return HttpResult(status, conn.inputStream.use { SteamPipeSupport.readCapped(it, cap) })
        } finally {
            conn.disconnect()
        }
    }
}
