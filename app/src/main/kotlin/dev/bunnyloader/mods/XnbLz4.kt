package dev.bunnyloader.mods

internal object XnbLz4 {
        fun decompress(input: ByteArray, expected: Int): ByteArray {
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
}
