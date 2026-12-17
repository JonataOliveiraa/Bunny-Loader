package dev.bunnyloader.mods

import java.io.File
import java.net.HttpURLConnection
import java.net.URL

internal object SteamWorkshopDownload {
    fun download(item: SteamWorkshop.Item, dest: File, onProgress: (Float) -> Unit = {}) {
        if (item.fileUrl.isBlank()) {
            SteamPipe.downloadWorkshopZip(
                SteamWorkshop.TERRARIA_APP_ID, item.manifestId, item.fileSize, dest, onProgress,
            )
            return
        }
        dest.parentFile?.mkdirs()
        val part = File(dest.path + ".part")
        part.delete()
        try {
            var url = item.fileUrl
            var redirects = 0
            while (true) {
                val conn = SteamWorkshopSupport.connect(url)
                try {
                    val code = conn.responseCode
                    if (code in 301..308) {
                        val location = conn.getHeaderField("Location")
                            ?: throw SteamWorkshop.SteamException("a CDN da Steam redirecionou sem destino")
                        if (++redirects > SteamWorkshopSupport.MAX_REDIRECTS) {
                            throw SteamWorkshop.SteamException("a CDN da Steam redirecionou vezes demais")
                        }
                        url = SteamWorkshopDetails.checkedFileUrl(URL(URL(url), location).toString())
                        continue
                    }
                    if (code != HttpURLConnection.HTTP_OK) {
                        throw SteamWorkshop.SteamException("a CDN da Steam respondeu $code ao baixar o pack")
                    }
                    val declared = conn.contentLengthLong
                    if (declared > 0 && declared != item.fileSize) {
                        throw SteamWorkshop.SteamException(
                            "o tamanho do download ($declared) não confere com o da Steam (${item.fileSize})",
                        )
                    }
                    val deadline = System.currentTimeMillis() + SteamWorkshopSupport.DOWNLOAD_DEADLINE_MS
                    var total = 0L
                    val head = ByteArray(4)
                    var headRead = 0
                    conn.inputStream.use { input ->
                        part.outputStream().use { out ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                if (System.currentTimeMillis() > deadline) {
                                    throw SteamWorkshop.SteamException("o download demorou demais e foi cancelado")
                                }
                                val n = input.read(buffer)
                                if (n < 0) break
                                if (headRead < head.size) {
                                    val take = minOf(head.size - headRead, n)
                                    buffer.copyInto(head, headRead, 0, take)
                                    headRead += take
                                }
                                total += n
                                if (total > item.fileSize || total > SteamWorkshop.MAX_DOWNLOAD_BYTES) {
                                    throw SteamWorkshop.SteamException("o download veio maior do que a Steam informou")
                                }
                                out.write(buffer, 0, n)
                                onProgress(total.toFloat() / item.fileSize)
                            }
                        }
                    }
                    if (total != item.fileSize) {
                        throw SteamWorkshop.SteamException(
                            "o download terminou incompleto ($total de ${item.fileSize} bytes)",
                        )
                    }
                    if (headRead < 4 || head[0] != 'P'.code.toByte() ||
                        head[1] != 'K'.code.toByte() || head[2] != 3.toByte() ||
                        head[3] != 4.toByte()
                    ) {
                        throw SteamWorkshop.SteamException("o arquivo baixado da Steam não é um .zip de resource pack")
                    }
                } finally {
                    conn.disconnect()
                }
                break
            }
            dest.delete()
            if (!part.renameTo(dest)) {
                part.copyTo(dest, overwrite = true)
                part.delete()
            }
        } catch (e: Exception) {
            part.delete()
            throw e
        }
    }
}
