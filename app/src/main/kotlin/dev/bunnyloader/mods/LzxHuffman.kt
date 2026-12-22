package dev.bunnyloader.mods

internal class LzxHuffman {
    private val pretreeTable = IntArray((1 shl 6) + 20 * 2)
    private val pretreeLen = ByteArray(20 + 64)
    private val mainTable = IntArray((1 shl 12) + 656 * 2)
    private val mainLen = ByteArray(656 + 64)
    private val lengthTable = IntArray((1 shl 12) + 250 * 2)
    private val lengthLen = ByteArray(250 + 64)
    private val alignedTable = IntArray((1 shl 7) + 8 * 2)
    private val alignedLen = ByteArray(8 + 64)

    fun readAlignedHeader(bits: LzxBits): Boolean {
        for (i in 0 until 8) alignedLen[i] = bits.read(3).toByte()
        makeTable(8, 7, alignedLen, alignedTable)
        return readVerbatimHeader(bits)
    }

    fun mainSymbol(bits: LzxBits): Int = readSymbol(mainTable, mainLen, 656, 12, bits)
    fun lengthSymbol(bits: LzxBits): Int = readSymbol(lengthTable, lengthLen, 250, 12, bits)
    fun alignedSymbol(bits: LzxBits): Int = readSymbol(alignedTable, alignedLen, 8, 7, bits)

    private companion object {
        const val MAIN_ELEMENTS = 256 + 32 * 8
    }
    fun readVerbatimHeader(bits: LzxBits): Boolean {
        readLengths(mainLen, 0, 256, bits)
        readLengths(mainLen, 256, MAIN_ELEMENTS, bits)
        makeTable(656, 12, mainLen, mainTable)
        readLengths(lengthLen, 0, 249, bits)
        makeTable(250, 12, lengthLen, lengthTable)
        return mainLen[0xE8].toInt() != 0
    }

    private fun readLengths(lens: ByteArray, first: Int, last: Int, bits: LzxBits) {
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

    private fun readSymbol(table: IntArray, lengths: ByteArray, symbols: Int, tableLzxBits: Int, bits: LzxBits): Int {
        bits.ensure(16)
        var i = table[bits.peek(tableLzxBits)]
        if (i >= symbols) {
            var j = 1 shl (32 - tableLzxBits)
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

    private fun makeTable(symbols: Int, tableLzxBits: Int, lengths: ByteArray, table: IntArray) {
        var pos = 0
        var tableMask = 1 shl tableLzxBits
        var bitMask = tableMask ushr 1
        var nextSymbol = bitMask
        var bitNum = 1
        while (bitNum <= tableLzxBits) {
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
                        for (fill in 0 until bitNum - tableLzxBits) {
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
}
