package dev.bunnyloader.mods

import android.util.Log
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

    fun images(dir: File): File? = listOf("Images", "Content/Images")
        .map { File(dir, it) }.firstOrNull { it.isDirectory }

    fun hasImages(dir: File): Boolean = images(dir)?.walkTopDown()?.any {
        it.isFile && it.extension.equals("png", ignoreCase = true)
    } == true

    fun fonts(dir: File): File? = listOf("Fonts", "Content/Fonts")
        .map { File(dir, it) }.firstOrNull { it.isDirectory }

    fun hasFonts(dir: File): Boolean = fonts(dir)?.listFiles()?.any {
        it.isFile && it.extension.equals("json", ignoreCase = true)
    } == true

    fun importRoot(temp: File): File {
        var root = temp
        repeat(8) {
            if (Catalog.MANIFESTS.any { File(root, it).isFile } || File(root, "pack.json").isFile) return root
            val children = root.listFiles().orEmpty().filter { it.name != "__MACOSX" && !it.name.startsWith('.') }
            root = children.singleOrNull()?.takeIf { it.isDirectory } ?: return root
        }
        return root
    }

    fun convertPcPack(root: File): ModManifest? {
        if (Catalog.MANIFESTS.any { File(root, it).isFile }) return null
        val source = File(root, "pack.json").takeIf { it.isFile } ?: return null
        val pc = json.parseToJsonElement(source.readText().removePrefix("\uFEFF")).jsonObject
        fun text(key: String) = (pc[key] as? JsonPrimitive)?.contentOrNull.orEmpty()
        val name = text("Name")
        val author = text("Author")
        require(name.isNotBlank()) { "pack.json sem Name" }
        val images = hasImages(root)
        val fonts = convertPcFonts(root)
        require(images || fonts) { "resource pack sem PNGs em Content/Images nem fontes em Content/Fonts" }
        val version = pc["Version"] as? JsonObject
        val major = (version?.get("major") as? JsonPrimitive)?.intOrNull ?: 1
        val minor = (version?.get("minor") as? JsonPrimitive)?.intOrNull ?: 0
        require(major >= 0 && minor >= 0) { "versão inválida em pack.json" }
        val workshop = File(root, "workshop.json").takeIf { it.isFile }?.let {
            runCatching { json.parseToJsonElement(it.readText()).jsonObject["SteamEntryId"]?.jsonPrimitive?.content }
                .getOrNull()?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) }
        }
        val identity = workshop?.let { "steam-workshop:$it" } ?: "pc-resource-pack:$author\n$name"
        val uid = UUID.nameUUIDFromBytes(identity.toByteArray(Charsets.UTF_8)).toString()
        val manifest = ModManifest(
            uid = uid, id = "${if (images) "texture" else "font"}-$uid", name = name, version = "$major.$minor.0",
            author = author, type = if (images) "texture" else "font", category = if (images) "Texturas" else "Fontes",
            description = text("Description"), blVersion = ModRepository.BL_VERSION,
            links = workshop?.let { listOf(PackLink("Steam Workshop", "https://steamcommunity.com/sharedfiles/filedetails/?id=$it")) }.orEmpty(),
        )
        val pcContent = File(root, "Content")
        if (pcContent.isDirectory) {
            for (child in pcContent.listFiles().orEmpty()) {
                val target = File(root, child.name)
                require(!target.exists() && child.renameTo(target)) { "não consegui mover Content/${child.name} para a raiz" }
            }
            pcContent.delete()
        }
        File(root, "manifest.json").writeText(json.encodeToString(manifest))
        return manifest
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

    val SOUND_EXTENSIONS get() = ResourcePackLayout.SOUND_EXTENSIONS

    fun sounds(dir: File): File? = ResourcePackLayout.sounds(dir)
    fun music(dir: File): File? = ResourcePackLayout.music(dir)
    fun hasSounds(dir: File): Boolean = ResourcePackLayout.hasSounds(dir)
    fun normalize(root: File) = ResourcePackNormalize.normalize(root)

    data class Subpack(
        val dir: File,
        val relPath: String,
        val name: String,
        val author: String,
        val version: String,
    )

    fun discoverSubpacks(root: File): List<Subpack> =
        ResourcePackSubpacks.discover(root)

    internal fun parsePackJson(text: String) = ResourcePackJson.parse(text)

    fun installSteamIcon(root: File, preview: ByteArray?): Boolean =
        ResourcePackIcon.installSteamIcon(root, preview)
}
