package dev.bunnyloader.xnb

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** An unpacked XNB body; the errors come from the caller, with its own words for fonts and sounds. */
internal class XnbReader(
    private val data: ByteArray,
    private val truncated: String,
    private val badLength: String,
) {
    private var pos = 0
    private val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)

    fun take(n: Int): ByteArray {
        require(n >= 0 && pos + n <= data.size) { truncated }
        return data.copyOfRange(pos, pos + n).also { pos += n }
    }

    fun u8(): Int {
        require(pos < data.size) { truncated }
        return data[pos++].toInt() and 0xFF
    }

    fun i32(): Int {
        require(pos + 4 <= data.size) { truncated }
        return buffer.getInt(pos).also { pos += 4 }
    }

    fun f32(): Float = java.lang.Float.intBitsToFloat(i32())

    fun var7(): Int {
        var value = 0
        var shift = 0
        while (true) {
            val b = u8()
            value = value or ((b and 0x7F) shl shift)
            shift += 7
            if (b and 0x80 == 0) return value
            require(shift < 35) { badLength }
        }
    }

    fun text(): String = String(take(var7()), Charsets.UTF_8)

    fun char(): Int {
        require(pos < data.size) { truncated }
        val first = data[pos].toInt() and 0xFF
        val n = if (first < 0x80) 1 else if (first < 0xE0) 2 else if (first < 0xF0) 3 else 4
        return String(take(n), Charsets.UTF_8).codePointAt(0)
    }

    fun count(): Int = i32().also { require(it in 0..0x10000) { "bad XNB list size" } }
}
