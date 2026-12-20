package dev.bunnyloader.game

import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

internal object SaveArchive {
    private const val MAX_FILES = 2048
    private const val MAX_BYTES = 512L * 1024 * 1024
    private val sidecars = listOf(".bl", ".bl.json", ".tiles.bl", ".walls.bl", ".twld", ".tplr")

    fun write(main: File, output: OutputStream) {
        require(main.isFile && safe(main.nameWithoutExtension) && main.extension.lowercase() in setOf("plr", "wld"))
        val root = main.parentFile!!.canonicalFile
        ZipOutputStream(output.buffered()).use { zip ->
            var count = 0
            var remaining = MAX_BYTES
            fun add(file: File, path: String) {
                require(++count <= MAX_FILES && file.canonicalFile.startsWith(root))
                zip.putNextEntry(ZipEntry(path))
                file.inputStream().use { remaining -= copy(it, zip, remaining) }
                zip.closeEntry()
            }
            add(main, main.name)
            for (suffix in sidecars) {
                val file = File(root, main.name + suffix)
                if (file.isFile) add(file, file.name)
            }
            if (main.extension.equals("plr", true)) {
                val maps = File(root, main.nameWithoutExtension)
                if (maps.isDirectory) {
                    for (map in requireNotNull(maps.listFiles())) {
                        if (map.isFile && map.extension.equals("map", true)) add(map, maps.name + "/" + map.name)
                    }
                }
            }
        }
    }

    private fun copy(input: InputStream, out: OutputStream, limit: Long): Long {
        var written = 0L
        val buffer = ByteArray(32768)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) return written
            written += n
            require(written <= limit) { "Save exceeds 512 MiB" }
            out.write(buffer, 0, n)
        }
    }

    fun unpack(input: InputStream, dir: File, ext: String): File {
        var remaining = MAX_BYTES
        var count = 0
        val files = mutableListOf<String>()
        val seen = mutableSetOf<String>()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val path = entry.name.removeSuffix("/")
                val parts = path.split('/')
                require(++count <= MAX_FILES && parts.size <= 3 && parts.all(::safe))
                if (entry.isDirectory) {
                    require(zip.read() == -1)
                    continue
                }
                require(seen.add(path.lowercase())) { "Duplicate entry" }
                val file = File(dir, path)
                require(file.canonicalFile.startsWith(dir.canonicalFile))
                file.parentFile!!.mkdirs()
                file.outputStream().use { remaining -= copy(zip, it, remaining) }
                files += path
            }
        }
        val name = requireNotNull(files.singleOrNull { it.endsWith(ext, true) }) { "Expected one $ext save" }
        val main = File(dir, name)
        val prefix = name.dropLast(main.name.length)
        val maps = prefix + main.nameWithoutExtension + "/"
        require(files.all { path ->
            path == name || sidecars.any { path == name + it } ||
                (ext == ".plr" && path.startsWith(maps) && '/' !in path.removePrefix(maps) && path.endsWith(".map", true))
        }) { "Unexpected save contents" }
        return main
    }

    private fun safe(name: String) = name.isNotBlank() && name != "." && name != ".." &&
        name.none { it == '\\' || it == '/' || it == ':' || it.isISOControl() }

    fun stage(input: InputStream, dir: File, name: String): File {
        require(safe(name))
        val file = File(dir, name)
        require(!file.exists())
        file.outputStream().use { copy(input, it, MAX_BYTES) }
        return file
    }

    fun stageMaps(main: File, maps: List<SaveFiles.Picked>) {
        require(main.extension.equals("plr", true) && safe(main.nameWithoutExtension) && maps.size < MAX_FILES)
        val folder = File(main.parentFile, main.nameWithoutExtension)
        check(folder.mkdir())
        var remaining = MAX_BYTES - main.length()
        for (map in maps) {
            require(safe(map.name) && map.name.endsWith(".map", true))
            val file = File(folder, map.name)
            check(file.createNewFile())
            checkNotNull(map.open()).use { input ->
                file.outputStream().use { remaining -= copy(input, it, remaining) }
            }
        }
    }

    private fun sameFile(a: File, b: File): Boolean {
        if (!b.isFile || a.length() != b.length()) return false
        a.inputStream().use { left ->
            b.inputStream().use { right ->
                val x = ByteArray(32768)
                val y = ByteArray(32768)
                while (true) {
                    val n = left.read(x)
                    if (n != right.read(y)) return false
                    if (n < 0) return true
                    if (!x.contentEquals(y)) return false
                }
            }
        }
    }

    fun alreadyCopied(main: File, dir: File, ext: String): Boolean {
        val stem = main.nameWithoutExtension
        val maps = File(main.parentFile, stem).listFiles().orEmpty()
        val names = Regex(Regex.escape(stem) + "(_[0-9]+)?" + Regex.escape(ext))
        return dir.listFiles().orEmpty().any { file ->
            names.matches(file.name) && sameFile(main, file) && maps.all {
                sameFile(it, File(File(dir, file.nameWithoutExtension), it.name))
            }
        }
    }

    fun install(main: File, dir: File, ext: String) {
        val src = main.parentFile!!
        require(safe(main.nameWithoutExtension))
        val target = SaveFiles.freeName(dir, main.nameWithoutExtension, ext)
        val created = mutableListOf<File>()
        fun publish(file: File, dest: File) {
            check(!dest.exists() && file.renameTo(dest)) { "Could not install " + file.name }
            created += dest
        }
        try {
            for (suffix in sidecars) {
                val side = File(src, main.name + suffix)
                if (side.isFile) publish(side, File(dir, target + ext + suffix))
            }
            val maps = File(src, main.nameWithoutExtension)
            if (ext == ".plr" && maps.isDirectory) publish(maps, File(dir, target))
            publish(main, File(dir, target + ext))
        } catch (e: Exception) {
            created.asReversed().forEach { it.deleteRecursively() }
            throw e
        }
    }

    fun sidecar(name: String, ext: String) = sidecars.any { name.endsWith(ext + it, true) }
}
