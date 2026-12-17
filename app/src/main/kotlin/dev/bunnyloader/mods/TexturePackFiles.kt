package dev.bunnyloader.mods

import java.io.File

internal object TexturePackFiles {
    val SOUND_EXTENSIONS get() = ResourcePackLayout.SOUND_EXTENSIONS

    fun images(dir: File): File? = ResourcePackLayout.images(dir)
    fun isPreviewImage(file: File): Boolean = ResourcePackLayout.isPreviewImage(file)
    fun hasImages(dir: File): Boolean = ResourcePackLayout.hasImages(dir)
    fun fonts(dir: File): File? = ResourcePackLayout.fonts(dir)
    fun hasFonts(dir: File): Boolean = ResourcePackLayout.hasFonts(dir)
    fun sounds(dir: File): File? = ResourcePackLayout.sounds(dir)
    fun music(dir: File): File? = ResourcePackLayout.music(dir)
    fun hasSounds(dir: File): Boolean = ResourcePackLayout.hasSounds(dir)
    fun normalize(root: File) = ResourcePackNormalize.normalize(root)
    fun importRoot(temp: File): File = ResourcePackLayout.importRoot(temp)

data class Subpack(
    val dir: File,
        val relPath: String,
    val name: String,
    val author: String,
    val version: String,
)

    fun discoverSubpacks(root: File): List<Subpack> =
        ResourcePackSubpacks.discover(root)

    fun convertPcPack(
        root: File,
        identitySuffix: String? = null,
        steamId: String? = null,
    ): ModManifest? = ResourcePackConvert.convertPcPack(root, identitySuffix, steamId)

    internal fun parsePackJson(text: String) = ResourcePackJson.parse(text)

    fun installSteamIcon(root: File, preview: ByteArray?): Boolean =
        ResourcePackIcon.installSteamIcon(root, preview)
}
