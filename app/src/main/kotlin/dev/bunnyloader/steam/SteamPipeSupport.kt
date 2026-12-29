package dev.bunnyloader.steam

import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Socket
import javax.net.ssl.SSLSocketFactory

internal object SteamPipeSupport {
    const val CM_LIST_URL =
        "https://api.steampowered.com/ISteamDirectory/GetCMListForConnect/v1/?cmtype=websockets"
    const val CDN_LIST_URL =
        "https://api.steampowered.com/IContentServerDirectoryService/GetServersForSteamPipe/v1/"
    const val MAX_JSON_BYTES = 1L shl 20
    const val MAX_MANIFEST_BYTES = 64L shl 20
    const val MAX_CHUNK_COMPRESSED = 4L shl 20
    const val MAX_CHUNKS = 100_000
    const val CONNECT_TIMEOUT_MS = 15_000
    const val READ_TIMEOUT_MS = 30_000
    const val CM_DEADLINE_MS = 90_000L
    const val DOWNLOAD_DEADLINE_MS = 15 * 60 * 1000L

    var socketFactory: (String, Int) -> Socket = { host, port ->
        val socket = SSLSocketFactory.getDefault().createSocket(host, port)
        socket.soTimeout = 5_000
        socket
    }

    fun fail(message: String): Nothing = throw SteamWorkshop.SteamException(message)

    fun unsigned(value: Long): String = java.lang.Long.toUnsignedString(value)

    fun log(message: String) {
        runCatching { Log.i("BunnyLoader", "steampipe: $message") }
    }

    fun readCapped(input: InputStream, cap: Long): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > cap) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    fun int32Le(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16) or
            ((bytes[offset + 3].toInt() and 0xFF) shl 24)
}
