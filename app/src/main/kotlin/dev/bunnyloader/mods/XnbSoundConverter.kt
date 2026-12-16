package dev.bunnyloader.mods

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Resource pack de PC guarda efeito em arquivos .xnb em Content/Sounds (SoundEffect
 * do XNA: WAVEFORMATEX + PCM). O Android toca wav/ogg/mp3 pelo SoundPool,
 * então a importação converte o XNB para .wav uma vez, aqui.
 */
internal object XnbSoundConverter {
    private const val MAX_BYTES = 64 * 1024 * 1024

    /** Converte os .xnb da pasta; devolve quantos viraram .wav e as falhas. */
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
        require(data[4].toInt() == 5) { "XNB versão ${data[4]} (esperado 5)" }
        require(data[5].toInt() and 0xC0 == 0) {
            "XNB comprimido; descomprima antes (ex.: com xnbcli)"
        }
        val r = Reader(data, 10)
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

    private class Reader(val data: ByteArray, var pos: Int) {
        private val buffer = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)

        fun take(n: Int): ByteArray {
            require(n >= 0 && pos + n <= data.size) { "XNB truncado" }
            return data.copyOfRange(pos, pos + n).also { pos += n }
        }

        fun u8(): Int {
            require(pos < data.size) { "XNB truncado" }
            return data[pos++].toInt() and 0xFF
        }

        fun i32(): Int {
            require(pos + 4 <= data.size) { "XNB truncado" }
            return buffer.getInt(pos).also { pos += 4 }
        }

        fun var7(): Int {
            var value = 0
            var shift = 0
            while (true) {
                val b = u8()
                value = value or ((b and 0x7F) shl shift)
                shift += 7
                if (b and 0x80 == 0) return value
                require(shift < 35) { "comprimento XNB inválido" }
            }
        }

        fun text(): String = String(take(var7()), Charsets.UTF_8)
    }
}
