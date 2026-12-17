package dev.bunnyloader.mods

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

internal object TexturePackFiles {
    private const val TAG = "BunnyLoader"
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    fun images(dir: File): File? = childIgnoreCase(dir, "Images")
        ?: childIgnoreCase(dir, "Content")?.let { childIgnoreCase(it, "Images") }

    // Capa/ícone do pack não é textura do jogo: pack de música com
    // icon.png solto era classificado como textura por causa dele.
    private val PREVIEW_NAMES = setOf("icon", "preview", "thumbnail", "cover", "banner")

    fun isPreviewImage(file: File): Boolean =
        file.extension.equals("png", ignoreCase = true) &&
            file.nameWithoutExtension.lowercase() in PREVIEW_NAMES

    fun hasImages(dir: File): Boolean = images(dir)?.walkTopDown()?.any {
        it.isFile && it.extension.equals("png", ignoreCase = true) && !isPreviewImage(it)
    } == true

    fun fonts(dir: File): File? = childIgnoreCase(dir, "Fonts")
        ?: childIgnoreCase(dir, "Content")?.let { childIgnoreCase(it, "Fonts") }

    fun hasFonts(dir: File): Boolean = fonts(dir)?.listFiles()?.any {
        it.isFile && it.extension.equals("json", ignoreCase = true)
    } == true

    val SOUND_EXTENSIONS = setOf("wav", "ogg", "mp3")

    fun sounds(dir: File): File? = childIgnoreCase(dir, "Sounds")
        ?: childIgnoreCase(dir, "Content")?.let { childIgnoreCase(it, "Sounds") }

    fun music(dir: File): File? = childIgnoreCase(dir, "Music")
        ?: childIgnoreCase(dir, "Content")?.let { childIgnoreCase(it, "Music") }

    /** Som tocável já normalizado (XNB vira wav na conversão do pack). */
    fun hasSounds(dir: File): Boolean = listOfNotNull(sounds(dir), music(dir)).any { folder ->
        folder.walkTopDown().any { it.isFile && it.extension.lowercase() in SOUND_EXTENSIONS }
    }

    private fun childIgnoreCase(dir: File, name: String): File? =
        dir.listFiles()?.firstOrNull { it.isDirectory && it.name.equals(name, true) }

    private fun fileIgnoreCase(dir: File, name: String): File? =
        dir.listFiles()?.firstOrNull { it.isFile && it.name.equals(name, true) }

    private fun depth(root: File, file: File): Int =
        file.relativeTo(root).path.count { it == File.separatorChar }

    /**
     * Normaliza variantes comuns de resource pack antes de validar:
     * caixa diferente, Content aninhado, Images/Fonts em subpastas e
     * PNG/XNB soltos. Só move textura/fonte; código é recusado.
     */
    fun normalize(root: File) {
        if (!root.isDirectory) return
        fileIgnoreCase(root, "pack.json")?.let {
            if (it.name != "pack.json") it.renameTo(File(root, "pack.json"))
        }
        val code = root.walkTopDown().firstOrNull {
            it.isFile && it.extension.lowercase() in setOf(
                "cs", "dll", "js", "jar", "dex", "so", "exe", "bat", "cmd", "sh", "ps1",
            )
        }
        require(code == null) {
            "resource pack contém código (${code?.relativeTo(root)?.path}); download da Steam só instala textura/fonte/som"
        }
        normalizeKind(root, "Images", setOf("png"))
        normalizeKind(root, "Fonts", setOf("xnb", "json"))
        normalizeKind(root, "Sounds", SOUND_EXTENSIONS + "xnb")
        normalizeKind(root, "Music", SOUND_EXTENSIONS + "xnb")
        // Remove Content vazio ou só com pastas já normalizadas.
        childIgnoreCase(root, "Content")?.walkBottomUp()?.forEach {
            if (it.isDirectory && it.listFiles().isNullOrEmpty()) it.delete()
        }
    }

