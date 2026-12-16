package dev.bunnyloader.mods

import com.qyntrax.unzstd.ZstdDecompressor
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.Socket
import java.net.URI
import java.net.URL
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.zip.CRC32
import java.util.zip.GZIPInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import javax.net.ssl.SSLSocketFactory
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.tukaani.xz.LZMAInputStream

/**
 * Download de item da Steam Workshop via SteamPipe, sem login nem chave.
 *
 * Item público de resource pack nem sempre tem file_url: a Steam entrega o
 * conteúdo como depot (depot = app do jogo, manifest = hcontent_file). O
 * caminho público/anônimo é o mesmo do cliente Steam:
 *  1. login anônimo num CM (WebSocket wss, protobuf);
 *  2. chave de decriptação do depot + código de requisição do manifest;
 *  3. manifest e chunks da CDN Steam (HTTPS), chunk = AES-256 + zstd/LZMA/zip;
 *  4. monta um .zip com os arquivos do pack para o importador normal.
 *
 * Só baixa o conteúdo público do item que o usuário colou; nada do jogo.
 * Toda falha vira erro nomeado, nunca crash.
 */
internal object SteamPipe {
    private const val CM_LIST_URL =
        "https://api.steampowered.com/ISteamDirectory/GetCMListForConnect/v1/?cmtype=websockets"
    private const val CDN_LIST_URL =
        "https://api.steampowered.com/IContentServerDirectoryService/GetServersForSteamPipe/v1/"
    private const val MAX_JSON_BYTES = 1L shl 20
    private const val MAX_MANIFEST_BYTES = 64L shl 20
    private const val MAX_CHUNK_COMPRESSED = 4L shl 20
    private const val MAX_CHUNKS = 100_000
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val CM_DEADLINE_MS = 90_000L
    private const val DOWNLOAD_DEADLINE_MS = 15 * 60 * 1000L

    // EMsg usados (enums_clientserver.proto).
    private const val EMSG_MULTI = 1
    private const val EMSG_SERVICE_METHOD_RESPONSE = 147
    private const val EMSG_SERVICE_METHOD_CALL = 151
    private const val EMSG_HEARTBEAT = 703
    private const val EMSG_LOGON_RESPONSE = 751
    private const val EMSG_GET_DEPOT_KEY = 5438
    private const val EMSG_GET_DEPOT_KEY_RESPONSE = 5439
    private const val EMSG_LOGON = 5514
    private const val EMSG_HELLO = 9805
    private const val PROTO_MASK = 0x80000000.toInt()
    private const val PROTOCOL_VERSION = 65580
    private const val ANON_STEAM_ID = (1L shl 56) or (10L shl 52) // Public + AnonUser

    /** Só para teste local (túnel); no aparelho é sempre TLS direto. */
    internal var socketFactory: (String, Int) -> Socket = { host, port ->
        val socket = SSLSocketFactory.getDefault().createSocket(host, port)
        socket.soTimeout = 5_000
        socket
    }

    private fun fail(message: String): Nothing =
        throw SteamWorkshop.SteamException(message)

    /**
     * Manifest e código são uint64 da Steam: metade dos códigos passa de
     * 2^63 e, como Long com sinal, viraria número negativo na URL (a CDN
     * responde 404 para todos os hosts). Sempre formatar sem sinal.
     */
    internal fun unsigned(value: Long): String = java.lang.Long.toUnsignedString(value)

