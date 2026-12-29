package dev.bunnyloader.steam

import java.net.HttpURLConnection
import java.net.URLEncoder
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object SteamWorkshopBrowse {
    private val WORLD_TAGS = listOf(
        "Adventure Worlds", "All Items Worlds", "Challenge Worlds",
        "Classic Worlds", "Corruption Worlds", "Crimson Worlds",
        "Expert Worlds", "Golf Worlds", "Journey Worlds", "Large Worlds",
        "Master Worlds", "Medium Worlds", "Other Worlds", "Small Worlds",
        "Starter Worlds",
    )

    internal data class Results(
        val ids: List<String>, val total: Int?, val last: Boolean, val authors: Map<String, String> = emptyMap(),
    )

    internal fun browseUrl(search: SteamWorkshop.Search, page: Int): String {
        val text = search.text.trim().take(80)
        // w/ text, the default order is relevance
        val sort = if (text.isNotEmpty() && search.sort == SteamWorkshop.Sort.TREND) "textsearch"
                   else search.sort.steamName
        val params = mutableListOf(
            "appid" to SteamWorkshop.TERRARIA_APP_ID.toString(),
            "section" to "readytouseitems",
            "p" to page.coerceIn(1, 1000).toString(),
            "browsesort" to sort,
            "actualsort" to sort,
        )
        if (sort == "trend") params += "days" to "7"
        if (text.isNotEmpty()) params += "searchtext" to text
        for (tag in search.tags) params += "requiredtags[]" to tag.steamName
        for (tag in WORLD_TAGS) params += "excludedtags[]" to tag
        return "https://steamcommunity.com/workshop/browse/?" +
            params.joinToString("&") {
                URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8")
            }
    }

    fun browse(search: SteamWorkshop.Search, page: Int): SteamWorkshop.Page {
        val url = browseUrl(search, page)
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
        val results = parseResults(html)
            ?: parseBrowseIds(html).let { Results(it, null, it.isEmpty()) }
        val items = if (results.ids.isEmpty()) emptyList() else fetchListings(results)
        return SteamWorkshop.Page(items, results.total, results.last)
    }

    // exact list from the page's JSON; links alone also match items cited in descriptions
    internal fun parseResults(html: String): Results? = runCatching {
        val open = html.indexOf('>', html.indexOf("id=\"valve-ssr-data\"").also { require(it >= 0) })
        val data = SteamWorkshopSupport.json
            .parseToJsonElement(html.substring(open + 1, html.indexOf("</script>", open))).jsonObject
        val queries = SteamWorkshopSupport.json
            .parseToJsonElement(data.getValue("renderContext").jsonObject.getValue("queryData").jsonPrimitive.content)
            .jsonObject.getValue("queries").jsonArray
        val found = queries.first {
            SteamWorkshopSupport.stringOf((it.jsonObject["queryKey"] as? JsonArray)?.firstOrNull()) == "workshop_browse"
        }.jsonObject.getValue("state").jsonObject.getValue("data").jsonObject
        val ids = found.getValue("results").jsonArray.mapNotNull {
            runCatching { SteamWorkshopIds.checked(SteamWorkshopSupport.stringOf(it.jsonObject["publishedfileid"])) }
                .getOrNull()
        }.distinct()
        val authors = queries.mapNotNull { query ->
            val key = query.jsonObject["queryKey"] as? JsonArray
            if (SteamWorkshopSupport.stringOf(key?.firstOrNull()) != "PlayerLinkDetails") return@mapNotNull null
            val player = ((query.jsonObject["state"] as? JsonObject)?.get("data") as? JsonObject)
                ?.get("public_data") as? JsonObject ?: return@mapNotNull null
            val name = SteamWorkshopSupport.stringOf(player["persona_name"]).trim().take(64)
            if (name.isEmpty()) null else SteamWorkshopSupport.stringOf(player["steamid"]) to name
        }.toMap()
        Results(
            authors = authors,
            ids = ids,
            total = SteamWorkshopSupport.longOf(found["total_count"]).toInt().coerceAtLeast(0),
            last = SteamWorkshopSupport.longOf(found["current_page"]) >= SteamWorkshopSupport.longOf(found["total_pages"]),
        )
    }.getOrNull()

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

    private fun fetchListings(found: Results): List<SteamWorkshop.Listing> = parseListings(
        SteamWorkshopSupport.fetchDetails(found.ids, SteamWorkshopSupport.MAX_DETAILS_BYTES * 4) {
            "a Steam respondeu $it ao consultar a Oficina"
        },
        found.ids.toSet(),
        found.authors,
    )

    internal fun parseListings(
        text: String, requested: Set<String>, authors: Map<String, String> = emptyMap(),
    ): List<SteamWorkshop.Listing> {
        val response = SteamWorkshopSupport.responseObject(text) ?: return emptyList()
        val details = response["publishedfiledetails"] as? JsonArray
            ?: return emptyList()
        val byId = LinkedHashMap<String, SteamWorkshop.Listing>()
        for (element in details) {
            val detail = element as? JsonObject ?: continue
            val id = SteamWorkshopSupport.stringOf(detail["publishedfileid"])
            if (id !in requested || SteamWorkshopSupport.invalidReason(detail) != null) continue
            val size = SteamWorkshopSupport.longOf(detail["file_size"])
            if (size <= 0 || size > SteamWorkshop.MAX_DOWNLOAD_BYTES) continue
            val tags = (detail["tags"] as? JsonArray)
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
                description = SteamWorkshopSupport.stringOf(detail["description"]).trim(),
                author = authors[SteamWorkshopSupport.stringOf(detail["creator"])].orEmpty(),
                updatedSeconds = SteamWorkshopSupport.longOf(detail["time_updated"]).coerceAtLeast(0),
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
