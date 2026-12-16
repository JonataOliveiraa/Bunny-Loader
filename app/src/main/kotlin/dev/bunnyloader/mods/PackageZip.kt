package dev.bunnyloader.mods

import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Extração de pacote com guardas: zip slip, número de entradas e tamanhos
 * (por arquivo e total) limitados, com erro nomeado em cada recusa.
 * Symlink não é criado: entrada vira arquivo comum dentro do destino.
 */
internal object PackageZip {
    const val MAX_COMPRESSED_BYTES = 512L shl 20
    const val MAX_EXTRACTED_BYTES = 2L shl 30
    const val MAX_ENTRY_BYTES = 512L shl 20
    const val MAX_ENTRIES = 30_000

    private const val BUFFER = 64 * 1024

    fun extract(input: InputStream, target: File): Int {
        var count = 0
        var extracted = 0L
        val base = target.canonicalPath + File.separator
        val buffer = ByteArray(BUFFER)
        ZipInputStream(BufferedInputStream(input, BUFFER)).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                count++
                require(count <= MAX_ENTRIES) {
                    "o pacote tem arquivos demais (limite de $MAX_ENTRIES)"
                }
                val name = entry.name.replace('\\', '/')
                require(name.isNotBlank() && !name.startsWith("/") &&
                    !Regex("^[A-Za-z]:").containsMatchIn(name)
                ) { "caminho inválido no zip: ${entry.name}" }
                val out = File(target, name).canonicalFile
                require(out.path.startsWith(base)) {
                    "caminho inválido no zip: ${entry.name}"
                }
                if (entry.isDirectory || name.endsWith("/")) {
                    out.mkdirs()
                } else {
                    out.parentFile?.mkdirs()
                    var entryBytes = 0L
                    out.outputStream().use { file ->
                        while (true) {
                            val n = zip.read(buffer)
                            if (n < 0) break
                            entryBytes += n
                            extracted += n
                            require(entryBytes <= MAX_ENTRY_BYTES) {
                                "arquivo grande demais no pacote: ${entry.name}"
                            }
                            require(extracted <= MAX_EXTRACTED_BYTES) {
                                "o pacote descompactado passa de " +
                                    "${MAX_EXTRACTED_BYTES / (1024 * 1024)} MB"
                            }
                            file.write(buffer, 0, n)
                        }
                    }
                }
            }
        }
        return count
    }
}
