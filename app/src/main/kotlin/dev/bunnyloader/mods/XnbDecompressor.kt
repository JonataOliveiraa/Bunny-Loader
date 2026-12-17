package dev.bunnyloader.mods

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object XnbDecompressor {
    private const val MAX_BODY_BYTES = 64 * 1024 * 1024

    fun body(data: ByteArray): ByteArray {
        require(data.size > 10 && data[0] == 'X'.code.toByte() &&
            data[1] == 'N'.code.toByte() && data[2] == 'B'.code.toByte()) { "not an XNB file" }
        require(data[4].toInt() == 5) { "XNB version ${data[4]} (expected 5)" }
        val flags = data[5].toInt() and 0xFF
        val declared = u32(data, 6)
        require(declared in 10..data.size.toLong()) { "bad XNB size" }
        val file = data.copyOf(declared.toInt())
        if (flags and 0xC0 == 0) return file.copyOfRange(10, file.size)
        require(file.size > 14) { "truncated compressed XNB" }
        val expected = u32(file, 10)
        require(expected in 1..MAX_BODY_BYTES.toLong()) { "bad decompressed XNB size" }
        val payload = file.copyOfRange(14, file.size)
        val out = when {
            flags and 0x80 != 0 && flags and 0x40 == 0 -> lzx(payload, expected.toInt())
            flags and 0x40 != 0 && flags and 0x80 == 0 -> XnbLz4.decompress(payload, expected.toInt())
            else -> throw IllegalArgumentException("unsupported XNB compression flags $flags")
        }
        require(out.size == expected.toInt()) { "decompressed XNB size mismatch" }
        return out
    }

    private fun u32(data: ByteArray, at: Int): Long =
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(at).toLong() and 0xFFFF_FFFFL

        private fun lzx(input: ByteArray, expected: Int): ByteArray {
        val decoder = LzxDecoder()
        val out = ByteArray(expected)
        var src = 0
        var dst = 0
        while (dst < expected) {
            require(src + 2 <= input.size) { "truncated LZX XNB" }
            var frame = 32768
            var block: Int
            if ((input[src].toInt() and 0xFF) == 0xFF) {
                require(src + 5 <= input.size) { "truncated LZX XNB" }
                frame = be16(input, src + 1)
                block = be16(input, src + 3)
                src += 5
            } else {
                block = be16(input, src)
                src += 2
            }
            require(frame in 1..32768 && block in 1..input.size - src) {
                "bad LZX XNB block size"
            }
            val chunk = minOf(frame, expected - dst)
            decoder.decompress(input, src, block, out, dst, chunk)
            src += block
            dst += chunk
        }
        return out
    }

    private fun be16(data: ByteArray, at: Int): Int =
        ((data[at].toInt() and 0xFF) shl 8) or (data[at + 1].toInt() and 0xFF)
}
