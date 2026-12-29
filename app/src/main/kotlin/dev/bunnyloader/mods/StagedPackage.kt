package dev.bunnyloader.mods

import java.io.File

/** A package already read and checked, waiting to be installed. */
class StagedPackage internal constructor(
    val manifest: ModManifest,
    val installed: ModManifest?,
    internal val root: File,
    internal val temp: File,
    val choices: List<SubpackChoice> = emptyList(),
    internal val subpackManifests: Map<String, ModManifest> = emptyMap(),
    internal val subpackDirs: Map<String, File> = emptyMap(),
)
