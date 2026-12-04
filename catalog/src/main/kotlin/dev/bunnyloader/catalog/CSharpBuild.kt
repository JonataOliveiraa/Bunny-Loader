package dev.bunnyloader.catalog

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/**
 * O pacote como os players recebem, igual ao do publish.py do repositório de
 * mods: mod só com fontes (`<id>.cs` na raiz) sai compilado, com o `<id>.dll`
 * no lugar dos .cs, e sem bin/, obj/, build/, .csproj nem arquivo com ponto.
 */
class CSharpBuild(private val build: (File) -> CompilerRuntime.Report, private val work: File) {
    class Outcome(val file: File, val info: JsonObject?)

    /**
     * O `file` pronto para publicar: o mesmo arquivo, se já está assim; senão,
     * reescrito. Erro de compilação vira Fail com as primeiras mensagens.
     */
    fun prepare(file: File, log: (String) -> Unit): Outcome {
        val (id, names) = BlPackage(file).use { it.id to it.names }
        val kept = names.filter(::packaged).toSet()
        val dropped = names - kept
        if (dropped.isNotEmpty()) {
            val shown = dropped.sorted().take(MAX_SHOWN).joinToString() + if (dropped.size > MAX_SHOWN) ", …" else ""
            log(I18n.tr("  fora do pacote: $shown", "  left out of the package: $shown"))
        }
        if ("$id.cs" !in kept || "$id.dll" in kept) {
            if (dropped.isNotEmpty()) rewrite(file, kept, emptyMap())
            return Outcome(file, null)
        }

        val folder = File(work, file.nameWithoutExtension).apply { deleteRecursively(); mkdirs() }
        try {
            extract(file, folder, kept)
            val report = build(File(folder, "$id.cs"))
            report.warnings.take(MAX_SHOWN).forEach { log(I18n.tr("  aviso do C#: $it", "  C# warning: $it")) }
            if (!report.success) {
                val shown = report.errors.take(MAX_SHOWN).joinToString("\n") { "  $it" }
                throw Fail(I18n.tr("o C# não compilou (${report.errors.size} erro(s)):\n$shown",
                    "the C# did not compile (${report.errors.size} error(s)):\n$shown"))
            }
            val dll = File(folder, "bin/$id.dll")
            if (!dll.isFile) throw Fail(I18n.tr("o compilador não gerou o bin/$id.dll", "the compiler did not write bin/$id.dll"))

            rewrite(file, kept.filterNot { it.endsWith(".cs", ignoreCase = true) }.toSet(), mapOf("$id.dll" to dll))
            log(I18n.tr("  C#: ${report.files} arquivo(s), ${report.lines} linhas compilados em ${report.milliseconds} ms; o pacote leva o $id.dll no lugar dos .cs",
                "  C#: ${report.files} file(s), ${report.lines} lines compiled in ${report.milliseconds} ms; the package carries $id.dll instead of the .cs files"))
            return Outcome(file, buildJsonObject {
                put("status", report.status)
                put("files", report.files)
                put("lines", report.lines)
                put("ms", report.milliseconds)
                put("dll", "$id.dll")
                put("warnings", buildJsonArray { report.warnings.take(MAX_SHOWN).forEach { add(JsonPrimitive(it)) } })
            })
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun extract(file: File, target: File, names: Set<String>) {
        val root = target.canonicalFile
        ZipFile(file).use { zip ->
            for (e in zip.entries()) {
                if (e.isDirectory || e.name !in names) continue
                val out = File(root, e.name).canonicalFile
                if (!out.path.startsWith(root.path + File.separator)) throw Fail("${file.name}: '${e.name}' escapes the package")
                out.parentFile?.mkdirs()
                zip.getInputStream(e).use { input -> out.outputStream().use { input.copyTo(it) } }
            }
        }
    }

    /** O mesmo zip, na mesma ordem, só com as entradas de `keep`, e as de `added` no fim. */
    private fun rewrite(file: File, keep: Set<String>, added: Map<String, File>) {
        val temp = File(file.path + ".tmp")
        ZipFile(file).use { zip ->
            ZipOutputStream(temp.outputStream().buffered()).use { out ->
                for (e in zip.entries()) {
                    if (e.isDirectory || e.name !in keep) continue
                    out.putNextEntry(ZipEntry(e.name).apply { time = e.time })
                    zip.getInputStream(e).use { it.copyTo(out) }
                    out.closeEntry()
                }
                for ((path, source) in added) {
                    out.putNextEntry(ZipEntry(path))
                    source.inputStream().use { it.copyTo(out) }
                    out.closeEntry()
                }
            }
        }
        if (!temp.renameTo(file)) {
            file.delete()
            if (!temp.renameTo(file)) throw Fail(I18n.tr("não consegui gravar o pacote compilado", "could not write the compiled package"))
        }
    }

    companion object {
        private const val MAX_SHOWN = 12
        private val NOT_PACKAGED = setOf("port.json")
        private val NOT_PACKAGED_DIRS = setOf("bin", "obj", "build")

        fun packaged(name: String): Boolean {
            val parts = name.split('/')
            return name !in NOT_PACKAGED &&
                !name.lowercase().endsWith(".csproj") &&
                parts.none { it.startsWith(".") } &&
                parts.dropLast(1).none { it.lowercase() in NOT_PACKAGED_DIRS }
        }
    }
}
