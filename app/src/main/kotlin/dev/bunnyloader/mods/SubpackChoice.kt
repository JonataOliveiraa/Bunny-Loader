package dev.bunnyloader.mods

/** One pack inside a package that brings several; [error] = it can't be installed. */
data class SubpackChoice(
    val relPath: String,
    val name: String,
    val author: String,
    val version: String,
    val installed: Boolean,
    val error: String?,
)