    private fun normalizeKind(root: File, kind: String, extensions: Set<String>) {
        val target = File(root, kind)
        val named = root.walkTopDown()
            .filter { it.isDirectory && it.name.equals(kind, true) && depth(root, it) <= 6 }
            .sortedBy { depth(root, it) }.toList()
        val sources = mutableListOf<Pair<File, File>>() // arquivo -> relativo no destino
        for (dir in named) {
            if (dir.canonicalFile == target.canonicalFile) continue
            dir.walkTopDown().filter {
                it.isFile && it.extension.lowercase() in extensions &&
                    !(kind == "Fonts" && it.name.equals("pack.json", true)) &&
                    !(kind == "Images" && isPreviewImage(it))
            }.forEach { sources += it to it.relativeTo(dir) }
        }
        if (sources.isEmpty() && !hasKind(target, extensions)) {
            // Arquivos soltos em qualquer subpasta (exceto JSON genérico).
            val looseExt = when (kind) {
                "Images" -> extensions
                "Fonts" -> setOf("xnb")
                // Áudio solto só vira efeito; música solta é ambígua.
                "Sounds" -> extensions
                else -> emptySet()
            }
            root.walkTopDown().filter {
                if (!it.isFile || it.extension.lowercase() !in looseExt || depth(root, it) > 6 ||
                    (kind == "Images" && isPreviewImage(it))) {
                    false
                } else {
                    // Solto dentro de outra pasta nomeada pertence àquela
                    // pasta: Music/*.wav não vira efeito, Sounds/*.xnb não
                    // vira fonte.
                    val parts = it.relativeTo(root).path.split(File.separatorChar)
                    parts.dropLast(1).none { part ->
                        part.lowercase() in setOf("images", "fonts", "sounds", "music")
                    }
                }
            }.forEach {
                var rel = it.relativeTo(root)
                if (rel.path.substringBefore(File.separatorChar).equals("Content", true)) {
                    rel = File(rel.path.substringAfter(File.separatorChar))
                }
                sources += it to rel
            }
        }
        for ((source, rel) in sources) {
            var dest = File(target, rel.path)
            if (dest.exists() && !dest.readBytes().contentEquals(source.readBytes())) {
                val parent = source.parentFile?.name.orEmpty().ifBlank { "alt" }
                dest = File(target, "${parent}_${rel.name}")
                var n = 2
                while (dest.exists() && !dest.readBytes().contentEquals(source.readBytes())) {
                    dest = File(target, "${parent}_${n++}_${rel.name}")
                }
            }
            if (!dest.exists()) {
                dest.parentFile?.mkdirs()
                require(source.renameTo(dest) || runCatching {
                    source.copyTo(dest); source.delete()
                }.isSuccess) { "não consegui normalizar ${source.relativeTo(root).path}" }
            } else if (source.canonicalFile != dest.canonicalFile) {
                source.delete()
            }
        }
        // Caixa do destino canônica mesmo se só havia images/fonts.
        named.firstOrNull { it.parentFile?.canonicalFile == root.canonicalFile && it.name != kind }
            ?.takeIf { it.listFiles().isNullOrEmpty() }?.delete()
    }

    private fun hasKind(dir: File, extensions: Set<String>): Boolean =
        dir.isDirectory && dir.walkTopDown().any {
            it.isFile && it.extension.lowercase() in extensions
        }

    fun importRoot(temp: File): File {
        var root = temp
        repeat(8) {
            if (Catalog.MANIFESTS.any { File(root, it).isFile } || fileIgnoreCase(root, "pack.json") != null) return root
            val children = root.listFiles().orEmpty().filter { it.name != "__MACOSX" && !it.name.startsWith('.') }
            root = children.singleOrNull()?.takeIf { it.isDirectory } ?: return root
        }
        return root
    }

    /** Um resource pack achado dentro do pacote importado (subpack). */
    data class Subpack(
        val dir: File,
        /** Caminho relativo à raiz importada; "." é a própria raiz. */
        val relPath: String,
        val name: String,
        val author: String,
        val version: String,
    )

