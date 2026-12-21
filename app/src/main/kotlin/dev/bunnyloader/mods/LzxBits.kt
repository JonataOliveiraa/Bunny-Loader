package dev.bunnyloader.mods

internal class LzxBits(val data: ByteArray, var pos: Int, val end: Int) {
    private var buffer = 0
    private var bitsLeft = 0

    fun init() {
        buffer = 0
        bitsLeft = 0
    }

    fun ensure(bits: Int) {
        while (bitsLeft < bits) {
            val lo = if (pos < end) data[pos++].toInt() and 0xFF else 0
            val hi = if (pos < end) data[pos++].toInt() and 0xFF else 0
            buffer = buffer or (((hi shl 8) or lo) shl (16 - bitsLeft))
            bitsLeft += 16
        }
    }

    fun peek(bits: Int): Int = buffer ushr (32 - bits)
    fun remove(bits: Int) {
        buffer = buffer shl bits
        bitsLeft -= bits
    }

    fun read(bits: Int): Int {
        if (bits == 0) return 0
        ensure(bits)
        return peek(bits).also { remove(bits) }
    }

    fun buffer(): Int = buffer
    fun bitsLeft(): Int = bitsLeft
}
