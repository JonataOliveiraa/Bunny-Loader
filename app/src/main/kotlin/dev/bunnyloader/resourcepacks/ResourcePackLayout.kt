package dev.bunnyloader.resourcepacks

import dev.bunnyloader.mods.Catalog
import java.io.File
import kotlinx.serialization.json.Json

internal object ResourcePackLayout {
    const val TAG = "BunnyLoader"
    val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    private fun kindDir(dir: File, name: String): File? = childIgnoreCase(dir, name)
        ?: childIgnoreCase(dir, "Content")?.let { childIgnoreCase(it, name) }

    fun images(dir: File): File? = kindDir(dir, "Images")

    private val PREVIEW_NAMES = setOf("icon", "preview", "thumbnail", "cover", "banner")

    fun isPreviewImage(file: File): Boolean =
        file.extension.equals("png", ignoreCase = true) &&
            file.nameWithoutExtension.lowercase() in PREVIEW_NAMES

    fun hasImages(dir: File): Boolean = images(dir)?.walkTopDown()?.any {
        it.isFile && it.extension.equals("png", ignoreCase = true) && !isPreviewImage(it)
    } == true

    fun fonts(dir: File): File? = kindDir(dir, "Fonts")

    fun hasFonts(dir: File): Boolean = fonts(dir)?.listFiles()?.any {
        it.isFile && it.extension.equals("json", ignoreCase = true)
    } == true

    val SOUND_EXTENSIONS = setOf("wav", "ogg", "mp3")

    fun sounds(dir: File): File? = kindDir(dir, "Sounds")

    fun music(dir: File): File? = kindDir(dir, "Music")

    fun hasSounds(dir: File): Boolean = listOfNotNull(sounds(dir), music(dir)).any { folder ->
        folder.walkTopDown().any { it.isFile && it.extension.lowercase() in SOUND_EXTENSIONS }
    }

    /** Types present, sound first (its cover is not a texture). */
    fun kinds(sounds: Boolean, images: Boolean, fonts: Boolean): List<String> = buildList {
        if (sounds) add("sound")
        if (images) add("texture")
        if (fonts) add("font")
    }

    fun category(primary: String): String = when (primary) {
        "sound" -> "Sons"
        "texture" -> "Texturas"
        else -> "Fontes"
    }

    fun childIgnoreCase(dir: File, name: String): File? =
        dir.listFiles()?.firstOrNull { it.isDirectory && it.name.equals(name, true) }

    fun fileIgnoreCase(dir: File, name: String): File? =
        dir.listFiles()?.firstOrNull { it.isFile && it.name.equals(name, true) }

    fun depth(root: File, file: File): Int =
        file.relativeTo(root).path.count { it == File.separatorChar }

    fun importRoot(temp: File): File {
        var root = temp
        repeat(8) {
            if (Catalog.MANIFESTS.any { File(root, it).isFile } || fileIgnoreCase(root, "pack.json") != null) return root
            val children = root.listFiles().orEmpty().filter { it.name != "__MACOSX" && !it.name.startsWith('.') }
            root = children.singleOrNull()?.takeIf { it.isDirectory } ?: return root
        }
        return root
    }
}
