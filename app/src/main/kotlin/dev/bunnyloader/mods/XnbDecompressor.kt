package dev.bunnyloader.mods

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Returns an uncompressed XNB body ready for the font/sound readers.
 * XNA packs use LZX (flag 0x80); MonoGame packs may use raw LZ4 (0x40).
 * The LZX decoder below is a Kotlin port of FNA's LzxDecoder.cs
 * (Copyright 2003-2004 Stuart Caie, Copyright 2011 Ali Scissons,
 * dual MSPL/LGPL; see THIRD_PARTY_NOTICES.md).
 */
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
            flags and 0x40 != 0 && flags and 0x80 == 0 -> lz4(payload, expected.toInt())
            else -> throw IllegalArgumentException("unsupported XNB compression flags $flags")
        }
        require(out.size == expected.toInt()) { "decompressed XNB size mismatch" }
        return out
    }

    private fun u32(data: ByteArray, at: Int): Long =
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(at).toLong() and 0xFFFF_FFFFL

    /** Raw LZ4 block, as written by MonoGame. */
    private fun lz4(input: ByteArray, expected: Int): ByteArray {
        val out = ByteArray(expected)
        var src = 0
        var dst = 0
        while (src < input.size) {
            val token = input[src++].toInt() and 0xFF
            var literals = token ushr 4
            if (literals == 15) {
                var extra: Int
                do {
                    require(src < input.size) { "truncated LZ4 XNB" }
                    extra = input[src++].toInt() and 0xFF
                    literals += extra
                    require(literals <= expected) { "bad LZ4 XNB length" }
                } while (extra == 255)
            }
            require(src + literals <= input.size && dst + literals <= expected) {
                "bad LZ4 XNB literals"
            }
            input.copyInto(out, dst, src, src + literals)
            src += literals
            dst += literals
            if (src >= input.size) break
            require(src + 2 <= input.size) { "truncated LZ4 XNB match" }
            val offset = (input[src].toInt() and 0xFF) or
                ((input[src + 1].toInt() and 0xFF) shl 8)
            src += 2
            require(offset in 1..dst) { "bad LZ4 XNB offset" }
            var match = token and 0x0F
            if (match == 15) {
                var extra: Int
                do {
                    require(src < input.size) { "truncated LZ4 XNB" }
                    extra = input[src++].toInt() and 0xFF
                    match += extra
                    require(match <= expected) { "bad LZ4 XNB length" }
                } while (extra == 255)
            }
            match += 4
            require(dst + match <= expected) { "bad LZ4 XNB match length" }
            repeat(match) {
                out[dst] = out[dst - offset]
                dst++
            }
        }
        require(dst == expected) { "truncated LZ4 XNB" }
        return out
    }

    /** XNB LZX framing: big-endian block sizes, 32 KiB frames by default. */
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

private class LzxDecoder {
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

    private val pretreeTable = IntArray((1 shl 6) + 20 * 2)
    private val pretreeLen = ByteArray(20 + 64)
    private val mainTable = IntArray((1 shl 12) + 656 * 2)
    private val mainLen = ByteArray(656 + 64)
    private val lengthTable = IntArray((1 shl 12) + 250 * 2)
    private val lengthLen = ByteArray(250 + 64)
    private val alignedTable = IntArray((1 shl 7) + 8 * 2)
    private val alignedLen = ByteArray(8 + 64)

    private class Bits(val data: ByteArray, var pos: Int, val end: Int) {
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

