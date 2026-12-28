package dev.bunnyloader.resourcepacks

import android.util.Log
import dev.bunnyloader.mods.Catalog
import dev.bunnyloader.mods.ModManifest
import dev.bunnyloader.mods.ModRepository
import dev.bunnyloader.mods.PackLink
import dev.bunnyloader.xnb.XnbFontConverter
import dev.bunnyloader.xnb.XnbSoundConverter
import dev.bunnyloader.xnb.XnbTextureConverter
import java.io.File
import java.util.UUID
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonPrimitive

internal object ResourcePackConvert {
    fun convertPcPack(
        root: File,
        identitySuffix: String? = null,
        steamId: String? = null,
    ): ModManifest? {
        if (Catalog.MANIFESTS.any { File(root, it).isFile }) return null
        ResourcePackNormalize.normalize(root)
        val source = File(root, "pack.json").takeIf { it.isFile } ?: return null
        val pc = ResourcePackJson.parse(source.readText())
        val name = ResourcePackJson.text(pc, "Name")
        val author = ResourcePackJson.text(pc, "Author")
        require(name.isNotBlank()) { "pack.json sem Name" }
        val images = convertPcTextures(root)
        val fonts = convertPcFonts(root)
        val sounds = convertPcSounds(root, images || fonts)
        require(images || fonts || sounds) {
            "resource pack sem texturas em Content/Images, fontes em Content/Fonts " +
                "nem sons em Content/Sounds ou Content/Music"
        }
        val (major, minor) = ResourcePackJson.version(pc)
        require(major >= 0 && minor >= 0) { "versão inválida em pack.json" }
        val workshopFile = File(root, "workshop.json")
        val declared = workshopFile.takeIf { it.isFile }?.let {
            runCatching { ResourcePackJson.parse(it.readText())["SteamEntryId"]?.jsonPrimitive?.content }
                .getOrNull()?.takeIf { id -> id.isNotEmpty() && id.all(Char::isDigit) }
        }
        if (steamId != null && declared != null) {
            require(declared.trimStart('0') == steamId.trimStart('0')) {
                "o pacote diz ser do item Steam $declared, mas o download foi do item $steamId"
            }
        }
        val workshop = steamId ?: declared
        if (steamId != null && !workshopFile.isFile) {
            workshopFile.writeText("""{"SteamEntryId":$steamId}""")
        }
        val baseIdentity = workshop?.let { "steam-workshop:$it" }
            ?: "pc-resource-pack:$author\n$name"
        val identity = identitySuffix?.let { "$baseIdentity:sub:$it" } ?: baseIdentity
        val uid = UUID.nameUUIDFromBytes(identity.toByteArray(Charsets.UTF_8)).toString()
        val kinds = ResourcePackLayout.kinds(sounds, images, fonts)
        val primary = kinds.first()
        val manifest = ModManifest(
            uid = uid, id = "$primary-$uid", name = name, version = "$major.$minor.0",
            author = author, type = kinds.joinToString("+"),
            category = ResourcePackLayout.category(primary),
            description = ResourcePackJson.text(pc, "Description"),
            blVersion = ModRepository.BL_VERSION,
            links = workshop?.let { listOf(PackLink("Steam Workshop", "https://steamcommunity.com/sharedfiles/filedetails/?id=$it")) }.orEmpty(),
        )
        ResourcePackLayout.childIgnoreCase(root, "Content")?.let { pcContent ->
            for (child in pcContent.listFiles().orEmpty()) {
                if (child.name.lowercase() in setOf("images", "fonts", "sounds", "music")) continue
                val target = File(root, child.name)
                if (!target.exists()) child.renameTo(target)
            }
            pcContent.walkBottomUp().forEach {
                if (it.isDirectory && it.listFiles().isNullOrEmpty()) it.delete()
            }
        }
        File(root, "manifest.json").writeText(ResourcePackLayout.json.encodeToString(manifest))
        return manifest
    }

    private fun convertPcTextures(root: File): Boolean = convertPcKind(
        listOfNotNull(ResourcePackLayout.images(root)), XnbTextureConverter::convertFolder,
        "texture", "texturas", {
            !ResourcePackLayout.hasImages(root) && ResourcePackLayout.fonts(root) == null &&
                ResourcePackLayout.sounds(root) == null && ResourcePackLayout.music(root) == null
        },
    ) { ResourcePackLayout.hasImages(root) }

    private fun convertPcFonts(root: File): Boolean = convertPcKind(
        listOfNotNull(ResourcePackLayout.fonts(root)), XnbFontConverter::convertFolder,
        "font", "fontes", { !ResourcePackLayout.hasImages(root) },
    ) { ResourcePackLayout.hasFonts(root) }

    private fun convertPcSounds(root: File, hasOtherKind: Boolean): Boolean = convertPcKind(
        listOfNotNull(ResourcePackLayout.sounds(root), ResourcePackLayout.music(root)),
        XnbSoundConverter::convertFolder, "sound", "sons",
        { !hasOtherKind && !ResourcePackLayout.hasSounds(root) },
    ) { ResourcePackLayout.hasSounds(root) }

    /** [blocked]: when nothing converted, it is an error only if no other type saves the pack. */
    private fun convertPcKind(
        folders: List<File>,
        convert: (File) -> Pair<Int, List<String>>,
        logKind: String,
        errorKind: String,
        blocked: () -> Boolean,
        present: () -> Boolean,
    ): Boolean {
        var converted = 0
        val failures = mutableListOf<String>()
        for (folder in folders) {
            val (done, failed) = convert(folder)
            converted += done
            failures += failed
        }
        // no Log in unit tests
        runCatching { failures.forEach { Log.w(ResourcePackLayout.TAG, "resource pack $logKind: $it") } }
        if (converted == 0 && failures.isNotEmpty() && blocked()) {
            throw IllegalArgumentException(
                "$errorKind do resource pack não converteram: ${failures.joinToString("; ")}",
            )
        }
        return present()
    }
}
