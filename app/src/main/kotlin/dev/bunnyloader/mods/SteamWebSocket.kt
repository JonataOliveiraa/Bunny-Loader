package dev.bunnyloader.mods

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import java.util.Base64

private fun ByteArrayOutputStream.writeInt32Le(value: Int) {
    write(value and 0xFF)
    write((value shr 8) and 0xFF)
    write((value shr 16) and 0xFF)
    write((value shr 24) and 0xFF)
}

internal class SteamWebSocket(host: String, port: Int) {
    private val socket = SteamPipeSupport.socketFactory(host, port)
    private val input = socket.getInputStream()
    private val output = socket.getOutputStream()
    private var buffered = ByteArray(0)
    private val random = SecureRandom()

    init {
        val key = Base64.getEncoder().encodeToString(ByteArray(16).also {
            random.nextBytes(it)
        })
        val request = "GET /cmsocket/ HTTP/1.1\r\n" +
            "Host: $host:$port\r\n" +
            "Upgrade: websocket\r\n" +
            "Connection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\n" +
            "Sec-WebSocket-Version: 13\r\n" +
            "User-Agent: Valve/Steam HTTP Client 1.0\r\n\r\n"
        output.write(request.encodeToByteArray())
        output.flush()
        val head = readUntilHeaderEnd()
        if (!head.startsWith("HTTP/1.1 101")) {
            close()
            SteamPipeSupport.fail("a Steam recusou a conexão para baixar o pack")
        }
    }

    private fun readUntilHeaderEnd(): String {
        val data = ByteArrayOutputStream()
        val marker = "\r\n\r\n".encodeToByteArray()
        var matched = 0
        while (data.size() < 16 * 1024) {
            val b = input.read()
            if (b < 0) break
            data.write(b)
            matched = if (b.toByte() == marker[matched]) matched + 1 else 0
            if (matched == marker.size) {
                return data.toByteArray().decodeToString()
            }
        }
        SteamPipeSupport.fail("a Steam recusou a conexão para baixar o pack")
    }

    fun send(payload: ByteArray) {
        val mask = ByteArray(4).also { random.nextBytes(it) }
        val out = ByteArrayOutputStream()
        out.write(0x82)
        when {
            payload.size < 126 -> out.write(0x80 or payload.size)
            payload.size < 65_536 -> {
                out.write(0x80 or 126)
                out.write((payload.size shr 8) and 0xFF)
                out.write(payload.size and 0xFF)
            }
            else -> {
                out.write(0x80 or 127)
                for (shift in 56 downTo 0 step 8) {
                    out.write(((payload.size.toLong() shr shift) and 0xFF).toInt())
                }
            }
        }
        out.write(mask)
        for (i in payload.indices) {
            out.write(payload[i].toInt() xor mask[i % 4].toInt())
        }
        output.write(out.toByteArray())
        output.flush()
    }

    fun recv(): ByteArray {
        val message = ByteArrayOutputStream()
        while (true) {
            val first = readExact(2)
            val fin = first[0].toInt() and 0x80 != 0
            val opcode = first[0].toInt() and 0x0F
            val masked = first[1].toInt() and 0x80 != 0
            var length = (first[1].toInt() and 0x7F).toLong()
            if (length == 126L) {
                val ext = readExact(2)
                length = ((ext[0].toInt() and 0xFF) shl 8 or
                    (ext[1].toInt() and 0xFF)).toLong()
            } else if (length == 127L) {
                length = 0
                for (b in readExact(8)) {
                    length = (length shl 8) or (b.toInt() and 0xFF).toLong()
                }
            }
            if (length < 0 || length > (16L shl 20)) {
                SteamPipeSupport.fail("resposta da Steam grande demais")
            }
            val mask = if (masked) readExact(4) else null
            val data = readExact(length.toInt())
            if (mask != null) {
                for (i in data.indices) {
                    data[i] = (data[i].toInt() xor mask[i % 4].toInt()).toByte()
                }
            }
            when (opcode) {
                8 -> SteamPipeSupport.fail("a Steam fechou a conexão durante o download do pack")
                9 -> sendPong(data)
                10 -> Unit
                else -> {
                    message.write(data)
                    if (fin) return message.toByteArray()
                }
            }
        }
    }

    private fun sendPong(payload: ByteArray) {
        val mask = ByteArray(4).also { random.nextBytes(it) }
        val out = ByteArrayOutputStream()
        out.write(0x8A)
        out.write(0x80 or payload.size)
        out.write(mask)
        for (i in payload.indices) {
            out.write(payload[i].toInt() xor mask[i % 4].toInt())
        }
        output.write(out.toByteArray())
        output.flush()
    }

    private fun readExact(count: Int): ByteArray {
        val out = ByteArray(count)
        var read = 0
        if (buffered.isNotEmpty()) {
            val take = minOf(count, buffered.size)
            buffered.copyInto(out, 0, 0, take)
            buffered = buffered.copyOfRange(take, buffered.size)
            read = take
        }
        while (read < count) {
            val n = input.read(out, read, count - read)
            if (n < 0) throw IOException("conexão com a Steam caiu")
            read += n
        }
        return out
    }

    fun close() {
        runCatching { socket.close() }
    }
}