    /**
     * Baixa o item [manifestId] do depot [appId] e escreve um .zip em [dest]
     * com os arquivos do pack (pack.json na raiz, como no zip da Workshop).
     */
    fun downloadWorkshopZip(
        appId: Long,
        manifestId: Long,
        expectedSize: Long,
        dest: File,
        onProgress: (Float) -> Unit = {},
    ) {
        if (manifestId == 0L) fail("a Steam não informou o manifest deste item")
        // Hosts antes do código: ele expira rápido e não pode envelhecer
        // enquanto a lista da CDN é consultada.
        var hosts = cdnHosts()
        val session = CmSession.open()
        val depotKey: ByteArray
        var manifest: Manifest
        try {
            depotKey = session.depotKey(appId)
            var code = session.manifestRequestCode(appId, manifestId)
            log("manifest: tentando ${hosts.size} hosts da CDN")
            try {
                manifest = fetchManifest(hosts, appId, manifestId, code, depotKey)
            } catch (first: Exception) {
                // Código expirado/recusado ou hosts ruins: renova código e
                // lista de hosts uma vez, na mesma sessão anônima.
                log("manifest: primeira rodada falhou (${first.message}); renovando código e hosts")
                hosts = cdnHosts()
                code = session.manifestRequestCode(appId, manifestId)
                manifest = fetchManifest(hosts, appId, manifestId, code, depotKey)
            }
        } finally {
            session.close()
        }
        log("manifest: ok (${manifest.files.size} arquivos)")
        if (manifest.depotId != appId || manifest.gid != manifestId) {
            fail("o manifest baixado da Steam não confere com o item pedido")
        }
        if (manifest.totalOriginal <= 0 ||
            manifest.totalOriginal > SteamWorkshop.MAX_DOWNLOAD_BYTES
        ) {
            fail("o pack tem tamanho fora do limite aceito")
        }
        if (expectedSize > 0 && manifest.totalOriginal != expectedSize) {
            fail("o tamanho do pack no manifest não confere com o da Steam")
        }
        val chunks = manifest.files.flatMap { it.chunks }
            .distinctBy { it.shaHex }
        if (chunks.size > MAX_CHUNKS) fail("o pack tem chunks demais")
        val totalCompressed = chunks.sumOf { it.compressedSize }.coerceAtLeast(1)

        dest.parentFile?.mkdirs()
        val workDir = File(dest.path + ".steampipe")
        workDir.deleteRecursively()
        workDir.mkdirs()
        try {
            val deadline = System.currentTimeMillis() + DOWNLOAD_DEADLINE_MS
            var downloaded = 0L
            for (chunk in chunks) {
                if (System.currentTimeMillis() > deadline) {
                    fail("o download demorou demais e foi cancelado")
                }
                val plain = downloadChunk(hosts, appId, chunk, depotKey)
                File(workDir, chunk.shaHex).writeBytes(plain)
                downloaded += chunk.compressedSize
                onProgress((downloaded.toFloat() / totalCompressed).coerceIn(0f, 1f))
            }
            val part = File(dest.path + ".part")
            part.delete()
            try {
                ZipOutputStream(part.outputStream().buffered()).use { zip ->
                    for (file in manifest.files) {
                        if (file.isDirectory) continue
                        val name = checkedEntryName(file.name)
                        zip.putNextEntry(ZipEntry(name))
                        var written = 0L
                        val digest = MessageDigest.getInstance("SHA-1")
                        for (chunk in file.chunks.sortedBy { it.offset }) {
                            val bytes = File(workDir, chunk.shaHex).readBytes()
                            zip.write(bytes)
                            digest.update(bytes)
                            written += bytes.size
                        }
                        zip.closeEntry()
                        if (written != file.size) {
                            fail("arquivo do pack veio incompleto: $name")
                        }
                        if (file.shaContent.isNotEmpty() &&
                            !digest.digest().contentEquals(file.shaContent) &&
                            file.shaContent.any { it != 0.toByte() }
                        ) {
                            fail("arquivo do pack não confere com o manifest: $name")
                        }
                    }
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
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun checkedEntryName(raw: String): String {
        val name = raw.replace('\\', '/').trimStart('/')
        if (name.isEmpty() || name.contains("..") ||
            name.split('/').any { it.isEmpty() || it == "." }
        ) {
            fail("o pack tem um caminho de arquivo recusado: $raw")
        }
        return name
    }

    // ---- CDN ----

    private fun cdnHosts(): List<String> {
        val text = httpGet(CDN_LIST_URL, MAX_JSON_BYTES)
            ?: fail("a Steam não devolveu a lista de servidores de download")
        val root = runCatching {
            Json.parseToJsonElement(text.decodeToString()) as? JsonObject
        }.getOrNull() ?: fail("a Steam respondeu num formato que este app não lê")
        val servers = (root["response"] as? JsonObject)?.get("servers") as? JsonArray
            ?: fail("a Steam não devolveu a lista de servidores de download")
        val hosts = servers.mapNotNull { entry ->
            val obj = entry as? JsonObject ?: return@mapNotNull null
            val host = (obj["host"] as? JsonPrimitive)?.contentOrNull?.lowercase()
                ?.takeIf { isSteamCdnHost(it) } ?: return@mapNotNull null
            val load = (obj["weighted_load"] as? JsonPrimitive)?.contentOrNull
                ?.toIntOrNull() ?: Int.MAX_VALUE
            host to load
        }.distinctBy { it.first }.sortedBy { it.second }.map { it.first }.take(12)
        if (hosts.isEmpty()) fail("nenhum servidor de download da Steam disponível")
        return hosts
    }

    internal fun isSteamCdnHost(host: String): Boolean =
        host == "steamcontent.com" || host.endsWith(".steamcontent.com") ||
            host == "steamstatic.com" || host.endsWith(".steamstatic.com") ||
            host == "steamusercontent.com" || host.endsWith(".steamusercontent.com")

    private data class HttpResult(val status: Int, val bytes: ByteArray?)

    private fun httpGet(url: String, cap: Long): ByteArray? = httpGetResult(url, cap).bytes

    private fun httpGetResult(url: String, cap: Long): HttpResult {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.setRequestProperty("User-Agent", "BunnyLoader")
            val status = conn.responseCode
            if (status != HttpURLConnection.HTTP_OK) return HttpResult(status, null)
            return HttpResult(status, conn.inputStream.use { readCapped(it, cap) })
        } finally {
            conn.disconnect()
        }
    }

    private fun log(message: String) {
        runCatching { android.util.Log.i("BunnyLoader", "steampipe: $message") }
    }

    private fun readCapped(input: InputStream, cap: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > cap) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun fetchManifest(
        hosts: List<String>,
        appId: Long,
        manifestId: Long,
        code: Long,
        depotKey: ByteArray,
    ): Manifest {
        val failures = mutableListOf<String>()
        for ((index, host) in hosts.withIndex()) {
            try {
                val result = httpGetResult(
                    "https://$host/depot/$appId/manifest/${unsigned(manifestId)}/5/${unsigned(code)}",
                    MAX_MANIFEST_BYTES,
                )
                if (result.bytes == null) {
                    failures += "$host HTTP ${result.status}"
                    log("manifest: host ${index + 1}/${hosts.size} $host HTTP ${result.status}")
                    continue
                }
                log("manifest: baixado de $host (${result.bytes.size} bytes)")
                return parseManifestZip(result.bytes, depotKey)
            } catch (e: Exception) {
                failures += "$host ${e.javaClass.simpleName}: ${e.message}"
                log("manifest: host ${index + 1}/${hosts.size} $host falhou: ${e.message}")
            }
        }
        fail("não consegui baixar o manifest do pack da CDN da Steam" +
            failures.take(3).joinToString(prefix = " (", postfix = ")"))
    }

    internal fun parseManifestZip(bytes: ByteArray, depotKey: ByteArray? = null): Manifest {
        // A CDN entrega um zip com um único .manifest dentro.
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val data = readCapped(zip, MAX_MANIFEST_BYTES)
                        ?: fail("o manifest do pack veio grande demais")
                    return parseManifest(data, depotKey)
                }
                entry = zip.nextEntry
            }
        }
        fail("o manifest baixado da Steam veio vazio")
    }

