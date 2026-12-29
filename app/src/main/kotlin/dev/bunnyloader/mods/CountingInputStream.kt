package dev.bunnyloader.mods

import java.io.FilterInputStream
import java.io.InputStream

internal class CountingInputStream(input: InputStream, private val onRead: (Long) -> Unit) : FilterInputStream(input) {
    private var count = 0L
    private var reported = 0L

    override fun read(): Int = super.read().also { if (it >= 0) advance(1) }

    override fun read(b: ByteArray, off: Int, len: Int): Int =
        super.read(b, off, len).also { if (it > 0) advance(it.toLong()) }

    private fun advance(n: Long) {
        count += n
        if (count - reported >= 64 * 1024) {
            reported = count
            onRead(count)
        }
    }
}