    /**
     * Acha todos os pack.json do pacote (raiz e subpastas até 3 níveis),
     * sem entrar em Content/Images/Fonts/Sounds/Music. Um pacote comum devolve 1 item;
     * um pacote com vários subpacks devolve todos para o usuário escolher.
     */
    fun discoverSubpacks(root: File): List<Subpack> {
        val found = mutableListOf<Subpack>()
        fun visit(dir: File, depth: Int) {
            val packFile = fileIgnoreCase(dir, "pack.json")
            if (packFile != null) {
                val rel = dir.relativeTo(root).path.replace(File.separatorChar, '/')
                    .ifEmpty { "." }
                val pc = runCatching { parsePackJson(packFile.readText()) }.getOrNull()
                fun text(key: String) =
                    (pc?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
                val version = pc?.get("Version") as? JsonObject
                val major = (version?.get("major") as? JsonPrimitive)?.intOrNull ?: 1
                val minor = (version?.get("minor") as? JsonPrimitive)?.intOrNull ?: 0
                found += Subpack(
                    dir = dir,
                    relPath = rel,
                    name = text("Name").ifBlank {
                        if (rel == ".") root.name else dir.name
                    },
                    author = text("Author"),
                    version = "$major.$minor.0",
                )
            }
            if (depth >= 5) return
            for (child in dir.listFiles().orEmpty()) {
                if (!child.isDirectory) continue
                if (child.name == "__MACOSX" || child.name.startsWith('.')) continue
                if (child.name.lowercase() in setOf("content", "images", "fonts", "sounds", "music")) continue
                visit(child, depth + 1)
            }
        }
        if (root.isDirectory) visit(root, 0)
        return found.sortedWith(
            compareBy<Subpack> { if (it.relPath == ".") 0 else 1 }
                .thenBy { it.relPath.lowercase() },
        )
    }

    /**
     * Converte um resource pack de PC. [identitySuffix] separa subpacks do
     * mesmo pacote (sem ele, subpacks do mesmo item Steam teriam o mesmo
     * uid); pacote único não usa sufixo e mantém o uid de sempre.
     * [steamId] é o ID confirmado na Steam: entra no workshop.json se
     * faltar e recusa pacote cujo workshop.json aponta para outro item.
     */
    fun convertPcPack(
        root: File,
        identitySuffix: String? = null,
        steamId: String? = null,
    ): ModManifest? {
        if (Catalog.MANIFESTS.any { File(root, it).isFile }) return null
        normalize(root)
        val source = File(root, "pack.json").takeIf { it.isFile } ?: return null
        val pc = parsePackJson(source.readText())
        fun text(key: String) = (pc[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val name = text("Name")
        val author = text("Author")
        require(name.isNotBlank()) { "pack.json sem Name" }
        val images = hasImages(root)
        val fonts = convertPcFonts(root)
        val sounds = convertPcSounds(root, images || fonts)
        require(images || fonts || sounds) {
            "resource pack sem PNGs em Content/Images, fontes em Content/Fonts " +
                "nem sons em Content/Sounds ou Content/Music"
        }
        val version = pc["Version"] as? JsonObject
        val major = (version?.get("major") as? JsonPrimitive)?.intOrNull ?: 1
        val minor = (version?.get("minor") as? JsonPrimitive)?.intOrNull ?: 0
        require(major >= 0 && minor >= 0) { "versão inválida em pack.json" }
        val workshopFile = File(root, "workshop.json")
        val declared = workshopFile.takeIf { it.isFile }?.let {
            runCatching { parsePackJson(it.readText())["SteamEntryId"]?.jsonPrimitive?.content }
                .getOrNull()?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) }
        }
        if (steamId != null && declared != null) {
            require(declared.trimStart('0') == steamId.trimStart('0')) {
                "o pacote diz ser do item Steam $declared, mas o download foi do item $steamId"
            }
        }
        val workshop = steamId ?: declared
        if (steamId != null && !workshopFile.isFile) {
            workshopFile.writeText("""{"SteamEntryId":$steamId}""")
        }
        val baseIdentity = workshop?.let { "steam-workshop:$it" }
            ?: "pc-resource-pack:$author\n$name"
        val identity = identitySuffix?.let { "$baseIdentity:sub:$it" } ?: baseIdentity
        val uid = UUID.nameUUIDFromBytes(identity.toByteArray(Charsets.UTF_8)).toString()
        val kinds = buildList {
            if (sounds) add("sound")
            if (images) add("texture")
            if (fonts) add("font")
        }
        val primary = kinds.first()
        val manifest = ModManifest(
            uid = uid, id = "$primary-$uid", name = name, version = "$major.$minor.0",
            author = author, type = kinds.joinToString("+"),
            category = when (primary) {
                "texture" -> "Texturas"
                "sound" -> "Sons"
                else -> "Fontes"
            },
            description = text("Description"), blVersion = ModRepository.BL_VERSION,
            links = workshop?.let { listOf(PackLink("Steam Workshop", "https://steamcommunity.com/sharedfiles/filedetails/?id=$it")) }.orEmpty(),
        )
        childIgnoreCase(root, "Content")?.let { pcContent ->
            for (child in pcContent.listFiles().orEmpty()) {
                if (child.name.lowercase() in setOf("images", "fonts", "sounds", "music")) continue
                val target = File(root, child.name)
                if (!target.exists()) child.renameTo(target)
            }
            pcContent.walkBottomUp().forEach {
                if (it.isDirectory && it.listFiles().isNullOrEmpty()) it.delete()
            }
        }
        File(root, "manifest.json").writeText(json.encodeToString(manifest))
        return manifest
    }


    /**
     * Workshop authors sometimes save pack.json from a word processor, which
     * swaps straight quotes for curly ones. Accept that, single quotes,
     * comments and trailing commas instead of refusing the whole pack.
     */
    internal fun parsePackJson(text: String): JsonObject {
        val clean = text.removePrefix("\uFEFF")
        return runCatching { json.parseToJsonElement(clean).jsonObject }
            .getOrElse { json.parseToJsonElement(repairJson(clean)).jsonObject }
    }

    private fun repairJson(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '"' || c == '\u201C' || c == '\u201D' || c == '\u201E' -> {
                    val close = if (c == '"') '"' else '\u201D'
                    out.append('"')
                    i++
                    while (i < text.length && text[i] != close) {
                        when (val ch = text[i]) {
                            '\\' -> {
                                if (i + 1 < text.length) {
                                    out.append(ch).append(text[i + 1])
                                    i += 2
                                } else i++
                            }
                            '"' -> { out.append("\\\""); i++ }
                            '\n' -> { out.append("\\n"); i++ }
                            '\r' -> { out.append("\\r"); i++ }
                            '\t' -> { out.append("\\t"); i++ }
                            else -> { out.append(ch); i++ }
                        }
                    }
                    out.append('"')
                    if (i < text.length) i++
                }
                c == '\'' || c == '\u2018' || c == '\u2019' -> {
                    val close = if (c == '\'') '\'' else '\u2019'
                    out.append('"')
                    i++
                    while (i < text.length && text[i] != close) {
                        val ch = text[i]
                        when {
                            ch == '\\' && i + 1 < text.length && text[i + 1] == close -> {
                                out.append(close); i += 2
                            }
                            ch == '"' -> { out.append("\\\""); i++ }
                            ch == '\n' -> { out.append("\\n"); i++ }
                            ch == '\r' -> { out.append("\\r"); i++ }
                            ch == '\t' -> { out.append("\\t"); i++ }
                            else -> { out.append(ch); i++ }
                        }
                    }
                    out.append('"')
                    if (i < text.length) i++
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '/' -> {
                    while (i < text.length && text[i] != '\n') i++
                }
                c == '/' && i + 1 < text.length && text[i + 1] == '*' -> {
                    i += 2
                    while (i + 1 < text.length && !(text[i] == '*' && text[i + 1] == '/')) i++
                    i = minOf(i + 2, text.length)
                }
                c == ',' -> {
                    var j = i + 1
                    while (j < text.length && text[j].isWhitespace()) j++
                    if (j >= text.length || text[j] !in "}]") out.append(c)
                    i++
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    private fun convertPcFonts(root: File): Boolean {
        val folder = fonts(root) ?: return false
        val (converted, failures) = XnbFontConverter.convertFolder(folder)
        failures.forEach { Log.w(TAG, "resource pack font: $it") }
        if (converted == 0 && failures.isNotEmpty() && !hasImages(root)) {
            throw IllegalArgumentException("fontes do resource pack não converteram: ${failures.joinToString("; ")}")
        }
        return hasFonts(root)
    }

    private fun convertPcSounds(root: File, hasOtherKind: Boolean): Boolean {
        var converted = 0
        val failures = mutableListOf<String>()
        for (folder in listOfNotNull(sounds(root), music(root))) {
            val (done, failed) = XnbSoundConverter.convertFolder(folder)
            converted += done
            failures += failed
        }
        failures.forEach { Log.w(TAG, "resource pack sound: $it") }
        if (converted == 0 && failures.isNotEmpty() && !hasOtherKind && !hasSounds(root)) {
            throw IllegalArgumentException(
                "sons do resource pack não converteram: ${failures.joinToString("; ")}",
            )
        }
        return hasSounds(root)
    }

    /**
     * Salva o preview da Steam como icon.png quando o pack não traz ícone
     * próprio (ou traz um vazio/corrompido). Reimportar um pack antigo sem
     * ícone faz o backfill pelo mesmo caminho. Ícone válido do autor nunca
     * é sobrescrito. Falha de preview não derruba a importação.
     */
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
            // Um icon.gif corrompido tem prioridade no Catalog; sem remover,
            // ele continuaria escondendo o preview recém-salvo.
            File(root, Catalog.ICON_GIF).takeIf { it.isFile && !isDecodableImage(it.readBytes()) }
                ?.delete()
            true
        }.onFailure {
            part.delete()
            Log.w(TAG, "steam preview icon: ${it.message}")
        }.getOrDefault(false)
    }

    private fun isDecodableImage(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val png = bytes.copyOfRange(0, 8).contentEquals(
            byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10),
        )
        val jpeg = bytes[0] == (-1).toByte() && bytes[1] == (-40).toByte()
        val gif = bytes.decodeToString(0, 6) in setOf("GIF87a", "GIF89a")
        val webp = bytes.decodeToString(0, 4) == "RIFF" &&
            bytes.decodeToString(8, 12) == "WEBP"
        val bmp = bytes.decodeToString(0, 2) == "BM"
        return png || jpeg || gif || webp || bmp
    }

    /** Preview pode vir JPEG/WebP/GIF e grande; icon.png sai PNG até 512px. */
    private fun previewPng(preview: ByteArray): ByteArray? = runCatching {
        if (!isDecodableImage(preview)) return@runCatching null
        // PNG já serve como icon.png; o loader decodifica reduzido.
        if (preview.copyOfRange(0, 8).contentEquals(
                byteArrayOf(-119, 80, 78, 71, 13, 10, 26, 10),
            )
        ) return@runCatching preview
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
