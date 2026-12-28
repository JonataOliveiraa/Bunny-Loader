package dev.bunnyloader.resourcepacks

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import dev.bunnyloader.mods.Catalog
import java.io.ByteArrayOutputStream
import java.io.File

internal object ResourcePackIcon {
    private val PNG_MAGIC = byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10)

    private fun isPng(bytes: ByteArray): Boolean =
        bytes.size >= PNG_MAGIC.size && bytes.copyOfRange(0, PNG_MAGIC.size).contentEquals(PNG_MAGIC)

    fun installSteamIcon(root: File, preview: ByteArray?): Boolean {
        if (preview == null || preview.isEmpty() || !root.isDirectory) return false
        val existing = Catalog.ICONS.map { File(root, it) }.firstOrNull { it.isFile }
        if (existing != null && isDecodableImage(existing.readBytes())) return false
        val png = previewPng(preview) ?: return false
        val target = File(root, Catalog.ICON)
        val part = File(root, ".icon.png.part")
        return runCatching {
            part.writeBytes(png)
            if (target.exists() && !target.delete()) error("não consegui trocar o ícone")
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true)
                part.delete()
            }
            File(root, Catalog.ICON_GIF).takeIf { it.isFile && !isDecodableImage(it.readBytes()) }
                ?.delete()
            true
        }.onFailure {
            part.delete()
            Log.w(ResourcePackLayout.TAG, "steam preview icon: ${it.message}")
        }.getOrDefault(false)
    }

    private fun isDecodableImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val png = isPng(bytes)
        val jpeg = bytes[0] == (-1).toByte() && bytes[1] == (-40).toByte()
        val gif = bytes.decodeToString(0, 6) in setOf("GIF87a", "GIF89a")
        val webp = bytes.decodeToString(0, 4) == "RIFF" &&
            bytes.decodeToString(8, 12) == "WEBP"
        val bmp = bytes.decodeToString(0, 2) == "BM"
        return png || jpeg || gif || webp || bmp
    }

        private fun previewPng(preview: ByteArray): ByteArray? = runCatching {
        if (!isDecodableImage(preview)) return@runCatching null
        if (isPng(preview)) return@runCatching preview
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(preview, 0, preview.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0)
        require(bounds.outWidth <= 8192 && bounds.outHeight <= 8192)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 512) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = BitmapFactory.decodeByteArray(preview, 0, preview.size, options)
            ?: return@runCatching null
        val side = maxOf(decoded.width, decoded.height)
        val bitmap = if (side > 512) {
            Bitmap.createScaledBitmap(
                decoded,
                (decoded.width * 512 / side).coerceAtLeast(1),
                (decoded.height * 512 / side).coerceAtLeast(1),
                true,
            )
        } else decoded
        ByteArrayOutputStream().use { out ->
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, out))
            out.toByteArray()
        }
    }.getOrNull()
}
