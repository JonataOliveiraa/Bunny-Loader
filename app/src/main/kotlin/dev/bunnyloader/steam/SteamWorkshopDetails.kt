package dev.bunnyloader.steam

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject

internal object SteamWorkshopDetails {
    fun fetch(id: String): SteamWorkshop.Item = parse(
        SteamWorkshopSupport.fetchDetails(listOf(id), SteamWorkshopSupport.MAX_DETAILS_BYTES) {
            "a Steam respondeu $it ao consultar o item $id"
        },
        id,
    )

    fun parse(text: String, requestedId: String): SteamWorkshop.Item {
        val response = SteamWorkshopSupport.responseObject(text)
            ?: throw SteamWorkshop.SteamException("a Steam não devolveu os detalhes do item $requestedId")
        if (SteamWorkshopSupport.longOf(response["result"]) != 1L) {
            throw SteamWorkshop.SteamException("a Steam não encontrou o item $requestedId")
        }
        val detail = (response["publishedfiledetails"] as? JsonArray)
            ?.firstOrNull() as? JsonObject
            ?: throw SteamWorkshop.SteamException("a Steam não devolveu os detalhes do item $requestedId")
        val id = SteamWorkshopSupport.stringOf(detail["publishedfileid"])
        if (id != requestedId) {
            throw SteamWorkshop.SteamException("a Steam devolveu outro item ($id) em vez do $requestedId")
        }
        SteamWorkshopSupport.invalidReason(detail)?.let {
            throw SteamWorkshop.SteamException(it)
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

    fun checkedFileUrl(raw: String): String = SteamWorkshopSupport.checkedCdnUrl(
        raw,
        allowed = {
            it == "steamusercontent-a.akamaihd.net" ||
                SteamWorkshopSupport.isHostOrSubdomain(it, "steamusercontent.com", "steamstatic.com")
        },
        parseError = "a Steam devolveu um endereço de download inválido",
        rejectError = { "endereço de download fora da CDN da Steam recusado: $it" },
        checkScheme = true,
    )
}
