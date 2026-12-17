package dev.bunnyloader.mods

import java.io.ByteArrayOutputStream

internal object SteamProto {
    class Writer {
        private val out = ByteArrayOutputStream()
        fun varint(field: Int, value: Long): Writer {
            writeVarint(((field.toLong() shl 3) or 0))
            writeVarint(value)
            return this
        }
        fun fixed64(field: Int, value: Long): Writer {
            writeVarint(((field.toLong() shl 3) or 1))
            for (shift in 0 until 64 step 8) {
                out.write(((value shr shift) and 0xFF).toInt())
            }
            return this
        }
        fun string(field: Int, value: String): Writer {
            val bytes = value.encodeToByteArray()
            writeVarint(((field.toLong() shl 3) or 2))
            writeVarint(bytes.size.toLong())
            out.write(bytes)
            return this
        }
        fun build(): ByteArray = out.toByteArray()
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
        while (offset < bytes.size) {
            val tag = readVarint()
            val field = (tag shr 3).toInt()
            when ((tag and 7).toInt()) {
                0 -> out += field to readVarint()
                1 -> {
                    if (offset + 8 > bytes.size) break
                    var value = 0L
                    for (i in 0 until 8) {
                        value = value or
                            ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
                    }
                    offset += 8
                    out += field to value
                }
                2 -> {
                    val length = readVarint()
                    if (length < 0 || offset + length > bytes.size) {
                        SteamPipeSupport.fail("resposta da Steam num formato que este app não lê")
                    }
                    out += field to bytes.copyOfRange(offset, offset + length.toInt())
                    offset += length.toInt()
                }
                5 -> {
                    if (offset + 4 > bytes.size) break
                    var value = 0L
                    for (i in 0 until 4) {
                        value = value or
                            ((bytes[offset + i].toLong() and 0xFF) shl (8 * i))
                    }
                    offset += 4
                    out += field to value
                }
                else -> SteamPipeSupport.fail("resposta da Steam num formato que este app não lê")
            }
        }
        return out
    }

    fun all(bytes: ByteArray): List<Pair<Int, Any>> = parse(bytes)

    fun long(fields: List<Pair<Int, Any>>, field: Int): Long =
        fields.firstOrNull { it.first == field }?.second as? Long ?: 0L

    fun fixed64(fields: List<Pair<Int, Any>>, field: Int): Long = long(fields, field)

    fun bytes(fields: List<Pair<Int, Any>>, field: Int): ByteArray =
        fields.firstOrNull { it.first == field }?.second as? ByteArray ?: ByteArray(0)

    fun string(fields: List<Pair<Int, Any>>, field: Int): String =
        bytes(fields, field).decodeToString()
}
