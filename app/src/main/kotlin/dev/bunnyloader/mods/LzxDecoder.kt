package dev.bunnyloader.mods

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class LzxDecoder {
    private val huffman = LzxHuffman()
    private val window = ByteArray(65536) { 0xDC.toByte() }
    private var windowPos = 0
    private var r0 = 1
    private var r1 = 1
    private var r2 = 1
    private var headerRead = false
    private var intelFileSize = 0
    private var intelStarted = false
    private var intelPos = 0
    private var framesRead = 0
    private var blockType = 0
    private var blockLength = 0
    private var blockRemaining = 0
    fun decompress(input: ByteArray, offset: Int, length: Int, out: ByteArray, outAt: Int, outLen: Int) {
        val bits = LzxBits(input, offset, offset + length)
        var togo = outLen
        if (!headerRead) {
            if (bits.read(1) != 0) {
                intelFileSize = (bits.read(16) shl 16) or bits.read(16)
            }
            headerRead = true
        }
        while (togo > 0) {
            if (blockRemaining == 0) {
                if (blockType == UNCOMPRESSED) {
                    if (blockLength and 1 == 1 && bits.pos < bits.end) bits.pos++
                    bits.init()
                }
                blockType = bits.read(3)
                blockRemaining = (bits.read(16) shl 8) or bits.read(8)
                blockLength = blockRemaining
                when (blockType) {
                    ALIGNED -> if (huffman.readAlignedHeader(bits)) intelStarted = true
                    VERBATIM -> if (huffman.readVerbatimHeader(bits)) intelStarted = true
                    UNCOMPRESSED -> {
                        intelStarted = true
                        bits.ensure(16)
                        if (bits.bitsLeft() > 16) bits.pos -= 2
                        require(bits.pos + 12 <= bits.end) { "truncated LZX XNB" }
                        r0 = le32(input, bits.pos)
                        r1 = le32(input, bits.pos + 4)
                        r2 = le32(input, bits.pos + 8)
                        bits.pos += 12
                    }
                    else -> throw IllegalArgumentException("bad LZX block type $blockType")
                }
            }
            require(bits.pos <= bits.end + 2) { "truncated LZX XNB" }
            while (blockRemaining > 0 && togo > 0) {
                var run = minOf(blockRemaining, togo)
                togo -= run
                blockRemaining -= run
                windowPos = windowPos and (window.size - 1)
                require(windowPos + run <= window.size) { "bad LZX window run" }
                when (blockType) {
                    VERBATIM, ALIGNED -> {
                        while (run > 0) {
                            var element = huffman.mainSymbol(bits)
                            if (element < 256) {
                                window[windowPos++] = element.toByte()
                                run--
                            } else {
                                element -= 256
                                var matchLength = element and 7
                                if (matchLength == 7) {
                                    matchLength += huffman.lengthSymbol(bits)
                                }
                                matchLength += 2
                                var matchOffset = element ushr 3
                                matchOffset = resolveOffset(matchOffset, bits)
                                require(matchOffset in 1..window.size && matchLength <= run) {
                                    "bad LZX match"
                                }
                                run -= matchLength
                                var src = windowPos - matchOffset
                                if (src < 0) src += window.size
                                repeat(matchLength) {
                                    window[windowPos++] = window[src]
                                    src = (src + 1) and (window.size - 1)
                                }
                            }
                        }
                    }
                    UNCOMPRESSED -> {
                        require(bits.pos + run <= bits.end) { "truncated LZX XNB" }
                        input.copyInto(window, windowPos, bits.pos, bits.pos + run)
                        bits.pos += run
                        windowPos += run
                    }
                    else -> throw IllegalArgumentException("bad LZX block type $blockType")
                }
            }
        }
        var start = windowPos - outLen
        if (start < 0) start += window.size
        window.copyInto(out, outAt, start, start + outLen)
        applyIntelE8(out, outAt, outLen)
    }

    private fun resolveOffset(slot: Int, bits: LzxBits): Int {
        if (slot > 2) {
            val extra = EXTRA_BITS[slot]
            var offset: Int
            if (blockType == ALIGNED) {
                offset = POSITION_BASE[slot] - 2
                when {
                    extra > 3 -> {
                        offset += bits.read(extra - 3) shl 3
                        offset += huffman.alignedSymbol(bits)
                    }
                    extra == 3 -> offset += huffman.alignedSymbol(bits)
                    extra > 0 -> offset += bits.read(extra)
                    else -> offset = 1
                }
            } else {
                offset = if (slot == 3) 1 else POSITION_BASE[slot] - 2 + bits.read(extra)
            }
            r2 = r1; r1 = r0; r0 = offset
            return offset
        }
        return when (slot) {
            0 -> r0
            1 -> r1.also { r1 = r0; r0 = it }
            else -> r2.also { r2 = r0; r0 = it }
        }
    }
    private fun applyIntelE8(out: ByteArray, at: Int, length: Int) {
        val frame = framesRead++
        if (intelFileSize == 0 || frame >= 32768 || length <= 6 || !intelStarted) {
            intelPos += length
            return
        }
        val end = at + length - 10
        var i = at
        while (i < end) {
            if (out[i] == 0xE8.toByte()) {
                val absolute = le32(out, i + 1)
                val relative = if (absolute >= -intelPos - (i - at) &&
                    absolute < intelFileSize
                ) {
                    absolute - (intelPos + i - at)
                } else {
                    absolute + intelFileSize
                }
                putLe32(out, i + 1, relative)
                i += 5
            } else {
                i++
            }
        }
        intelPos += length
    }

    private fun le32(data: ByteArray, at: Int): Int =
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(at)

    private fun putLe32(data: ByteArray, at: Int, value: Int) {
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).putInt(at, value)
    }

    private companion object {
        const val VERBATIM = 1
        const val ALIGNED = 2
        const val UNCOMPRESSED = 3
        val EXTRA_BITS = IntArray(52).also { bits ->
            var j = 0
            var i = 0
            while (i <= 50) {
                bits[i] = j
                bits[i + 1] = j
                if (i != 0 && j < 17) j++
                i += 2
            }
        }
        val POSITION_BASE = IntArray(51).also { base ->
            var j = 0
            for (i in 0..50) {
                base[i] = j
                j += 1 shl EXTRA_BITS[i]
            }
        }
    }
}
