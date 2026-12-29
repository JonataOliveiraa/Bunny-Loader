package dev.bunnyloader.steam

import java.io.File
import java.security.MessageDigest

// the extra pictures of a Workshop post; only the Steam session lists them without a key
internal object SteamPictures {
    private const val MAX_PICTURES = 20
    private const val MAX_KNOWN = 60
    private const val MAX_CACHE_BYTES = 64L shl 20
    private const val PREVIEWS = 51
    private const val TYPE_IMAGE = 0L

    private val known = object : LinkedHashMap<String, List<String>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<String, List<String>>) = size > MAX_KNOWN
    }

    fun urls(id: String): List<String> {
        synchronized(known) { known[id] }?.let { return it }
        val number = SteamWorkshopIds.checked(id).toLong()
        val session = SteamCmSession.open()
        val found = try {
            parse(session.itemDetails(number), number)
        } finally {
            session.close()
        }
        synchronized(known) { known[id] = found }
        return found
    }

    fun parse(response: ByteArray, id: Long): List<String> {
        val item = SteamProto.parse(response).filter { it.first == 1 }
            .mapNotNull { (_, value) -> (value as? ByteArray)?.let(SteamProto::parse) }
            .firstOrNull { SteamProto.long(it, 2) == id } ?: return emptyList()
        return item.filter { it.first == PREVIEWS }
            .mapNotNull { (_, value) -> (value as? ByteArray)?.let(SteamProto::parse) }
            .filter { SteamProto.long(it, 7) == TYPE_IMAGE }
            .sortedBy { SteamProto.long(it, 2) }
            .mapNotNull { preview ->
                runCatching { SteamWorkshopBrowse.checkedPreviewUrl(SteamProto.string(preview, 3)) }
                    .getOrNull()?.takeIf { it.isNotBlank() }
            }.distinct().take(MAX_PICTURES)
    }

    fun file(dir: File, url: String): File? {
        val key = keyOf(url)
        listOf("$key.gif", "$key.img").map { File(dir, it) }.firstOrNull { it.isFile }?.let { return it }
        return SteamWorkshopBrowse.downloadPreview(url)?.let { store(dir, url, it) }
    }

    fun store(dir: File, url: String, bytes: ByteArray): File {
        dir.mkdirs()
        val gif = bytes.size > 3 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF"
        val part = File(dir, "${keyOf(url)}.part")
        part.writeBytes(bytes)
        val file = File(dir, keyOf(url) + if (gif) ".gif" else ".img")
        part.renameTo(file)
        prune(dir, MAX_CACHE_BYTES)
        return file
    }

    fun prune(dir: File, limit: Long) {
        var total = 0L
        for (file in dir.listFiles().orEmpty().filter { it.extension != "part" }.sortedByDescending { it.lastModified() }) {
            total += file.length()
            if (total > limit) file.delete()
        }
    }

    private fun keyOf(url: String) = MessageDigest.getInstance("SHA-1").digest(url.encodeToByteArray())
        .take(12).joinToString("") { "%02x".format(it) }
}
