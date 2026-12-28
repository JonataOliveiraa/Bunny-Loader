package dev.bunnyloader.sources

import java.io.File

/** The `.fx` files of a mod. [strict]: a mod with sources, where a bad `.fx` stops the build. */
data class EffectBuild(val name: String, val folder: String, val strict: Boolean) {

    fun looksCurrent(): Boolean {
        val root = File(folder)
        return root.walkTopDown()
            .onEnter { it == root || it.name.lowercase() !in SourceBuild.IGNORED }
            .filter { it.isFile && it.name.endsWith(".fx") && !File("${it.path}c").exists() }
            .all { current(root, it.relativeTo(root).invariantSeparatorsPath) }
    }

    private fun current(root: File, path: String): Boolean {
        val output = File(root, "bin/fx/${path}c")
        val stamp = File("${output.path}.build")
        val lines = if (stamp.isFile) stamp.readLines().filter { it.isNotEmpty() } else return false
        if (lines.size < 3 || lines[0] != HEADER) return false
        when (lines[1]) {
            "none" -> Unit // no technique: only others include it
            "failed" -> if (strict) return false
            else -> if (!output.isFile) return false
        }
        val builtAt = stamp.lastModified()
        return lines.drop(2).all { line ->
            val file = File(root, line.substringAfter(' '))
            if (line.startsWith("- ")) !file.exists() else file.isFile && file.lastModified() <= builtAt
        }
    }

    fun encode(): String = listOf(name, folder, strict).joinToString("\n")

    companion object {
        // same text in FxBuild.cs
        private const val HEADER = "bl-fx 1"

        fun decode(value: String): EffectBuild = value.split('\n').let { EffectBuild(it[0], it[1], it[2].toBoolean()) }
    }
}
