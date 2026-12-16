package dev.bunnyloader.mods

import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject

/**
 * Importação de resource pack da Steam Workshop colando ID/link.
 *
 * Usa o endpoint público GetPublishedFileDetails (POST sem chave de API).
 * Só itens do Terraria (consumer_app_id 105600), públicos e com file_url
 * HTTPS num host de CDN da Steam são baixados. Item que a Steam só entrega
 * pelo cliente/SteamPipe (file_url vazio) baixa pelo SteamPipe anônimo
 * (ver SteamPipe.kt), também sem login nem chave.
 */
internal object SteamWorkshop {
    const val TERRARIA_APP_ID = 105600L
    const val MAX_DOWNLOAD_BYTES = 512L shl 20

    private const val DETAILS_URL =
        "https://api.steampowered.com/ISteamRemoteStorage/GetPublishedFileDetails/v1/"
    private const val MAX_DETAILS_BYTES = 1L shl 20
    private const val MAX_BROWSE_BYTES = 2L shl 20
    private const val MAX_PREVIEW_BYTES = 2L shl 20
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val DOWNLOAD_DEADLINE_MS = 10 * 60 * 1000L
    private const val MAX_REDIRECTS = 5

    class SteamException(message: String) : IOException(message)

    data class Listing(
        val id: String,
        val title: String,
        val previewUrl: String,
        val fileSize: Long,
        val subscriptions: Long,
        val tags: List<String>,
    )

    data class Item(
        val id: String,
        val title: String,
        val fileUrl: String,
        val fileSize: Long,
        val fileName: String,
        /** Manifest do depot (hcontent_file); usado quando não há file_url. */
        val manifestId: Long = 0,
        /** Preview público; vira icon.png se o pack não trouxer ícone. */
        val previewUrl: String = "",
    )

    private val json = Json { ignoreUnknownKeys = true }

