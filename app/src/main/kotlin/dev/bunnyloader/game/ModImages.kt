package dev.bunnyloader.game

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

object ModImages {
    private const val TAG = "BunnyLoader"

    @JvmStatic
    fun decodeRgba(path: String): ByteArray? {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false
            inScaled = false
        }
        val bitmap = try {
            BitmapFactory.decodeFile(path, options)
        } catch (e: Throwable) {
            Log.e(TAG, "screen effects: image $path did not decode: $e")
            null
        } ?: return null

        try {
            val out = ByteBuffer.allocate(8 + bitmap.width * bitmap.height * 4).order(ByteOrder.LITTLE_ENDIAN)
            bitmap.copyPixelsToBuffer(out)
            val bytes = out.array()
            System.arraycopy(bytes, 0, bytes, 8, bytes.size - 8)
            out.putInt(0, bitmap.width)
            out.putInt(4, bitmap.height)
            return bytes
        } finally {
            bitmap.recycle()
        }
    }

    @JvmStatic
    fun saveNeutralLut(path: String, size: Int): Boolean {
        if (size < 2 || size > 64) return false
        val width = size * size
        val pixels = IntArray(width * size)
        val step = 255f / (size - 1)
        for (g in 0 until size) {
            for (b in 0 until size) {
                for (r in 0 until size) {
                    val red = Math.round(r * step)
                    val green = Math.round(g * step)
                    val blue = Math.round(b * step)
                    pixels[g * width + b * size + r] = (0xFF shl 24) or (red shl 16) or (green shl 8) or blue
                }
            }
        }
        return try {
            val bitmap = Bitmap.createBitmap(pixels, width, size, Bitmap.Config.ARGB_8888)
            File(path).parentFile?.mkdirs()
            FileOutputStream(path).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bitmap.recycle()
            true
        } catch (e: Throwable) {
            Log.e(TAG, "screen effects: neutral LUT at $path was not written: $e")
            false
        }
    }
}
