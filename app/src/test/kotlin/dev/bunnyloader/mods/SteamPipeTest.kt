package dev.bunnyloader.mods

import java.util.Base64
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tukaani.xz.LZMAOutputStream
import org.tukaani.xz.LZMA2Options

class SteamPipeTest {
    private fun le32(out: ByteArrayOutputStream, value: Int) {
        for (shift in 0 until 32 step 8) out.write((value shr shift) and 0xFF)
    }

    @Test fun protoRoundTrip() {
        val bytes = SteamPipe.Proto.writer()
            .varint(1, 105600)
            .fixed64(10, 4547282046461278747L)
            .string(12, "ContentServerDirectory.GetManifestRequestCode#1")
            .build()
        val fields = SteamPipe.Proto.parse(bytes)
        assertEquals(105600L, SteamPipe.Proto.long(fields, 1))
        assertEquals(4547282046461278747L, SteamPipe.Proto.fixed64(fields, 10))
        assertEquals(
            "ContentServerDirectory.GetManifestRequestCode#1",
            SteamPipe.Proto.string(fields, 12),
        )
    }

    @Test fun manifestUrlPartsAreUnsigned() {
        // Código real capturado ao vivo: > 2^63, como Long fica negativo e
        // a CDN respondia 404 em todos os hosts com o sinal na URL.
        val codeBits = "17697761555329988299".toULong().toLong()
        assertTrue(codeBits < 0)
        assertEquals("17697761555329988299", SteamPipe.unsigned(codeBits))
        assertEquals("4547282046461278747", SteamPipe.unsigned(4547282046461278747L))
    }

    @Test fun cdnHostAllowlist() {
        assertTrue(SteamPipe.isSteamCdnHost("cache2-iev-giga.steamcontent.com"))
        assertTrue(SteamPipe.isSteamCdnHost("cdn.steamstatic.com"))
        assertFalse(SteamPipe.isSteamCdnHost("steamcontent.com.evil.example.com"))
        assertFalse(SteamPipe.isSteamCdnHost("evilsteamcontent.com"))
    }

    private fun manifestFixture(): ByteArray {
        // Payload: um arquivo com um chunk; metadata: depot/gid/tamanho.
        fun fieldBytes(number: Int, bytes: ByteArray): ByteArray {
            val out = ByteArrayOutputStream()
            fun varint(value: Long) {
                var v = value
                while (true) {
                    val b = (v and 0x7F).toInt()
                    v = v ushr 7
                    if (v == 0L) { out.write(b); return }
                    out.write(b or 0x80)
                }
            }
            varint((number.toLong() shl 3) or 2)
            varint(bytes.size.toLong())
            out.write(bytes)
            return out.toByteArray()
        }
        val sha = MessageDigest.getInstance("SHA-1").digest("hello".encodeToByteArray())
        val chunk = ByteArrayOutputStream().apply {
            write(fieldBytes(1, sha))
            write(SteamPipe.Proto.writer().varint(3, 0).varint(4, 5).varint(5, 100).build())
        }.toByteArray()
        val file = ByteArrayOutputStream().apply {
            write(fieldBytes(1, "Content\\pack.json".encodeToByteArray()))
            write(SteamPipe.Proto.writer().varint(2, 5).varint(3, 0).build())
            write(fieldBytes(5, sha))
            write(fieldBytes(6, chunk))
        }.toByteArray()
        val payload = fieldBytes(1, file)
        val metadata = SteamPipe.Proto.writer()
            .varint(1, 105600).varint(2, 4547282046461278747L)
            .varint(4, 0).varint(5, 5).build()
        val out = ByteArrayOutputStream()
        le32(out, 0x71F617D0); le32(out, payload.size); out.write(payload)
        le32(out, 0x1F4812BE); le32(out, metadata.size); out.write(metadata)
        le32(out, 0x1B81B817); le32(out, 0)
        le32(out, 0x32C415AB)
        return out.toByteArray()
    }

    @Test fun parsesManifest() {
        val manifest = SteamPipe.parseManifest(manifestFixture())
        assertEquals(105600L, manifest.depotId)
        assertEquals(4547282046461278747L, manifest.gid)
        assertEquals(5L, manifest.totalOriginal)
        assertEquals(1, manifest.files.size)
        assertEquals("Content\\pack.json", manifest.files[0].name)
        assertEquals(1, manifest.files[0].chunks.size)
        assertEquals(100L, manifest.files[0].chunks[0].compressedSize)
    }

