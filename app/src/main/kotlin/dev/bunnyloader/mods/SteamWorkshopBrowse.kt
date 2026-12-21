package dev.bunnyloader.mods

import java.net.HttpURLConnection
import java.net.URLEncoder
import kotlinx.serialization.json.JsonObject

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
            conn.inputStream.use { SteamPipeSupport.readCapped(it, SteamWorkshopSupport.MAX_BROWSE_BYTES) }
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

    private fun fetchListings(ids: List<String>): List<SteamWorkshop.Listing> = parseListings(
        SteamWorkshopSupport.fetchDetails(ids, SteamWorkshopSupport.MAX_DETAILS_BYTES * 4) {
            "a Steam respondeu $it ao consultar a Oficina"
        },
        ids.toSet(),
    )

    internal fun parseListings(text: String, requested: Set<String>): List<SteamWorkshop.Listing> {
        val response = SteamWorkshopSupport.responseObject(text) ?: return emptyList()
        val details = response["publishedfiledetails"] as? kotlinx.serialization.json.JsonArray
            ?: return emptyList()
        val byId = LinkedHashMap<String, SteamWorkshop.Listing>()
        for (element in details) {
            val detail = element as? JsonObject ?: continue
            val id = SteamWorkshopSupport.stringOf(detail["publishedfileid"])
            if (id !in requested || SteamWorkshopSupport.invalidReason(detail) != null) continue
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
        return SteamWorkshopSupport.checkedCdnUrl(
            raw,
            allowed = {
                it.endsWith(".steamusercontent.com") ||
                    SteamWorkshopSupport.isHostOrSubdomain(it, "steamstatic.com")
            },
            parseError = "preview inválido",
            rejectError = { "preview fora da CDN da Steam" },
        )
    }

        fun downloadPreview(url: String): ByteArray? {
        val checked = runCatching { checkedPreviewUrl(url) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        val conn = SteamWorkshopSupport.connect(checked)
        return try {
            conn.setRequestProperty("Accept", "image/*")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.use { SteamPipeSupport.readCapped(it, SteamWorkshopSupport.MAX_PREVIEW_BYTES) }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }
}