    private fun downloadChunk(
        hosts: List<String>,
        appId: Long,
        chunk: Chunk,
        depotKey: ByteArray,
    ): ByteArray {
        if (chunk.compressedSize <= 0 || chunk.compressedSize > MAX_CHUNK_COMPRESSED ||
            chunk.originalSize < 0 || chunk.originalSize > MAX_CHUNK_COMPRESSED
        ) {
            fail("o pack tem um chunk de tamanho recusado")
        }
        var lastError: Exception? = null
        // Duas passadas: a segunda em ordem inversa pega host que só
        // falhou transitório na primeira.
        for (host in hosts + hosts.reversed()) {
            try {
                val result = httpGetResult(
                    "https://$host/depot/$appId/chunk/${chunk.shaHex}",
                    MAX_CHUNK_COMPRESSED,
                )
                val encrypted = result.bytes
                if (encrypted == null) {
                    lastError = SteamWorkshop.SteamException("$host HTTP ${result.status}")
                    log("chunk ${chunk.shaHex.take(8)}: $host HTTP ${result.status}")
                    continue
                }
                if (encrypted.size.toLong() != chunk.compressedSize) {
                    fail("chunk do pack veio com tamanho diferente do manifest")
                }
                val plain = decryptChunk(encrypted, depotKey)
                val data = decompressChunk(plain, chunk.originalSize.toInt())
                if (data.size.toLong() != chunk.originalSize) {
                    fail("chunk do pack veio incompleto")
                }
                val sha = MessageDigest.getInstance("SHA-1").digest(data)
                if (!sha.contentEquals(chunk.sha)) {
                    fail("chunk do pack não confere com o manifest")
                }
                return data
            } catch (e: Exception) {
                lastError = e
            }
        }
        fail("não consegui baixar um pedaço do pack da CDN da Steam" +
            (lastError?.message?.let { " ($it)" } ?: ""))
    }