    private fun encryptChunk(plain: ByteArray, key: ByteArray): ByteArray {
        val iv = ByteArray(16) { it.toByte() }
        val secret = SecretKeySpec(key, "AES")
        val encryptedIv = Cipher.getInstance("AES/ECB/NoPadding").apply {
            init(Cipher.ENCRYPT_MODE, secret)
        }.doFinal(iv)
        val body = Cipher.getInstance("AES/CBC/PKCS5Padding").apply {
            init(Cipher.ENCRYPT_MODE, secret, IvParameterSpec(iv))
        }.doFinal(plain)
        return encryptedIv + body
    }

    @Test fun decryptsChunk() {
        val key = ByteArray(32) { (it * 7).toByte() }
        val plain = "conteudo do chunk".encodeToByteArray()
        assertArrayEquals(plain, SteamPipe.decryptChunk(encryptChunk(plain, key), key))
    }

    private fun crcBytes(data: ByteArray): ByteArray {
        val crc = CRC32().apply { update(data) }.value
        return ByteArray(4) { ((crc shr (8 * it)) and 0xFF).toByte() }
    }

    @Test fun decompressesVszZstdChunk() {
        val data = ByteArray(5000) { (it % 251).toByte() }
        // Frame zstd pré-gerado de `data` (o compressor desktop usa Unsafe).
        val frame = Base64.getDecoder().decode(
            "KLUv/QBYLQgAtA8AAQIDBAUGBwgJCgsMDQ4PEBESExQVFhcYGRobHB0eHyAhIiMkJSYnKCkqKywtLi8wMTIzNDU2Nzg5Ojs8PT4/QEFCQ0RFRkdISUpLTE1OT1BRUlNUVVZXWFlaW1xdXl9gYWJjZGVmZ2hpamtsbW5vcHFyc3R1dnd4eXp7fH1+f4CBgoOEhYaHiImKi4yNjo+QkZKTlJWWl5iZmpucnZ6foKGio6SlpqeoqaqrrK2ur7CxsrO0tba3uLm6u7y9vr/AwcLDxMXGx8jJysvMzc7P0NHS09TV1tfY2drb3N3e3+Dh4uPk5ebn6Onq6+zt7u/w8fLz9PX29/j5+gEAe0Xx90YK",
        )
        val frameLength = frame.size
        val plain = ByteArrayOutputStream().apply {
            write("VSZa".encodeToByteArray())
            write(crcBytes(data))
            write(frame, 0, frameLength)
            write(crcBytes(data))
            for (shift in 0 until 64 step 8) {
                write(((data.size.toLong() shr shift) and 0xFF).toInt())
            }
            write("zsv".encodeToByteArray())
        }.toByteArray()
        assertArrayEquals(data, SteamPipe.decompressChunk(plain, data.size))
    }

    @Test fun decompressesVzLzmaChunk() {
        val data = ByteArray(5000) { (it % 241).toByte() }
        val options = LZMA2Options()
        val compressed = ByteArrayOutputStream()
        LZMAOutputStream(compressed, options, data.size.toLong()).use { it.write(data) }
        // LZMAOutputStream escreve header alone (props+dict+tamanho=13);
        // VZ guarda props(5) + stream cru, sem o tamanho.
        val lzma = compressed.toByteArray()
        val plain = ByteArrayOutputStream().apply {
            write("VZa".encodeToByteArray())
            write(crcBytes(data))
            write(lzma, 0, 5)
            write(lzma, 13, lzma.size - 13)
            write(crcBytes(data))
            le32(this, data.size)
            write("zv".encodeToByteArray())
        }.toByteArray()
        assertArrayEquals(data, SteamPipe.decompressChunk(plain, data.size))
    }

    @Test fun decompressesZipAndRawChunks() {
        val data = "pack".encodeToByteArray()
        val zipped = ByteArrayOutputStream()
        ZipOutputStream(zipped).use { zip ->
            zip.putNextEntry(ZipEntry("chunk"))
            zip.write(data)
            zip.closeEntry()
        }
        assertArrayEquals(data, SteamPipe.decompressChunk(zipped.toByteArray(), data.size))
        assertArrayEquals(data, SteamPipe.decompressChunk(data, data.size))
    }
}
