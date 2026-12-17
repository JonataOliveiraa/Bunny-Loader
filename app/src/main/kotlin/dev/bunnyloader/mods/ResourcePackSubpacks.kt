package dev.bunnyloader.mods

import java.io.File
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal object ResourcePackSubpacks {
    fun discover(root: File): List<TexturePackFiles.Subpack> {
        val found = mutableListOf<TexturePackFiles.Subpack>()
        fun visit(dir: File, depth: Int) {
            val packFile = ResourcePackLayout.fileIgnoreCase(dir, "pack.json")
            if (packFile != null) {
                val rel = dir.relativeTo(root).path.replace(File.separatorChar, '/')
                    .ifEmpty { "." }
                val pc = runCatching { ResourcePackJson.parse(packFile.readText()) }.getOrNull()
                fun text(key: String) =
                    (pc?.get(key) as? JsonPrimitive)?.contentOrNull.orEmpty()
                val version = pc?.get("Version") as? JsonObject
                val major = (version?.get("major") as? JsonPrimitive)?.intOrNull ?: 1
                val minor = (version?.get("minor") as? JsonPrimitive)?.intOrNull ?: 0
                found += TexturePackFiles.Subpack(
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
            compareBy<TexturePackFiles.Subpack> { if (it.relPath == ".") 0 else 1 }
                .thenBy { it.relPath.lowercase() },
        )
}
}
