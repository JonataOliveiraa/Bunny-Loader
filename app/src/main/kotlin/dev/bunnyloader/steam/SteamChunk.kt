package dev.bunnyloader.steam

import com.qyntrax.unzstd.ZstdDecompressor
import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipInputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.tukaani.xz.LZMAInputStream

internal object SteamChunk {
    fun download(
        hosts: List<String>,
        appId: Long,
        chunk: SteamManifest.Chunk,
        depotKey: ByteArray,
        stopped: () -> Boolean = { false },
    ): ByteArray {
        if (chunk.compressedSize <= 0 || chunk.compressedSize > SteamPipeSupport.MAX_CHUNK_COMPRESSED ||
            chunk.originalSize < 0 || chunk.originalSize > SteamPipeSupport.MAX_CHUNK_COMPRESSED
        ) {
            SteamPipeSupport.fail("o pack tem um chunk de tamanho recusado")
        }
        var lastError: Exception? = null
        for (host in hosts + hosts.reversed()) {
            if (stopped()) break
            try {
                val result = SteamCdn.httpGetResult(
                    "https://$host/depot/$appId/chunk/${chunk.shaHex}",
                    SteamPipeSupport.MAX_CHUNK_COMPRESSED,
                )
                val encrypted = result.bytes
                if (encrypted == null) {
                    lastError = SteamWorkshop.SteamException("$host HTTP ${result.status}")
                    SteamPipeSupport.log("chunk ${chunk.shaHex.take(8)}: $host HTTP ${result.status}")
                    continue
                }
                if (encrypted.size.toLong() != chunk.compressedSize) {
                    SteamPipeSupport.fail("chunk do pack veio com tamanho diferente do manifest")
                }
                val plain = decrypt(encrypted, depotKey)
                val data = decompress(plain, chunk.originalSize.toInt())
                if (data.size.toLong() != chunk.originalSize) {
                    SteamPipeSupport.fail("chunk do pack veio incompleto")
                }
                val sha = MessageDigest.getInstance("SHA-1").digest(data)
                if (!sha.contentEquals(chunk.sha)) {
                    SteamPipeSupport.fail("chunk do pack não confere com o manifest")
                }
                return data
            } catch (e: Exception) {
                lastError = e
            }
        }
        SteamPipeSupport.fail("não consegui baixar um pedaço do pack da CDN da Steam" +
            (lastError?.message?.let { " ($it)" } ?: ""))
    }

    fun decrypt(encrypted: ByteArray, depotKey: ByteArray): ByteArray {
        if (encrypted.size < 32 || encrypted.size % 16 != 0) {
            SteamPipeSupport.fail("chunk do pack veio num formato que este app não lê")
        }
        val key = SecretKeySpec(depotKey, "AES")
        val iv = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.DECRYPT_MODE, key)
        }.doFinal(encrypted, 0, 16)
        return Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.DECRYPT_MODE, key, IvParameterSpec(iv))
        }.doFinal(encrypted, 16, encrypted.size - 16)
    }

        fun decompress(plain: ByteArray, expectedSize: Int): ByteArray {
        fun hasMagic(magic: String): Boolean =
            plain.size >= magic.length && magic.indices.all { plain[it] == magic[it].code.toByte() }
        fun hasTrailer(trailer: String): Boolean =
            trailer.indices.all { plain[plain.size - trailer.length + it] == trailer[it].code.toByte() }
        return when {
            hasMagic("VSZ") -> {
                if (plain.size < 8 + 15 || !hasMagic("VSZa") || !hasTrailer("zsv")
                ) SteamPipeSupport.fail("chunk zstd do pack veio num formato que este app não lê")
                val out = ByteArray(expectedSize)
                val frameLength = plain.size - 8 - 15
                val n = try {
                    ZstdDecompressor().decompress(plain, 8, frameLength, out, 0, out.size)
                } catch (e: Exception) {
                    SteamPipeSupport.fail("chunk zstd do pack não descomprimiu (${e.message})")
                }
                if (n != expectedSize) SteamPipeSupport.fail("chunk do pack veio incompleto")
                checkCrc(out, plain, plain.size - 15)
                out
            }
            hasMagic("VZ") -> {
                if (plain.size < 7 + 5 + 10 || !hasMagic("VZa") || !hasTrailer("zv")
                ) SteamPipeSupport.fail("chunk LZMA do pack veio num formato que este app não lê")
                val props = plain[7]
                val dictSize = SteamPipeSupport.int32Le(plain, 8)
                val stream = ByteArrayInputStream(plain, 12, plain.size - 12 - 10)
                val out = try {
                    LZMAInputStream(stream, expectedSize.toLong(), props, dictSize)
                        .use { SteamPipeSupport.readCapped(it, expectedSize.toLong()) }
                } catch (e: Exception) {
                    SteamPipeSupport.fail("chunk LZMA do pack não descomprimiu (${e.message})")
                } ?: SteamPipeSupport.fail("chunk do pack veio maior que o manifest")
                if (out.size != expectedSize) SteamPipeSupport.fail("chunk do pack veio incompleto")
                checkCrc(out, plain, plain.size - 10)
                out
            }
            hasMagic("PK") -> {
                ZipInputStream(ByteArrayInputStream(plain)).use { zip ->
                    if (zip.nextEntry == null) SteamPipeSupport.fail("chunk zip do pack veio vazio")
                    SteamPipeSupport.readCapped(zip, expectedSize.toLong())
                        ?: SteamPipeSupport.fail("chunk do pack veio maior que o manifest")
                }
            }
            plain.size == expectedSize -> plain
            else -> SteamPipeSupport.fail("chunk do pack veio num formato que este app não lê")
        }
    }

    private fun checkCrc(data: ByteArray, plain: ByteArray, crcOffset: Int) {
        val expected = SteamPipeSupport.int32Le(plain, crcOffset).toLong() and 0xFFFFFFFFL
        val crc = CRC32().apply { update(data) }.value
        if (crc != expected) SteamPipeSupport.fail("chunk do pack não confere com o CRC do manifest")
    }

}
