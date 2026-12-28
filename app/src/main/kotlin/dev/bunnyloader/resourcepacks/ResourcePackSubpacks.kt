package dev.bunnyloader.resourcepacks

import java.io.File

internal object ResourcePackSubpacks {
    data class Subpack(
        val dir: File,
        val relPath: String,
        val name: String,
        val author: String,
        val version: String,
    )

    fun discover(root: File): List<Subpack> {
        val found = mutableListOf<Subpack>()
        fun visit(dir: File, depth: Int) {
            val packFile = ResourcePackLayout.fileIgnoreCase(dir, "pack.json")
            if (packFile != null) {
                val rel = dir.relativeTo(root).path.replace(File.separatorChar, '/')
                    .ifEmpty { "." }
                val pc = runCatching { ResourcePackJson.parse(packFile.readText()) }.getOrNull()
                val (major, minor) = ResourcePackJson.version(pc)
                found += Subpack(
                    dir = dir,
                    relPath = rel,
                    name = ResourcePackJson.text(pc, "Name").ifBlank {
                        if (rel == ".") root.name else dir.name
                    },
                    author = ResourcePackJson.text(pc, "Author"),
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
}
