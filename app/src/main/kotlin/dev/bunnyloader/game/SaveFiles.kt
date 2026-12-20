package dev.bunnyloader.game

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

object SaveFiles {

    class Save(val file: String, val name: String, val journey: Boolean)

    fun players(context: Context): List<Save> = list(context, "Players", ".plr", ::readPlayer)
    fun worlds(context: Context): List<Save> = list(context, "Worlds", ".wld", ::readWorld)

    private fun list(context: Context, dir: String, ext: String, read: (File) -> Save?): List<Save> {
        val base = context.getExternalFilesDir(null)?.parentFile ?: return emptyList()
        return File(base, dir).listFiles { f -> f.isFile && f.name.endsWith(ext) }.orEmpty()
            .sortedByDescending { it.lastModified() }
            .map { f ->
                runCatching { read(f) }.getOrNull()
                    ?: Save(f.name, f.nameWithoutExtension.replace('_', ' '), false)
            }
    }

    enum class Kind(val dir: String, val ext: String, val label: String, val noun: String) {
        PLAYER("Players", ".plr", "CharacterNoun", "personagem"),
        WORLD("Worlds", ".wld", "WorldNoun", "mundo"),
    }

    class Picked(val name: String, val open: () -> java.io.InputStream?)

    fun import(context: Context, kind: Kind, picked: List<Picked>): List<Result<String>> {
        val base = context.getExternalFilesDir(null)?.parentFile
            ?: return listOf(Result.failure(IllegalStateException("sem pasta de saves")))
        return importAt(base, kind, picked)
    }

    @Synchronized
    internal fun importAt(base: File, kind: Kind, picked: List<Picked>): List<Result<String>> {
        val dir = File(base, kind.dir)
        val mains = picked.filter { it.name.endsWith(kind.ext, true) || it.name.endsWith(".zip", true) }
        if (mains.isEmpty()) return listOf(Result.failure(IllegalArgumentException("Expected " + kind.ext + " or .zip")))
        return mains.map { pick ->
            runCatching {
                check(dir.isDirectory || dir.mkdirs())
                val temp = File(dir, ".import-" + java.util.UUID.randomUUID())
                check(temp.mkdir())
                try {
                    val main = checkNotNull(pick.open()).use { input ->
                        if (pick.name.endsWith(".zip", true)) SaveArchive.unpack(input, temp, kind.ext)
                        else SaveArchive.stage(input, temp, pick.name)
                    }
                    if (!pick.name.endsWith(".zip", true)) {
                        for (side in picked) {
                            if (!side.name.startsWith(main.name + ".", true) || !SaveArchive.sidecar(side.name, kind.ext)) continue
                            checkNotNull(side.open()).use { SaveArchive.stage(it, temp, side.name) }
                        }
                    }
                    val save = if (kind == Kind.PLAYER) readPlayer(main) else readWorld(main)
                    requireNotNull(save) { "Invalid " + main.name }
                    SaveArchive.install(main, dir, kind.ext)
                    save.name
                } finally {
                    temp.deleteRecursively()
                }
            }
        }
    }

    @Synchronized
    internal fun copyFromGame(base: File, kind: Kind, source: Picked, maps: List<Picked>): String? {
        val dir = File(base, kind.dir)
        check(dir.isDirectory || dir.mkdirs())
        val temp = File(dir, ".import-" + java.util.UUID.randomUUID())
        check(temp.mkdir())
        try {
            val main = checkNotNull(source.open()).use { SaveArchive.stage(it, temp, source.name) }
            val save = if (kind == Kind.PLAYER) readPlayer(main) else readWorld(main)
            requireNotNull(save) { "Invalid " + main.name }
            if (maps.isNotEmpty()) SaveArchive.stageMaps(main, maps)
            if (SaveArchive.alreadyCopied(main, dir, kind.ext)) return null
            SaveArchive.install(main, dir, kind.ext)
            return save.name
        } finally {
            temp.deleteRecursively()
        }
    }

    internal fun freeName(dir: File, stem: String, ext: String): String {
        val names = dir.list().orEmpty().map { it.lowercase() }
        fun available(name: String): Boolean {
            val file = (name + ext).lowercase()
            return names.none { it == file || it.startsWith("$file.") || (ext == ".plr" && it == name.lowercase()) }
        }
        if (available(stem)) return stem
        var n = 2
        while (!available("${stem}_$n")) n++
        return "${stem}_$n"
    }

    private val PLAYER_KEY = "h3y_gUyZ".toByteArray(Charsets.UTF_16LE)

    private fun readPlayer(file: File): Save? {
        val head = ByteArray(256)
        val n = file.inputStream().use { input ->
            var got = 0
            while (got < head.size) {
                val r = input.read(head, got, head.size - got)
                if (r < 0) break
                got += r
            }
            got
        }
        if (n < 32) return null
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(PLAYER_KEY, "AES"), IvParameterSpec(PLAYER_KEY))
        val plain = ByteBuffer.wrap(cipher.doFinal(head, 0, n - n % 16)).order(ByteOrder.LITTLE_ENDIAN)
        if (!plain.skipMetadata()) return null
        val name = plain.dotNetString()
        val difficulty = plain.get().toInt()
        return Save(file.name, name, difficulty == 3)
    }

    private fun readWorld(file: File): Save? = RandomAccessFile(file, "r").use { f ->
        val head = ByteBuffer.wrap(ByteArray(64).also { f.readFully(it) }).order(ByteOrder.LITTLE_ENDIAN)
        val version = head.getInt(0)
        if (!head.skipMetadata()) return null
        head.getShort()
        val header = head.getInt().toLong()
        f.seek(header)
        val bytes = ByteArray(minOf(1024L, f.length() - header).toInt())
        f.readFully(bytes)
        val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val name = b.dotNetString()
        var journey = false
        if (version >= 209) {
            b.dotNetString()
            b.getLong()
            b.position(b.position() + 16)
            b.position(b.position() + 4 * 7)
            journey = b.getInt() == 3
        }
        Save(file.name, name, journey)
    }

    private fun ByteBuffer.skipMetadata(): Boolean {
        val version = getInt()
        if (version < 135) return true
        val magic = ByteArray(7).also { get(it) }
        if (String(magic, Charsets.US_ASCII) != "relogic") return false
        position(position() + 13)
        return true
    }

    private fun ByteBuffer.dotNetString(): String {
        var length = 0
        var shift = 0
        while (true) {
            val b = get().toInt() and 0xFF
            length = length or ((b and 0x7F) shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            require(shift < 35) { "tamanho de texto inválido" }
        }
        require(length in 0..remaining()) { "texto além do lido" }
        val bytes = ByteArray(length).also { get(it) }
        return String(bytes, Charsets.UTF_8)
    }
}
