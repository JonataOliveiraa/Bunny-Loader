package dev.bunnyloader.steam

import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.ZipInputStream

internal object SteamManifest {
    fun fetch(
        hosts: List<String>,
        appId: Long,
        manifestId: Long,
        code: Long,
        depotKey: ByteArray,
    ): Manifest {
        val failures = mutableListOf<String>()
        for ((index, host) in hosts.withIndex()) {
            try {
                val result = SteamCdn.httpGetResult(
                    "https://$host/depot/$appId/manifest/${SteamPipeSupport.unsigned(manifestId)}/5/${SteamPipeSupport.unsigned(code)}",
                    SteamPipeSupport.MAX_MANIFEST_BYTES,
                )
                if (result.bytes == null) {
                    failures += "$host HTTP ${result.status}"
                    SteamPipeSupport.log("manifest: host ${index + 1}/${hosts.size} $host HTTP ${result.status}")
                    continue
                }
                SteamPipeSupport.log("manifest: baixado de $host (${result.bytes.size} bytes)")
                return parseZip(result.bytes, depotKey)
            } catch (e: Exception) {
                failures += "$host ${e.javaClass.simpleName}: ${e.message}"
                SteamPipeSupport.log("manifest: host ${index + 1}/${hosts.size} $host falhou: ${e.message}")
            }
        }
        SteamPipeSupport.fail("não consegui baixar o manifest do pack da CDN da Steam" +
            failures.take(3).joinToString(prefix = " (", postfix = ")"))
    }

    fun parseZip(bytes: ByteArray, depotKey: ByteArray? = null): Manifest {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    val data = SteamPipeSupport.readCapped(zip, SteamPipeSupport.MAX_MANIFEST_BYTES)
                        ?: SteamPipeSupport.fail("o manifest do pack veio grande demais")
                    return parse(data, depotKey)
                }
                entry = zip.nextEntry
            }
        }
        SteamPipeSupport.fail("o manifest baixado da Steam veio vazio")
    }

    class Chunk(
        val sha: ByteArray,
        val offset: Long,
        val originalSize: Long,
        val compressedSize: Long,
    ) {
        val shaHex: String get() = sha.joinToString("") { "%02x".format(it) }
    }

    class ManifestFile(
        val name: String,
        val size: Long,
        val flags: Long,
        val shaContent: ByteArray,
        val chunks: List<Chunk>,
    ) {
        val isDirectory: Boolean get() = flags and 64L != 0L
    }

    class Manifest(
        val depotId: Long,
        val gid: Long,
        val totalOriginal: Long,
        val files: List<ManifestFile>,
    )

    fun parse(data: ByteArray, depotKey: ByteArray? = null): Manifest {
        var payload: ByteArray? = null
        var metadata: ByteArray? = null
        var offset = 0
        while (offset + 8 <= data.size) {
            val magic = SteamPipeSupport.int32Le(data, offset)
            val length = SteamPipeSupport.int32Le(data, offset + 4)
            offset += 8
            if (magic == 0x32C415AB) break
            if (length < 0 || offset + length > data.size) {
                SteamPipeSupport.fail("o manifest do pack veio cortado")
            }
            val section = data.copyOfRange(offset, offset + length)
            when (magic) {
                0x71F617D0 -> payload = section
                0x1F4812BE -> metadata = section
            }
            offset += length
        }
        val payloadBytes = payload ?: SteamPipeSupport.fail("o manifest do pack veio sem conteúdo")
        val meta = metadata?.let { SteamProto.parse(it) } ?: emptyList()
        val filenamesEncrypted = SteamProto.long(meta, 4) == 1L
        val files = SteamProto.parse(payloadBytes).filter { it.first == 1 }.map { (_, raw) ->
            val fields = SteamProto.parse(raw as ByteArray)
            var name = SteamProto.string(fields, 1)
            if (filenamesEncrypted) name = decryptFilename(name, depotKey)
            val chunks = fields.filter { it.first == 6 }.map { (_, chunkRaw) ->
                val chunk = SteamProto.parse(chunkRaw as ByteArray)
                Chunk(
                    sha = SteamProto.bytes(chunk, 1),
                    offset = SteamProto.long(chunk, 3),
                    originalSize = SteamProto.long(chunk, 4),
                    compressedSize = SteamProto.long(chunk, 5),
                )
            }
            ManifestFile(
                name = name,
                size = SteamProto.long(fields, 2),
                flags = SteamProto.long(fields, 3),
                shaContent = SteamProto.bytes(fields, 5),
                chunks = chunks,
            )
        }
        return Manifest(
            depotId = SteamProto.long(meta, 1),
            gid = SteamProto.long(meta, 2),
            totalOriginal = SteamProto.long(meta, 5),
            files = files,
        )
    }

    private fun decryptFilename(name: String, depotKey: ByteArray?): String {
        if (depotKey == null) SteamPipeSupport.fail("o manifest do pack tem nomes criptografados")
        val encrypted = try {
            Base64.getMimeDecoder().decode(name)
        } catch (e: Exception) {
            SteamPipeSupport.fail("o manifest do pack tem um nome de arquivo ilegível")
        }
        val plain = SteamChunk.decrypt(encrypted, depotKey)
        val end = plain.indexOf(0).let { if (it < 0) plain.size else it }
        return String(plain, 0, end, Charsets.UTF_8)
    }

}
