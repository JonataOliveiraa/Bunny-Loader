package dev.bunnyloader.mods

internal object ResourcePackTexts {
    private const val FOLDER = "localization"
    private val USED = ResourcePackLayout.SOUND_EXTENSIONS + setOf("png", "xnb")

    /** Only texts, which the app doesn't use: refuse before downloading. */
    fun isTextOnly(files: List<String>): Boolean {
        val paths = files.map { it.replace('\\', '/').lowercase() }
        return paths.any { FOLDER in it.split('/').dropLast(1) } && paths.none(::isUsed)
    }

    private fun isUsed(path: String): Boolean =
        path.substringAfterLast('.', "") in USED && !ResourcePackLayout.isPreviewImage(java.io.File(path))

    fun present(dir: java.io.File): Boolean = ResourcePackLayout.childIgnoreCase(dir, FOLDER) != null
}

/** Read before commit: it moves the folders. */
internal fun ModRepository.StagedPackage.uidsWithTexts(): Set<String> =
    if (choices.isEmpty()) {
        if (ResourcePackTexts.present(root)) setOf(manifest.uid) else emptySet()
    } else {
        subpackDirs.filterValues(ResourcePackTexts::present).keys.mapNotNull { subpackManifests[it]?.uid }.toSet()
    }