    fun decompress(input: ByteArray, offset: Int, length: Int, out: ByteArray, outAt: Int, outLen: Int) {
        val bits = Bits(input, offset, offset + length)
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
                    ALIGNED -> {
                        for (i in 0 until 8) alignedLen[i] = bits.read(3).toByte()
                        makeTable(8, 7, alignedLen, alignedTable)
                        readVerbatimHeader(bits)
                    }
                    VERBATIM -> readVerbatimHeader(bits)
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
                            var element = readSymbol(mainTable, mainLen, 656, 12, bits)
                            if (element < 256) {
                                window[windowPos++] = element.toByte()
                                run--
                            } else {
                                element -= 256
                                var matchLength = element and 7
                                if (matchLength == 7) {
                                    matchLength += readSymbol(lengthTable, lengthLen, 250, 12, bits)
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
        // Runs never straddle the window, so the chunk is contiguous.
        window.copyInto(out, outAt, start, start + outLen)
        applyIntelE8(out, outAt, outLen)
    }

    private fun resolveOffset(slot: Int, bits: Bits): Int {
        if (slot > 2) {
            val extra = EXTRA_BITS[slot]
            var offset: Int
            if (blockType == ALIGNED) {
                offset = POSITION_BASE[slot] - 2
                when {
                    extra > 3 -> {
                        offset += bits.read(extra - 3) shl 3
                        offset += readSymbol(alignedTable, alignedLen, 8, 7, bits)
                    }
                    extra == 3 -> offset += readSymbol(alignedTable, alignedLen, 8, 7, bits)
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

    private fun readVerbatimHeader(bits: Bits) {
        readLengths(mainLen, 0, 256, bits)
        readLengths(mainLen, 256, MAIN_ELEMENTS, bits)
        makeTable(656, 12, mainLen, mainTable)
        if (mainLen[0xE8].toInt() != 0) intelStarted = true
        readLengths(lengthLen, 0, 249, bits)
        makeTable(250, 12, lengthLen, lengthTable)
    }

    private fun readLengths(lens: ByteArray, first: Int, last: Int, bits: Bits) {
        for (i in 0 until 20) pretreeLen[i] = bits.read(4).toByte()
        makeTable(20, 6, pretreeLen, pretreeTable)
        var x = first
        while (x < last) {
            var z = readSymbol(pretreeTable, pretreeLen, 20, 6, bits)
            when (z) {
                17 -> repeat(bits.read(4) + 4) {
                    require(x < last) { "bad LZX code lengths" }
                    lens[x++] = 0
                }
                18 -> repeat(bits.read(5) + 20) {
                    require(x < last) { "bad LZX code lengths" }
                    lens[x++] = 0
                }
                19 -> {
                    val count = bits.read(1) + 4
                    z = readSymbol(pretreeTable, pretreeLen, 20, 6, bits)
                    var value = (lens[x].toInt() and 0xFF) - z
                    if (value < 0) value += 17
                    repeat(count) {
                        require(x < last) { "bad LZX code lengths" }
                        lens[x++] = value.toByte()
                    }
                }
                else -> {
                    var value = (lens[x].toInt() and 0xFF) - z
                    if (value < 0) value += 17
                    lens[x++] = value.toByte()
                }
            }
        }
    }

    private fun readSymbol(table: IntArray, lengths: ByteArray, symbols: Int, tableBits: Int, bits: Bits): Int {
        bits.ensure(16)
        var i = table[bits.peek(tableBits)]
        if (i >= symbols) {
            var j = 1 shl (32 - tableBits)
            do {
                j = j ushr 1
                require(j != 0) { "bad LZX Huffman code" }
                i = (i shl 1) or if (bits.buffer() and j != 0) 1 else 0
                require(i < table.size) { "bad LZX Huffman code" }
                i = table[i]
            } while (i >= symbols)
        }
        bits.remove(lengths[i].toInt() and 0xFF)
        return i
    }

    private fun makeTable(symbols: Int, tableBits: Int, lengths: ByteArray, table: IntArray) {
        var pos = 0
        var tableMask = 1 shl tableBits
        var bitMask = tableMask ushr 1
        var nextSymbol = bitMask
        var bitNum = 1
        while (bitNum <= tableBits) {
            for (sym in 0 until symbols) {
                if ((lengths[sym].toInt() and 0xFF) == bitNum) {
                    var leaf = pos
                    pos += bitMask
                    require(pos <= tableMask) { "bad LZX Huffman table" }
                    repeat(bitMask) { table[leaf++] = sym }
                }
            }
            bitMask = bitMask ushr 1
            bitNum++
        }
        if (pos != tableMask) {
            for (sym in pos until tableMask) table[sym] = 0
            pos = pos shl 16
            tableMask = tableMask shl 16
            bitMask = 1 shl 15
            while (bitNum <= 16) {
                for (sym in 0 until symbols) {
                    if ((lengths[sym].toInt() and 0xFF) == bitNum) {
                        var leaf = pos ushr 16
                        for (fill in 0 until bitNum - tableBits) {
                            if (table[leaf] == 0) {
                                table[nextSymbol shl 1] = 0
                                table[(nextSymbol shl 1) + 1] = 0
                                table[leaf] = nextSymbol++
                            }
                            leaf = table[leaf] shl 1
                            if ((pos ushr (15 - fill)) and 1 == 1) leaf++
                        }
                        table[leaf] = sym
                        pos += bitMask
                        require(pos <= tableMask) { "bad LZX Huffman table" }
                    }
                }
                bitMask = bitMask ushr 1
                bitNum++
            }
        }
        if (pos == tableMask) return
        require((0 until symbols).none { lengths[it].toInt() != 0 }) {
            "bad LZX Huffman table"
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
        const val MAIN_ELEMENTS = 256 + 32 * 8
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
