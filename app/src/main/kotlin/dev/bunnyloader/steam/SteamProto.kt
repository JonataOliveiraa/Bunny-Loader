package dev.bunnyloader.steam

import java.io.ByteArrayOutputStream

internal object SteamProto {
    class Writer {
        private val out = ByteArrayOutputStream()
        fun varint(field: Int, value: Long): Writer = apply { tag(field, 0); writeVarint(value) }
        fun fixed64(field: Int, value: Long): Writer = apply {
            tag(field, 1)
            for (shift in 0 until 64 step 8) out.write(((value shr shift) and 0xFF).toInt())
        }
        fun bytes(field: Int, value: ByteArray): Writer = apply {
            tag(field, 2); writeVarint(value.size.toLong()); out.write(value)
        }
        fun string(field: Int, value: String): Writer = bytes(field, value.encodeToByteArray())
        fun build(): ByteArray = out.toByteArray()
        private fun tag(field: Int, wire: Int) = writeVarint((field.toLong() shl 3) or wire.toLong())
        private fun writeVarint(value: Long) {
            var v = value
            while (true) {
                val b = (v and 0x7F).toInt()
                v = v ushr 7
                if (v == 0L) {
                    out.write(b)
                    return
                }
                out.write(b or 0x80)
            }
        }
    }

    fun writer(): Writer = Writer()

        fun parse(bytes: ByteArray): List<Pair<Int, Any>> {
        val out = mutableListOf<Pair<Int, Any>>()
        var offset = 0
        fun readVarint(): Long {
            var result = 0L
            var shift = 0
            while (offset < bytes.size) {
                val b = bytes[offset++].toInt()
                result = result or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return result
                shift += 7
                if (shift > 63) break
            }
            SteamPipeSupport.fail("resposta da Steam num formato que este app não lê")
        }
        fun readFixed(count: Int): Long? {
            if (offset + count > bytes.size) return null
            var value = 0L
            for (i in 0 until count) {
                value = value or ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
            }
            offset += count
            return value
        }
        while (offset < bytes.size) {
            val tag = readVarint()
            val field = (tag shr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> out += field to readVarint()
                1 -> out += field to (readFixed(8) ?: break)
                2 -> {
                    val length = readVarint()
                    if (length < 0 || offset + length > bytes.size) {
                        SteamPipeSupport.fail("resposta da Steam num formato que este app não lê")
                    }
                    out += field to bytes.copyOfRange(offset, offset + length.toInt())
                    offset += length.toInt()
                }
                5 -> out += field to (readFixed(4) ?: break)
                else -> SteamPipeSupport.fail("resposta da Steam num formato que este app não lê")
            }
        }
        return out
    }

    fun long(fields: List<Pair<Int, Any>>, field: Int): Long =
        fields.firstOrNull { it.first == field }?.second as? Long ?: 0L

    fun bytes(fields: List<Pair<Int, Any>>, field: Int): ByteArray =
        fields.firstOrNull { it.first == field }?.second as? ByteArray ?: ByteArray(0)

    fun string(fields: List<Pair<Int, Any>>, field: Int): String =
        bytes(fields, field).decodeToString()
}
