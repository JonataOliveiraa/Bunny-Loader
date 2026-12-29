package dev.bunnyloader.launcher

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import dev.bunnyloader.steam.SteamWorkshop
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Pictures of the Workshop packs: small ones in memory, the one opened in a file. */
internal class SteamPreviews(private val context: Context) {
    private val cache = object : LinkedHashMap<String, ImageBitmap>(KEPT, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > KEPT
    }

    fun cached(item: SteamWorkshop.Listing): ImageBitmap? = synchronized(cache) { cache[item.id] }

    suspend fun load(item: SteamWorkshop.Listing): ImageBitmap? {
        cached(item)?.let { return it }
        if (item.previewUrl.isBlank()) return null
        val bytes = withContext(Dispatchers.IO) { SteamWorkshop.downloadPreview(item.previewUrl) } ?: return null
        val bitmap = withContext(Dispatchers.Default) { decode(bytes) } ?: return null
        synchronized(cache) { cache[item.id] = bitmap }
        return bitmap
    }

    private fun decode(bytes: ByteArray): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIDE_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)?.asImageBitmap()
    }

    /** Full size, for the zoom viewer, which reads files. */
    suspend fun file(item: SteamWorkshop.Listing): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(context.cacheDir, "steam-picture")
            dir.listFiles()?.firstOrNull { it.nameWithoutExtension == item.id }?.let { return@runCatching it.path }
            val bytes = SteamWorkshop.downloadPreview(item.previewUrl) ?: return@runCatching null
            dir.deleteRecursively()
            dir.mkdirs()
            val gif = bytes.size > 3 && String(bytes, 0, 3, Charsets.US_ASCII) == "GIF"
            val part = File(dir, "part")
            part.writeBytes(bytes)
            File(dir, item.id + if (gif) ".gif" else ".img").also { part.renameTo(it) }.path
        }.getOrNull()
    }

    private companion object {
        const val KEPT = 24
        const val SIDE_PX = 192
    }
}
