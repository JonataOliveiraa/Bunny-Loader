package dev.bunnyloader.mods

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class XnbDecompressorTest {
    private fun xnb(flags: Int, payload: ByteArray, bodySize: Int): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("XNBw".toByteArray())
        out.write(5)
        out.write(flags)
        out.write(ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(14 + payload.size).putInt(bodySize).array())
        out.write(payload)
        return out.toByteArray()
    }

    @Test fun decompressesLz4Body() {
        val body = ByteArray(300) { (it * 7).toByte() }
        // Literal-only LZ4 in two sequences is not valid without a match,
        // so encode the whole body as one literal run.
        val out = ByteArrayOutputStream()
        out.write(0xF0)
        var rest = body.size - 15
        while (rest >= 255) {
            out.write(255)
            rest -= 255
        }
        out.write(rest)
        out.write(body)
        assertArrayEquals(body, XnbDecompressor.body(xnb(0x40, out.toByteArray(), body.size)))
    }

    @Test fun decompressesLzxUncompressedBlock() {
        val body = "hello compressed font".toByteArray()
        // One LZX frame: block size, then an uncompressed block
        // (header bit 0, type 3, length, pad to byte, R0/R1/R2, data).
        val block = ByteArrayOutputStream()
        val header = (3 shl 28) or (body.size shl 4)
        // MSB-first bits packed into little-endian 16-bit words.
        for (word in intArrayOf(header ushr 16, header and 0xFFFF)) {
            block.write(word and 0xFF)
            block.write((word ushr 8) and 0xFF)
        }
        repeat(3) { block.write(byteArrayOf(1, 0, 0, 0)) }
        block.write(body)
        val payload = ByteArrayOutputStream()
        payload.write((block.size() ushr 8) and 0xFF)
        payload.write(block.size() and 0xFF)
        payload.write(block.toByteArray())
        assertArrayEquals(body, XnbDecompressor.body(xnb(0x80, payload.toByteArray(), body.size)))
    }

    @Test fun readsCompressedFont() {
        val body = fontBody()
        val payload = ByteArrayOutputStream()
        payload.write(0xF0)
        var rest = body.size - 15
        while (rest >= 255) {
            payload.write(255)
            rest -= 255
        }
        payload.write(rest)
        payload.write(body)
        val font = XnbFontConverter.read(xnb(0x40, payload.toByteArray(), body.size))
        assertEquals(1, font.glyphs.size)
        assertEquals('A'.code, font.glyphs[0].code)
    }

    private fun fontBody(): ByteArray {
        val out = ByteArrayOutputStream()
        fun i32(v: Int) = out.write(
            ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(v).array(),
        )
        fun f32(v: Float) = i32(java.lang.Float.floatToIntBits(v))
        fun text(t: String) {
            out.write(t.length)
            out.write(t.toByteArray())
        }
        out.write(1)
        text("ReLogic.Content.DynamicSpriteFontReader")
        i32(0)
        out.write(0) // shared resources
        out.write(1) // primary object
        f32(0f)
        i32(16)
        out.write('?'.code)
        i32(1) // pages
        out.write(1) // texture reader
        i32(0); i32(1); i32(1); i32(1)
        i32(4); out.write(byteArrayOf(-1, -1, -1, -1))
        out.write(1); i32(1); repeat(4) { i32(intArrayOf(0, 0, 1, 1)[it]) }
        out.write(1); i32(1); repeat(4) { i32(0) }
        out.write(1); i32(1); out.write('A'.code)
        out.write(1); i32(1); f32(0f); f32(1f); f32(0f)
        return out.toByteArray()
    }
}
