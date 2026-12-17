package dev.bunnyloader.mods

import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal object SteamWorkshopBrowse {
    private val EXCLUDED_BROWSE_TAGS = listOf(
        "Adventure Worlds", "All Items Worlds", "Challenge Worlds",
        "Classic Worlds", "Corruption Worlds", "Crimson Worlds",
        "Expert Worlds", "Journey Worlds", "Large Worlds", "Master Worlds",
        "Medium Worlds", "Other Worlds", "Small Worlds",
    )

    fun browse(query: String, page: Int): List<SteamWorkshop.Listing> {
        val safePage = page.coerceIn(1, 1000)
        val search = query.trim().take(80)
        val params = mutableListOf(
            "appid" to SteamWorkshop.TERRARIA_APP_ID.toString(),
            "section" to "readytouseitems",
            "p" to safePage.toString(),
        )
        if (search.isEmpty()) {
            params += "browsesort" to "trend"
            params += "actualsort" to "trend"
            params += "days" to "7"
        } else {
            params += "searchtext" to search
            params += "browsesort" to "textsearch"
            params += "actualsort" to "textsearch"
        }
        for (tag in EXCLUDED_BROWSE_TAGS) params += "excludedtags[]" to tag
        val url = "https://steamcommunity.com/workshop/browse/?" +
            params.joinToString("&") {
                URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8")
            }
        val conn = SteamWorkshopSupport.connect(url)
        val html = try {
            conn.setRequestProperty("Accept", "text/html")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw SteamWorkshop.SteamException("a Steam respondeu ${conn.responseCode} ao listar a Oficina")
            }
            conn.inputStream.use { SteamWorkshopSupport.readCapped(it, SteamWorkshopSupport.MAX_BROWSE_BYTES) }
                ?.decodeToString()
                ?: throw SteamWorkshop.SteamException("a lista da Oficina veio grande demais")
        } finally {
            conn.disconnect()
        }
        val ids = parseBrowseIds(html)
        if (ids.isEmpty()) return emptyList()
        return fetchListings(ids)
    }

    internal fun parseBrowseIds(html: String): List<String> {
        val out = LinkedHashSet<String>()
        val pattern = Regex("""sharedfiles/filedetails/\?id=(\d{1,19})""")
        for (match in pattern.findAll(html)) {
            val id = runCatching { SteamWorkshopIds.checked(match.groupValues[1]) }.getOrNull() ?: continue
            out += id
            if (out.size >= 30) break
        }
        return out.toList()
    }

    private fun fetchListings(ids: List<String>): List<SteamWorkshop.Listing> {
        val body = buildString {
            append("itemcount=").append(ids.size)
            ids.forEachIndexed { index, id ->
                append("&publishedfileids%5B").append(index).append("%5D=")
                    .append(URLEncoder.encode(id, "UTF-8"))
            }
        }
        val conn = SteamWorkshopSupport.connect(SteamWorkshopSupport.DETAILS_URL)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.encodeToByteArray()) }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw SteamWorkshop.SteamException("a Steam respondeu ${conn.responseCode} ao consultar a Oficina")
            }
            val bytes = conn.inputStream.use { SteamWorkshopSupport.readCapped(it, SteamWorkshopSupport.MAX_DETAILS_BYTES * 4) }
                ?: throw SteamWorkshop.SteamException("a resposta da Steam veio grande demais")
            return parseListings(bytes.decodeToString(), ids.toSet())
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseListings(text: String, requested: Set<String>): List<SteamWorkshop.Listing> {
        val root = runCatching { SteamWorkshopSupport.json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw SteamWorkshop.SteamException("a Steam respondeu num formato que este app não lê")
        val response = root["response"] as? JsonObject ?: return emptyList()
        val details = response["publishedfiledetails"] as? kotlinx.serialization.json.JsonArray
            ?: return emptyList()
        val byId = LinkedHashMap<String, SteamWorkshop.Listing>()
        for (element in details) {
            val detail = element as? JsonObject ?: continue
            val id = SteamWorkshopSupport.stringOf(detail["publishedfileid"])
            if (id !in requested || SteamWorkshopSupport.longOf(detail["result"]) != 1L) continue
            if (SteamWorkshopSupport.longOf(detail["consumer_app_id"]) != SteamWorkshop.TERRARIA_APP_ID) continue
            if (SteamWorkshopSupport.longOf(detail["banned"]) == 1L) continue
            val visibility = detail["visibility"]?.let { SteamWorkshopSupport.longOf(it) }
            if (visibility != null && visibility != 0L) continue
            val size = SteamWorkshopSupport.longOf(detail["file_size"])
            if (size <= 0 || size > SteamWorkshop.MAX_DOWNLOAD_BYTES) continue
            val tags = (detail["tags"] as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { tag -> (tag as? JsonObject)?.let { SteamWorkshopSupport.stringOf(it["tag"]) } }
                ?.filter { it.isNotBlank() }?.take(12).orEmpty()
            if (tags.any { it.endsWith(" Worlds", ignoreCase = true) }) continue
            val preview = runCatching { checkedPreviewUrl(SteamWorkshopSupport.stringOf(detail["preview_url"])) }
                .getOrDefault("")
            byId[id] = SteamWorkshop.Listing(
                id = id,
                title = SteamWorkshopSupport.stringOf(detail["title"]).take(120).ifBlank { "Steam Workshop $id" },
                previewUrl = preview,
                fileSize = size,
                subscriptions = SteamWorkshopSupport.longOf(detail["subscriptions"]).coerceAtLeast(0),
                tags = tags,
            )
        }
        return requested.mapNotNull { byId[it] }
    }

    internal fun checkedPreviewUrl(raw: String): String {
        if (raw.isBlank()) return ""
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
            ?: throw SteamWorkshop.SteamException("preview inválido")
        val host = uri.host?.lowercase()
        val allowed = host != null && (
            host == "images.steamusercontent.com" ||
                host.endsWith(".steamusercontent.com") ||
                host == "steamstatic.com" || host.endsWith(".steamstatic.com")
            )
        if (!allowed || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 80 && uri.port != 443)
        ) throw SteamWorkshop.SteamException("preview fora da CDN da Steam")
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host${uri.rawPath.orEmpty()}$query"
    }

        fun downloadPreview(url: String): ByteArray? {
        val checked = runCatching { checkedPreviewUrl(url) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        val conn = SteamWorkshopSupport.connect(checked)
        return try {
            conn.setRequestProperty("Accept", "image/*")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.use { SteamWorkshopSupport.readCapped(it, SteamWorkshopSupport.MAX_PREVIEW_BYTES) }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
