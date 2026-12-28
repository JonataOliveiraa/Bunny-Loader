package dev.bunnyloader.resourcepacks

import java.io.File

internal object ResourcePackNormalize {
    fun normalize(root: File) {
        if (!root.isDirectory) return
        ResourcePackLayout.fileIgnoreCase(root, "pack.json")?.let {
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
        normalizeKind(root, "Images", setOf("png", "xnb"))
        normalizeKind(root, "Fonts", setOf("xnb", "json"))
        normalizeKind(root, "Sounds", ResourcePackLayout.SOUND_EXTENSIONS + "xnb")
        normalizeKind(root, "Music", ResourcePackLayout.SOUND_EXTENSIONS + "xnb")
        ResourcePackLayout.childIgnoreCase(root, "Content")?.walkBottomUp()?.forEach {
            if (it.isDirectory && it.listFiles().isNullOrEmpty()) it.delete()
        }
    }

    private fun normalizeKind(root: File, kind: String, extensions: Set<String>) {
        val target = File(root, kind)
        val named = root.walkTopDown()
            .filter { it.isDirectory && it.name.equals(kind, true) && ResourcePackLayout.depth(root, it) <= 6 }
            .sortedBy { ResourcePackLayout.depth(root, it) }.toList()
        val sources = mutableListOf<Pair<File, File>>()
        for (dir in named) {
            if (dir.canonicalFile == target.canonicalFile) continue
            dir.walkTopDown().filter {
                it.isFile && it.extension.lowercase() in extensions &&
                    !(kind == "Fonts" && it.name.equals("pack.json", true)) &&
                    !(kind == "Images" && ResourcePackLayout.isPreviewImage(it))
            }.forEach { sources += it to it.relativeTo(dir) }
        }
        if (sources.isEmpty() && !hasKind(target, extensions)) {
            val looseExt = when (kind) {
                "Images" -> setOf("png")
                "Fonts" -> setOf("xnb")
                "Sounds" -> extensions
                else -> emptySet()
            }
            root.walkTopDown().filter {
                if (!it.isFile || it.extension.lowercase() !in looseExt || ResourcePackLayout.depth(root, it) > 6 ||
                    (kind == "Images" && ResourcePackLayout.isPreviewImage(it))) {
                    false
                } else {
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
        named.firstOrNull { it.parentFile?.canonicalFile == root.canonicalFile && it.name != kind }
            ?.takeIf { it.listFiles().isNullOrEmpty() }?.delete()
    }

    private fun hasKind(dir: File, extensions: Set<String>): Boolean =
        dir.isDirectory && dir.walkTopDown().any {
            it.isFile && it.extension.lowercase() in extensions
        }
}