    internal fun decryptChunk(encrypted: ByteArray, depotKey: ByteArray): ByteArray {
        if (encrypted.size < 32 || encrypted.size % 16 != 0) {
            fail("chunk do pack veio num formato que este app não lê")
        }
        val key = SecretKeySpec(depotKey, "AES")
        val iv = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key)
        }.doFinal(encrypted, 0, 16)
        return Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.DECRYPT_MODE, key, IvParameterSpec(iv))
        }.doFinal(encrypted, 16, encrypted.size - 16)
    }

    /** VSZ (zstd), VZ (LZMA), PK (zip) ou dado cru já no tamanho final. */
    internal fun decompressChunk(plain: ByteArray, expectedSize: Int): ByteArray {
        fun magic(vararg bytes: Int): Boolean =
            plain.size >= bytes.size && bytes.indices.all { plain[it] == bytes[it].toByte() }
        return when {
            magic('V'.code, 'S'.code, 'Z'.code) -> {
                // Header 8 ("VSZ"+"a"+crc), frame zstd, footer 15 (crc+size64+"zsv").
                if (plain.size < 8 + 15 || plain[3] != 'a'.code.toByte() ||
                    plain[plain.size - 3] != 'z'.code.toByte() ||
                    plain[plain.size - 2] != 's'.code.toByte() ||
                    plain[plain.size - 1] != 'v'.code.toByte()
                ) fail("chunk zstd do pack veio num formato que este app não lê")
                val out = ByteArray(expectedSize)
                val frameLength = plain.size - 8 - 15
                val n = try {
                    ZstdDecompressor().decompress(plain, 8, frameLength, out, 0, out.size)
                } catch (e: Exception) {
                    fail("chunk zstd do pack não descomprimiu (${e.message})")
                }
                if (n != expectedSize) fail("chunk do pack veio incompleto")
                checkCrc(out, plain, plain.size - 15)
                out
            }
            magic('V'.code, 'Z'.code) -> {
                // Header 7 ("VZ"+"a"+crc), props LZMA 5, stream, footer 10 (crc+size32+"zv").
                if (plain.size < 7 + 5 + 10 || plain[2] != 'a'.code.toByte() ||
                    plain[plain.size - 2] != 'z'.code.toByte() ||
                    plain[plain.size - 1] != 'v'.code.toByte()
                ) fail("chunk LZMA do pack veio num formato que este app não lê")
                val props = plain[7]
                val dictSize = int32Le(plain, 8)
                val stream = ByteArrayInputStream(plain, 12, plain.size - 12 - 10)
                val out = try {
                    LZMAInputStream(stream, expectedSize.toLong(), props, dictSize)
                        .use { readCapped(it, expectedSize.toLong()) }
                } catch (e: Exception) {
                    fail("chunk LZMA do pack não descomprimiu (${e.message})")
                } ?: fail("chunk do pack veio maior que o manifest")
                if (out.size != expectedSize) fail("chunk do pack veio incompleto")
                checkCrc(out, plain, plain.size - 10)
                out
            }
            magic('P'.code, 'K'.code) -> {
                ZipInputStream(ByteArrayInputStream(plain)).use { zip ->
                    if (zip.nextEntry == null) fail("chunk zip do pack veio vazio")
                    readCapped(zip, expectedSize.toLong())
                        ?: fail("chunk do pack veio maior que o manifest")
                }
            }
            plain.size == expectedSize -> plain
            else -> fail("chunk do pack veio num formato que este app não lê")
        }
    }

    private fun checkCrc(data: ByteArray, plain: ByteArray, crcOffset: Int) {
        val expected = int32Le(plain, crcOffset).toLong() and 0xFFFFFFFFL
        val crc = CRC32().apply { update(data) }.value
        if (crc != expected) fail("chunk do pack não confere com o CRC do manifest")
    }

    private fun int32Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)

    // ---- Manifest (protobuf) ----

    internal class Chunk(
        val sha: ByteArray,
        val offset: Long,
        val originalSize: Long,
        val compressedSize: Long,
    ) {
        val shaHex: String get() = sha.joinToString("") { "%02x".format(it) }
    }

    internal class ManifestFile(
        val name: String,
        val size: Long,
        val flags: Long,
        val shaContent: ByteArray,
        val chunks: List<Chunk>,
    ) {
        val isDirectory: Boolean get() = flags and 64L != 0L
    }

    internal class Manifest(
        val depotId: Long,
        val gid: Long,
        val totalOriginal: Long,
        val files: List<ManifestFile>,
    )

    internal fun parseManifest(data: ByteArray, depotKey: ByteArray? = null): Manifest {
        var payload: ByteArray? = null
        var metadata: ByteArray? = null
        var offset = 0
        while (offset + 8 <= data.size) {
            val magic = int32Le(data, offset)
            val length = int32Le(data, offset + 4)
            offset += 8
            if (magic == 0x32C415AB) break
            if (length < 0 || offset + length > data.size) {
                fail("o manifest do pack veio cortado")
            }
            val section = data.copyOfRange(offset, offset + length)
            when (magic) {
                0x71F617D0 -> payload = section
                0x1F4812BE -> metadata = section
            }
            offset += length
        }
        val payloadBytes = payload ?: fail("o manifest do pack veio sem conteúdo")
        val meta = metadata?.let { Proto.parse(it) } ?: emptyList()
        val filenamesEncrypted = Proto.long(meta, 4) == 1L
        val files = Proto.all(payloadBytes).filter { it.first == 1 }.map { (_, raw) ->
            val fields = Proto.parse(raw as ByteArray)
            var name = Proto.string(fields, 1)
            if (filenamesEncrypted) name = decryptFilename(name, depotKey)
            val chunks = fields.filter { it.first == 6 }.map { (_, chunkRaw) ->
                val chunk = Proto.parse(chunkRaw as ByteArray)
                Chunk(
                    sha = Proto.bytes(chunk, 1),
                    offset = Proto.long(chunk, 3),
                    originalSize = Proto.long(chunk, 4),
                    compressedSize = Proto.long(chunk, 5),
                )
            }
            ManifestFile(
                name = name,
                size = Proto.long(fields, 2),
                flags = Proto.long(fields, 3),
                shaContent = Proto.bytes(fields, 5),
                chunks = chunks,
            )
        }
        return Manifest(
            depotId = Proto.long(meta, 1),
            gid = Proto.long(meta, 2),
            totalOriginal = Proto.long(meta, 5),
            files = files,
        )
    }

    private fun decryptFilename(name: String, depotKey: ByteArray?): String {
        if (depotKey == null) fail("o manifest do pack tem nomes criptografados")
        val encrypted = try {
            Base64.getMimeDecoder().decode(name)
        } catch (e: Exception) {
            fail("o manifest do pack tem um nome de arquivo ilegível")
        }
        // Mesmo esquema do chunk: IV criptografado em ECB + corpo em CBC.
        val plain = decryptChunk(encrypted, depotKey)
        val end = plain.indexOf(0).let { if (it < 0) plain.size else it }
        return String(plain, 0, end, Charsets.UTF_8)
    }

    // ---- Sessão CM anônima ----

    private class CmSession private constructor(private val ws: WsClient) {
        private var steamId = ANON_STEAM_ID
        private var sessionId = 0
        private var nextJob = SecureRandom().nextInt(1_000_000).toLong() + 1_000

        companion object {
            fun open(): CmSession {
                val text = httpGetText(CM_LIST_URL)
                    ?: fail("a Steam não devolveu a lista de servidores de conexão")
                val root = runCatching { Json.parseToJsonElement(text) as? JsonObject }
                    .getOrNull() ?: fail("a Steam respondeu num formato que este app não lê")
                val endpoints = ((root["response"] as? JsonObject)
                    ?.get("serverlist") as? JsonArray)
                    ?.mapNotNull { entry ->
                        ((entry as? JsonObject)?.get("endpoint") as? JsonPrimitive)
                            ?.contentOrNull
                    }?.filter { endpoint ->
                        val host = endpoint.substringBeforeLast(':').lowercase()
                        host == "steamserver.net" || host.endsWith(".steamserver.net")
                    }?.take(6)
                    ?: fail("a Steam não devolveu a lista de servidores de conexão")
                var lastError: Exception? = null
                for (endpoint in endpoints) {
                    try {
                        val host = endpoint.substringBeforeLast(':')
                        val port = endpoint.substringAfterLast(':').toInt()
                        val session = CmSession(WsClient(host, port))
                        session.logonAnonymous()
                        return session
                    } catch (e: Exception) {
                        lastError = e
                    }
                }
                fail("não consegui conectar na Steam para baixar o pack" +
                    (lastError?.message?.let { " ($it)" } ?: ""))
            }

            private fun httpGetText(url: String): String? {
                val conn = URL(url).openConnection() as HttpURLConnection
                try {
                    conn.connectTimeout = CONNECT_TIMEOUT_MS
                    conn.readTimeout = READ_TIMEOUT_MS
                    conn.setRequestProperty("User-Agent", "BunnyLoader")
                    if (conn.responseCode != HttpURLConnection.HTTP_OK) return null
                    return conn.inputStream.use { readCapped(it, MAX_JSON_BYTES) }
                        ?.decodeToString()
                } finally {
                    conn.disconnect()
                }
            }
        }

        fun close() = ws.close()

        private fun logonAnonymous() {
            send(EMSG_HELLO, Proto.writer().varint(1, PROTOCOL_VERSION.toLong()).build())
            val body = Proto.writer()
                .varint(1, PROTOCOL_VERSION.toLong())
                .string(6, "english")
                .varint(7, 20) // client_os_type Android
                .build()
            send(EMSG_LOGON, body)
            val (_, header, response) = waitFor(EMSG_LOGON_RESPONSE, jobTarget = null)
            val fields = Proto.parse(response)
            val result = Proto.long(fields, 1)
            if (result != 1L) {
                fail("a Steam recusou a conexão anônima para baixar o pack (erro $result)")
            }
            steamId = Proto.fixed64(header, 1).takeIf { it != 0L } ?: steamId
            sessionId = Proto.long(header, 2).toInt()
        }

        fun depotKey(appId: Long): ByteArray {
            val job = ++nextJob
            val body = Proto.writer().varint(1, appId).varint(2, appId).build()
            send(EMSG_GET_DEPOT_KEY, body, jobSource = job)
            val (_, _, response) = waitFor(EMSG_GET_DEPOT_KEY_RESPONSE, job)
            val fields = Proto.parse(response)
            if (Proto.long(fields, 1) != 1L) {
                fail("a Steam não entregou a chave para baixar este pack")
            }
            val key = Proto.bytes(fields, 3)
            if (key.size != 32) fail("a Steam entregou uma chave inválida para este pack")
            return key
        }

        fun manifestRequestCode(appId: Long, manifestId: Long): Long {
            val job = ++nextJob
            val body = Proto.writer()
                .varint(1, appId)
                .varint(2, appId)
                .varint(3, manifestId)
                .build()
            send(
                EMSG_SERVICE_METHOD_CALL, body, jobSource = job,
                targetJobName = "ContentServerDirectory.GetManifestRequestCode#1",
            )
            val (_, header, response) = waitFor(EMSG_SERVICE_METHOD_RESPONSE, job)
            val result = Proto.long(header, 13)
            if (result != 0L && result != 1L) {
                fail("a Steam recusou o download deste pack (erro $result)")
            }
            val code = Proto.long(Proto.parse(response), 1)
            if (code == 0L) fail("a Steam não autorizou o download deste pack")
            return code
        }

        private fun send(
            emsg: Int,
            body: ByteArray,
            jobSource: Long? = null,
            targetJobName: String? = null,
        ) {
            val header = Proto.writer()
                .fixed64(1, steamId)
                .varint(2, sessionId.toLong())
            if (jobSource != null) header.fixed64(10, jobSource)
            if (targetJobName != null) header.string(12, targetJobName)
            val headerBytes = header.build()
            val packet = ByteArrayOutputStream()
            packet.writeInt32Le(emsg or PROTO_MASK)
            packet.writeInt32Le(headerBytes.size)
            packet.write(headerBytes)
            packet.write(body)
            ws.send(packet.toByteArray())
        }

        private fun waitFor(
            wantEmsg: Int,
            jobTarget: Long?,
        ): Triple<Int, List<Pair<Int, Any>>, ByteArray> {
            val deadline = System.currentTimeMillis() + CM_DEADLINE_MS
            while (System.currentTimeMillis() < deadline) {
                val packet = try {
                    ws.recv()
                } catch (e: java.net.SocketTimeoutException) {
                    // Heartbeat mantém a sessão viva enquanto espera.
                    send(EMSG_HEARTBEAT, ByteArray(0))
                    continue
                }
                for ((emsg, header, body) in unpack(packet)) {
                    if (emsg != wantEmsg) continue
                    if (jobTarget != null &&
                        Proto.fixed64(header, 11) != jobTarget
                    ) continue
                    return Triple(emsg, header, body)
                }
            }
            fail("a Steam demorou demais para responder o download do pack")
        }

        private fun unpack(
            packet: ByteArray,
        ): List<Triple<Int, List<Pair<Int, Any>>, ByteArray>> {
            if (packet.size < 8) return emptyList()
            val emsg = int32Le(packet, 0) and PROTO_MASK.inv()
            val headerLength = int32Le(packet, 4)
            if (headerLength < 0 || 8 + headerLength > packet.size) return emptyList()
            val header = Proto.parse(packet.copyOfRange(8, 8 + headerLength))
            val body = packet.copyOfRange(8 + headerLength, packet.size)
            if (emsg != EMSG_MULTI) return listOf(Triple(emsg, header, body))
            // CMsgMulti: mensagens empacotadas, às vezes gzip.
            val fields = Proto.parse(body)
            var inner = Proto.bytes(fields, 2)
            if (Proto.long(fields, 1) > 0) {
                inner = GZIPInputStream(ByteArrayInputStream(inner)).use {
                    readCapped(it, 16L shl 20) ?: fail("resposta da Steam grande demais")
                }
            }
            val out = mutableListOf<Triple<Int, List<Pair<Int, Any>>, ByteArray>>()
            var offset = 0
            while (offset + 4 <= inner.size) {
                val length = int32Le(inner, offset)
                offset += 4
                if (length < 0 || offset + length > inner.size) break
                out += unpack(inner.copyOfRange(offset, offset + length))
                offset += length
            }
            return out
        }
    }

    private fun ByteArrayOutputStream.writeInt32Le(value: Int) {
        write(value and 0xFF)
        write((value shr 8) and 0xFF)
        write((value shr 16) and 0xFF)
        write((value shr 24) and 0xFF)
    }

    /** WebSocket cliente mínimo (wss) sobre SSLSocket. */
    private class WsClient(host: String, port: Int) {
        private val socket = socketFactory(host, port)
        private val input = socket.getInputStream()
        private val output = socket.getOutputStream()
        private var buffered = ByteArray(0)
        private val random = SecureRandom()

        init {
            val key = Base64.getEncoder().encodeToString(ByteArray(16).also {
                random.nextBytes(it)
            })
            val request = "GET /cmsocket/ HTTP/1.1\r\n" +
                "Host: $host:$port\r\n" +
                "Upgrade: websocket\r\n" +
                "Connection: Upgrade\r\n" +
                "Sec-WebSocket-Key: $key\r\n" +
                "Sec-WebSocket-Version: 13\r\n" +
                "User-Agent: Valve/Steam HTTP Client 1.0\r\n\r\n"
            output.write(request.encodeToByteArray())
            output.flush()
            val head = readUntilHeaderEnd()
            if (!head.startsWith("HTTP/1.1 101")) {
                close()
                fail("a Steam recusou a conexão para baixar o pack")
            }
        }

        private fun readUntilHeaderEnd(): String {
            val data = ByteArrayOutputStream()
            val marker = "\r\n\r\n".encodeToByteArray()
            var matched = 0
            while (data.size() < 16 * 1024) {
                val b = input.read()
                if (b < 0) break
                data.write(b)
                matched = if (b.toByte() == marker[matched]) matched + 1 else 0
                if (matched == marker.size) {
                    return data.toByteArray().decodeToString()
                }
            }
            fail("a Steam recusou a conexão para baixar o pack")
        }

        fun send(payload: ByteArray) {
            val mask = ByteArray(4).also { random.nextBytes(it) }
            val out = ByteArrayOutputStream()
            out.write(0x82) // FIN + binary
            when {
                payload.size < 126 -> out.write(0x80 or payload.size)
                payload.size < 65_536 -> {
                    out.write(0x80 or 126)
                    out.write((payload.size shr 8) and 0xFF)
                    out.write(payload.size and 0xFF)
                }
                else -> {
                    out.write(0x80 or 127)
                    for (shift in 56 downTo 0 step 8) {
                        out.write(((payload.size.toLong() shr shift) and 0xFF).toInt())
                    }
                }
            }
            out.write(mask)
            for (i in payload.indices) {
                out.write(payload[i].toInt() xor mask[i % 4].toInt())
            }
            output.write(out.toByteArray())
            output.flush()
        }

        fun recv(): ByteArray {
            val message = ByteArrayOutputStream()
            while (true) {
                val first = readExact(2)
                val fin = first[0].toInt() and 0x80 != 0
                val opcode = first[0].toInt() and 0x0F
                val masked = first[1].toInt() and 0x80 != 0
                var length = (first[1].toInt() and 0x7F).toLong()
                if (length == 126L) {
                    val ext = readExact(2)
                    length = ((ext[0].toInt() and 0xFF) shl 8 or
                        (ext[1].toInt() and 0xFF)).toLong()
                } else if (length == 127L) {
                    length = 0
                    for (b in readExact(8)) {
                        length = (length shl 8) or (b.toInt() and 0xFF).toLong()
                    }
                }
                if (length < 0 || length > (16L shl 20)) {
                    fail("resposta da Steam grande demais")
                }
                val mask = if (masked) readExact(4) else null
                val data = readExact(length.toInt())
                if (mask != null) {
                    for (i in data.indices) {
                        data[i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
                    }
                }
                when (opcode) {
                    8 -> fail("a Steam fechou a conexão durante o download do pack")
                    9 -> sendPong(data)
                    10 -> Unit
                    else -> {
                        message.write(data)
                        if (fin) return message.toByteArray()
                    }
                }
            }
        }

        private fun sendPong(payload: ByteArray) {
            val mask = ByteArray(4).also { random.nextBytes(it) }
            val out = ByteArrayOutputStream()
            out.write(0x8A)
            out.write(0x80 or payload.size)
            out.write(mask)
            for (i in payload.indices) {
                out.write(payload[i].toInt() xor mask[i % 4].toInt())
            }
            output.write(out.toByteArray())
            output.flush()
        }

        private fun readExact(count: Int): ByteArray {
            val out = ByteArray(count)
            var read = 0
            if (buffered.isNotEmpty()) {
                val take = minOf(count, buffered.size)
                buffered.copyInto(out, 0, 0, take)
                buffered = buffered.copyOfRange(take, buffered.size)
                read = take
            }
            while (read < count) {
                val n = input.read(out, read, count - read)
                if (n < 0) throw IOException("conexão com a Steam caiu")
                read += n
            }
            return out
        }

        fun close() {
            runCatching { socket.close() }
        }
    }

    /** Protobuf mínimo: varint, fixed64 e bytes/string. */
    internal object Proto {
        class Writer {
            private val out = ByteArrayOutputStream()
            fun varint(field: Int, value: Long): Writer {
                writeVarint(((field.toLong() shl 3) or 0))
                writeVarint(value)
                return this
            }
            fun fixed64(field: Int, value: Long): Writer {
                writeVarint(((field.toLong() shl 3) or 1))
                for (shift in 0 until 64 step 8) {
                    out.write(((value shr shift) and 0xFF).toInt())
                }
                return this
            }
            fun string(field: Int, value: String): Writer {
                val bytes = value.encodeToByteArray()
                writeVarint(((field.toLong() shl 3) or 2))
                writeVarint(bytes.size.toLong())
                out.write(bytes)
                return this
            }
            fun build(): ByteArray = out.toByteArray()
            private fun writeVarint(value: Long) {
                var v = value
                while (true) {
                    val b = (v and 0x7F).toInt()
                    v = v ushr 7
                    if (v == 0L) {
                        out.write(b)
                        return
                    }
                    out.write(b or 0x80)
                }
            }
        }

        fun writer(): Writer = Writer()

        /** Campos como (número, Long|ByteArray). */
        fun parse(bytes: ByteArray): List<Pair<Int, Any>> {
            val out = mutableListOf<Pair<Int, Any>>()
            var offset = 0
            fun readVarint(): Long {
                var result = 0L
                var shift = 0
                while (offset < bytes.size) {
                    val b = bytes[offset++].toInt()
                    result = result or ((b and 0x7F).toLong() shl shift)
                    if (b and 0x80 == 0) return result
                    shift += 7
                    if (shift > 63) break
                }
                fail("resposta da Steam num formato que este app não lê")
            }
            while (offset < bytes.size) {
                val tag = readVarint()
                val field = (tag shr 3).toInt()
                when ((tag and 7).toInt()) {
                    0 -> out += field to readVarint()
                    1 -> {
                        if (offset + 8 > bytes.size) break
                        var value = 0L
                        for (i in 0 until 8) {
                            value = value or
                                ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
                        }
                        offset += 8
                        out += field to value
                    }
                    2 -> {
                        val length = readVarint()
                        if (length < 0 || offset + length > bytes.size) {
                            fail("resposta da Steam num formato que este app não lê")
                        }
                        out += field to bytes.copyOfRange(offset, offset + length.toInt())
                        offset += length.toInt()
                    }
                    5 -> {
                        if (offset + 4 > bytes.size) break
                        var value = 0L
                        for (i in 0 until 4) {
                            value = value or
                                ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
                        }
                        offset += 4
                        out += field to value
                    }
                    else -> fail("resposta da Steam num formato que este app não lê")
                }
            }
            return out
        }

        fun all(bytes: ByteArray): List<Pair<Int, Any>> = parse(bytes)

        fun long(fields: List<Pair<Int, Any>>, field: Int): Long =
            fields.firstOrNull { it.first == field }?.second as? Long ?: 0L

        fun fixed64(fields: List<Pair<Int, Any>>, field: Int): Long = long(fields, field)

        fun bytes(fields: List<Pair<Int, Any>>, field: Int): ByteArray =
            fields.firstOrNull { it.first == field }?.second as? ByteArray ?: ByteArray(0)

        fun string(fields: List<Pair<Int, Any>>, field: Int): String =
            bytes(fields, field).decodeToString()
    }
}
