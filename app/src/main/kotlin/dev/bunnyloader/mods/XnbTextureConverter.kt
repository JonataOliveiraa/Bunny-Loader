package dev.bunnyloader.mods

import android.graphics.Bitmap
import java.io.File

internal object XnbTextureConverter {
    fun convertFolder(folder: File): Pair<Int, List<String>> {
        var converted = 0
        val failures = mutableListOf<String>()
        val files = folder.walkTopDown()
            .filter { it.isFile && it.extension.equals("xnb", ignoreCase = true) }
            .toList()
        for (file in files) {
            val png = File(file.parentFile, file.nameWithoutExtension + ".png")
            // a PNG shipped next to the XNB wins
            val write = !png.isFile
            runCatching {
                if (write) write(read(file.readBytes()), png)
                file.delete()
            }.onSuccess { converted++ }.onFailure {
                if (write) png.delete()
                failures += "${file.name}: ${it.message}"
            }
        }
        return converted to failures
    }

    fun read(data: ByteArray): XnbTexture {
        val r = XnbReader(XnbDecompressor.body(data), "truncated XNB", "bad XNB length")
        val readers = List(r.var7()) { r.text().also { r.i32() } }
        require(readers.firstOrNull()?.contains("Texture2DReader") == true) { "not a texture" }
        r.var7()
        r.var7()
        return XnbTexture.read(r)
    }

    private fun write(texture: XnbTexture, png: File) {
        val (w, h) = texture.width to texture.height
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        bitmap.isPremultiplied = false
        bitmap.setPixels(IntArray(w * h) { texture.argb(it % w, it / w) }, 0, w, 0, 0, w, h)
        png.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)) { "PNG not written" } }
        bitmap.recycle()
    }
}
