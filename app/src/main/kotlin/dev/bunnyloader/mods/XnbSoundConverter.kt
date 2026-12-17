package dev.bunnyloader.mods

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal object XnbSoundConverter {
    private const val MAX_BYTES = 64 * 1024 * 1024

        fun convertFolder(folder: File): Pair<Int, List<String>> {
        var converted = 0
        val failures = mutableListOf<String>()
        val files = folder.walkTopDown()
            .filter { it.isFile && it.extension.equals("xnb", ignoreCase = true) }
            .toList()
        for (file in files) {
            runCatching {
                val wav = File(file.parentFile, file.nameWithoutExtension + ".wav")
                if (!wav.isFile) wav.writeBytes(toWav(file.readBytes()))
                file.delete()
            }.onSuccess { converted++ }
                .onFailure { failures += "${file.name}: ${it.message}" }
        }
        return converted to failures
    }

    fun toWav(data: ByteArray): ByteArray {
        require(data.size in 11..MAX_BYTES) { "XNB de som com tamanho inválido" }
        require(data[0] == 'X'.code.toByte() && data[1] == 'N'.code.toByte() &&
            data[2] == 'B'.code.toByte()) { "não é um arquivo XNB" }
        val r = XnbReader(XnbDecompressor.body(data), "XNB truncado", "comprimento XNB inválido")
        val readers = List(r.var7()) { r.text().also { r.i32() } }
        require(readers.firstOrNull()?.contains("SoundEffectReader") == true) {
            "XNB não é um efeito sonoro"
        }
        r.var7() // recursos compartilhados
        r.var7() // índice do objeto principal
        val format = r.take(r.i32())
        val pcm = r.take(r.i32())
        require(format.size >= 16) { "formato de som curto demais no XNB" }
        val formatTag = u16(format, 0)
        val channels = u16(format, 2)
        val sampleRate = u32(format, 4)
        val bits = u16(format, 14)
        require(formatTag == 1 || formatTag == 3) {
            "formato de som XNB $formatTag não é PCM"
        }
        require(channels in 1..8 && sampleRate in 4000..192000 && bits in setOf(8, 16, 24, 32)) {
            "formato de som XNB inválido (${channels}ch ${sampleRate}Hz ${bits}bit)"
        }
        require(pcm.isNotEmpty()) { "XNB de som sem amostras" }

        val fmt = format.copyOf(maxOf(16, minOf(format.size, 40)))
        val out = ByteBuffer.allocate(20 + fmt.size + 8 + pcm.size + (pcm.size and 1))
            .order(ByteOrder.LITTLE_ENDIAN)
        out.put("RIFF".toByteArray(Charsets.US_ASCII))
        out.putInt(12 + fmt.size + 8 + pcm.size + (pcm.size and 1))
        out.put("WAVE".toByteArray(Charsets.US_ASCII))
        out.put("fmt ".toByteArray(Charsets.US_ASCII))
        out.putInt(fmt.size)
        out.put(fmt)
        out.put("data".toByteArray(Charsets.US_ASCII))
        out.putInt(pcm.size)
        out.put(pcm)
        return out.array().copyOf(out.position())
    }

    private fun u16(data: ByteArray, at: Int): Int =
        (data[at].toInt() and 0xFF) or ((data[at + 1].toInt() and 0xFF) shl 8)

    private fun u32(data: ByteArray, at: Int): Int =
        ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).getInt(at)
}
