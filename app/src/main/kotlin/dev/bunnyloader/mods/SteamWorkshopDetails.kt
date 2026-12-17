package dev.bunnyloader.mods

import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal object SteamWorkshopDetails {
    fun fetch(id: String): SteamWorkshop.Item {
        val body = "itemcount=1&publishedfileids%5B0%5D=" +
            URLEncoder.encode(id, "UTF-8")
        val conn = SteamWorkshopSupport.connect(SteamWorkshopSupport.DETAILS_URL)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.encodeToByteArray()) }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw SteamWorkshop.SteamException("a Steam respondeu $code ao consultar o item $id")
            }
            val bytes = conn.inputStream.use { SteamWorkshopSupport.readCapped(it, SteamWorkshopSupport.MAX_DETAILS_BYTES) }
                ?: throw SteamWorkshop.SteamException("a resposta da Steam veio grande demais")
            return parse(bytes.decodeToString(), id)
        } finally {
            conn.disconnect()
        }
    }

    fun parse(text: String, requestedId: String): SteamWorkshop.Item {
        val root = runCatching { SteamWorkshopSupport.json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw SteamWorkshop.SteamException("a Steam respondeu num formato que este app não lê")
        val response = root["response"] as? JsonObject
            ?: throw SteamWorkshop.SteamException("a Steam não devolveu os detalhes do item $requestedId")
        if (SteamWorkshopSupport.longOf(response["result"]) != 1L) {
            throw SteamWorkshop.SteamException("a Steam não encontrou o item $requestedId")
        }
        val detail = (response["publishedfiledetails"] as? kotlinx.serialization.json.JsonArray)
            ?.firstOrNull() as? JsonObject
            ?: throw SteamWorkshop.SteamException("a Steam não devolveu os detalhes do item $requestedId")
        val id = SteamWorkshopSupport.stringOf(detail["publishedfileid"])
        if (id != requestedId) {
            throw SteamWorkshop.SteamException("a Steam devolveu outro item ($id) em vez do $requestedId")
        }
        if (SteamWorkshopSupport.longOf(detail["result"]) != 1L) {
            throw SteamWorkshop.SteamException("item $id não encontrado ou privado na Steam Workshop")
        }
        val appId = SteamWorkshopSupport.longOf(detail["consumer_app_id"])
        if (appId != SteamWorkshop.TERRARIA_APP_ID) {
            throw SteamWorkshop.SteamException(
                "este item não é do Terraria (app $appId); só resource packs do Terraria entram",
            )
        }
        if (SteamWorkshopSupport.longOf(detail["banned"]) == 1L) {
            throw SteamWorkshop.SteamException("este item foi banido na Steam Workshop")
        }
        val visibility = detail["visibility"]?.let { SteamWorkshopSupport.longOf(it) }
        if (visibility != null && visibility != 0L) {
            throw SteamWorkshop.SteamException("este item não é público na Steam Workshop")
        }
        val fileUrl = SteamWorkshopSupport.stringOf(detail["file_url"])
        val manifestId = SteamWorkshopSupport.unsignedLongOf(detail["hcontent_file"])
        if (fileUrl.isBlank() && manifestId == 0L) {
            throw SteamWorkshop.SteamException(
                "a Steam não entregou download deste item: baixe o .zip do pack " +
                    "e use Importar pacote.",
            )
        }
        val fileSize = SteamWorkshopSupport.longOf(detail["file_size"])
        if (fileSize <= 0) {
            throw SteamWorkshop.SteamException("a Steam não informou o tamanho do arquivo deste item")
        }
        if (fileSize > SteamWorkshop.MAX_DOWNLOAD_BYTES) {
            throw SteamWorkshop.SteamException(
                "o pack tem ${fileSize / (1024 * 1024)} MB, acima do limite de " +
                    "${SteamWorkshop.MAX_DOWNLOAD_BYTES / (1024 * 1024)} MB",
            )
        }
        return SteamWorkshop.Item(
            id = id,
            title = SteamWorkshopSupport.stringOf(detail["title"]).ifBlank { "Steam Workshop $id" },
            fileUrl = if (fileUrl.isBlank()) "" else checkedFileUrl(fileUrl),
            manifestId = manifestId,
            fileSize = fileSize,
            fileName = SteamWorkshopSupport.stringOf(detail["filename"]),
            previewUrl = runCatching {
                SteamWorkshopBrowse.checkedPreviewUrl(SteamWorkshopSupport.stringOf(detail["preview_url"]))
            }.getOrDefault(""),
        )
    }

        fun checkedFileUrl(raw: String): String {
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
            ?: throw SteamWorkshop.SteamException("a Steam devolveu um endereço de download inválido")
        val scheme = uri.scheme?.lowercase()
        val host = uri.host?.lowercase()
        val allowedHost = host != null && (
            host == "steamusercontent-a.akamaihd.net" ||
                host == "steamusercontent.com" || host.endsWith(".steamusercontent.com") ||
                host == "steamstatic.com" || host.endsWith(".steamstatic.com")
            )
        if ((scheme != "https" && scheme != "http") || !allowedHost ||
            uri.userInfo != null || (uri.port != -1 && uri.port != 80 && uri.port != 443)
        ) {
            throw SteamWorkshop.SteamException("endereço de download fora da CDN da Steam recusado: $host")
        }
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host${uri.rawPath.orEmpty()}$query"
    }
}