    /** Aceita ID puro, link steamcommunity.com ou steam://url/CommunityFilePage/<id>. */
    fun parseId(input: String): String {
        val text = input.trim()
        if (text.isEmpty()) {
            throw SteamException("cole o ID ou o link do item da Steam Workshop")
        }
        if (text.all { it.isDigit() }) return checkedId(text)
        val uri = runCatching { URI(text) }.getOrNull()
            ?: throw SteamException("isto não é um ID nem um link da Steam Workshop: \"$text\"")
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
            throw SteamException(
                "link não reconhecido: cole o ID do item ou o link " +
                    "steamcommunity.com/sharedfiles/filedetails/?id=...",
            )
        }
        return checkedId(id)
    }

    private fun checkedId(id: String): String {
        val normalized = id.trimStart('0')
        if (normalized.isEmpty() || normalized.length > 19) {
            throw SteamException("ID da Steam Workshop inválido: \"$id\"")
        }
        return normalized
    }

    /**
     * Oficina pública sem chave/login: a página pública de browse só fornece
     * IDs (HTML limitado e tratado como não confiável); título, preview,
     * tags e validade vêm depois, em lote, do GetPublishedFileDetails.
     * Mundos são filtrados pelas tags (música/som agora são suportados)
     * e a importação continua
     * resourcePackOnly, então código nunca entra por esta lista.
     */
    private val EXCLUDED_BROWSE_TAGS = listOf(
        "Adventure Worlds", "All Items Worlds", "Challenge Worlds",
        "Classic Worlds", "Corruption Worlds", "Crimson Worlds",
        "Expert Worlds", "Journey Worlds", "Large Worlds", "Master Worlds",
        "Medium Worlds", "Other Worlds", "Small Worlds",
    )

    fun browse(query: String, page: Int): List<Listing> {
        val safePage = page.coerceIn(1, 1000)
        val search = query.trim().take(80)
        val params = mutableListOf(
            "appid" to TERRARIA_APP_ID.toString(),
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
        // Mundos fora já no servidor: sem isso metade da página de
        // 30 era mundo e a lista parecia ter só um punhado de packs. O
        // filtro local por tags continua como segunda barreira.
        for (tag in EXCLUDED_BROWSE_TAGS) params += "excludedtags[]" to tag
        val url = "https://steamcommunity.com/workshop/browse/?" +
            params.joinToString("&") {
                URLEncoder.encode(it.first, "UTF-8") + "=" + URLEncoder.encode(it.second, "UTF-8")
            }
        val conn = connect(url)
        val html = try {
            conn.setRequestProperty("Accept", "text/html")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw SteamException("a Steam respondeu ${conn.responseCode} ao listar a Oficina")
            }
            conn.inputStream.use { readCapped(it, MAX_BROWSE_BYTES) }
                ?.decodeToString()
                ?: throw SteamException("a lista da Oficina veio grande demais")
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
            val id = runCatching { checkedId(match.groupValues[1]) }.getOrNull() ?: continue
            out += id
            if (out.size >= 30) break
        }
        return out.toList()
    }

    private fun fetchListings(ids: List<String>): List<Listing> {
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
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                throw SteamException("a Steam respondeu ${conn.responseCode} ao consultar a Oficina")
            }
            val bytes = conn.inputStream.use { readCapped(it, MAX_DETAILS_BYTES * 4) }
                ?: throw SteamException("a resposta da Steam veio grande demais")
            return parseListings(bytes.decodeToString(), ids.toSet())
        } finally {
            conn.disconnect()
        }
    }

    internal fun parseListings(text: String, requested: Set<String>): List<Listing> {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw SteamException("a Steam respondeu num formato que este app não lê")
        val response = root["response"] as? JsonObject ?: return emptyList()
        val details = response["publishedfiledetails"] as? kotlinx.serialization.json.JsonArray
            ?: return emptyList()
        val byId = LinkedHashMap<String, Listing>()
        for (element in details) {
            val detail = element as? JsonObject ?: continue
            val id = stringOf(detail["publishedfileid"])
            if (id !in requested || longOf(detail["result"]) != 1L) continue
            if (longOf(detail["consumer_app_id"]) != TERRARIA_APP_ID) continue
            if (longOf(detail["banned"]) == 1L) continue
            val visibility = detail["visibility"]?.let { longOf(it) }
            if (visibility != null && visibility != 0L) continue
            val size = longOf(detail["file_size"])
            if (size <= 0 || size > MAX_DOWNLOAD_BYTES) continue
            val tags = (detail["tags"] as? kotlinx.serialization.json.JsonArray)
                ?.mapNotNull { tag -> (tag as? JsonObject)?.let { stringOf(it["tag"]) } }
                ?.filter { it.isNotBlank() }?.take(12).orEmpty()
            if (tags.any { it.endsWith(" Worlds", ignoreCase = true) }) continue
            val preview = runCatching { checkedPreviewUrl(stringOf(detail["preview_url"])) }
                .getOrDefault("")
            byId[id] = Listing(
                id = id,
                title = stringOf(detail["title"]).take(120).ifBlank { "Steam Workshop $id" },
                previewUrl = preview,
                fileSize = size,
                subscriptions = longOf(detail["subscriptions"]).coerceAtLeast(0),
                tags = tags,
            )
        }
        return requested.mapNotNull { byId[it] }
    }

    internal fun checkedPreviewUrl(raw: String): String {
        if (raw.isBlank()) return ""
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
            ?: throw SteamException("preview inválido")
        val host = uri.host?.lowercase()
        val allowed = host != null && (
            host == "images.steamusercontent.com" ||
                host.endsWith(".steamusercontent.com") ||
                host == "steamstatic.com" || host.endsWith(".steamstatic.com")
            )
        if (!allowed || uri.userInfo != null ||
            (uri.port != -1 && uri.port != 80 && uri.port != 443)
        ) throw SteamException("preview fora da CDN da Steam")
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host${uri.rawPath.orEmpty()}$query"
    }

    /** Preview limitado; a UI decodifica reduzido e guarda só poucos. */
    fun downloadPreview(url: String): ByteArray? {
        val checked = runCatching { checkedPreviewUrl(url) }.getOrNull()
            ?.takeIf { it.isNotBlank() } ?: return null
        val conn = connect(checked)
        return try {
            conn.setRequestProperty("Accept", "image/*")
            if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
            conn.inputStream.use { readCapped(it, MAX_PREVIEW_BYTES) }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    fun fetchItem(id: String): Item {
        val body = "itemcount=1&publishedfileids%5B0%5D=" +
            URLEncoder.encode(id, "UTF-8")
        val conn = connect(DETAILS_URL)
        try {
            conn.requestMethod = "POST"
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
            conn.outputStream.use { it.write(body.encodeToByteArray()) }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                throw SteamException("a Steam respondeu $code ao consultar o item $id")
            }
            val bytes = conn.inputStream.use { readCapped(it, MAX_DETAILS_BYTES) }
                ?: throw SteamException("a resposta da Steam veio grande demais")
            return parseDetails(bytes.decodeToString(), id)
        } finally {
            conn.disconnect()
        }
    }

    fun parseDetails(text: String, requestedId: String): Item {
        val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            ?: throw SteamException("a Steam respondeu num formato que este app não lê")
        val response = root["response"] as? JsonObject
            ?: throw SteamException("a Steam não devolveu os detalhes do item $requestedId")
        if (longOf(response["result"]) != 1L) {
            throw SteamException("a Steam não encontrou o item $requestedId")
        }
        val detail = (response["publishedfiledetails"] as? kotlinx.serialization.json.JsonArray)
            ?.firstOrNull() as? JsonObject
            ?: throw SteamException("a Steam não devolveu os detalhes do item $requestedId")
        val id = stringOf(detail["publishedfileid"])
        if (id != requestedId) {
            throw SteamException("a Steam devolveu outro item ($id) em vez do $requestedId")
        }
        if (longOf(detail["result"]) != 1L) {
            throw SteamException("item $id não encontrado ou privado na Steam Workshop")
        }
        val appId = longOf(detail["consumer_app_id"])
        if (appId != TERRARIA_APP_ID) {
            throw SteamException(
                "este item não é do Terraria (app $appId); só resource packs do Terraria entram",
            )
        }
        if (longOf(detail["banned"]) == 1L) {
            throw SteamException("este item foi banido na Steam Workshop")
        }
        val visibility = detail["visibility"]?.let { longOf(it) }
        if (visibility != null && visibility != 0L) {
            throw SteamException("este item não é público na Steam Workshop")
        }
        val fileUrl = stringOf(detail["file_url"])
        val manifestId = unsignedLongOf(detail["hcontent_file"])
        if (fileUrl.isBlank() && manifestId == 0L) {
            throw SteamException(
                "a Steam não entregou download deste item: baixe o .zip do pack " +
                    "e use Importar pacote.",
            )
        }
        val fileSize = longOf(detail["file_size"])
        if (fileSize <= 0) {
            throw SteamException("a Steam não informou o tamanho do arquivo deste item")
        }
        if (fileSize > MAX_DOWNLOAD_BYTES) {
            throw SteamException(
                "o pack tem ${fileSize / (1024 * 1024)} MB, acima do limite de " +
                    "${MAX_DOWNLOAD_BYTES / (1024 * 1024)} MB",
            )
        }
        return Item(
            id = id,
            title = stringOf(detail["title"]).ifBlank { "Steam Workshop $id" },
            fileUrl = if (fileUrl.isBlank()) "" else checkedFileUrl(fileUrl),
            manifestId = manifestId,
            fileSize = fileSize,
            fileName = stringOf(detail["filename"]),
            previewUrl = runCatching {
                checkedPreviewUrl(stringOf(detail["preview_url"]))
            }.getOrDefault(""),
        )
    }

    /**
     * Só HTTPS em host de CDN da Steam. A Steam às vezes devolve http:// no
     * mesmo host; nesse caso o esquema sobe para https sem trocar o host.
     */
    fun checkedFileUrl(raw: String): String {
        val uri = runCatching { URI(raw.trim()) }.getOrNull()
            ?: throw SteamException("a Steam devolveu um endereço de download inválido")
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
            throw SteamException("endereço de download fora da CDN da Steam recusado: $host")
        }
        // Caminho/query crus: URL assinada da CDN não pode ser recodificada.
        val query = uri.rawQuery?.let { "?$it" }.orEmpty()
        return "https://$host${uri.rawPath.orEmpty()}$query"
    }

    /** Baixa para [dest] conferindo tamanho exato e assinatura de zip. */
    fun download(item: Item, dest: File, onProgress: (Float) -> Unit = {}) {
        if (item.fileUrl.isBlank()) {
            // Sem file_url: SteamPipe anônimo monta o mesmo .zip do pack.
            SteamPipe.downloadWorkshopZip(
                TERRARIA_APP_ID, item.manifestId, item.fileSize, dest, onProgress,
            )
            return
        }
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        part.delete()
        try {
            var url = item.fileUrl
            var redirects = 0
            while (true) {
                val conn = connect(url)
                try {
                    val code = conn.responseCode
                    if (code in 301..308) {
                        val location = conn.getHeaderField("Location")
                            ?: throw SteamException("a CDN da Steam redirecionou sem destino")
                        if (++redirects > MAX_REDIRECTS) {
                            throw SteamException("a CDN da Steam redirecionou vezes demais")
                        }
                        url = checkedFileUrl(URL(URL(url), location).toString())
                        continue
                    }
                    if (code != HttpURLConnection.HTTP_OK) {
                        throw SteamException("a CDN da Steam respondeu $code ao baixar o pack")
                    }
                    val declared = conn.contentLengthLong
                    if (declared > 0 && declared != item.fileSize) {
                        throw SteamException(
                            "o tamanho do download ($declared) não confere com o da Steam (${item.fileSize})",
                        )
                    }
                    val deadline = System.currentTimeMillis() + DOWNLOAD_DEADLINE_MS
                    var total = 0L
                    val head = ByteArray(4)
                    var headRead = 0
                    conn.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (System.currentTimeMillis() > deadline) {
                                    throw SteamException("o download demorou demais e foi cancelado")
                                }
                                val n = input.read(buffer)
                                if (n < 0) break
                                if (headRead < head.size) {
                                    val take = minOf(head.size - headRead, n)
                                    buffer.copyInto(head, headRead, 0, take)
                                    headRead += take
                                }
                                total += n
                                if (total > item.fileSize || total > MAX_DOWNLOAD_BYTES) {
                                    throw SteamException("o download veio maior do que a Steam informou")
                                }
                                out.write(buffer, 0, n)
                                onProgress(total.toFloat() / item.fileSize)
                            }
                        }
                    }
                    if (total != item.fileSize) {
                        throw SteamException(
                            "o download terminou incompleto ($total de ${item.fileSize} bytes)",
                        )
                    }
                    if (headRead < 4 || head[0] != 'P'.code.toByte() ||
                        head[1] != 'K'.code.toByte() || head[2] != 3.toByte() ||
                        head[3] != 4.toByte()
                    ) {
                        throw SteamException("o arquivo baixado da Steam não é um .zip de resource pack")
                    }
                } finally {
                    conn.disconnect()
                }
                break
            }
            dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }

    private fun connect(url: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.instanceFollowRedirects = false
        conn.setRequestProperty("User-Agent", "BunnyLoader")
        conn.setRequestProperty("Accept", "application/json")
        return conn
    }

    private fun readCapped(input: java.io.InputStream, limit: Long): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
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

    private fun stringOf(element: JsonElement?): String =
        (element as? JsonPrimitive)?.contentOrNull.orEmpty()

    private fun longOf(element: JsonElement?): Long =
        stringOf(element).toLongOrNull() ?: -1L

    /** hcontent_file é uint64; guarda os bits num Long (pode ficar negativo). */
    private fun unsignedLongOf(element: JsonElement?): Long =
        stringOf(element).toULongOrNull()?.toLong() ?: 0L
}
