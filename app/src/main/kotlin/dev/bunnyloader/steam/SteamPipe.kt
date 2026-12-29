package dev.bunnyloader.steam

import dev.bunnyloader.resourcepacks.ResourcePackTexts
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal object SteamPipe {
    fun downloadWorkshopZip(
        appId: Long,
        manifestId: Long,
        expectedSize: Long,
        dest: File,
        onProgress: (Float) -> Unit = {},
    ) {
        if (manifestId == 0L) SteamPipeSupport.fail("a Steam não informou o manifest deste item")
        var hosts = SteamCdn.hosts()
        onProgress(0f) // also the cancel check
        val session = SteamCmSession.open()
        val depotKey: ByteArray
        var manifest: SteamManifest.Manifest
        try {
            onProgress(0f)
            depotKey = session.depotKey(appId)
            var code = session.manifestRequestCode(appId, manifestId)
            SteamPipeSupport.log("manifest: tentando ${hosts.size} hosts da CDN")
            try {
                manifest = SteamManifest.fetch(hosts, appId, manifestId, code, depotKey)
            } catch (first: Exception) {
                SteamPipeSupport.log("manifest: primeira rodada falhou (${first.message}); renovando código e hosts")
                hosts = SteamCdn.hosts()
                code = session.manifestRequestCode(appId, manifestId)
                manifest = SteamManifest.fetch(hosts, appId, manifestId, code, depotKey)
            }
        } finally {
            session.close()
        }
        SteamPipeSupport.log("manifest: ok (${manifest.files.size} arquivos)")
        if (manifest.depotId != appId || manifest.gid != manifestId) {
            SteamPipeSupport.fail("o manifest baixado da Steam não confere com o item pedido")
        }
        if (manifest.totalOriginal <= 0 ||
            manifest.totalOriginal > SteamWorkshop.MAX_DOWNLOAD_BYTES
        ) {
            SteamPipeSupport.fail("o pack tem tamanho fora do limite aceito")
        }
        if (expectedSize > 0 && manifest.totalOriginal != expectedSize) {
            SteamPipeSupport.fail("o tamanho do pack no manifest não confere com o da Steam")
        }
        if (ResourcePackTexts.isTextOnly(manifest.files.filter { !it.isDirectory }.map { it.name })) {
            throw SteamTextOnlyException()
        }
        val chunks = manifest.files.flatMap { it.chunks }
            .distinctBy { it.shaHex }
        if (chunks.size > SteamPipeSupport.MAX_CHUNKS) SteamPipeSupport.fail("o pack tem chunks demais")
        val totalCompressed = chunks.sumOf { it.compressedSize }.coerceAtLeast(1)

        dest.parentFile?.mkdirs()
        val workDir = File(dest.path + ".steampipe")
        workDir.deleteRecursively()
        workDir.mkdirs()
        try {
            val deadline = System.currentTimeMillis() + SteamPipeSupport.DOWNLOAD_DEADLINE_MS
            var downloaded = 0L
            SteamChunkPool.run(chunks, onTick = { done ->
                if (System.currentTimeMillis() > deadline) {
                    SteamPipeSupport.fail("o download demorou demais e foi cancelado")
                }
                downloaded += done?.compressedSize ?: 0
                onProgress((downloaded.toFloat() / totalCompressed).coerceIn(0f, 1f))
            }) { chunk, stopped ->
                val plain = SteamChunk.download(hosts, appId, chunk, depotKey, stopped)
                File(workDir, chunk.shaHex).writeBytes(plain)
            }
            val part = File(dest.path + ".part")
            part.delete()
            try {
                ZipOutputStream(part.outputStream().buffered()).use { zip ->
                    for (file in manifest.files) {
                        onProgress(1f) // cancel check
                        if (file.isDirectory) continue
                        val name = checkedEntryName(file.name)
                        zip.putNextEntry(ZipEntry(name))
                        var written = 0L
                        val digest = MessageDigest.getInstance("SHA-1")
                        for (chunk in file.chunks.sortedBy { it.offset }) {
                            val bytes = File(workDir, chunk.shaHex).readBytes()
                            zip.write(bytes)
                            digest.update(bytes)
                            written += bytes.size
                        }
                        zip.closeEntry()
                        if (written != file.size) {
                            SteamPipeSupport.fail("arquivo do pack veio incompleto: $name")
                        }
                        if (file.shaContent.isNotEmpty() &&
                            !digest.digest().contentEquals(file.shaContent) &&
                            file.shaContent.any { it != 0.toByte() }
                        ) {
                            SteamPipeSupport.fail("arquivo do pack não confere com o manifest: $name")
                        }
                    }
                }
                SteamWorkshopSupport.movePart(part, dest)
            } catch (e: Exception) {
                part.delete()
                throw e
            }
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun checkedEntryName(raw: String): String {
        val name = raw.replace('\\', '/').trimStart('/')
        if (name.isEmpty() || name.contains("..") ||
            name.split('/').any { it.isEmpty() || it == "." }
        ) {
            SteamPipeSupport.fail("o pack tem um caminho de arquivo recusado: $raw")
        }
        return name
    }

}
